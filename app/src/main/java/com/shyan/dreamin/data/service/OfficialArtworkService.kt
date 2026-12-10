package com.shyan.dreamin.data.service

import com.shyan.dreamin.util.logIgnored
import com.shyan.dreamin.data.local.dao.PosterCacheDao
import com.shyan.dreamin.data.local.entity.PosterCacheEntity
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.network.NetworkService
import com.shyan.dreamin.data.network.awaitString
import com.shyan.dreamin.data.network.awaitSuccessBodyOrNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

object OfficialArtworkService {

    /** Bump when the matching rules change, so covers saved by older rules are dropped. */
    private const val POSTER_ALGO_VERSION = 1
    private const val MAX_CACHED_KEYS = 3000
    private const val PERSIST_DEBOUNCE_MS = 1500L
    private const val MISS_TTL_MS = 2 * 60_000L
    private const val RESTORE_WAIT_MS = 3000L

    private val artworkCache = object : java.util.LinkedHashMap<String, String>(256, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean {
            return size > MAX_CACHED_KEYS
        }
    }

    // Patterns used on every cache lookup (so, indirectly, for every row a list draws).
    private val NON_ALNUM_REGEX = Regex("[^a-z0-9]")
    private val MOVIE_FROM_TITLE_REGEX = Regex("(?i)\\s*\\(?\\s*(?:from|movie)\\s+[\"\'\u201c\u2018]?(.*?)[\"\'\u201d\u2019]?\\s*\\)?")
    private val QUOTE_CHARS_REGEX = Regex("[\"\'\u201c\u2018\u201d\u2019]")
    private val ALBUM_OMPS_SUFFIX_REGEX = Regex("(?i)\\s*\\(original\\s+motion\\s+picture\\s+soundtrack\\)")
    private val ALBUM_OST_SUFFIX_REGEX = Regex("(?i)\\s*\\(original\\s+soundtrack\\)")
    private val ALBUM_SOUNDTRACK_SUFFIX_REGEX = Regex("(?i)\\s*\\(soundtrack\\)")
    private val MOVIE_QUOTE_CHARS_REGEX = Regex("(?i)[\\\"\\'\\“\\‘\\”\\’]")
    private val FROM_IN_TRACK_REGEX = Regex("(?i)from\\s+[\"\'\u201c\u2018]?(.*?)[\"\'\u201d\u2019]?\\s*[\\)\\]]")
    private val FROM_IN_PARENS_REGEX = Regex("""(?i)[\(\[]?\s*from\s+["“']?([^"”'\)\]]+)["”']?\s*[\)\]]?""")
    private val SAAVN_SIZE_REGEX = Regex("_\\d+x\\d+\\.")
    private val ARTIST_SPLIT_DELIMITERS = arrayOf(",", "&", "feat.", "ft.", "/")

    /** Songs that found no cover recently, so a burst of requests does not repeat the same failed search. */
    private val recentMisses = ConcurrentHashMap<String, Long>()

    /**
     * Cover lookups started by background work (lists, queue, recommendations) share this limit.
     * The song that is playing now is never made to wait behind them.
     */
    private val backgroundGate = Semaphore(2)

    private val storeScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val restored = CompletableDeferred<Unit>()
    @Volatile private var store: PosterCacheDao? = null
    private val pendingWrites = ConcurrentHashMap<String, String>()
    private val writeSignal = Channel<Unit>(Channel.CONFLATED)

    /**
     * Connects the cover cache to the database: loads the covers found in earlier sessions, then
     * saves new ones as they are resolved. Call once at startup, off the main thread.
     */
    fun attachStore(dao: PosterCacheDao) {
        if (store != null) return
        store = dao
        storeScope.launch {
            try {
                val saved = dao.recent(POSTER_ALGO_VERSION, MAX_CACHED_KEYS)
                synchronized(artworkCache) {
                    // Oldest first, so the newest entries stay the most recently used.
                    for (entry in saved.asReversed()) {
                        if (!artworkCache.containsKey(entry.cacheKey)) artworkCache[entry.cacheKey] = entry.posterUrl
                    }
                }
                dao.trim(POSTER_ALGO_VERSION, MAX_CACHED_KEYS)
            } catch (e: Exception) {
                e.logIgnored("OfficialArtworkService")
            } finally {
                restored.complete(Unit)
            }
        }
        storeScope.launch {
            for (ignored in writeSignal) {
                delay(PERSIST_DEBOUNCE_MS)
                flushPendingWrites(dao)
            }
        }
    }

    /** Suspends until saved covers have been loaded (or a few seconds have passed). */
    suspend fun awaitRestored() {
        withTimeoutOrNull(RESTORE_WAIT_MS) { restored.await() }
    }

    private suspend fun flushPendingWrites(dao: PosterCacheDao) {
        val batch = ArrayList<PosterCacheEntity>()
        val now = System.currentTimeMillis()
        for ((key, url) in pendingWrites) {
            // Only drop the entry if it was not replaced since it was read.
            if (pendingWrites.remove(key, url)) {
                batch.add(PosterCacheEntity(key, url, POSTER_ALGO_VERSION, now))
            }
        }
        if (batch.isEmpty()) return
        try {
            dao.upsert(batch)
        } catch (e: Exception) {
            e.logIgnored("OfficialArtworkService")
        }
    }

    private fun persist(entries: Map<String, String>) {
        if (store == null) return
        pendingWrites.putAll(entries)
        writeSignal.trySend(Unit)
    }

