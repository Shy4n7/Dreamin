package com.shyan.dreamin.data.network

import com.shyan.dreamin.data.model.LyricLine

/** Pure text helpers for lyrics lookups, kept apart from the network code so they can be tested. */
internal object LyricsText {

    private val BRACKETED = Regex("""\s*[\(\[][^()\[\]]*[\)\]]""")
    private val UNCLOSED_BRACKET = Regex("""\s*[\(\[].*$""")
    private val TAGGED_SUFFIX = Regex("""(?i)\s+[-|]\s+.*\b(from|official|audio|video|lyrics?|ost|hd|remaster(ed)?|full song)\b.*$""")
    private val FROM_QUOTED = Regex("""(?i)\s+from\s+["“'‘].*$""")
    private val SPACES = Regex("""\s+""")

    private val TIMESTAMP = Regex("""^\[(\d{1,3}):(\d{2}(?:\.\d{1,3})?)\]""")
    private val OFFSET = Regex("""(?i)\[offset:\s*([+-]?\d+)\]""")

    /**
     * The song title to search lyrics with. Drops bracketed tags such as (From "Movie") or [HD] and
     * " - Official Video" style suffixes, but never cuts letters out of real words: the old pattern
     * matched "ost" or "song" anywhere, so "Lost Stars" was searched as "L Stars".
     */
    fun cleanTitle(title: String): String {
        var text = title
        while (true) {
            val next = BRACKETED.replace(text, "")
            if (next == text) break
            text = next
        }
        text = UNCLOSED_BRACKET.replace(text, "")
        text = TAGGED_SUFFIX.replace(text, "")
        text = FROM_QUOTED.replace(text, "")
        text = SPACES.replace(text, " ").trim()
        return text.ifBlank { title.trim() }
    }

    /**
     * Parses LRC lyrics. A line can carry several timestamps when it repeats, as in
     * "[00:12.00][01:05.00]Chorus"; each timestamp becomes its own line.
     */
    fun parseLrc(lrcContent: String): List<LyricLine> {
        val offsetMs = OFFSET.find(lrcContent)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val lines = mutableListOf<LyricLine>()
        lrcContent.lineSequence().forEach { raw ->
            var rest = raw.trim()
            val stamps = mutableListOf<Long>()
            while (true) {
                val match = TIMESTAMP.find(rest) ?: break
                val min = match.groupValues[1].toLongOrNull() ?: 0L
                val sec = match.groupValues[2].toDoubleOrNull() ?: 0.0
                stamps += min * 60_000L + (sec * 1000).toLong()
                rest = rest.substring(match.range.last + 1).trimStart()
            }
            val text = rest.trim()
            if (stamps.isEmpty() || text.isBlank()) return@forEach
            if (text.startsWith("[") && text.endsWith("]")) return@forEach
            stamps.forEach { ms ->
                lines += LyricLine(timestampMs = (ms + offsetMs).coerceAtLeast(0L), text = text)
            }
        }
        return lines.sortedBy { it.timestampMs }
    }
}
