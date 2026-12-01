package com.shyan.dreamin.data.model

private val ARTIST_SEPARATORS = arrayOf(",", "&", "feat.", "ft.", "/")

/** The first credited artist of a combined credit such as "A, B & C feat. D", trimmed. */
fun primaryArtistOf(artist: String): String =
    artist.split(*ARTIST_SEPARATORS).firstOrNull()?.trim() ?: ""