    val COMPILATION_REGEX = Regex(
        "(?i)\\b(mixtape|bighits|big hits|think music|thinkmusic|double delights|double delight|delights|delight|" +
        "double|duo|duets|triple|jodi|combo|treats|fire & desire|fire and desire|desire|this is|best of|" +
        "top hits|hits|vol\\b|vol\\.|volume|love notes|collection|playlist|raga collective|kondattam|selected|" +
        "radio|superhit|compilation|greatest hits|evergreen|melody|melodies|latest|essential|party|workout|" +
        "romance|mashup|area boys|konjam|thamizh music|special|tribute|celebration|magic of|voice of|golden|" +
        "non stop|jukebox|rewind|finesse|starry|mazhaiyum|thooral|pure|simply|anthology|sounds of|sensational|" +
        "absolute|trending version|ungaludan|dhamaka|masterworks|all about love|sun-kissed|summer vibes|" +
        "my playlist|words of|mazhaikaalam|joy|saaral|singer special|in the words of|feel good|night drive|" +
        "soulful|chill tracks|unlimited|hits of|love waves|love diaries|the love diaries|memoirs of love|" +
        "memoirs|love story|love stories|valentines|valentine|romantic hits|love collection|love mix|" +
        "romance mix|love songs|super singer|rockstar|the girlfriend mix|the first love tapes|this is kaadhal|" +
        "latest evergreen melody|mazhai & kaadhal|dhanush dhamaka|endrendrum|pure love|sweet romance|evergreen love|" +
        "kaadhal hits|kadhal hits|suriya hits|vijay hits|ajith hits|dhanush hits|anirudh hits|harris hits|rahman hits|" +
        "mass|dhanush mass|vijay mass|ajith mass|suriya mass|anirudh mass|karthi mass|rajini mass|kamal mass|" +
        "take\\s*\\d+|take\\d+|masterworks|hits of\\s+[a-z]+|[a-z]+\\s+hits|" +
        "cover version|cover|tribute version|tribute|acoustic cover|unplugged cover|reprise version|" +
        "i\\s*(?:love|heart|❤️|♥)\\s+[a-z\\s]+|favourite\\s+[a-z\\s]+|favorite\\s+[a-z\\s]+|" +
        "vibration|vibrations|hit songs|super hit songs|melody songs|love hits|sad songs|evergreen hits|hit collection|" +
        "kollywood|most romantic|lofi mix|lofi|mashup|trap vibe|trap|drill|edm|remix|slowed|reverb|8d\\s*audio|" +
        "chillout|unplugged|piano version|acoustic version)\\b"
    )

    private val KNOWN_LYRICISTS = setOf(
        "vignesh shivan", "thamarai", "vaali", "vairamuthu", "kabilan", "pa. vijay", "snehan", 
        "yugabharathi", "madhan karky", "karky", "arunraja kamaraj", "rokesh", "vivek", 
        "ku. karthik", "selvaraghavan", "gkb", "eknath", "mani amudhavan"
    )

    /** Looks up covers for songs that have none yet. Runs at low priority and can be cancelled. */
    fun prefetchSongListArtworks(
        songs: List<Song>,
        scope: kotlinx.coroutines.CoroutineScope,
        onResolved: ((songId: String, posterUrl: String) -> Unit)? = null
    ) {
        songs.forEach { song ->
            if (song.id.startsWith("yt_")) return@forEach
            if (getCachedPoster(song) != null) return@forEach
            scope.launch(Dispatchers.IO) {
                try {
                    val poster = resolveOfficialMoviePoster(song, background = true)
                    if (!poster.isNullOrBlank() && poster != song.artworkUrl) {
                        onResolved?.invoke(song.id, poster)
                    }
                } catch (e: Exception) { e.logIgnored("OfficialArtworkService") }
            }
        }
    }

    private fun normalizeKey(title: String, artist: String): String {
        val t = title.lowercase().replace(NON_ALNUM_REGEX, "")
        val a = artist.lowercase().split(*ARTIST_SPLIT_DELIMITERS).firstOrNull()?.replace(NON_ALNUM_REGEX, "") ?: ""
        return "${t}___${a}".trim()
    }

    fun getCachedPoster(song: Song): String? = synchronized(artworkCache) {
        if (song.id.isNotBlank()) {
            artworkCache[song.id]?.let { return it }
        }
        if (song.id.startsWith("yt_")) {
            return song.artworkUrl.ifBlank { null }
        }
        val fullKey = "${song.displayTitle.lowercase()}___${song.artist.lowercase()}".trim()
        artworkCache[fullKey]?.let { return it }
        val normKey = normalizeKey(song.displayTitle, song.artist)
        artworkCache[normKey]?.let { return it }
        return null
    }

    fun putCachedPoster(song: Song, posterUrl: String) {
        if (posterUrl.isBlank()) return
        val written = HashMap<String, String>(3)
        synchronized(artworkCache) {
            if (song.id.isNotBlank()) {
                artworkCache[song.id] = posterUrl
                written[song.id] = posterUrl
            }
            val fullKey = "${song.displayTitle.lowercase()}___${song.artist.lowercase()}".trim()
            artworkCache[fullKey] = posterUrl
            written[fullKey] = posterUrl
            val normKey = normalizeKey(song.displayTitle, song.artist)
            artworkCache[normKey] = posterUrl
            written[normKey] = posterUrl
        }
        recentMisses.remove(normalizeKey(song.displayTitle, song.artist))
        persist(written)
    }

    /** Empties the in-memory covers. Covers saved on disk are untouched and load again on next start. */
    fun clearCache(): Unit = synchronized(artworkCache) {
        artworkCache.clear()
    }

