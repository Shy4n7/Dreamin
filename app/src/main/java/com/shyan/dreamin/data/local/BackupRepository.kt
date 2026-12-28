package com.shyan.dreamin.data.local

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.util.Base64
import androidx.core.graphics.drawable.toBitmap
import androidx.room.withTransaction
import coil.imageLoader
import coil.request.ImageRequest
import com.shyan.dreamin.data.local.entity.FavoriteEntity
import com.shyan.dreamin.data.local.entity.PlaylistEntity
import com.shyan.dreamin.data.local.entity.PlaylistSongEntity
import com.shyan.dreamin.util.logIgnored
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/** How much of a backup was new here. */
data class Restored(val playlists: Int, val songsInOtherPlaylists: Int, val favourites: Int)

/** Saves playlists and favourites to a file the person picks, and adds them back from it. */
class BackupRepository(private val context: Context, private val db: AppDatabase) {

    /** Returns what went into the file, which stays untouched when there is nothing to save. */
    suspend fun saveTo(file: Uri): LibraryBackup = withContext(Dispatchers.IO) {
        val backup = collect()
        if (!backup.isEmpty) {
            val bytes = BackupFile.write(backup, System.currentTimeMillis()).toByteArray()
            // "wt" also shortens a longer file that is written over.
            val out = context.contentResolver.openOutputStream(file, "wt") ?: throw IOException("Can't write to the file")
            out.use { it.write(bytes) }
        }
        backup
    }

    /** Adds what is in the file and not here yet. Nothing is removed or changed, and a failure leaves all as it was. */
    suspend fun restoreFrom(file: Uri): Restored = withContext(Dispatchers.IO) { add(BackupFile.read(textOf(file))) }

