package com.shyan.dreamin.data.model

import androidx.compose.runtime.Immutable
import com.shyan.dreamin.data.local.DownloadIndex
import com.google.gson.annotations.SerializedName

private val FROM_SUFFIX_REGEX = Regex("""\s*[\(\[]?\s*[Ff][Rr][Oo][Mm]\s+.+[\)\]]?\s*$""")

// Song titles and artwork links are read for every list row that draws, so their patterns are
// compiled once here instead of on every call.
private val GOOGLE_SIZE_W_H_REGEX = Regex("=w\\d+-h\\d+.*$")
private val GOOGLE_SIZE_S_REGEX = Regex("=s\\d+.*$")
private val ITUNES_SIZE_REGEX = Regex("\\d+x\\d+bb")
private val SAAVN_SIZE_REGEX = Regex("_\\d+x\\d+\\.")
private val TRAILING_BRACKET_REGEX = Regex("""\s*[\(\[].*?[\)\]]\s*$""")
private val SUBTITLE_TAG_REGEX = Regex("""(?i)[\(\[]\s*(?:(?:from|movie)\s+["'“”‘]?(.*?)["'“”’]?|(the\s+[^()\[\]]+)|([^()\[\]]+))\s*[\)\]]""")

@Immutable
data class Song(
    // Every field has a default so Kotlin generates a no-argument constructor. Gson then uses it,
    // and a field missing from saved JSON or a server reply keeps its default instead of becoming
    // null inside a non-null type (which crashed later, far from the cause).
    val id: String = "",
    val title: String = "",
    val artist: String = "",
    @SerializedName("artwork_url") val artworkUrl: String = "",
    val duration: Long = 0L,
    @SerializedName("play_count") val playCount: Long = 0L,
    val language: String = "",
    val album: String = ""
) {
    val isSpotifyArtwork: Boolean get() =
        artworkUrl.contains("scdn.co") ||
        artworkUrl.contains("spotifycdn.com") ||
        artworkUrl.contains("spotify.com")

    val displayArtworkUrl: String get() {
        val cached = com.shyan.dreamin.data.service.OfficialArtworkService.getCachedPoster(this)
        if (!cached.isNullOrBlank()) return cached
        return resolvePoster(title, artworkUrl)
    }

    companion object {
        fun resolvePoster(title: String, rawUrl: String): String {
            if (rawUrl.isBlank()) return ""
            var url = if (rawUrl.startsWith("http://")) "https://" + rawUrl.substring(7) else rawUrl

            // 1. Google / YouTube Music UserContent high-res scaling (ViMusic / InnerTune standard)
            if (url.contains("googleusercontent.com") || url.contains("ggpht.com")) {
                url = if (url.contains("=")) {
                    url.replace(GOOGLE_SIZE_W_H_REGEX, "=w800-h800-l90-rj")
                        .replace(GOOGLE_SIZE_S_REGEX, "=w800-h800-l90-rj")
                } else {
                    "$url=w800-h800-l90-rj"
                }
                return url
            }

            // 2. YouTube video thumbnails. A signed URL (with ?sqp=...) is only valid for the exact
            // file it names, so leave it alone. maxresdefault and sddefault are missing for many
            // videos (YouTube serves a grey placeholder), so upgrade to hqdefault, which always exists.
            if (url.contains("ytimg.com/vi/")) {
                if (url.contains("?")) return url
                return url.replace("/mqdefault.jpg", "/hqdefault.jpg")
                    .replace("/sddefault.jpg", "/hqdefault.jpg")
            }

            // 3. Apple Music / iTunes high-res artwork (1000x1000)
            if (url.contains("mzstatic.com") || url.contains("itunes.apple.com")) {
                return url.replace(ITUNES_SIZE_REGEX, "1000x1000bb")
            }

            // 4. JioSaavn CDN 500x500 artwork upgrade
            val highResUrl = url
                .replace(SAAVN_SIZE_REGEX, "_500x500.")
                .replace("50x50", "500x500")
                .replace("150x150", "500x500")
            return highResUrl
        }
    }
    val displayTitle: String get() {
        val withoutBrackets = title.replace(TRAILING_BRACKET_REGEX, "").trim()
        return if (withoutBrackets.isNotBlank()) withoutBrackets else title
    }

    val subtitleTag: String? get() {
        val m = SUBTITLE_TAG_REGEX.find(title)
        return m?.let {
            val movie = it.groupValues[1].trim()
            val desc = it.groupValues[2].trim().ifBlank { it.groupValues[3].trim() }
            if (movie.isNotBlank()) "🎬 $movie"
            else if (desc.isNotBlank() && !desc.equals("audio", ignoreCase = true) && !desc.equals("official", ignoreCase = true)) desc
            else null
        }
    }
}