    /** Lets songs whose lookup failed recently be searched again (used by pull to refresh). */
    fun forgetMisses() {
        recentMisses.clear()
    }

    /**
     * Dynamically fetches the 100% official original movie soundtrack poster
     * directly from official movie catalogs matching the song's language and DNA.
     *
     * [background] marks work nobody is waiting on right now (lists, the queue, recommendations).
     * Those lookups share a small limit and skip songs that just failed, so a burst of them cannot
     * flood the network. The song that is playing is looked up without [background] and goes
     * straight through. Cancelling the caller also cancels the HTTP requests.
     */
    suspend fun resolveOfficialMoviePoster(
        song: Song,
        targetLanguage: String = "",
        background: Boolean = false
    ): String? {
        if (song.id.startsWith("yt_")) return song.artworkUrl.ifBlank { null }
        getCachedPoster(song)?.let { return it }

        val missKey = normalizeKey(song.displayTitle, song.artist)
        if (background) {
            val missedAt = recentMisses[missKey]
            if (missedAt != null && System.currentTimeMillis() - missedAt < MISS_TTL_MS) return null
        }

        val poster = if (background) {
            backgroundGate.withPermit {
                // Another caller may have found this cover while this one was waiting its turn.
                getCachedPoster(song) ?: resolveFromNetwork(song, targetLanguage)
            }
        } else {
            resolveFromNetwork(song, targetLanguage)
        }

        if (poster.isNullOrBlank()) recentMisses[missKey] = System.currentTimeMillis()
        return poster
    }

    private suspend fun resolveFromNetwork(song: Song, targetLanguage: String): String? = withContext(Dispatchers.IO) {
        if (song.id.startsWith("yt_")) {
            return@withContext song.artworkUrl.ifBlank { null }
        }
        getCachedPoster(song)?.let { return@withContext it }

        val cacheKey = "${song.displayTitle.lowercase()}___${song.artist.lowercase()}".trim()

        val (baseTitle, fullClean) = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.decomposeTitle(song.displayTitle)
        val cleanTitle = if (baseTitle.isNotBlank()) baseTitle else fullClean

        // Smart artist selection: ignore lyricists if composer/singer is present
        val allArtists = song.artist.split(",", "&", "feat.", "ft.", "/").map { it.trim() }.filter { it.isNotBlank() }
        val nonLyricists = allArtists.filter { a -> KNOWN_LYRICISTS.none { a.contains(it, ignoreCase = true) } }
        val primaryArtist = nonLyricists.firstOrNull() ?: allArtists.firstOrNull() ?: ""

        // Comprehensive multi-language detection
        val titleLower = song.title.lowercase()
        val artistLower = song.artist.lowercase()

        val detectedLang = when {
            song.language.isNotBlank() -> song.language.lowercase().trim()
            titleLower.contains("punjabi") || artistLower.contains("sidhu") || artistLower.contains("cheema") ||
                artistLower.contains("gur sidhu") || artistLower.contains("karan aujla") || artistLower.contains("diljit") ||
                artistLower.contains("ap dhillon") || artistLower.contains("shubh") || artistLower.contains("amrit maan") ||
                artistLower.contains("b praak") || artistLower.contains("jassi") || artistLower.contains("harrdy") -> "punjabi"
            titleLower.contains("telugu") || artistLower.contains("thaman") || artistLower.contains("devi sri prasad") ||
                artistLower.contains("dsp") || artistLower.contains("keeravani") || artistLower.contains("anurag kulkarni") ||
                artistLower.contains("ram miriyala") -> "telugu"
            titleLower.contains("malayalam") || artistLower.contains("sushin shyam") || artistLower.contains("rajesh murugesan") ||
                artistLower.contains("vijay yesudas") || artistLower.contains("shaan rahman") || artistLower.contains("hesham") ||
                artistLower.contains("gopi sundar") || artistLower.contains("vidyasagar") -> "malayalam"
            titleLower.contains("hindi") || artistLower.contains("arijit") || artistLower.contains("pritam") ||
                artistLower.contains("vishal") || artistLower.contains("shekhar") || artistLower.contains("atif") ||
                artistLower.contains("badshah") || artistLower.contains("shreya") || artistLower.contains("neha kakkar") ||
                artistLower.contains("sachet") || artistLower.contains("parampara") || artistLower.contains("darshan raval") -> "hindi"
            titleLower.contains("tamil") || artistLower.contains("anirudh") || artistLower.contains("rahman") ||
                artistLower.contains("yuvan") || artistLower.contains("ilayaraja") || artistLower.contains("harris") ||
                artistLower.contains("santhosh") || artistLower.contains("g.v.") || artistLower.contains("gv prakash") ||
                artistLower.contains("sid sriram") || artistLower.contains("dhibu") || artistLower.contains("hiphop tamizha") ||
                artistLower.contains("sean roldan") || artistLower.contains("sam c.s.") || artistLower.contains("ghibran") -> "tamil"
            artistLower.contains("weeknd") || artistLower.contains("ed sheeran") || artistLower.contains("taylor swift") ||
                artistLower.contains("drake") || artistLower.contains("eminem") || artistLower.contains("billie eilish") ||
                artistLower.contains("post malone") || artistLower.contains("dua lipa") || artistLower.contains("coldplay") ||
                artistLower.contains("imagine dragons") -> "english"
            targetLanguage.isNotBlank() -> targetLanguage.lowercase().trim()
            else -> ""
        }

        // Try extracting movie name from title tag (e.g. From "Duet", From '3', From Paiyaa, From "24")
        var movieName = ""
        val m = MOVIE_FROM_TITLE_REGEX.find(song.title)
        if (m != null) {
            val cand = m.groupValues[1].replace(QUOTE_CHARS_REGEX, "").trim()
            if (cand.isNotBlank()) {
                movieName = cand
            }
        }
        // Fallback to song.album if movieName not found in title, provided album is not a compilation and not a single
        if (movieName.isBlank() && song.album.isNotBlank() && 
            !COMPILATION_REGEX.containsMatchIn(song.album) && 
            !song.album.contains("single", ignoreCase = true)
        ) {
            val cleanAlb = song.album.replace(ALBUM_OMPS_SUFFIX_REGEX, "")
                .replace(ALBUM_OST_SUFFIX_REGEX, "")
                .replace(ALBUM_SOUNDTRACK_SUFFIX_REGEX, "")
                .replace(QUOTE_CHARS_REGEX, "")
                .trim()
            if (cleanAlb.isNotBlank() && cleanAlb.length >= 2) {
                movieName = cleanAlb
            }
        }

        // STEP 1: Authentic Theatrical Movie Album Search (Top Priority)
        // If movie name is known, resolve the original theatrical movie soundtrack album directly
        if (movieName.isNotBlank() && detectedLang != "english") {
            val appleAlbum = fetchAppleMusicMovieAlbumCover(movieName, primaryArtist, detectedLang)
            if (!appleAlbum.isNullOrBlank()) {
                putCachedPoster(song, appleAlbum)
                return@withContext appleAlbum
            }
            val saavnAlbum = fetchJioSaavnMovieAlbumCover(movieName, detectedLang)
            if (!saavnAlbum.isNullOrBlank()) {
                putCachedPoster(song, saavnAlbum)
                return@withContext saavnAlbum
            }
        }

        // STEP 2: Dual-Source Score Arbitration for song tracks (with strict anti-single rules)
        val appleResult = fetchAppleMusicOfficialCover(cleanTitle, primaryArtist, movieName, detectedLang)
        val saavnResult = fetchJioSaavnSongOfficialCover(cleanTitle, primaryArtist, movieName, detectedLang)

        val bestPoster = when {
            appleResult != null && saavnResult != null -> {
                if (appleResult.second >= saavnResult.second) appleResult.first else saavnResult.first
            }
            appleResult != null -> appleResult.first
            saavnResult != null -> saavnResult.first
            else -> null
        }

        if (!bestPoster.isNullOrBlank()) {
            putCachedPoster(song, bestPoster)
            return@withContext bestPoster
        }

        // Phonetic Fallback via IntelliMatch (e.g. "mazhaye" -> "mazhaiye") for Indian regional songs
        if (detectedLang.isNotBlank() && detectedLang != "english") {
            val phoneticAlt = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.generatePhoneticSuggestions(cleanTitle)
            if (!phoneticAlt.isNullOrBlank()) {
                val altApple = fetchAppleMusicOfficialCover(phoneticAlt, primaryArtist, movieName, detectedLang)
                val altSaavn = fetchJioSaavnSongOfficialCover(phoneticAlt, primaryArtist, movieName, detectedLang)
                val altPoster = when {
                    altApple != null && altSaavn != null -> if (altApple.second >= altSaavn.second) altApple.first else altSaavn.first
                    altApple != null -> altApple.first
                    altSaavn != null -> altSaavn.first
                    else -> null
                }
                if (!altPoster.isNullOrBlank()) {
                    putCachedPoster(song, altPoster)
                    return@withContext altPoster
                }
            }
        }

        null
    }

