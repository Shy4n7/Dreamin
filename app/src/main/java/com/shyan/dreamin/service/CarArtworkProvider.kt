package com.shyan.dreamin.service

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Hands cover art to car screens. Android Auto can't load web links for list covers, only
 * content:// links, so this fetches the image once and serves the saved file.
 *
 * It only serves covers that this app handed out in this run (keyed by a hash of the link), so
 * another app can't use it to make Dreamin download whatever it likes.
 */
class CarArtworkProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String = "image/*"

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode != "r") throw SecurityException("Covers are read-only")
        val key = uri.lastPathSegment?.takeIf { KEY_PATTERN.matches(it) }
            ?: throw FileNotFoundException("Unknown cover")
        val context = context ?: throw FileNotFoundException("No context")
        val dir = File(context.cacheDir, CACHE_DIR).apply { mkdirs() }
        val file = File(dir, key)
        if (!file.exists() || file.length() == 0L) {
            val url = knownUrls[key] ?: throw FileNotFoundException("Cover not offered in this run")
            download(url, file)
            trimCache(dir)
        }
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    private fun download(url: String, target: File) {
        val request = Request.Builder().url(url).build()
        val temp = File(target.parentFile, target.name + ".tmp")
        try {
            client.newCall(request).execute().use { response ->
                val body = response.body
                val type = body?.contentType()
                if (!response.isSuccessful || body == null || type?.type != "image") {
                    throw FileNotFoundException("Cover download failed")
                }
                if (body.contentLength() > MAX_BYTES) throw FileNotFoundException("Cover too large")
                body.byteStream().use { input ->
                    temp.outputStream().use { output ->
                        val buffer = ByteArray(16 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read < 0) break
                            total += read
                            if (total > MAX_BYTES) throw FileNotFoundException("Cover too large")
                            output.write(buffer, 0, read)
                        }
                    }
                }
            }
            if (!temp.renameTo(target)) throw FileNotFoundException("Could not save cover")
        } catch (e: FileNotFoundException) {
            temp.delete()
            throw e
        } catch (e: Exception) {
            temp.delete()
            throw FileNotFoundException("Cover download failed: ${e.message}")
        }
    }

    private fun trimCache(dir: File) {
        val files = dir.listFiles()?.filter { it.isFile && !it.name.endsWith(".tmp") } ?: return
        if (files.size <= MAX_FILES) return
        files.sortedBy { it.lastModified() }.take(files.size - MAX_FILES).forEach { it.delete() }
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        private const val CACHE_DIR = "car_art"
        private const val MAX_BYTES = 3L * 1024 * 1024
        private const val MAX_FILES = 300
        private val KEY_PATTERN = Regex("[0-9a-f]{40}")
        private val knownUrls = ConcurrentHashMap<String, String>()

        private val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(8, TimeUnit.SECONDS)
                .readTimeout(8, TimeUnit.SECONDS)
                .build()
        }

        /** A content:// link a car can load for [url], or null for anything but an https image link. */
        fun uriFor(context: Context, url: String?): Uri? {
            val clean = url?.trim().orEmpty()
            if (!clean.startsWith("https://")) return null
            val key = sha1(clean)
            knownUrls[key] = clean
            return Uri.Builder()
                .scheme("content")
                .authority(context.packageName + AUTHORITY_SUFFIX)
                .appendPath(key)
                .build()
        }

        const val AUTHORITY_SUFFIX = ".carart"

        private fun sha1(value: String): String =
            MessageDigest.getInstance("SHA-1").digest(value.toByteArray())
                .joinToString("") { "%02x".format(it) }
    }
}