data class RegisterRequest(val name: String, val device_id: String = "")
data class SearchResponse(val results: List<Song> = emptyList())
data class ChartResponse(val songs: List<Song> = emptyList())
data class PlayResponse(
    @SerializedName("stream_url") val streamUrl: String? = null,
    @SerializedName("proxy_url") val proxyUrl: String? = null
)
data class UpNextResponse(val songs: List<Song> = emptyList())
data class RecommendResponse(val recommendations: List<Song> = emptyList())

enum class TrackRepeatMode { OFF, ONE, ALL }

@Immutable
data class ListeningStats(
    val songsThisWeek: Int = 0,
    val minutesThisWeek: Long = 0L,
    val topSongThisWeek: Song? = null,
    val topArtistThisWeek: String? = null
)

@Immutable
sealed class PlaybackState {
    object Idle : PlaybackState()
    object Loading : PlaybackState()
    object Playing : PlaybackState()
    object Paused : PlaybackState()
    data class Error(val message: String) : PlaybackState()
}

@Immutable
data class PlaybackProgress(
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L
)

@Immutable
data class LyricLine(
    val timestampMs: Long,
    val text: String,
    val romanizedText: String = com.shyan.dreamin.data.util.IndicRomanizer.transliterateTamilToEnglish(text)
)

@Immutable
sealed class LyricsState {
    object Idle : LyricsState()
    object Loading : LyricsState()
    data class Success(val lines: List<LyricLine>, val isSynced: Boolean = true) : LyricsState()
    data class Plain(val text: String) : LyricsState()
    object NotFound : LyricsState()
}

@Immutable
data class ArtistProfile(
    val name: String,
    val artworkUrl: String = "",
    val topSongs: List<Song> = emptyList(),
    val albums: List<AlbumItem> = emptyList(),
    val bio: String = "",
    val isLoading: Boolean = false
)

@Immutable
data class AlbumItem(
    val id: String,
    val title: String,
    val artworkUrl: String = "",
    val year: String = "",
    val songCount: Int = 0,
    val artist: String = "",
    val language: String = ""
) {
    val displayArtworkUrl: String get() = Song.resolvePoster(title, artworkUrl)
}

@Immutable
data class AlbumDetail(
    val id: String,
    val title: String,
    val artist: String = "",
    val artworkUrl: String = "",
    val year: String = "",
    val songCount: Int = 0,
    val language: String = "",
    val songs: List<Song> = emptyList(),
    val isLoading: Boolean = false
) {
    val displayArtworkUrl: String get() = Song.resolvePoster(title, artworkUrl)
}

enum class DownloadStatus {
    NOT_DOWNLOADED,
    DOWNLOADING,
    DOWNLOADED,
    ERROR
}