    private fun unescape(s: String): String {
        return s.replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&#39;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
    }

    private suspend fun fetchAppleMusicMovieAlbumCover(movieName: String, artist: String, targetLanguage: String): String? {
        try {
            val cleanMovie = movieName.replace(MOVIE_QUOTE_CHARS_REGEX, "").trim()
            if (cleanMovie.isBlank()) return null
            val langHint = if (targetLanguage.isNotBlank() && targetLanguage != "english") {
                targetLanguage.replaceFirstChar { it.uppercase() }
            } else ""

            val queries = mutableListOf<String>()
            queries.add("$cleanMovie soundtrack")
            val artistTokens = artist.split(",", "&", "/", "feat.", "ft.").map { it.trim() }.filter { it.isNotBlank() }
            for (a in artistTokens.take(2)) {
                queries.add("$cleanMovie $a")
            }
            if (langHint.isNotBlank()) {
                queries.add("$cleanMovie $langHint")
            }
            queries.add(cleanMovie)

            for (q in queries) {
                val encoded = URLEncoder.encode(q, "UTF-8")
                val urlStr = "https://itunes.apple.com/search?term=$encoded&entity=album&country=IN&limit=8"
                val req = okhttp3.Request.Builder()
                    .url(urlStr)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                    .build()
                // One failed or rate-limited query should not stop the remaining ones.
                val text = NetworkService.lookupClient.newCall(req).awaitSuccessBodyOrNull() ?: continue
                val root = runCatching { JSONObject(text) }.getOrNull() ?: continue
                val results = root.optJSONArray("results") ?: continue

                for (i in 0 until results.length()) {
                    val it = results.getJSONObject(i)
                    val collectionName = unescape(it.optString("collectionName", ""))
                    val collectionType = it.optString("collectionType", "")
                    val trackCount = it.optInt("trackCount", 0)
                    val rawArtwork = it.optString("artworkUrl100", "")

                    if (rawArtwork.isBlank()) continue

                    val isComp = collectionType.equals("Compilation", ignoreCase = true) || COMPILATION_REGEX.containsMatchIn(collectionName)
                    val isSingle = collectionType.equals("Single", ignoreCase = true) || collectionName.contains("Single", ignoreCase = true) || trackCount in 1..2
                    if (isComp || isSingle) continue

                    val isDirectMatch = com.shyan.dreamin.data.recommendation.CatalogMatch.movieNameMatches(collectionName, cleanMovie)
                    val isSoundtrack = collectionName.contains("Soundtrack", ignoreCase = true) || 
                                       collectionName.contains("Original Motion Picture", ignoreCase = true) || 
                                       collectionName.contains("Original Soundtrack", ignoreCase = true)

                    if (isDirectMatch && (isSoundtrack || trackCount >= 3)) {
                        return rawArtwork.replace("100x100bb.jpg", "1000x1000bb.jpg")
                    }
                }
            }
        } catch (e: Exception) { e.logIgnored("OfficialArtworkService") }
        return null
    }

