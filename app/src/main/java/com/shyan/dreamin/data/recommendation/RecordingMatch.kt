package com.shyan.dreamin.data.recommendation

import com.shyan.dreamin.data.model.Song
import java.text.Normalizer
import kotlin.math.abs

/** A song someone asks for by name. [film] is the film its title names, or blank. */
data class WantedRecording(val title: String, val artist: String, val durationMs: Long, val language: String, val film: String)

/**
 * Finds the recording that is meant among songs of the same name. The same Tamil song is on its film's
 * album, on many collections, in a male and a female version and in the film's Telugu dub, and any
 * well-known song has covers of the same length. The name, the singers and the length tell them apart.
 */
object RecordingMatch {

    /** Without what Spotify lists put behind a name: a remaster's year, or "Language:Tamil; Film:Theri". */
    fun wanted(title: String, artist: String, durationMs: Long, language: String): WantedRecording = WantedRecording(
        title = LABELS.replace(REMASTER.replace(title, "").trim(), "").trim().ifBlank { title },
        artist = artist,
        durationMs = durationMs,
        language = language.lowercase().trim(),
        film = film(title)
    )

    /**
     * The best stand-in for [wanted], or null. A song in another language than the playlist's is left
     * out unless [anyLanguage], since it is often the dub, and one that is clearly longer or shorter
     * unless [anyCut], since a film song's other cut is better than none.
     */
    fun pick(wanted: WantedRecording, candidates: List<Song>, anyLanguage: Boolean = false, anyCut: Boolean = false): Song? = candidates
        .filter { (anyLanguage || !isOtherLanguage(wanted, it)) && isRecording(wanted, it, if (anyCut) otherCutMs(wanted) else CLOSE_CUT_MS) }
        .maxWithOrNull(
            compareBy<Song> { !isOtherLanguage(wanted, it) }
                .thenBy { isSameLength(wanted, it) }
                .thenBy { !isOtherFilm(wanted, it) }
                .thenBy { IntelliMatchEngine.evaluateCandidate(wanted.title, wanted.artist, wanted.durationMs, it, wanted.language).score }
        )

    /** False when [saved], found earlier under the same name and artist, is another version or cut of it. */
    fun canStandIn(wanted: WantedRecording, savedTitle: String, savedDurationMs: Long): Boolean {
        val saved = Song(id = "", title = savedTitle, artist = "", duration = savedDurationMs)
        return isSameVersion(wanted, saved) && gapMs(wanted, saved).let { it == null || it <= otherCutMs(wanted) }
    }

    private fun isRecording(wanted: WantedRecording, song: Song, longestGapMs: Long): Boolean {
        val gap = gapMs(wanted, song)
        val isSameLength = isSameLength(wanted, song)
        if (!isSameVersion(wanted, song) || (gap != null && gap > longestGapMs)) return false
        return when (isArtistShared(wanted.artist, song.artist)) {
            true -> (isSameTitle(wanted.title, song.title, isSameLength, SAME_LENGTH_SIMILARITY) || isLongerName(wanted.title, song.title, gap)) && (isSameLength || !isOtherFilm(wanted, song))
            // A name in Tamil or another script can't be compared, and then the length has to be the same.
            null -> isSameTitle(wanted.title, song.title, isSameLength, SIMILARITY) && (isSameLength || gap == null)
            // Indian film songs are credited to the composer here and to the singers there. Other songs
            // are not, and theirs have covers of exactly the same length.
            false -> isSameLength && wanted.language in FILM_LANGUAGES && song.language.lowercase() == wanted.language &&
                isSameTitle(wanted.title, song.title, true, SIMILARITY)
        }
    }

    private fun isSameVersion(wanted: WantedRecording, song: Song): Boolean {
        if (CatalogMatch.versionWords(wanted.title) != CatalogMatch.versionWords(song.title)) return false
        if (NOT_THE_SINGER.containsMatchIn(song.album) && !NOT_THE_SINGER.containsMatchIn(wanted.title)) return false
        val wantedTake = takes(wanted.title)
        val take = takes(song.title)
        if (wantedTake == take) return true
        val isOpposite = OPPOSITES.any { words -> (wantedTake intersect words).let { it.isNotEmpty() && (take intersect words).isNotEmpty() && it != (take intersect words) } }
        // One says more than the other about which take it is. The length then tells whether it's the same one.
        return !isOpposite && isSameLength(wanted, song)
    }

    private fun takes(title: String): Set<String> =
        TAKES.findAll(FROM_FILM.replace(title, "")).map { it.groupValues[1].lowercase() }.toSet()

    private fun isOtherLanguage(wanted: WantedRecording, song: Song): Boolean {
        val language = CatalogMatch.languageTag(song.title) ?: song.language.lowercase().trim()
        return wanted.language in FILM_LANGUAGES && language in FILM_LANGUAGES && language != (CatalogMatch.languageTag(wanted.title) ?: wanted.language)
    }

    /** Both name their film, and it isn't the same one. */
    private fun isOtherFilm(wanted: WantedRecording, song: Song): Boolean {
        val film = film(song.title).ifBlank { FILM_ALBUM.replace(song.album, "") }
        val a = IntelliMatchEngine.normalizePhonetics(wanted.film)
        val b = IntelliMatchEngine.normalizePhonetics(film)
        return a.isNotEmpty() && b.isNotEmpty() && !a.startsWith(b) && !b.startsWith(a) && IntelliMatchEngine.jaroWinkler(a, b) < SIMILARITY
    }

