package com.shyan.dreamin.service

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaConstants
import com.shyan.dreamin.data.local.AppDatabase
import com.shyan.dreamin.data.local.DownloadRepository
import com.shyan.dreamin.data.local.FavoritesRepository
import com.shyan.dreamin.data.local.PlayHistoryRepository
import com.shyan.dreamin.data.local.PlaylistRepository
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.repository.CatalogRepository
import kotlinx.coroutines.flow.first

/**
 * What Android Auto (and other car or watch screens) can browse: four tabs (recently played,
 * liked songs, playlists, downloads) plus search. Everything is read from the same database the
 * app uses, so the car shows the same library.
 */
class CarLibrary(
    context: Context,
    private val catalog: CatalogRepository,
    private val downloadRepo: DownloadRepository
) {
    private val app = context.applicationContext
    private val db = AppDatabase.getInstance(app)
    private val history = PlayHistoryRepository(db.playHistoryDao())
    private val favorites = FavoritesRepository(db.favoriteDao())
    private val playlists = PlaylistRepository(db.playlistDao())

    // The last few searches, so picking a result can queue the rest of those results.
    private val searchResults = object : LinkedHashMap<String, List<Song>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, List<Song>>?): Boolean = size > 5
    }

    /** A song to start, the list it came from and whether that list stops when it runs out. */
    data class Selection(val songs: List<Song>, val start: Song, val fixedList: Boolean)

    fun root(): MediaItem = folder(CarMediaIds.ROOT, "Dreamin", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)

    fun rootExtras(): Bundle = Bundle().apply {
        putBoolean(EXTRA_SEARCH_SUPPORTED, true)
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM)
        putInt(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE, MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM)
    }

    /** The items under [parentId], or null when no such list exists. */
    suspend fun children(parentId: String): List<MediaItem>? {
        if (parentId == CarMediaIds.ROOT) {
            return listOf(
                folder(CarMediaIds.RECENT, "Recent", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED),
                folder(CarMediaIds.LIKED, "Liked", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                folder(CarMediaIds.PLAYLISTS, "Playlists", MediaMetadata.MEDIA_TYPE_FOLDER_PLAYLISTS),
                folder(CarMediaIds.DOWNLOADS, "Downloads", MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
            )
        }
        if (parentId == CarMediaIds.PLAYLISTS) {
            return playlists.observePlaylists().first().map { playlist ->
                val cover = playlist.coverUrl?.takeIf { it.isNotBlank() }
                    ?: playlists.getFirstFourArtworks(playlist.id).firstOrNull()
                folder(
                    id = CarMediaIds.playlist(playlist.id),
                    title = playlist.name,
                    type = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                    subtitle = songCount(playlist.songCount),
                    artworkUrl = cover
                )
            }
        }
        val songs = songsFor(parentId) ?: return null
        return songs.map { songItem(parentId, it) }
    }

    /** One item by its id, for a car that asks about a single song or list. */
    suspend fun item(mediaId: String): MediaItem? {
        CarMediaIds.parseSong(mediaId)?.let { (parent, songId) ->
            val song = songsFor(parent)?.firstOrNull { it.id == songId } ?: return null
            return songItem(parent, song)
        }
        if (mediaId == CarMediaIds.ROOT) return root()
        return children(CarMediaIds.ROOT)?.firstOrNull { it.mediaId == mediaId }
            ?: children(CarMediaIds.PLAYLISTS)?.firstOrNull { it.mediaId == mediaId }
    }

    suspend fun search(query: String): List<MediaItem> {
        val songs = searchSongs(query)
        val parent = CarMediaIds.search(query)
        return songs.map { songItem(parent, it) }
    }

    /** What to play when a car picks [mediaId]: a song, a playlist or a whole tab. */
    suspend fun selectionFor(mediaId: String): Selection? {
        CarMediaIds.parseSong(mediaId)?.let { (parent, songId) ->
            val songs = songsFor(parent).orEmpty()
            val start = songs.firstOrNull { it.id == songId } ?: return null
            return Selection(songs, start, CarMediaIds.isFixedList(parent))
        }
        val songs = songsFor(mediaId)?.takeIf { it.isNotEmpty() } ?: return null
        return Selection(songs, songs.first(), CarMediaIds.isFixedList(mediaId))
    }

    /**
     * For a spoken request such as "play Anirudh on Dreamin". With nothing said after "play",
     * it carries on with recent songs, then liked songs, then downloads.
     */
    suspend fun selectionForVoice(query: String?): Selection? {
        val spoken = query?.trim().orEmpty()
        if (spoken.isEmpty()) {
            for (tab in listOf(CarMediaIds.RECENT, CarMediaIds.LIKED, CarMediaIds.DOWNLOADS)) {
                selectionFor(tab)?.let { return it }
            }
            return null
        }
        val songs = searchSongs(spoken).takeIf { it.isNotEmpty() } ?: return null
        return Selection(songs, songs.first(), fixedList = false)
    }

    private suspend fun songsFor(parentId: String): List<Song>? {
        CarMediaIds.playlistIdOf(parentId)?.let { return playlists.getSongs(it) }
        CarMediaIds.searchQueryOf(parentId)?.let { return searchSongs(it) }
        return when (parentId) {
            CarMediaIds.RECENT -> history.getRecentlyPlayed(LIST_LIMIT).first()
            CarMediaIds.LIKED -> favorites.observeAll().first()
            CarMediaIds.DOWNLOADS -> downloadRepo.observeAllDownloads().first()
            else -> null
        }
    }

    private suspend fun searchSongs(query: String): List<Song> {
        val key = query.trim().lowercase()
        if (key.isEmpty()) return emptyList()
        synchronized(searchResults) { searchResults[key] }?.let { return it }
        val found = catalog.searchOnDevice(query.trim(), limit = SEARCH_LIMIT)
            .filter { it.id.isNotBlank() }
            .distinctBy { it.id }
        if (found.isNotEmpty()) synchronized(searchResults) { searchResults[key] = found }
        return found
    }

    private fun songItem(parentId: String, song: Song): MediaItem =
        MediaItem.Builder()
            .setMediaId(CarMediaIds.song(parentId, song.id))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(song.displayTitle)
                    .setArtist(song.artist)
                    .setAlbumTitle(song.album.takeIf { it.isNotBlank() })
                    .setArtworkUri(CarArtworkProvider.uriFor(app, song.displayArtworkUrl))
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .build()
            )
            .build()

    private fun folder(
        id: String,
        title: String,
        type: Int,
        subtitle: String? = null,
        artworkUrl: String? = null
    ): MediaItem =
        MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setArtworkUri(CarArtworkProvider.uriFor(app, artworkUrl))
                    .setIsBrowsable(true)
                    .setIsPlayable(id != CarMediaIds.ROOT && id != CarMediaIds.PLAYLISTS)
                    .setMediaType(type)
                    .build()
            )
            .build()

    private fun songCount(count: Int): String = if (count == 1) "1 song" else "$count songs"

    companion object {
        private const val EXTRA_SEARCH_SUPPORTED = "android.media.browse.SEARCH_SUPPORTED"
        private const val LIST_LIMIT = 50
        private const val SEARCH_LIMIT = 25
    }
}