    private suspend fun fetchAppleMusicOfficialCover(title: String, artist: String, movieHint: String = "", targetLanguage: String): Pair<String, Int>? {
        try {
            val (baseTitle, _) = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.decomposeTitle(title)
            val cleanTitle = if (baseTitle.isNotBlank()) baseTitle else title
            val langHint = if (targetLanguage.isNotBlank() && targetLanguage != "english") {
                targetLanguage.replaceFirstChar { it.uppercase() }
            } else ""

            val searchQueries = mutableListOf<String>()
            if (movieHint.isNotBlank()) {
                searchQueries.add("$cleanTitle $movieHint")
            }
            val artistTokens = artist.split(",", "&", "/", "feat.", "ft.").map { it.trim() }.filter { it.isNotBlank() }
            for (a in artistTokens.take(2)) {
                searchQueries.add("$cleanTitle $a")
            }
            if (artist.isNotBlank() && !searchQueries.contains("$cleanTitle $artist")) {
                searchQueries.add("$cleanTitle $artist")
            }
            if (langHint.isNotBlank()) {
                searchQueries.add("$cleanTitle $langHint")
            }
            searchQueries.add(cleanTitle)

            var bestCover: String? = null
            var bestScore = Int.MIN_VALUE
            val queryNorm = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.normalizePhonetics(cleanTitle)

            for (q in searchQueries) {
                val encoded = URLEncoder.encode(q, "UTF-8")
                val urlStr = "https://itunes.apple.com/search?term=$encoded&entity=song&country=IN&limit=10"
                val req = okhttp3.Request.Builder()
                    .url(urlStr)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                    .build()
                // One failed or rate-limited query should not stop the remaining ones.
                val text = NetworkService.lookupClient.newCall(req).awaitSuccessBodyOrNull() ?: continue
                val root = runCatching { JSONObject(text) }.getOrNull() ?: continue
                val results = root.optJSONArray("results") ?: continue

                for (i in 0 until results.length()) {
                    val it = results.getJSONObject(i)
                    val trackName = unescape(it.optString("trackName", ""))
                    val collectionName = unescape(it.optString("collectionName", ""))
                    val rawArtwork = it.optString("artworkUrl100", "")

                    if (rawArtwork.isBlank()) continue

                    val trackNorm = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.normalizePhonetics(trackName)
                    val isPhoneticMatch = trackNorm.contains(queryNorm) || queryNorm.contains(trackNorm)
                    val jaro = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.jaroWinkler(queryNorm, trackNorm)
                    if (!isPhoneticMatch && jaro < 0.75) continue

                    val collectionType = it.optString("collectionType", "")
                    val trackCount = it.optInt("trackCount", 0)

                    var score = (jaro * 5000).toInt()

                    val isCompilation = collectionType.equals("Compilation", ignoreCase = true) || COMPILATION_REGEX.containsMatchIn(collectionName)
                    val isSingle = collectionType.equals("Single", ignoreCase = true) || 
                                   collectionName.contains("Single", ignoreCase = true) || 
                                   trackName.contains("Single", ignoreCase = true) || 
                                   trackCount in 1..2
                    if (isCompilation) {
                        score -= 60000
                    } else if (isSingle) {
                        score -= 80000 // STRICT ANTI-SINGLE: User specifically requested original movie album, never the specially made single!
                    } else {
                        score += 10000
                        if (collectionType.equals("Album", ignoreCase = true) && trackCount >= 3) {
                            score += 25000
                        }
                        if (collectionName.contains("Soundtrack", ignoreCase = true) || collectionName.contains("Original Motion Picture", ignoreCase = true) || collectionName.contains("Original Soundtrack", ignoreCase = true)) {
                            score += 35000
                        }
                    }

                    // Prefer vocal original over remixes, lofi, trap, covers, instrumental/karaoke versions
                    if (trackName.contains("Cover", ignoreCase = true) ||
                        trackName.contains("Tribute", ignoreCase = true) ||
                        trackName.contains("Trap", ignoreCase = true) ||
                        trackName.contains("Remix", ignoreCase = true) ||
                        trackName.contains("Lofi", ignoreCase = true) ||
                        trackName.contains("Instrumental", ignoreCase = true) ||
                        trackName.contains("Karaoke", ignoreCase = true) ||
                        trackName.contains("Rendition", ignoreCase = true)
                    ) {
                        score -= 40000
                    }

                    // Candidate Artist Verification
                    val candidateArtist = unescape(it.optString("artistName", ""))
                    if (artist.isNotBlank() && candidateArtist.isNotBlank()) {
                        val candNorm = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.normalizePhonetics(candidateArtist)
                        val primNorm = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.normalizePhonetics(artist)
                        val artistSim = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.jaroWinkler(primNorm, candNorm)
                        val artistContains = candNorm.contains(primNorm) || primNorm.contains(candNorm)
                        if (!artistContains && artistSim < 0.60) {
                            score -= 50000
                        } else if (artistContains || artistSim >= 0.85) {
                            score += 15000
                        }
                    }

                    // Language Affinity Guard
                    if (targetLanguage.isNotBlank() && targetLanguage != "english") {
                        val textCombined = "$trackName $collectionName".lowercase()
                        val otherLangs = listOf("telugu", "hindi", "kannada", "malayalam", "tamil", "punjabi", "bengali")
                            .filter { it != targetLanguage.lowercase() }
                        for (other in otherLangs) {
                            if (textCombined.contains("($other)") || 
                                textCombined.contains("[$other]") || 
                                textCombined.contains("- $other") || 
                                textCombined.contains("from \"$other\"")
                            ) {
                                score -= 30000
                            }
                        }
                        if (textCombined.contains("($targetLanguage)") || 
                            textCombined.contains("[$targetLanguage]") || 
                            textCombined.contains("- $targetLanguage")
                        ) {
                            score += 15000
                        }
                    }

                    // Authentic Movie Album Alignment Check (e.g. From "Yaaradi Nee Mohini" or movieHint "3")
                    val movieFromTrack = FROM_IN_TRACK_REGEX.find(trackName)?.groupValues?.get(1)?.trim()
                    val targetMovie = if (movieHint.isNotBlank()) movieHint else movieFromTrack
                    if (!targetMovie.isNullOrBlank()) {
                        if (collectionName.contains(targetMovie, ignoreCase = true)) {
                            score += 35000 // Verified Authentic Theatrical Movie Album
                        } else {
                            score -= 30000 // Repackaged into compilation/playlist
                        }
                    }

                    if (score > bestScore) {
                        bestScore = score
                        bestCover = rawArtwork.replace("100x100bb.jpg", "1000x1000bb.jpg")
                    }
                }
            }

            if (bestCover != null && bestScore > 0) return Pair(bestCover, bestScore)
        } catch (e: Exception) { e.logIgnored("OfficialArtworkService") }
        return null
    }

