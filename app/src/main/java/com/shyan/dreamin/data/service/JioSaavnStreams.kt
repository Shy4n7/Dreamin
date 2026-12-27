package com.shyan.dreamin.data.service

import org.json.JSONObject

/**
 * Which JioSaavn files to try for a song, best first, and which ones turned out not to exist.
 *
 * JioSaavn hands out one link per song with the bitrate in the file name (`..._96.mp4`), and the
 * app asks for a higher one by changing that number. Not every song has a 320 kbps file, so a
 * link that fails is remembered here and the next lookup moves on to the next bitrate, then to
 * YouTube.
 */
internal object JioSaavnStreams {

    private val BITRATE_SUFFIX = Regex("""_(?:12|48|96|160|320)(?:_p)?\.mp4""")

    /** What a server answers when the requested file isn't there or isn't served. */
    val MISSING_FILE_STATUSES = setOf(403, 404, 410)

    /** How long a failed file is skipped, so a short CDN fault doesn't lower the quality for good. */
    const val BROKEN_TTL_MS = 6 * 60 * 60_000L
    private const val MAX_BROKEN = 512

    private val brokenUntilMs = object : java.util.LinkedHashMap<String, Long>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean = size > MAX_BROKEN
    }

    /** Bitrates to try, best first. 320 is left out only when JioSaavn says the song has none. */
    fun bitratesFor(has320: Boolean?): List<Int> = if (has320 == false) listOf(160) else listOf(320, 160)

    /**
     * JioSaavn's own "320kbps" flag for a song, or null when the reply doesn't carry it.
     * It sits on the song itself or inside `more_info`, as the text "true" or "false".
     */
    fun has320(song: JSONObject): Boolean? = when (field(song, "320kbps").lowercase()) {
        "true", "1" -> true
        "false", "0" -> false
        else -> null
    }

    /** A text field that JioSaavn puts on the song or inside `more_info`, depending on the call. */
    fun field(song: JSONObject, name: String): String =
        song.optString(name, "").ifBlank { song.optJSONObject("more_info")?.optString(name, "").orEmpty() }

    /** [url] pointing at the [kbps] version of the same file. */
    fun atBitrate(url: String, kbps: Int): String = url.replace(BITRATE_SUFFIX, "_$kbps.mp4")

    fun isJioSaavnFile(url: String): Boolean = hostAndPath(url).substringBefore('/').contains("saavncdn.com")

    fun isBroken(songId: String, url: String, nowMs: Long = System.currentTimeMillis()): Boolean =
        synchronized(brokenUntilMs) { (brokenUntilMs[key(songId, url)] ?: 0L) > nowMs }

    /**
     * Remembers that [url] can't be played for [songId]. Returns true when that is news and there
     * may be another file to try, so callers can retry without looping. Links from other sources
     * are never marked: a YouTube link that fails has usually just expired.
     */
    fun markBroken(songId: String, url: String, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (songId.isBlank() || !isJioSaavnFile(url)) return false
        return synchronized(brokenUntilMs) {
            val key = key(songId, url)
            if ((brokenUntilMs[key] ?: 0L) > nowMs) return@synchronized false
            brokenUntilMs[key] = nowMs + BROKEN_TTL_MS
            true
        }
    }

    fun clearBroken(): Unit = synchronized(brokenUntilMs) { brokenUntilMs.clear() }

    // The query string holds a signature that changes on every lookup, so it isn't part of the key.
    private fun key(songId: String, url: String) = "$songId|${hostAndPath(url)}"

    private fun hostAndPath(url: String): String {
        val u = url.trim().replace("\\/", "/")
        return if (u.startsWith("http://") || u.startsWith("https://")) {
            u.substringAfter("://").substringBefore('?')
        } else ""
    }
}
