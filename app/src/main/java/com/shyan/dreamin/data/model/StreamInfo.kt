package com.shyan.dreamin.data.model

enum class StreamSource(val label: String) {
    JIOSAAVN("JioSaavn"),
    YOUTUBE("YouTube Music"),
    DOWNLOAD("Downloaded file"),
    UNKNOWN("Unknown")
}

/** Where a resolved stream really comes from, read from the link the player was given. */
data class StreamInfo(
    val source: StreamSource,
    /** Bitrate the link itself states, or 0 when it doesn't say. */
    val bitrateKbps: Int = 0
) {
    companion object {
        private val SAAVN_BITRATE = Regex("""_(\d{2,3})(?:_p)?\.mp4$""")
        private val YT_LENGTH = Regex("""[?&/]clen[=/](\d+)""")
        private val YT_DURATION = Regex("""[?&/]dur[=/](\d+(?:\.\d+)?)""")

        fun fromUrl(rawUrl: String): StreamInfo {
            val url = rawUrl.trim().replace("\\/", "/")
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                return StreamInfo(if (url.isBlank()) StreamSource.UNKNOWN else StreamSource.DOWNLOAD)
            }
            val host = url.substringAfter("://").substringBefore('?').substringBefore('/')
            return when {
                host.contains("googlevideo.com") -> StreamInfo(StreamSource.YOUTUBE, youtubeKbps(url))
                host.contains("saavncdn.com") -> StreamInfo(
                    StreamSource.JIOSAAVN,
                    SAAVN_BITRATE.find(url.substringBefore('?'))?.groupValues?.get(1)?.toIntOrNull() ?: 0
                )
                else -> StreamInfo(StreamSource.UNKNOWN)
            }
        }

        /** A YouTube link carries the file's size and length, which give its real average bitrate. */
        private fun youtubeKbps(url: String): Int {
            val bytes = YT_LENGTH.find(url)?.groupValues?.get(1)?.toDoubleOrNull() ?: return 0
            val seconds = YT_DURATION.find(url)?.groupValues?.get(1)?.toDoubleOrNull() ?: return 0
            if (seconds <= 0.0) return 0
            return Math.round(bytes * 8 / seconds / 1000).toInt()
        }
    }
}