    private suspend fun fetchJioSaavnMovieAlbumCover(movieName: String, targetLanguage: String): String? {
        try {
            val langHint = if (targetLanguage.isNotBlank() && targetLanguage != "english") {
                targetLanguage.replaceFirstChar { it.uppercase() }
            } else ""
            val queryText = if (langHint.isNotBlank()) "$movieName $langHint" else movieName
            val encoded = URLEncoder.encode(queryText, "UTF-8")
            val urlStr = "https://www.jiosaavn.com/api.php?__call=search.getAlbumResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&q=$encoded&n=5&p=1"
            val req = okhttp3.Request.Builder()
                .url(urlStr)
                .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                .header("Referer", "https://www.jiosaavn.com/")
                .build()
            val text = NetworkService.lookupClient.newCall(req).awaitString()

            val root = JSONObject(text)
            val results = root.optJSONArray("results")
            if (results != null && results.length() > 0) {
                for (i in 0 until results.length()) {
                    val alb = results.getJSONObject(i)
                    val albTitle = unescape(alb.optString("title", ""))
                    val albImage = alb.optString("image", "")
                    val isCompilation = COMPILATION_REGEX.containsMatchIn(albTitle)
                    val isSingle = albTitle.contains("single", ignoreCase = true) || alb.optString("type", "").equals("single", ignoreCase = true)
                    val isEditorial = albImage.contains("/editorial/") || albImage.contains("/playlist/") || albImage.contains("default")

                    // Language check on album title
                    val albLower = albTitle.lowercase()
                    val otherLangs = listOf("telugu", "hindi", "kannada", "malayalam", "tamil", "punjabi")
                        .filter { it != targetLanguage.lowercase() }
                    val isOtherLang = if (targetLanguage.isNotBlank() && targetLanguage != "english") {
                        otherLangs.any { albLower.contains("($it)") || albLower.contains("[$it]") }
                    } else false

                    if (albImage.isNotBlank() && !isCompilation && !isSingle && !isEditorial && !isOtherLang) {
                        return toHighResCover(albImage)
                    }
                }
                val firstImg = results.getJSONObject(0).optString("image")
                if (firstImg.isNotBlank() && !firstImg.contains("/editorial/")) return toHighResCover(firstImg)
            }
        } catch (e: Exception) { e.logIgnored("OfficialArtworkService") }
        return null
    }

