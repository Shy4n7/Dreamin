package com.shyan.dreamin.viewmodel

data class UiMessage(
    val text: String,
    val actionLabel: String? = null,
    val onAction: (() -> Unit)? = null,
    /** Runs when the message leaves without its action having been taken. */
    val onGone: (() -> Unit)? = null
)

internal fun songsLabel(count: Int): String = if (count == 1) "1 song" else "$count songs"

/** What to say after [added] of [total] songs went into a playlist; the others were in it before. */
internal fun addedToPlaylistText(playlistName: String, total: Int, added: Int): String {
    val skipped = total - added
    return when {
        total == 1 -> if (added == 1) "Added to $playlistName" else "Already in $playlistName"
        added == 0 -> "All $total songs are already in $playlistName"
        skipped == 0 -> "Added ${songsLabel(added)} to $playlistName"
        else -> "Added ${songsLabel(added)} to $playlistName, ${if (skipped == 1) "1 was" else "$skipped were"} already there"
    }
}

private fun counted(count: Int, word: String): String = if (count == 1) "1 $word" else "$count ${word}s"

private fun joined(vararg counts: Pair<Int, String>): String =
    counts.filter { it.first > 0 }.map { counted(it.first, it.second) }.let {
        if (it.size < 2) it.joinToString() else it.dropLast(1).joinToString() + " and " + it.last()
    }

internal fun savedToFileText(playlists: Int, favourites: Int): String =
    "Saved ${joined(playlists to "playlist", favourites to "favourite")}"

/** [songs] are the ones that went into playlists that were here before. */
internal fun restoredText(playlists: Int, songs: Int, favourites: Int): String {
    val added = joined(playlists to "playlist", songs to "song", favourites to "favourite")
    return if (added.isEmpty()) "Everything in this file is already here" else "Added $added"
}
