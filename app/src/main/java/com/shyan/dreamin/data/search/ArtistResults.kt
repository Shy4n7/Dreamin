package com.shyan.dreamin.data.search

import com.shyan.dreamin.data.model.ArtistItem
import com.shyan.dreamin.data.recommendation.IntelliMatchEngine

/** One artist as the catalog lists it. [popularity] is 0 for nearly every entry that nobody follows. */
data class ArtistHit(val id: String, val name: String, val imageUrl: String, val popularity: Int)

/**
 * The catalog's artist search answers with the artist and with many leftovers: "A, B & C" from song
 * credits, spellings without a photo, and names that nobody listens to. This keeps the artists.
 */
object ArtistResults {
    private const val MOST = 12
    private val SEVERAL = Regex("""(?i)[,;|/]|\b(?:feat|ft|with|aka)\b""")
    private val AND = Regex("""(?i)\s(?:&|and|x)\s""")
    private val NOT_IN_A_NAME = Regex("""[^\p{L}\p{M}\p{N}]""")

    fun pick(query: String, hits: List<ArtistHit>): List<ArtistItem> {
        val named = hits.filter { it.id.isNotBlank() && it.name.isNotBlank() && !SEVERAL.containsMatchIn(it.name) && hasPhoto(it) }
        val known = named.filter { hit -> hit.popularity > 0 && !isMadeUpOfOthers(hit, named) }
        // A band from far away can have no followers here, so its exact name is enough.
        val chosen = known.filter { isNamedLike(it.name, query) }.ifEmpty { known }
            .ifEmpty { named.filter { ' ' in query.trim() && keyOf(it.name) == keyOf(query) } }
        return chosen.distinctBy { keyOf(it.name) }.take(MOST).map { ArtistItem(it.id, it.name, it.imageUrl) }
    }

    private fun hasPhoto(hit: ArtistHit) = hit.imageUrl.isNotBlank() && "default" !in hit.imageUrl.lowercase()

    /** "Vishal & Shekhar" is a name of its own, "Sid Sriram & Chinmayi" is two artists on one song. */
    private fun isMadeUpOfOthers(hit: ArtistHit, all: List<ArtistHit>): Boolean {
        val parts = hit.name.split(AND)
        if (parts.size < 2) return false
        return parts.any { part -> all.any { keyOf(it.name) == keyOf(part) && it.popularity > hit.popularity } }
    }

    /** Whether a word of the search begins a word of the name, by sound, or the name as a whole, as in "spb". */
    private fun isNamedLike(name: String, query: String): Boolean {
        val typed = soundsOf(query)
        val whole = IntelliMatchEngine.normalizePhonetics(keyOf(name))
        return typed.isEmpty() || typed.any { word -> whole.startsWith(word) || soundsOf(name).any { it.startsWith(word) } }
    }

    private fun soundsOf(text: String) = text.split(' ').map { IntelliMatchEngine.normalizePhonetics(keyOf(it)) }.filter { it.length > 1 }

    private fun keyOf(name: String) = name.lowercase().replace(AND, "").replace(NOT_IN_A_NAME, "")
}
