package com.shyan.dreamin.service

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Ids for what a car screen can browse. A song's id carries the list it was picked from, so
 * playing it can queue the rest of that list after it. Parts are URL-encoded, so a "|" or "/"
 * inside a song id or a search phrase can't break the id apart.
 */
object CarMediaIds {
    const val ROOT = "root"
    const val RECENT = "recent"
    const val LIKED = "liked"
    const val PLAYLISTS = "playlists"
    const val DOWNLOADS = "downloads"

    private const val PLAYLIST_PREFIX = "playlist/"
    private const val SEARCH_PREFIX = "search/"
    private const val SONG_PREFIX = "song|"

    val TABS = listOf(RECENT, LIKED, PLAYLISTS, DOWNLOADS)

    fun playlist(id: Long): String = PLAYLIST_PREFIX + id

    fun playlistIdOf(parentId: String): Long? =
        parentId.takeIf { it.startsWith(PLAYLIST_PREFIX) }?.removePrefix(PLAYLIST_PREFIX)?.toLongOrNull()

    fun search(query: String): String = SEARCH_PREFIX + encode(query.trim())

    fun searchQueryOf(parentId: String): String? =
        parentId.takeIf { it.startsWith(SEARCH_PREFIX) }?.let { decode(it.removePrefix(SEARCH_PREFIX)) }

    fun song(parentId: String, songId: String): String =
        SONG_PREFIX + encode(parentId) + "|" + encode(songId)

    /** The list a song was picked from and the song's own id, or null if [mediaId] isn't a song. */
    fun parseSong(mediaId: String): Pair<String, String>? {
        if (!mediaId.startsWith(SONG_PREFIX)) return null
        val parts = mediaId.removePrefix(SONG_PREFIX).split('|')
        if (parts.size != 2) return null
        val parent = decode(parts[0]) ?: return null
        val songId = decode(parts[1]) ?: return null
        if (parent.isBlank() || songId.isBlank()) return null
        return parent to songId
    }

    /** Lists that end when they run out; the others go on into radio, like in the app. */
    fun isFixedList(parentId: String): Boolean =
        parentId == LIKED || parentId == DOWNLOADS || playlistIdOf(parentId) != null

    /** The slice of [items] for one page a car asked for. A bad page or size gets the whole list. */
    fun <T> page(items: List<T>, page: Int, pageSize: Int): List<T> {
        if (page < 0 || pageSize <= 0 || pageSize == Int.MAX_VALUE) return items
        val from = page.toLong() * pageSize
        if (from >= items.size) return emptyList()
        val to = minOf(items.size.toLong(), from + pageSize)
        return items.subList(from.toInt(), to.toInt())
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    private fun decode(value: String): String? =
        try { URLDecoder.decode(value, "UTF-8") } catch (e: IllegalArgumentException) { null }
}