    private suspend fun fetchJioSaavnSongOfficialCover(
        title: String,
        artist: String,
        movieHint: String,
        targetLanguage: String
    ): Pair<String, Int>? {
        try {
            val langHint = if (targetLanguage.isNotBlank() && targetLanguage != "english") {
                targetLanguage.replaceFirstChar { it.uppercase() }
            } else ""
            val searchQueries = mutableListOf<String>()
            if (movieHint.isNotBlank()) {
                searchQueries.add("$title $movieHint")
            }
            val artistTokens = artist.split(",", "&", "/", "feat.", "ft.").map { it.trim() }.filter { it.isNotBlank() }
            for (a in artistTokens.take(2)) {
                searchQueries.add("$title $a")
            }
            if (artist.isNotBlank() && !searchQueries.contains("$title $artist")) {
                searchQueries.add("$title $artist")
            }
            if (langHint.isNotBlank()) {
                searchQueries.add("$title $langHint")
            }
            searchQueries.add(title)

            var bestCover: String? = null
            var bestScore = Int.MIN_VALUE
            val queryNorm = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.normalizePhonetics(title)

            for (q in searchQueries) {
                val encoded = URLEncoder.encode(q, "UTF-8")
                val urlStr = "https://www.jiosaavn.com/api.php?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&q=$encoded&n=12&p=1"
                val req = okhttp3.Request.Builder()
                    .url(urlStr)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                    .header("Referer", "https://www.jiosaavn.com/")
                    .build()
                val text = NetworkService.lookupClient.newCall(req).awaitString()

                val root = JSONObject(text)
                val results = root.optJSONArray("results") ?: continue

                for (i in 0 until results.length()) {
                    val it = results.getJSONObject(i)
                    val resTitle = unescape(it.optString("title", ""))
                    val more = it.optJSONObject("more_info") ?: JSONObject()
                    val alb = unescape(more.optString("album", ""))
                    val img = it.optString("image", "")
                    val isEditorial = img.contains("/editorial/") || img.contains("/playlist/") || img.contains("default")

                    if (img.isBlank() || isEditorial) continue

                    val resNorm = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.normalizePhonetics(resTitle)
                    val isPhoneticMatch = resNorm.contains(queryNorm) || queryNorm.contains(resNorm)
                    val jaro = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.jaroWinkler(queryNorm, resNorm)
                    if (!isPhoneticMatch && jaro < 0.75) continue

                    var score = (jaro * 5000).toInt()

                    // Candidate Artist Verification
                    val candidateSingers = unescape(more.optString("singers", ""))
                    val candidateMusic = unescape(more.optString("music", ""))
                    val artistMap = more.optJSONObject("artistMap")
                    val primaryArr = artistMap?.optJSONArray("primary_artists")
                    val candidatePrimary = if (primaryArr != null && primaryArr.length() > 0) {
                        (0 until primaryArr.length()).joinToString(", ") { unescape(primaryArr.getJSONObject(it).optString("name")) }
                    } else ""
                    val candidateCombinedArtists = "$candidateSingers $candidateMusic $candidatePrimary".lowercase()

                    if (artist.isNotBlank() && candidateCombinedArtists.isNotBlank()) {
                        val primNorm = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.normalizePhonetics(artist)
                        val candNorm = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.normalizePhonetics(candidateCombinedArtists)
                        val artistSim = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.jaroWinkler(primNorm, candNorm)
                        val artistContains = candNorm.contains(primNorm) || primNorm.contains(candNorm)
                        if (!artistContains && artistSim < 0.60) {
                            score -= 50000
                        } else if (artistContains || artistSim >= 0.85) {
                            score += 15000
                        }
                    }

                    // Authentic Movie Album Alignment Check (e.g. From "Yaaradi Nee Mohini" or movieHint "3")
                    val movieFromTrack = FROM_IN_TRACK_REGEX.find(resTitle)?.groupValues?.get(1)?.trim()
                    val targetMovie = if (movieHint.isNotBlank()) movieHint else movieFromTrack
                    if (!targetMovie.isNullOrBlank()) {
                        if (alb.contains(targetMovie, ignoreCase = true)) {
                            score += 35000 // Verified Authentic Theatrical Movie Album
                        } else {
                            score -= 30000 // Repackaged into compilation/playlist
                        }
                    }

                    val albumType = more.optString("album_type", "").ifBlank { more.optString("type", "") }
                    val isCompilation = albumType.equals("compilation", ignoreCase = true) || COMPILATION_REGEX.containsMatchIn(alb)
                    val isSingle = albumType.equals("single", ignoreCase = true) || 
                                   alb.contains("single", ignoreCase = true) || 
                                   resTitle.contains("single", ignoreCase = true)
                    if (isCompilation) {
                        score -= 60000 // Heavy rejection for compilation albums
                    } else if (isSingle) {
                        score -= 80000 // STRICT ANTI-SINGLE: Reject specially made single covers
                    } else {
                        score += 10000
                        if (albumType.equals("album", ignoreCase = true)) {
                            score += 25000
                        }
                        if (alb.contains("Soundtrack", ignoreCase = true) || alb.contains("Original Motion Picture", ignoreCase = true) || alb.contains("Original Soundtrack", ignoreCase = true)) {
                            score += 35000
                        }
                    }

                    // Prefer vocal original over remixes, lofi, trap, covers, instrumental/karaoke versions
                    if (resTitle.contains("Cover", ignoreCase = true) ||
                        resTitle.contains("Tribute", ignoreCase = true) ||
                        resTitle.contains("Trap", ignoreCase = true) ||
                        resTitle.contains("Remix", ignoreCase = true) ||
                        resTitle.contains("Lofi", ignoreCase = true) ||
                        resTitle.contains("Instrumental", ignoreCase = true) ||
                        resTitle.contains("Karaoke", ignoreCase = true) ||
                        resTitle.contains("Rendition", ignoreCase = true)
                    ) {
                        score -= 40000
                    }

                    // Language Affinity Guard
                    if (targetLanguage.isNotBlank() && targetLanguage != "english") {
                        val textCombined = "$resTitle $alb".lowercase()
                        val otherLangs = listOf("telugu", "hindi", "kannada", "malayalam", "tamil", "punjabi", "bengali")
                            .filter { it != targetLanguage.lowercase() }
                        for (other in otherLangs) {
                            if (textCombined.contains("($other)") || 
                                textCombined.contains("[$other]") || 
                                textCombined.contains("- $other")
                            ) {
                                score -= 30000
                            }
                        }
                        if (textCombined.contains("($targetLanguage)") || 
                            textCombined.contains("[$targetLanguage]") || 
                            textCombined.contains("- $targetLanguage")
                        ) {
                            score += 15000
                        }
                    }

                    if (score > bestScore) {
                        bestScore = score
                        bestCover = img
                    }
                }
            }

            if (bestCover != null && bestScore > 0) return Pair(toHighResCover(bestCover), bestScore)
        } catch (e: Exception) { e.logIgnored("OfficialArtworkService") }
        return null
    }

