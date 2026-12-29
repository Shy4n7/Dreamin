package com.shyan.dreamin.data.search

import com.shyan.dreamin.data.model.Song
import kotlin.math.abs
import kotlin.math.log10

/** One row of a YouTube or YouTube Music search. [isSong] is true for a catalog song, not an upload. */
data class VideoHit(
    val id: String,
    val title: String,
    val artist: String,
    val isSong: Boolean = false,
    val artworkUrl: String = "",
    val durationMs: Long = 0L
)

/** One entry of the open lyrics library. */
data class LyricsEntry(
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val lyrics: String
)

/**
 * Works out which song a typed line of lyrics comes from.
 *
 * Video searches find the right song for most lines, but among covers, status clips and movie names.
 * So the video titles only suggest names ([names]), and a song counts only when the typed line is
 * really inside its lyrics and its title is among those videos ([best]).
 */
object LyricLineMatch {

    /** A name that might be the song's title, with the evidence for it. */
    data class Name(val key: String, val text: String, val weight: Double)

    /**
     * A song whose lyrics hold the line. [fit] is 0 to 1, [evidence] says how many videos carry its
     * title. [keys] has more than one name when the entry reads "Song - Movie" and either could be it.
     * [credit] says how many videos name its artist or film too, which a cover does not have.
     */
    data class Found(val title: String, val keys: Set<String>, val entry: LyricsEntry, val fit: Double, val evidence: Double, val credit: Double) {
        /** Sure enough that looking up more names would not change the answer. */
        val isCertain: Boolean get() = fit >= 0.95 && evidence >= 1.2 && credit >= 1.0
        internal val score: Double get() = fit * 2 + evidence + credit.coerceAtMost(3.0) * 0.5
    }

    private const val MIN_WORDS = 3
    private const val HITS_USED = 8
    const val MAX_NAMES = 8

    // Words that uploaders add around a song's name. Leave out any that a title can hold, like "in" or "new".
    private val FILLER = Regex(
        """(?i)\b(official|lyrics?|lyrical|video|full|songs?|audio|hd|uhd|4k|8k|1080p|music|movie|tamil|telugu|hindi|malayalam|""" +
            """kannada|english|status|whatsapp|remastered|cover|version|slowed|reverb|title|track|feat|ft|high quality|karaoke)\b"""
    )
    private val GENERIC = Regex(
        """(?i)\b(evergreen|hits?|jukebox|remix|bgm|lofi|lo-fi|mashup|performance|dubbed|promo|episode|trailer|teaser|superhit|""" +
            """trending|ringtone|unplugged|sad|mix|story|edit|eng|rom|instrumental|reaction|dance|use headphones|vol|volume|short film)\b"""
    )
    private val HASHTAG = Regex("""#\S+""")
    private val TITLE_PARTS = Regex("""[|/()\[\]"“”:•~‘]+|\s[-–—]\s|\s-|-\s|’(?!\p{L})""")
    private val AFTER_TITLE = Regex("""(?i)[(\[]|\s[-–|]\s*(?:from|feat|ft)\b|\bfrom\s+["“]""")
    private val DASH = Regex("""\s[-–|]\s""")
    private val NOT_WORD = Regex("""[^\p{L}\p{M}\p{N}' ]+""")
    private val SPACES = Regex("""\s+""")

    /** Words of someone who wants many songs, as in "sid sriram hits" or "new tamil songs". */
    private val ASKS_FOR_MANY = Regex(
        """(?i)\b(songs|hits|mix|playlist|jukebox|melody|melodies|collection|album|movie|bgm|tamil|telugu|hindi|malayalam|kannada|punjabi|(19|20)\d\d|\d0s)\b"""
    )

    fun asksForMany(query: String): Boolean = ASKS_FOR_MANY.containsMatchIn(query)

