package com.shyan.dreamin.data.model

private val ARTIST_SEPARATORS = arrayOf(",", "&", "feat.", "ft.", "/")

/** The first credited artist of a combined credit such as "A, B & C feat. D", trimmed. */
fun primaryArtistOf(artist: String): String =
    artist.split(*ARTIST_SEPARATORS).firstOrNull()?.trim() ?: ""

// YouTube sends a credit in pieces: every name is one, and so is whatever stands between two names.
private val SIGNS_BETWEEN_NAMES = setOf("&", ",")
private val WORDS_BETWEEN_NAMES = setOf("and", "x", "with", "feat.", "ft.")

/**
 * One credit out of YouTube's pieces: "A", " & ", "B" gives "A, B". A piece that is a name and has an "&" in
 * it stays whole, and so does a name like "X" where a name is due.
 */
fun creditOf(pieces: List<String>): String {
    val names = mutableListOf<String>()
    var isNameDue = true
    for (piece in pieces.map { it.trim() }) {
        when {
            piece.isEmpty() -> Unit
            piece in SIGNS_BETWEEN_NAMES -> isNameDue = true
            !isNameDue && piece.lowercase() in WORDS_BETWEEN_NAMES -> isNameDue = true
            else -> {
                names += piece
                isNameDue = false
            }
        }
    }
    return names.distinct().joinToString(", ")
}

/** Versions up to 1.5 saved the signs between two names as names: "A, &, B". This gives "A, B". */
fun withoutSignsAsNames(artist: String): String =
    SAVED_SIGNS.fold(artist) { credit, sign -> credit.replace(sign, ", ") }

/** How a sign that was saved as a name looks inside a credit. */
val SAVED_SIGNS = listOf(", &, ", ", ,, ")