    /**
     * Fetches all high-resolution candidate theatrical movie posters from official catalogs
     * for interactive user selection.
     */
    suspend fun fetchCandidatePosters(song: Song): List<String> = withContext(Dispatchers.IO) {
        val candidates = linkedSetOf<String>()
        if (song.artworkUrl.isNotBlank()) candidates.add(song.artworkUrl)
        getCachedPoster(song)?.let { if (it.isNotBlank()) candidates.add(it) }

        // For YouTube songs, also include official YouTube maxres/hq thumbnails
        if (song.id.startsWith("yt_")) {
            val ytId = song.id.removePrefix("yt_")
            candidates.add("https://i.ytimg.com/vi/$ytId/maxresdefault.jpg")
            candidates.add("https://i.ytimg.com/vi/$ytId/hqdefault.jpg")
        }

        val (baseTitle, fullClean) = com.shyan.dreamin.data.recommendation.IntelliMatchEngine.decomposeTitle(song.displayTitle)
        val cleanTitle = if (baseTitle.isNotBlank()) baseTitle else fullClean
        val primaryArtist = song.artist.split(",", "&", "/", "feat.", "ft.").firstOrNull()?.trim() ?: ""

        val queries = mutableListOf<String>()

        // Check for film / movie prefix or suffix: e.g. (From "Rathnam") or [From "Pushpa"]
        val rawSearchText = "${song.title} ${song.displayTitle}"
        val movieMatch = FROM_IN_PARENS_REGEX.find(rawSearchText)
        val movieName = movieMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()

        if (movieName.isNotBlank()) {
            if (primaryArtist.isNotBlank()) queries.add("$movieName $primaryArtist")
            queries.add(movieName)
        }

        if (song.album.isNotBlank() && !song.album.equals("YouTube", ignoreCase = true)) {
            if (primaryArtist.isNotBlank()) queries.add("${song.album} $primaryArtist")
            queries.add(song.album)
        }

        if (primaryArtist.isNotBlank()) queries.add("$cleanTitle $primaryArtist")
        queries.add(cleanTitle)

        // 1. Fetch Apple Music Candidates
        for (q in queries.distinct()) {
            try {
                val encoded = URLEncoder.encode(q, "UTF-8")
                val urlStr = "https://itunes.apple.com/search?term=$encoded&entity=song&limit=8"
                val req = okhttp3.Request.Builder()
                    .url(urlStr)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                    .build()
                // One failed or rate-limited query should not stop the remaining ones.
                val text = NetworkService.lookupClient.newCall(req).awaitSuccessBodyOrNull() ?: continue
                val root = runCatching { JSONObject(text) }.getOrNull() ?: continue
                val results = root.optJSONArray("results") ?: continue
                for (i in 0 until results.length()) {
                    val it = results.getJSONObject(i)
                    val rawArtwork = it.optString("artworkUrl100", "")
                    val collectionType = it.optString("collectionType", "")
                    if (rawArtwork.isNotBlank() && !collectionType.equals("Compilation", ignoreCase = true)) {
                        candidates.add(rawArtwork.replace("100x100bb.jpg", "1000x1000bb.jpg"))
                    }
                }
            } catch (e: Exception) { e.logIgnored("OfficialArtworkService") }
        }

        // 2. Fetch JioSaavn Candidates
        for (q in queries.distinct()) {
            try {
                val encoded = URLEncoder.encode(q, "UTF-8")
                val urlStr = "https://www.jiosaavn.com/api.php?__call=search.getResults&_format=json&_marker=0&api_version=4&ctx=web6dot0&q=$encoded&n=8&p=1"
                val req = okhttp3.Request.Builder()
                    .url(urlStr)
                    .header("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                    .header("Referer", "https://www.jiosaavn.com/")
                    .build()
                // One failed or rate-limited query should not stop the remaining ones.
                val text = NetworkService.lookupClient.newCall(req).awaitSuccessBodyOrNull() ?: continue
                val root = runCatching { JSONObject(text) }.getOrNull() ?: continue
                val results = root.optJSONArray("results") ?: continue
                for (i in 0 until results.length()) {
                    val it = results.getJSONObject(i)
                    val img = it.optString("image", "")
                    if (img.isNotBlank() && !img.contains("/editorial/") && !img.contains("/playlist/")) {
                        candidates.add(toHighResCover(img))
                    }
                }
            } catch (e: Exception) { e.logIgnored("OfficialArtworkService") }
        }

        candidates.toList().take(12)
    }

    private fun toHighResCover(rawUrl: String): String {
        val highRes = rawUrl
            .replace(SAAVN_SIZE_REGEX, "_500x500.")
            .replace("150x150", "500x500")
            .replace("50x50", "500x500")
        return if (highRes.startsWith("http://")) "https://" + highRes.substring(7) else highRes
    }
}