@Immutable
data class PlayerUiState(
    val currentSong: Song? = null,
    val playbackState: PlaybackState = PlaybackState.Idle,
    val queue: List<Song> = emptyList(),
    val currentQueueIndex: Int = -1,
    val searchResults: List<Song> = emptyList(),
    val searchAlbumResults: List<AlbumItem> = emptyList(),
    val searchTop: SearchTop = SearchTop(),
    val searchFilter: SearchFilter = SearchFilter.All,
    val searchMovies: SearchList<AlbumItem> = SearchList(),
    val searchArtists: SearchList<ArtistItem> = SearchList(),
    val selectedAlbum: AlbumDetail? = null,
    val trendingCharts: List<Song> = emptyList(),
    val recommendations: List<Song> = emptyList(),
    val isSearchActive: Boolean = false,
    val searchQuery: String = "",
    val dominantColor: Int = 0xFF6C5CE7.toInt(),
    val secondaryColor: Int = 0xFF8E44AD.toInt(),
    val accentColor: Int = 0xFF00CEC9.toInt(),
    val lightBackgroundEnabled: Boolean = true,
    val recommendationSeedTitle: String? = null,
    val isLoadingChart: Boolean = true,
    val userName: String? = null,  // null = DataStore not yet loaded; "" = no name given
    val homeLayout: HomeLayout = HomeLayout(),
    /** The [Need.key]s that the person has seen on the page behind Home's cat. Null until they were read. */
    val seenNeeds: Set<String>? = null,
    val lastBackupAt: Long? = null,
    /** True on a new install until someone brings their music or starts without it. */
    val isFirstOpening: Boolean = false,
    /** The playlist that comes in from the first opening. The import in Library has its own state. */
    val bringing: SpotifyImportState = SpotifyImportState.Idle,
    val bringProblem: String? = null,
    val backupProblem: String? = null,
    val isShuffle: Boolean = false,
    val repeatMode: TrackRepeatMode = TrackRepeatMode.OFF,
    val recentlyPlayed: List<Song> = emptyList(),
    val topSongs: List<Song> = emptyList(),
    val favorites: List<Song> = emptyList(),
    val currentSongIsFavorite: Boolean = false,
    val listeningStats: ListeningStats = ListeningStats(),
    val sleepTimerEndMs: Long? = null,
    val sleepTimerEndOfSong: Boolean = false,
    val sleepTimerStartMs: Long? = null,
    /** When the sleep timer stopped the music, until it plays again. */
    val sleepTimerDoneMs: Long? = null,
    val lastSession: com.shyan.dreamin.data.local.UserPreferencesDataStore.LastSession? = null,
    val recentSearches: List<String> = emptyList(),
    val searchPage: Int = 1,
    val isLoadingMoreSearch: Boolean = false,
    val hasMoreSearchResults: Boolean = false,
    val playlists: List<com.shyan.dreamin.data.local.Playlist> = emptyList(),
    val playlistArtworks: Map<Long, List<String>> = emptyMap(),
    val openPlaylistId: Long? = null,
    val openPlaylistSongs: List<Song> = emptyList(),
    val playlistQueueActive: Boolean = false,
    val userQueuedSongIds: List<String> = emptyList(),
    val searchError: String? = null,
    val isSearching: Boolean = false,
    // Lyrics, Downloads & Artist Profile extensions
    val lyricsState: LyricsState = LyricsState.Idle,
    val isLyricsViewOpen: Boolean = false,
    val downloadedSongs: List<Song> = emptyList(),
    val downloads: DownloadIndex = DownloadIndex.EMPTY,
    val downloadingSongIds: Set<String> = emptySet(),
    val selectedArtistProfile: ArtistProfile? = null,
    val spotifyImportState: SpotifyImportState = SpotifyImportState.Idle,
    val isFetchingUpNext: Boolean = false,
    val didYouMeanQuery: String? = null,
    val detectedSpotifyClipboardUrl: String? = null,
    val detectedYouTubeClipboardUrl: String? = null,
    val detectedYouTubeTrack: Song? = null,
    val isSyncingSpotifyPlaylist: Boolean = false,
    val spotifySyncResult: SpotifySyncResult? = null,
    val spotifySyncAlerts: List<SpotifySyncAlert> = emptyList(),
    /** "youtube" while the current song streams from YouTube, otherwise null. See [currentAudioFormat] for the real source. */
    val currentSongStreamSource: String? = null,
    val currentAudioFormat: AudioFormatInfo? = null,
    /** The version to update to, or null while the app is up to date. */
    val updateVersion: String? = null
)

