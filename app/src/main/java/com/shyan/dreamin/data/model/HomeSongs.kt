package com.shyan.dreamin.data.model

import androidx.compose.runtime.Immutable
import com.shyan.dreamin.data.search.SameSongs

/** The person's own songs on Home: the ones heard last, and covers of the ones heard most. None is in both. */
@Immutable
data class HomeSongs(val last: List<Song>, val top: List<Song>) {
    companion object {
        const val LAST = 3
        const val TOP = 4

        /** [recentlyPlayed] starts with the newest and [topSongs] with the most played. */
        fun of(recentlyPlayed: List<Song>, topSongs: List<Song>): HomeSongs {
            val last = recentlyPlayed.distinctBy { it.id }.take(LAST)
            val lastIds = last.mapTo(HashSet()) { it.id }
            // The same recording can have been played from two albums, so equal songs count as one.
            val top = SameSongs.merge(last + topSongs, mine = lastIds).filterNot { it.id in lastIds }.take(TOP)
            // Fewer than four would leave holes in the square of covers.
            return HomeSongs(last, if (top.size == TOP) top else emptyList())
        }
    }
}
