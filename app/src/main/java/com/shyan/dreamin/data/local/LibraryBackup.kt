package com.shyan.dreamin.data.local

import com.shyan.dreamin.data.model.withoutSignsAsNames
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** The playlists and favourites of a person, as they go into a backup file. */
data class LibraryBackup(val playlists: List<SavedPlaylist>, val favourites: List<SavedSong>) {
    val isEmpty: Boolean get() = playlists.isEmpty() && favourites.isEmpty()
}

data class SavedPlaylist(
    val name: String,
    val createdAt: Long,
    val songs: List<SavedSong>,
    val spotifyId: String? = null,
    /** The cover's web address. A picture from the phone is in [coverPicture] instead. */
    val coverUrl: String? = null,
    /** A picture the person chose on their phone, as a Base64 JPEG, since its file stays behind on that phone. */
    val coverPicture: String? = null
)

data class SavedSong(val id: String, val title: String, val artist: String, val artworkUrl: String, val addedAt: Long = 0L)

/** Why a file can't be restored. */
enum class BackupProblem { NotABackup, FromNewerApp }

class BackupException(val problem: BackupProblem) : Exception(problem.name)

/** Reads and writes backup files. They are plain JSON, so nobody needs Dreamin to get at their songs. */
object BackupFile {
    const val MIME_TYPE = "application/json"
    private const val APP = "Dreamin"
    private const val FORMAT = 1

    fun write(backup: LibraryBackup, savedAt: Long): String = JSONObject()
        .put("app", APP)
        .put("format", FORMAT)
        .put("savedAt", savedAt)
        .put("playlists", JSONArray(backup.playlists.map { playlist ->
            JSONObject()
                .put("name", playlist.name)
                .put("createdAt", playlist.createdAt)
                // A null leaves the field out.
                .put("spotifyId", playlist.spotifyId)
                .put("coverUrl", playlist.coverUrl)
                .put("coverPicture", playlist.coverPicture)
                .put("songs", JSONArray(playlist.songs.map(::songJson)))
        }))
        .put("favourites", JSONArray(backup.favourites.map { songJson(it).put("addedAt", it.addedAt) }))
        .toString(2)

    /** @throws BackupException when [text] is not a backup this app can read. */
    fun read(text: String): LibraryBackup {
        try {
            val root = JSONObject(text)
            if (root.optString("app") != APP) throw BackupException(BackupProblem.NotABackup)
            if (root.getInt("format") > FORMAT) throw BackupException(BackupProblem.FromNewerApp)
            return LibraryBackup(
                playlists = root.objects("playlists").mapNotNull { playlist ->
                    SavedPlaylist(
                        name = playlist.optString("name").trim().ifEmpty { return@mapNotNull null },
                        createdAt = playlist.optLong("createdAt"),
                        songs = playlist.objects("songs").mapNotNull(::songFrom).distinctBy { it.id },
                        spotifyId = playlist.optString("spotifyId").ifBlank { null },
                        coverUrl = playlist.optString("coverUrl").ifBlank { null },
                        coverPicture = playlist.optString("coverPicture").ifBlank { null }
                    )
                },
                favourites = root.objects("favourites").mapNotNull(::songFrom).distinctBy { it.id }
            )
        } catch (e: JSONException) {
            throw BackupException(BackupProblem.NotABackup)
        }
    }

    private fun songJson(song: SavedSong) = JSONObject()
        .put("id", song.id)
        .put("title", song.title)
        .put("artist", song.artist)
        .put("artworkUrl", song.artworkUrl)

    private fun songFrom(json: JSONObject): SavedSong? = SavedSong(
        id = json.optString("id").ifBlank { return null },
        title = json.optString("title").ifBlank { return null },
        artist = withoutSignsAsNames(json.optString("artist")),
        artworkUrl = json.optString("artworkUrl"),
        addedAt = json.optLong("addedAt")
    )

    private fun JSONObject.objects(name: String): List<JSONObject> {
        val array = optJSONArray(name) ?: return emptyList()
        return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
    }
}