    /** Only a phrase can be a line of lyrics; shorter searches are titles and names. */
    fun couldBeLyrics(query: String): Boolean {
        val sounds = SoundKey.of(query).length
        // Telugu and Malayalam pack a whole line into two long words.
        return if (words(query).size >= MIN_WORDS) sounds >= MIN_LINE_SOUNDS else words(query).size == 2 && sounds >= 8
    }

    /**
     * Whether the normal search already explains the query: every word is in one result's title, album
     * or artist, as when someone types "shape of you ed sheeran". Then there is no lyric to look for.
     */
    fun isExplainedBy(query: String, results: List<Song>): Boolean {
        val typed = words(FILLER.replace(query, " ")).map(::wordKey).filter { it.length >= 2 }
        if (typed.isEmpty()) return true
        return results.take(HITS_USED).any { song ->
            val named = words("${song.title} ${song.album} ${song.artist}").map(::wordKey).toSet()
            typed.count { it in named } >= typed.size * EXPLAINED_SHARE
        }
    }

    /** The names to look lyrics up for, most likely first. */
    fun names(line: String, searches: List<List<VideoHit>>): List<Name> {
        val lineSounds = SoundKey.of(line)
        val byKey = LinkedHashMap<String, Name>()
        for (hits in searches) {
            hits.take(HITS_USED).forEachIndexed { index, hit ->
                titleParts(GENERIC.replace(hit.title, " ")).associateBy(::titleKey).forEach { (key, text) ->
                    if (key.isEmpty() || isTheLineItself(key, lineSounds)) return@forEach
                    val known = byKey[key]
                    // A name in English letters searches better than the same name in another script.
                    val shown = if (known == null || (known.text.any(SoundKey::isIndic) && text.none(SoundKey::isIndic))) text else known.text
                    byKey[key] = Name(key, shown, (known?.weight ?: 0.0) + weight(index, hit))
                }
            }
        }
        return byKey.values.sortedByDescending { it.weight }.take(MAX_NAMES)
    }

    /** The song in [entries] whose lyrics hold [line] and whose title the videos back up, or null when unsure. */
    fun best(line: String, searches: List<List<VideoHit>>, entries: List<LyricsEntry>): Found? {
        val lineSounds = SoundKey.of(line)
        if (lineSounds.length < MIN_LINE_SOUNDS) return null
        val evidenceByKey = HashMap<String, Double>()
        // Videos name the film as well as the song, so a title that is also the film's says half as much.
        val films = entries.mapNotNullTo(HashSet()) { entry ->
            titleKey(entry.album.split(AFTER_TITLE, limit = 2).first()).takeIf { film -> mainTitles(entry.title).none { it.second == film } }
        }
        return entries.mapNotNull { entry ->
            val names = songNames(entry).associate { (text, key) ->
                key to (text to evidenceByKey.getOrPut(key) {
                    evidence(key, lineSounds, searches) * if (key in films) 0.5 else 1.0
                })
            }.filterValues { it.second >= MIN_EVIDENCE }
            val (title, evidence) = names.values.maxByOrNull { it.second } ?: return@mapNotNull null
            Found(title, names.keys, entry, SoundKey.fit(lineSounds, SoundKey.of(entry.lyrics)), evidence, credit(entry, names.keys, searches))
                .takeIf { isSure(it, lineSounds.length) }
        }.maxByOrNull { it.score }
    }