@Immutable
data class AudioFormatInfo(
    // Blank or 0 means not known yet. Never fill in a likely value: this is shown as fact.
    val codec: String = "",
    val bitrateKbps: Int = 0,
    val sampleRateHz: Int = 0,
    val channelCount: Int = 0,
    val isLossless: Boolean = false,
    val source: String = StreamSource.UNKNOWN.label
) {
    val displayQualityBadge: String get() = when {
        isLossless && sampleRateHz > 48000 -> "Hi-Res 24-bit"
        isLossless -> "Lossless FLAC"
        bitrateKbps > 0 -> "${bitrateKbps}k $codec".trim()
        else -> codec
    }

    val codecLabel: String get() = codec.ifBlank { UNKNOWN }
    val bitrateLabel: String get() = if (bitrateKbps > 0) "$bitrateKbps kbps" else UNKNOWN
    val sampleRateLabel: String get() = if (sampleRateHz > 0) "${sampleRateHz / 1000f} kHz" else UNKNOWN
    val channelsLabel: String get() = when {
        channelCount <= 0 -> UNKNOWN
        channelCount == 1 -> "Mono"
        channelCount == 2 -> "Stereo"
        else -> "$channelCount channels"
    }

    companion object {
        private const val UNKNOWN = "Unknown"

        /**
         * What is playing, from the opened file when the player has read it ([mimeType] and the rest)
         * and from the link otherwise. The file's own average bitrate wins over the link's.
         */
        fun of(
            stream: StreamInfo?,
            mimeType: String? = null,
            averageBitrateBps: Int = 0,
            sampleRateHz: Int = 0,
            channelCount: Int = 0
        ): AudioFormatInfo {
            val mime = mimeType.orEmpty().lowercase()
            val isLossless = mime.contains("flac") || mime.contains("alac")
            return AudioFormatInfo(
                codec = when {
                    mime.contains("mp4a") || mime.contains("aac") -> "AAC"
                    mime.contains("opus") -> "Opus"
                    mime.contains("alac") -> "ALAC"
                    mime.contains("flac") -> "FLAC"
                    mime.contains("mpeg") || mime.contains("mp3") -> "MP3"
                    else -> mime.substringAfter("audio/", "").uppercase()
                },
                bitrateKbps = if (averageBitrateBps > 0) Math.round(averageBitrateBps / 1000f) else stream?.bitrateKbps ?: 0,
                sampleRateHz = sampleRateHz.coerceAtLeast(0),
                channelCount = channelCount.coerceAtLeast(0),
                isLossless = isLossless,
                source = (stream?.source ?: StreamSource.UNKNOWN).label
            )
        }
    }
}

@Immutable
data class SpotifySyncAlert(
    val playlistId: Long,
    val playlistName: String,
    val newTrackCount: Int,
    val isUnavailable: Boolean = false
)

@Immutable
sealed class SpotifyImportState {
    object Idle : SpotifyImportState()
    data class FetchingMetadata(val url: String) : SpotifyImportState()
    data class MatchingTracks(
        val playlistTitle: String,
        val coverUrl: String,
        val currentTrackIndex: Int,
        val totalTracks: Int,
        val matchedCount: Int,
        val currentTrackName: String,
        val currentTrackArtist: String = "",
        val currentArtworkUrl: String = ""
    ) : SpotifyImportState()
    data class Success(
        val playlistId: Long,
        val playlistTitle: String,
        val matchedCount: Int,
        val totalTracks: Int,
        val coverUrl: String = "",
        val matchedSongs: List<Song> = emptyList(),
        val unmatchedTracks: List<com.shyan.dreamin.data.service.SpotifyImportedTrack> = emptyList(),
        val spotifyPlaylistId: String? = null,
        val isLookingAgain: Boolean = false,
        /** Said in place of the missing songs' names: how looking again went, or that the rest has to wait. */
        val secondLook: String? = null
    ) : SpotifyImportState()
    data class Error(val message: String) : SpotifyImportState()
}

/** How the last "Sync with Spotify" went. [id] changes on every sync, so the same outcome twice still shows. */
data class SpotifySyncResult(
    val id: Long,
    val playlistId: Long,
    val added: Int,
    val failed: Boolean,
    /** Songs on Spotify that weren't found. */
    val missing: Int = 0
)
