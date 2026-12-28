package com.shyan.dreamin.data.model

import androidx.compose.runtime.Immutable

/**
 * Songs that are still to be downloaded, out of [total]. It is kept in a file, so the downloads go on
 * after the app was closed. With [onlyOnWifi] they wait for a connection that costs nothing.
 */
@Immutable
data class DownloadPlan(
    val songs: List<Song> = emptyList(),
    val total: Int = 0,
    val onlyOnWifi: Boolean = false
) {
    val done: Int get() = (total - songs.size).coerceAtLeast(0)

    /** The same plan with [more] songs. What was picked last says which connection is fine. */
    fun with(more: List<Song>, onlyOnWifi: Boolean): DownloadPlan {
        val known = songs.mapTo(HashSet()) { it.id }
        val new = more.filter { known.add(it.id) }
        return DownloadPlan(songs + new, total + new.size, onlyOnWifi)
    }

    /** What is left once [songId] is done with, or null when that was the last one. */
    fun without(songId: String): DownloadPlan? = copy(songs = songs.filterNot { it.id == songId }).takeIf { it.songs.isNotEmpty() }
}

/** What a playlist would take to download. [mostPlayed] is empty when all songs fit in it anyway. */
@Immutable
data class DownloadOffer(
    val songs: List<Song>,
    val mostPlayed: List<Song>,
    val hasPlays: Boolean,
    val bytesPerSong: Long,
    val connection: Connection,
    val freeBytes: Long
) {
    enum class Connection { Offline, Wifi, Mobile }

    fun bytes(count: Int): Long = bytesPerSong * count

    /** Every download is saved twice: for the app, and in the phone's Music folder for other players. */
    fun fits(count: Int): Boolean = bytes(count) * 2 < freeBytes

    companion object {
        const val MOST_PLAYED = 50
        /** Four minutes in the best quality, for a phone that has no downloads to go by yet. */
        const val USUAL_SONG_BYTES = 9_600_000L
        private const val ENOUGH_DOWNLOADS = 5

        /** What a song takes on average, going by the [sizes] of the songs that are on the phone. */
        fun bytesPerSong(sizes: Collection<Long>): Long =
            if (sizes.size < ENOUGH_DOWNLOADS) USUAL_SONG_BYTES else sizes.sum() / sizes.size

        /** The songs that were played most come first. The others keep their order after them. */
        fun mostPlayed(songs: List<Song>, plays: Map<String, Int>): List<Song> =
            if (songs.size <= MOST_PLAYED) emptyList() else songs.sortedByDescending { plays[it.id] ?: 0 }.take(MOST_PLAYED)
    }
}