    /**
     * The song to play for [found]: same title, and the recording whose album, artist and length fit
     * the videos and the lyrics entry best. Several films can have a song with the same name.
     */
    fun pickSong(found: Found, searches: List<List<VideoHit>>, candidates: List<Song>): Song? =
        candidates
            .filter { song -> mainTitles(song.title).any { it.second in found.keys } && !GENERIC.containsMatchIn(song.title) }
            .map { song ->
                val album = titleKey(song.album.split(AFTER_TITLE, limit = 2).first())
                val movie = FROM_MOVIE.find(song.title)?.let { titleKey(it.groupValues[1]) } ?: album
                fun backed(name: String) = if (name.isEmpty() || name in found.keys) 0.0 else evidence(name, "", searches)
                // How much the videos talk about each artist: a cover's singer is in one title, the real one in most.
                val artists = song.artist.split(',', '&').map { titleKey(it) }.filter { it.isNotEmpty() }.map { artist ->
                    nameWeight(artist, found.keys, searches).coerceAtMost(3.0) + if (contains(artist, found.entry.artist)) 0.5 else 0.0
                }.sortedDescending().take(2).sum()
                val gapMs = abs(song.duration - found.entry.durationMs)
                val hasSameLength = song.duration > 0 && found.entry.durationMs > 0 && gapMs <= SAME_LENGTH_MS
                val fromMovie = backed(movie)
                var score = fromMovie * 2 + artists * 0.75 + log10(song.playCount.coerceAtLeast(1L).toDouble()) * 0.1
                if (backed(album) > 0) score += 0.5
                // The same title alone is often another song altogether. An upload was found by the line itself.
                if (fromMovie == 0.0 && artists == 0.0 && song.album != UPLOAD) return@map song to -1.0
                if (hasSameLength) score += 1.0
                val dub = DUBBED.find(song.title)?.groupValues?.get(1)
                if (dub != null && dub.lowercase() !in "${found.entry.title} ${found.entry.album}".lowercase()) score -= 1.0
                if (REMAKE.containsMatchIn("${song.title} ${song.artist} ${song.album}")) score -= 2.0
                if (!song.id.startsWith("yt_")) score += 0.5
                if (song.album == UPLOAD) score -= 1.0
                song to score.coerceAtLeast(0.0)
            }
            .filter { it.second >= 0.0 }
            .maxByOrNull { it.second }?.first

    /** Album name of a plain YouTube upload, as the rest of the app writes it. */
    const val UPLOAD = "YouTube"

    /** What to look the recording up by: the title with the artist and with the film, whichever the videos know too. */
    fun recordingQueries(found: Found, searches: List<List<VideoHit>>): List<String> =
        listOf(found.entry.artist, found.entry.album.split(AFTER_TITLE, limit = 2).first().trim())
            .filter { nameWeight(titleKey(it), found.keys, searches) > 0 }
            .map { "${found.title} $it" }

    private fun credit(entry: LyricsEntry, keys: Set<String>, searches: List<List<VideoHit>>): Double =
        (entry.artist.split(',', '&') + entry.album.split(AFTER_TITLE, limit = 2).first())
            .maxOf { nameWeight(titleKey(it), keys, searches) }

    /** Like [evidence], for a name that may also stand in the artist line. */
    private fun nameWeight(key: String, songKeys: Set<String>, searches: List<List<VideoHit>>): Double =
        if (key.isEmpty() || key in songKeys) 0.0 else searches.sumOf { hits ->
            hits.take(HITS_USED).withIndex().sumOf { (index, hit) ->
                if (contains(key, "${hit.title} | ${hit.artist}")) weight(index, hit) else 0.0
            }
        }

    private val FROM_MOVIE = Regex("""(?i)from\s+["“”'‘’]*([^"“”'‘’)\]]+)""")
    private val DUBBED = Regex("""(?i)[(\[]\s*(tamil|telugu|hindi|malayalam|kannada)\s*[)\]]""")
    private val REMAKE = Regex("""(?i)\b(piano|karaoke|cover|covers|live|acoustic|slowed|reverb|sped up|8d|tribute|theme)\b""")

    private const val MIN_LINE_SOUNDS = 6
    private const val EXPLAINED_SHARE = 0.85
    private const val MIN_EVIDENCE = 0.3
    private const val SAME_LENGTH_MS = 4_000L

