package com.shyan.dreamin.data.local

import com.shyan.dreamin.util.logIgnored
import android.content.Context
import com.shyan.dreamin.data.local.dao.DownloadDao
import com.shyan.dreamin.data.local.entity.DownloadedSongEntity
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.service.JioSaavnStreams
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** The link answered, but not with a song: the file isn't there, or it isn't audio. */
class UnusableFileException(message: String) : java.io.IOException(message)

class DownloadRepository(
    private val context: Context,
    private val downloadDao: DownloadDao
) {
    private companion object {
        /** Anything smaller than this is not a usable song file. */
        const val MIN_AUDIO_BYTES = 100_000L
        const val PUBLIC_FOLDER = "Music/Dreamin"
        val NOT_IN_FILE_NAMES = Regex("""[\\/:*?"<>|]""")
        val songLocks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()
        const val INDEX_WAIT_MS = 2_000L
        const val DETAILS_AT_ONCE = 20

        /** One index for the whole app, kept up to date from the database. */
        val sharedIndex = MutableStateFlow<DownloadIndex?>(null)
        val isIndexing = AtomicBoolean(false)
        val indexScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }

    private val versions = DownloadVersions(context)

    private val downloadsDir: File
        get() {
            val dir = File(context.filesDir, "downloads")
            if (!dir.exists()) dir.mkdirs()
            return dir
        }

    private val prefetchDir: File
        get() {
            val dir = File(context.cacheDir, "smart_prefetch")
            if (!dir.exists()) dir.mkdirs()
            return dir
        }

    /** The songs whose file is on the phone. An entry that lost its file is removed. */
    fun observeAllDownloads(): Flow<List<Song>> = downloadDao.getAllDownloads().map { list ->
        val (present, lost) = list.partition { File(it.localFilePath).length() > 0L }
        lost.forEach { downloadDao.deleteDownload(it.songId) }
        present.map { it.toSong() }
    }.flowOn(Dispatchers.IO)

    /** How large the file of each download is. */
    fun observeSizes(): Flow<Map<String, Long>> =
        downloadDao.getAllDownloads().map { list -> list.associate { it.songId to if (it.fileSizeBytes > 0L) it.fileSizeBytes else File(it.localFilePath).length() } }
            .flowOn(Dispatchers.IO)

    /** The room that is left for downloads. */
    fun freeBytes(): Long = runCatching { android.os.StatFs(context.filesDir.path).availableBytes }.getOrDefault(Long.MAX_VALUE)

    /** What is downloaded, also for songs that carry another id. */
    val index: StateFlow<DownloadIndex?>
        get() {
            startIndex()
            return sharedIndex
        }

    private fun startIndex() {
        if (!isIndexing.compareAndSet(false, true)) return
        indexScope.launch {
            combine(observeAllDownloads(), versions.changes) { songs, _ ->
                val unsure = songs.filterNot(versions::knows).mapTo(HashSet()) { it.id }
                DownloadIndex(songs.map(versions::complete), unsure, sharedIndex.value?.asked ?: ConcurrentHashMap())
            }.collect { sharedIndex.value = it }
        }
    }

    private fun unescape(text: String): String =
        android.text.Html.fromHtml(text, android.text.Html.FROM_HTML_MODE_LEGACY).toString()

    private suspend fun downloadedId(song: Song): String? =
        withTimeoutOrNull(INDEX_WAIT_MS) { index.filterNotNull().first() }?.idFor(song)

    /**
     * Downloads used to be saved without their language and with a shortened title ("(Remix)" cut off).
     * Looks both up once, so these can be recognised under another id without mixing up versions.
     */
    suspend fun learnMissingVersions() = withContext(Dispatchers.IO) {
        val missing = observeAllDownloads().first().filterNot(versions::knows)
        for (songs in missing.chunked(DETAILS_AT_ONCE)) {
            try {
                val ids = songs.joinToString(",") { it.id }
                val request = okhttp3.Request.Builder()
                    .url("https://www.jiosaavn.com/api.php?__call=song.getDetails&cc=in&_marker=0&_format=json&ctx=android&pids=$ids")
                    .build()
                val reply = com.shyan.dreamin.data.network.NetworkService.httpClient.newCall(request).execute()
                    .use { it.body?.string().orEmpty().trim() }
                if (!reply.startsWith("{")) continue
                val details = org.json.JSONObject(reply)
                for (song in songs) {
                    val found = details.optJSONObject(song.id) ?: continue
                    versions.save(song.id, unescape(found.optString("song")).ifBlank { song.title }, found.optString("language"))
                }
            } catch (e: java.io.IOException) {
                return@withContext // Offline. The next start tries again.
            } catch (e: org.json.JSONException) { e.logIgnored("DownloadRepository") }
        }
    }

    suspend fun isDownloaded(songId: String): Boolean = withContext(Dispatchers.IO) {
        val entity = downloadDao.getDownload(songId) ?: return@withContext false
        val file = File(entity.localFilePath)
        if (!file.exists() || file.length() == 0L) {
            downloadDao.deleteDownload(songId)
            false
        } else {
            true
        }
    }

    suspend fun getLocalFilePath(songId: String): String? = withContext(Dispatchers.IO) {
        val entity = downloadDao.getDownload(songId) ?: return@withContext null
        val file = File(entity.localFilePath)
        if (file.length() > 0L) return@withContext entity.localFilePath
        downloadDao.deleteDownload(songId)
        null
    }

    /**
     * The file of [song] on the phone, from a download (also one saved under another id) or the smart
     * prefetch cache.
     */
    suspend fun getPrefetchedOrDownloadedPath(song: Song): String? = withContext(Dispatchers.IO) {
        val songId = song.id.trim()
        // 1. Permanent Download
        getLocalFilePath(songId)?.let { return@withContext it }
        downloadedId(song)?.takeIf { it != songId }?.let { getLocalFilePath(it) }?.let { return@withContext it }

        // 2. Smart Prefetch Cache (minimum 100KB to ensure valid audio header)
        for (ext in listOf("m4a", "opus")) {
            val prefetched = File(prefetchDir, "$songId.$ext")
            if (prefetched.exists()) {
                if (prefetched.length() > 100_000L) {
                    return@withContext prefetched.absolutePath
                } else {
                    prefetched.delete()
                }
            }
        }
        null
    }

    suspend fun deletePrefetch(songId: String) = withContext(Dispatchers.IO) {
        try {
            for (ext in listOf("m4a", "opus")) {
                val file = File(prefetchDir, "$songId.$ext")
                if (file.exists()) file.delete()
            }
            val tmp = File(prefetchDir, "$songId.tmp")
            if (tmp.exists()) tmp.delete()
        } catch (e: Exception) { e.logIgnored("DownloadRepository") }
    }

    /**
     * Deletes the legacy full-file prefetch cache. Upcoming songs are now only
     * pre-buffered (first few hundred KB) into the ExoPlayer cache by the service.
     */
    suspend fun purgePrefetchCache() = withContext(Dispatchers.IO) {
        try {
            File(context.cacheDir, "smart_prefetch").listFiles()?.forEach { it.delete() }
        } catch (e: Exception) {
            android.util.Log.w("DownloadRepo", "Prefetch cache purge failed: ${e.message}")
        }
    }

    suspend fun downloadSong(
        song: Song,
        streamUrl: String,
        original: Song = song,
        onProgress: (Float) -> Unit = {}
    ): Result<DownloadedSongEntity> = withContext(Dispatchers.IO) {
        versions.save(song.id, original.title, original.language)
        // One download per song at a time. A second request for the same song (Download all on a
        // playlist that lists it twice, or a double tap) waits and then reuses the finished file.
        val lock = songLocks.computeIfAbsent(song.id) { Mutex() }
        lock.withLock {
            try {
                existingValidDownload(song.id)?.let {
                    onProgress(1f)
                    return@withLock Result.success(it)
                }
                Result.success(downloadSongLocked(song, streamUrl, onProgress))
            } catch (e: Exception) {
                android.util.Log.e("DownloadRepo", "Download failed for ${song.title}: ${e.message}", e)
                Result.failure(e)
            }
        }
    }

    private suspend fun existingValidDownload(songId: String): DownloadedSongEntity? {
        val entity = downloadDao.getDownload(songId) ?: return null
        val file = File(entity.localFilePath)
        return if (file.exists() && file.length() >= MIN_AUDIO_BYTES) entity else null
    }

    private suspend fun downloadSongLocked(
        song: Song,
        streamUrl: String,
        onProgress: (Float) -> Unit
    ): DownloadedSongEntity {
        val isYt = song.id.startsWith("yt_") || streamUrl.contains("googlevideo.com")
        val ext = if (isYt) "opus" else "m4a"
        val targetFile = File(downloadsDir, "${song.id}.$ext")
        val tempFile = File(downloadsDir, "${song.id}.tmp")
        if (tempFile.exists()) tempFile.delete()

        if (!streamUrl.startsWith("http://") && !streamUrl.startsWith("https://")) {
            val srcFile = File(streamUrl)
            if (srcFile.exists() && srcFile.length() > 50_000L) {
                // The source can be the target itself (the resolver hands back the downloaded path).
                // copyTo(target, overwrite = true) on the same file would wipe it, so only copy
                // when they differ, and copy through the temp file.
                if (srcFile.canonicalPath != targetFile.canonicalPath) {
                    srcFile.copyTo(tempFile, overwrite = true)
                    moveIntoPlace(tempFile, targetFile)
                }
                val entity = buildEntity(song, targetFile)
                downloadDao.insertDownload(entity)
                onProgress(1f)
                return entity
            }
            throw java.io.IOException("Local source file is missing or too small: $streamUrl")
        }

        try {
            var totalBytes = -1L
            // 1. Probe content length via HEAD or URL parameters
            try {
                val headReq = okhttp3.Request.Builder()
                    .url(streamUrl)
                    .head()
                    .build()
                com.shyan.dreamin.data.network.NetworkService.mediaHttpClient.newCall(headReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        totalBytes = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    }
                }
            } catch (e: Exception) { e.logIgnored("DownloadRepository") }

            if (totalBytes <= 0L && streamUrl.contains("clen=")) {
                val clenMatch = Regex("""[?&]clen=(\d+)""").find(streamUrl)
                totalBytes = clenMatch?.groupValues?.getOrNull(1)?.toLongOrNull() ?: -1L
            }

            // 2. High-speed downloading: 1MB range chunking for YouTube/throttled streams
            if (isYt && totalBytes > 0L) {
                val chunkSize = 1024 * 1024L // 1MB chunks to bypass YouTube playback throttle
                var downloadedBytes = 0L
                FileOutputStream(tempFile).use { output ->
                    var start = 0L
                    while (start < totalBytes) {
                        val end = minOf(start + chunkSize - 1, totalBytes - 1)
                        val rangeReq = okhttp3.Request.Builder()
                            .url(streamUrl)
                            .header("Range", "bytes=$start-$end")
                            .build()
                        var serverSentWholeFile = false
                        com.shyan.dreamin.data.network.NetworkService.mediaHttpClient.newCall(rangeReq).execute().use { resp ->
                            if (!resp.isSuccessful) {
                                throw httpError(resp.code, "Chunk download failed with HTTP ${resp.code}")
                            }
                            rejectNonAudio(resp.header("Content-Type"))
                            val body = resp.body ?: throw java.io.IOException("Empty chunk response body")
                            if (resp.code != 206) {
                                // The server ignored Range and is sending the whole file. Start the
                                // file over and keep this one response instead of appending it.
                                serverSentWholeFile = true
                                output.channel.truncate(0)
                                output.channel.position(0)
                                downloadedBytes = 0L
                            }
                            var chunkBytes = 0L
                            val buf = ByteArray(16384)
                            body.byteStream().use { input ->
                                var read: Int
                                while (input.read(buf).also { read = it } != -1) {
                                    output.write(buf, 0, read)
                                    chunkBytes += read
                                    downloadedBytes += read
                                    onProgress((downloadedBytes.toFloat() / totalBytes).coerceIn(0f, 1f))
                                }
                            }
                            val expected = end - start + 1
                            if (!serverSentWholeFile && chunkBytes != expected) {
                                throw java.io.IOException("Chunk $start-$end came back with $chunkBytes of $expected bytes")
                            }
                        }
                        if (serverSentWholeFile) break
                        start = end + 1
                    }
                }
                if (tempFile.length() != totalBytes) {
                    throw java.io.IOException("Download incomplete: ${tempFile.length()} of $totalBytes bytes")
                }
            } else {
                val req = okhttp3.Request.Builder()
                    .url(streamUrl)
                    .build()
                com.shyan.dreamin.data.network.NetworkService.mediaHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw httpError(resp.code, "Download HTTP error: ${resp.code}")
                    rejectNonAudio(resp.header("Content-Type"))

                    val body = resp.body ?: throw java.io.IOException("Empty download response body")
                    val bodyLength = body.contentLength()
                    val streamTotal = if (totalBytes > 0L) totalBytes else bodyLength
                    var downloadedBytes = 0L

                    body.byteStream().use { input ->
                        FileOutputStream(tempFile).use { output ->
                            val buffer = ByteArray(8192)
                            var bytesRead: Int
                            while (input.read(buffer).also { bytesRead = it } != -1) {
                                output.write(buffer, 0, bytesRead)
                                downloadedBytes += bytesRead
                                if (streamTotal > 0) {
                                    onProgress((downloadedBytes.toFloat() / streamTotal).coerceIn(0f, 1f))
                                }
                            }
                        }
                    }
                    if (bodyLength > 0L && downloadedBytes != bodyLength) {
                        throw java.io.IOException("Download incomplete: $downloadedBytes of $bodyLength bytes")
                    }
                }
            }

            if (tempFile.length() < MIN_AUDIO_BYTES) {
                throw UnusableFileException("Downloaded file too small / corrupt")
            }
            if (looksLikeText(tempFile)) {
                throw UnusableFileException("Server sent a web page instead of audio")
            }

            moveIntoPlace(tempFile, targetFile)
        } finally {
            if (tempFile.exists()) tempFile.delete()
        }

        // Export copy directly to public Music/Dreamin folder on device for universal offline listening
        saveToPublicMusicFolder(song, targetFile)

        val entity = buildEntity(song, targetFile)
        downloadDao.insertDownload(entity)
        return entity
    }

    private fun buildEntity(song: Song, file: File) = DownloadedSongEntity(
        songId = song.id,
        title = song.title,
        artist = song.artist,
        artworkUrl = song.artworkUrl,
        duration = song.duration,
        localFilePath = file.absolutePath,
        fileSizeBytes = file.length(),
        downloadedAt = System.currentTimeMillis()
    )

    /** Replaces [target] with [temp]. Falls back to a copy when a rename is not possible. */
    private fun moveIntoPlace(temp: File, target: File) {
        if (target.exists()) target.delete()
        if (!temp.renameTo(target)) {
            temp.copyTo(target, overwrite = true)
            temp.delete()
        }
        if (!target.exists() || target.length() == 0L) {
            throw java.io.IOException("Could not save the downloaded file")
        }
    }

    private fun httpError(code: Int, message: String): java.io.IOException =
        if (code in JioSaavnStreams.MISSING_FILE_STATUSES) UnusableFileException(message)
        else java.io.IOException(message)

    private fun rejectNonAudio(contentType: String?) {
        val type = contentType?.lowercase() ?: return
        if (type.startsWith("text/") || type.contains("html") || type.contains("json") || type.contains("xml")) {
            throw UnusableFileException("Server sent $contentType instead of audio")
        }
    }

    /** True when the file starts like an HTML, XML or JSON page rather than audio. */
    private fun looksLikeText(file: File): Boolean {
        val head = ByteArray(64)
        val n = file.inputStream().use { it.read(head) }
        if (n <= 0) return true
        val start = String(head, 0, n, Charsets.ISO_8859_1).trimStart().lowercase()
        return start.startsWith("<!doctype") || start.startsWith("<html") ||
            start.startsWith("<?xml") || start.startsWith("{")
    }

    /**
     * Exports the downloaded audio file to the public phone storage (Music/Dreamin) via MediaStore
     * so that it is universally accessible by all file managers and music player apps on the device.
     */
    fun saveToPublicMusicFolder(song: Song, sourceFile: File): String? {
        try {
            val isOpus = sourceFile.name.endsWith(".opus") || song.id.startsWith("yt_")
            val mime = if (isOpus) "audio/opus" else "audio/mp4"
            val fileName = publicFileName(song, sourceFile.name)

            val contentResolver = context.contentResolver
            val audioCollection = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                android.provider.MediaStore.Audio.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
            } else {
                android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
            }

            val values = android.content.ContentValues().apply {
                put(android.provider.MediaStore.Audio.Media.DISPLAY_NAME, fileName)
                put(android.provider.MediaStore.Audio.Media.TITLE, song.displayTitle)
                put(android.provider.MediaStore.Audio.Media.ARTIST, song.artist)
                put(android.provider.MediaStore.Audio.Media.MIME_TYPE, mime)
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    put(android.provider.MediaStore.Audio.Media.RELATIVE_PATH, PUBLIC_FOLDER)
                    put(android.provider.MediaStore.Audio.Media.IS_PENDING, 1)
                }
            }

            val itemUri = contentResolver.insert(audioCollection, values)
            if (itemUri != null) {
                contentResolver.openOutputStream(itemUri)?.use { output ->
                    sourceFile.inputStream().use { input ->
                        input.copyTo(output)
                    }
                }

                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(android.provider.MediaStore.Audio.Media.IS_PENDING, 0)
                    contentResolver.update(itemUri, values, null, null)
                }

                // Trigger MediaScanner so other apps immediately index the new track
                android.media.MediaScannerConnection.scanFile(
                    context,
                    arrayOf(itemUri.toString()),
                    arrayOf(mime),
                    null
                )
                android.util.Log.d("DownloadRepo", "Exported to public folder: Music/Dreamin/$fileName")
                return itemUri.toString()
            }
        } catch (e: Exception) {
            android.util.Log.e("DownloadRepo", "Failed to export to public folder: ${e.message}", e)
        }
        return null
    }

    suspend fun deleteDownload(songId: String) = withContext(Dispatchers.IO) {
        val entity = downloadDao.getDownload(songId)
        if (entity != null) {
            val file = File(entity.localFilePath)
            if (file.exists()) file.delete()
            downloadDao.deleteDownload(songId)
        }
        for (ext in listOf("m4a", "opus")) {
            val f = File(downloadsDir, "$songId.$ext")
            if (f.exists()) f.delete()
        }
        // Stop the player from reusing the deleted file's path.
        com.shyan.dreamin.data.service.AudioStreamResolver.removeCachedStreamUrl(songId)
    }

    /** Deletes a download together with the copy that [saveToPublicMusicFolder] made for other players. */
    suspend fun removeFromPhone(songId: String) = withContext(Dispatchers.IO) {
        val entity = downloadDao.getDownload(songId)
        if (entity != null) deletePublicCopy(entity)
        deleteDownload(songId)
    }

    private fun deletePublicCopy(entity: DownloadedSongEntity) {
        // Before Android 10 the copy has no folder of its own, so it can't be told from other music.
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.Q) return
        try {
            val collection = android.provider.MediaStore.Audio.Media.getContentUri(android.provider.MediaStore.VOLUME_EXTERNAL_PRIMARY)
            context.contentResolver.delete(
                collection,
                "${android.provider.MediaStore.Audio.Media.DISPLAY_NAME} = ? AND ${android.provider.MediaStore.Audio.Media.RELATIVE_PATH} = ?",
                arrayOf(publicFileName(entity.toSong(), entity.localFilePath), "$PUBLIC_FOLDER/")
            )
        } catch (e: Exception) { e.logIgnored("DownloadRepository") }
    }

    private fun publicFileName(song: Song, path: String): String {
        val title = song.displayTitle.replace(NOT_IN_FILE_NAMES, "_").trim()
        val artist = song.artist.replace(NOT_IN_FILE_NAMES, "_").trim()
        return "$title - $artist.${if (path.endsWith(".opus") || song.id.startsWith("yt_")) "opus" else "m4a"}"
    }

    suspend fun updateArtwork(songId: String, artworkUrl: String) = withContext(Dispatchers.IO) {
        downloadDao.updateArtwork(songId, artworkUrl)
    }

    suspend fun getTotalStorageUsedBytes(): Long = withContext(Dispatchers.IO) {
        val files = downloadsDir.listFiles() ?: return@withContext 0L
        // Leftover .tmp files from interrupted downloads are not songs.
        files.filter { it.isFile && !it.name.endsWith(".tmp") }.sumOf { it.length() }
    }
}