    private fun textOf(file: Uri): String {
        val input = context.contentResolver.openInputStream(file) ?: throw IOException("Can't read the file")
        // Any file can be picked, also a film, so reading stops where no backup would go on.
        val bytes = input.use { source ->
            val read = ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = source.read(buffer)
                if (count < 0) break
                read.write(buffer, 0, count)
                if (read.size() > MAX_FILE_BYTES) throw BackupException(BackupProblem.NotABackup)
            }
            read.toByteArray()
        }
        return String(bytes)
    }

    private suspend fun collect(): LibraryBackup {
        val playlists = db.playlistDao().getPlaylists().map { playlist ->
            val isOnTheWeb = playlist.coverUrl?.startsWith("http") == true
            SavedPlaylist(
                name = playlist.name,
                createdAt = playlist.createdAt,
                songs = db.playlistDao().getSongs(playlist.id).map { SavedSong(it.songId, it.title, it.artist, it.artworkUrl) },
                spotifyId = playlist.spotifyPlaylistId,
                coverUrl = playlist.coverUrl?.takeIf { isOnTheWeb },
                coverPicture = playlist.coverUrl?.takeIf { !isOnTheWeb && it.isNotBlank() }?.let { pictureOf(it) }
            )
        }
        val favourites = db.favoriteDao().getAll().map { SavedSong(it.songId, it.title, it.artist, it.artworkUrl, it.addedAt) }
        return LibraryBackup(playlists, favourites)
    }

    /** A playlist without its picture is better than no backup, so a picture that can't be read is left out. */
    private suspend fun pictureOf(path: String): String? {
        val source: Any = if (path.startsWith("/")) File(path) else Uri.parse(path)
        val request = ImageRequest.Builder(context).data(source).size(COVER_SIZE).allowHardware(false).build()
        val picture = context.imageLoader.execute(request).drawable ?: return null
        val jpeg = ByteArrayOutputStream()
        picture.toBitmap().compress(Bitmap.CompressFormat.JPEG, COVER_QUALITY, jpeg)
        return Base64.encodeToString(jpeg.toByteArray(), Base64.NO_WRAP)
    }

    private suspend fun add(backup: LibraryBackup): Restored {
        val pictures = mutableListOf<File>()
        try {
            return db.withTransaction {
                val dao = db.playlistDao()
                val matches = matchPlaylists(backup.playlists, dao.getPlaylists())
                var newPlaylists = 0
                var newSongs = 0
                backup.playlists.zip(matches).forEach { (saved, here) ->
                    val id = here?.id ?: dao.insertPlaylist(
                        PlaylistEntity(
                            name = saved.name,
                            coverUrl = saved.coverUrl ?: saved.coverPicture?.let(::savePicture)?.also(pictures::add)?.absolutePath,
                            createdAt = saved.createdAt.takeIf { it > 0 } ?: System.currentTimeMillis(),
                            spotifyPlaylistId = saved.spotifyId
                        )
                    ).also { newPlaylists++ }
                    val songsHere = if (here == null) emptySet() else dao.getSongs(id).mapTo(HashSet()) { it.songId }
                    val missing = saved.songs.filterNot { it.id in songsHere }
                    val end = dao.nextPosition(id)
                    dao.insertSongs(missing.mapIndexed { index, song ->
                        PlaylistSongEntity(playlistId = id, songId = song.id, title = song.title, artist = song.artist, artworkUrl = song.artworkUrl, position = end + index)
                    })
                    if (here != null) newSongs += missing.size
                }
                val favourites = missingFavourites(backup.favourites, db.favoriteDao().getAll())
                favourites.forEach {
                    db.favoriteDao().insert(FavoriteEntity(it.id, it.title, it.artist, it.artworkUrl, it.addedAt.takeIf { at -> at > 0 } ?: System.currentTimeMillis()))
                }
                Restored(newPlaylists, newSongs, favourites.size)
            }
        } catch (e: Exception) {
            pictures.forEach { it.delete() }
            throw e
        }
    }

    private fun savePicture(base64: String): File? = try {
        val folder = File(context.filesDir, "playlist_covers").apply { mkdirs() }
        File(folder, "cover_${java.util.UUID.randomUUID()}.jpg").apply { writeBytes(Base64.decode(base64, Base64.DEFAULT)) }
    } catch (e: Exception) {
        e.logIgnored("BackupRepository")
        null
    }

    companion object {
        private const val MAX_FILE_BYTES = 64 * 1024 * 1024
        private const val COVER_SIZE = 800
        private const val COVER_QUALITY = 85

        /**
         * The playlist here that each saved one belongs to, or null for a new one. The moment a playlist was
         * made tells it apart even after a new name; then comes the same Spotify playlist, then the same name.
         */
        internal fun matchPlaylists(saved: List<SavedPlaylist>, here: List<PlaylistEntity>): List<PlaylistEntity?> {
            val matches = arrayOfNulls<PlaylistEntity>(saved.size)
            val free = here.toMutableList()
            val rules = listOf<(SavedPlaylist, PlaylistEntity) -> Boolean>(
                { a, b -> a.createdAt == b.createdAt },
                { a, b -> a.spotifyId != null && a.spotifyId == b.spotifyPlaylistId },
                { a, b -> a.name.trim().equals(b.name.trim(), ignoreCase = true) }
            )
            rules.forEach { isSame ->
                saved.forEachIndexed { i, playlist ->
                    if (matches[i] == null) matches[i] = free.firstOrNull { isSame(playlist, it) }?.also(free::remove)
                }
            }
            return matches.toList()
        }

        /** A favourite is the same song under its id or under the same title and artist, as everywhere in the app. */
        internal fun missingFavourites(saved: List<SavedSong>, here: List<FavoriteEntity>): List<SavedSong> {
            fun nameOf(title: String, artist: String) = title.lowercase() to artist.lowercase()
            val ids = here.mapTo(HashSet()) { it.songId }
            val names = here.mapTo(HashSet()) { nameOf(it.title, it.artist) }
            return saved.filter { it.id !in ids && names.add(nameOf(it.title, it.artist)) }
        }
    }
}