    // The looser the line fits, the more videos must carry the title. Measured on 69 lines in five languages.
    private fun isSure(found: Found, lineLength: Int): Boolean = when {
        found.fit >= 0.9 -> true
        found.fit >= 0.87 -> found.evidence >= 1.8
        found.fit >= 0.8 -> found.evidence >= 3.0 && found.credit >= 1.0
        found.fit >= 0.74 -> found.evidence >= 4.5 && found.credit >= 2.0 && lineLength >= 8
        else -> false
    }

    private fun evidence(key: String, lineSounds: String, searches: List<List<VideoHit>>): Double {
        val sum = searches.sumOf { hits ->
            hits.take(HITS_USED).withIndex().sumOf { (index, hit) -> if (contains(key, hit.title)) weight(index, hit) else 0.0 }
        }
        // Clips are often named after the line itself, so a title that is part of the line proves less.
        val isInLine = key.length >= 5 && !key.startsWith(VOWEL_MARK) && SoundKey.fit(key, lineSounds) > 0.8
        return if (isInLine) sum / 2 else sum
    }

    private fun weight(index: Int, hit: VideoHit): Double = (if (hit.isSong) 1.4 else 1.0) / (index + 1.5)

    private fun isTheLineItself(key: String, lineSounds: String): Boolean =
        abs(key.length - lineSounds.length) <= 3 && SoundKey.fit(lineSounds, key) > 0.7

    private fun titleParts(title: String): List<String> =
        HASHTAG.replace(title, " ").split(TITLE_PARTS)
            .map { part -> SPACES.replace(NOT_WORD.replace(FILLER.replace(part, " "), " "), " ").trim() }
            .filter { it.length > 2 && it.count { c -> c == ' ' } < 6 }

    /** The title without its "(From ...)" tag, or both halves of "Artist - Title", each with its key. */
    private fun mainTitles(title: String): List<Pair<String, String>> =
        title.split(AFTER_TITLE, limit = 2).first().split(DASH)
            .map { SPACES.replace(FILLER.replace(it, " "), " ").trim() }
            .map { it to titleKey(it) }
            .filter { it.second.isNotEmpty() }

    /** The names in the entry's title that can be the song's: "Song - Movie" and "Artist - Song" both occur. */
    private fun songNames(entry: LyricsEntry): List<Pair<String, String>> {
        val names = mainTitles(entry.title)
        if (names.size < 2) return names
        val album = titleKey(entry.album.split(AFTER_TITLE, limit = 2).first())
        return names.filter { (_, key) -> key != album && !contains(key, entry.artist) }.ifEmpty { names }
    }

    // Short titles keep their vowels; the mark keeps the two kinds of key apart.
    private const val VOWEL_MARK = "="
    private fun titleKey(text: String): String {
        val sounds = SoundKey.of(text)
        if (sounds.length >= 4) return sounds
        val spelled = SoundKey.withVowels(text)
        return if (spelled.length >= 3) VOWEL_MARK + spelled else ""
    }

    private fun words(text: String): List<String> = NOT_WORD.replace(text, " ").split(' ').filter { it.isNotBlank() }
    private fun wordKey(word: String): String =
        if (word.any(SoundKey::isIndic)) SoundKey.of(word) else SoundKey.withVowels(word)

    /** Whether whole words of [text], read one after another, sound like [key]. */
    private fun contains(key: String, text: String): Boolean {
        val keepVowels = key.startsWith(VOWEL_MARK)
        val wanted = key.removePrefix(VOWEL_MARK)
        val sounds = words(text).map { if (keepVowels) SoundKey.withVowels(it) else SoundKey.of(it) }.filter { it.isNotEmpty() }
        for (start in sounds.indices) {
            var joined = ""
            for (word in sounds.subList(start, minOf(start + 8, sounds.size))) {
                joined += if (joined.isNotEmpty() && joined.last() == word.first()) word.drop(1) else word
                if (joined == wanted) return true
                if (joined.length > wanted.length) break
            }
        }
        return false
    }
}