    private fun film(title: String): String = FROM_FILM.find(title)?.groupValues?.drop(1)?.firstOrNull { it.isNotBlank() }?.trim().orEmpty()

    private fun isSameTitle(a: String, b: String, isSameLength: Boolean, similarity: Double): Boolean {
        val numberA = IntelliMatchEngine.decomposeTitle(a).first.filter { it.isDigit() }
        val numberB = IntelliMatchEngine.decomposeTitle(b).first.filter { it.isDigit() }
        if (numberA != numberB && (!isSameLength || (numberA.isNotEmpty() && numberB.isNotEmpty()))) return false
        val keysA = titleKeys(a)
        val keysB = titleKeys(b)
        if (keysA.isEmpty() || keysB.isEmpty()) return isSameLength
        return keysA.any { x ->
            keysB.any { y ->
                x == y || IntelliMatchEngine.jaroWinkler(x, y) >= (if (isSameLength) similarity else SIMILARITY) ||
                    (isSameLength && minOf(x.length, y.length) >= SHORTEST_START && (x.startsWith(y) || y.startsWith(x)))
            }
        }
    }

    /** "Valaiyosai" and "Valaiyosai Kalakala": one name goes on where the other stops, at nearly the same length. */
    private fun isLongerName(a: String, b: String, gapMs: Long?): Boolean = gapMs != null && gapMs <= CLOSE_CUT_MS &&
        titleKeys(a).any { x -> titleKeys(b).any { y -> minOf(x.length, y.length) >= LONG_START && (x.startsWith(y) || y.startsWith(x)) } }

    private fun titleKeys(title: String): Set<String> {
        val (base, full) = IntelliMatchEngine.decomposeTitle(title)
        return setOf(base, full).map { IntelliMatchEngine.normalizePhonetics(it) }.filter { it.isNotBlank() }.toSet()
    }

    /** Null when one of them can't be compared. */
    private fun isArtistShared(a: String, b: String): Boolean? {
        val left = artistKeys(a)
        val right = artistKeys(b)
        if (left.isEmpty() || right.isEmpty()) return null
        return left.any { x ->
            right.any { y ->
                x == y || IntelliMatchEngine.jaroWinkler(x, y) >= SIMILARITY ||
                    (minOf(x.length, y.length) >= SHORTEST_NAME && (x.startsWith(y) || y.startsWith(x)))
            }
        }
    }

    private fun artistKeys(artist: String): Set<String> = Normalizer.normalize(artist.lowercase(), Normalizer.Form.NFD)
        .replace(ACCENTS, "")
        .split(",", "&", "feat.", "ft.", "/", ";", " x ", " and ", "•")
        .map { IntelliMatchEngine.normalizePhonetics(it) }
        .filter { it.length >= 2 && it != UNKNOWN_ARTIST }
        .toSet()

    /** A film song's other cut is up to a quarter longer or shorter. More than that is another piece. */
    private fun otherCutMs(wanted: WantedRecording): Long = minOf(OTHER_CUT_MS, wanted.durationMs / 4)

    private fun gapMs(wanted: WantedRecording, song: Song): Long? =
        if (wanted.durationMs <= 0L || song.duration <= 0L) null else abs(wanted.durationMs - song.duration)

    private fun isSameLength(wanted: WantedRecording, song: Song): Boolean = gapMs(wanted, song).let { it != null && it <= SAME_LENGTH_MS }

    private const val SIMILARITY = 0.92
    private const val SAME_LENGTH_SIMILARITY = 0.84
    private const val SHORTEST_START = 6
    private const val LONG_START = 8
    private const val SHORTEST_NAME = 5
    private const val SAME_LENGTH_MS = 3_000L
    private const val CLOSE_CUT_MS = 10_000L
    private const val OTHER_CUT_MS = 75_000L
    private val UNKNOWN_ARTIST = IntelliMatchEngine.normalizePhonetics("Unknown Artist")
    private val FILM_LANGUAGES = setOf("tamil", "telugu", "hindi", "malayalam", "kannada", "punjabi", "bengali", "marathi", "bhojpuri")
    private val ACCENTS = Regex("\\p{Mn}+")
    private val REMASTER = Regex("""(?i)\s*(?:[-–(\[]\s*)(?:\d{4}\s+)?(?:digital(?:ly)?\s+)?remaster(?:ed)?(?:\s+\d{4})?(?:\s+version)?\s*[)\]]?\s*$""")
    private val LABELS = Regex("""(?i)\s*[-–|(\[]?\s*language\s*:.*$""")
    private val FROM_FILM = Regex("""(?i)\bfrom\s*["“”']+([^"“”]+?)["“”']+|\bfilm\s*:\s*([^;)\]]+)""")
    private val FILM_ALBUM = Regex("""(?i)[(\[].*$|\s+-\s+.*$""")
    private val NOT_THE_SINGER = Regex("""(?i)\b(karaoke|instrumentals?|tribute|cover versions?)\b""")
    private val OPPOSITES = listOf(setOf("male", "female", "duet", "solo"), setOf("happy", "sad"), setOf("slow", "fast"))
    private val TAKES = Regex("""(?i)[-–(\[][^-–(\[]*?\b(female|male|duet|solo|sad|happy|slow|fast|extended|western|version|mix|edit)\b""")
}
