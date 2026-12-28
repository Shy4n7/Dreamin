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
