package com.shyan.dreamin.service

/**
 * Cache keys for the Media3 disk cache.
 *
 * By default Media3 keys cached bytes by the full URL. Stream URLs here are signed
 * (tokens and expiry in the query string), so the same song gets a new URL each time it
 * is resolved and earlier cached bytes are never found again. These keys drop the
 * signature but keep everything that identifies the actual file, so a different file or
 * format never shares a key.
 */
object MediaCacheKeys {

    /** Media3 accepts `\/` escapes and spaces in JSON-sourced URLs poorly; normalize once. */
    fun normalizeHttpUrl(url: String): String = url.trim().replace("\\/", "/").replace(" ", "%20")

    /**
     * Stable key for [url] as played for [songId], or null to keep Media3's default
     * (the full URL), for example for local files or URLs we can't identify safely.
     */
    fun forStream(songId: String, url: String): String? {
        val u = normalizeHttpUrl(url)
        if (!u.startsWith("http://") && !u.startsWith("https://")) return null
        val withoutScheme = u.substringAfter("://")
        val hostAndPath = withoutScheme.substringBefore('?')
        if (hostAndPath.contains("googlevideo.com")) {
            // The path is always /videoplayback; the file is identified by the video (id) and format (itag).
            val id = queryParam(u, "id") ?: return null
            val itag = queryParam(u, "itag") ?: return null
            return "$songId|yt|$id|$itag"
        }
        val host = hostAndPath.substringBefore('/')
        val path = hostAndPath.substringAfter('/', missingDelimiterValue = "")
        if (path.isBlank()) return null
        return "$songId|$host/$path"
    }

    private fun queryParam(url: String, name: String): String? =
        Regex("""[?&]${Regex.escape(name)}=([^&#]+)""").find(url)?.groupValues?.get(1)
}
