package com.shyan.dreamin.data.search

import com.shyan.dreamin.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every song and line here is made up. */
class LyricLineMatchTest {

    private val line = "lanterns drift above the sleeping harbour"
    private val verse = "Nobody counts the hours\nGreen lanterns drift above the sleeping harbour\nAnd I walk home"

    private fun hit(title: String, artist: String = "Some Channel", isSong: Boolean = false) = VideoHit("id", title, artist, isSong)
    private fun entry(title: String, lyrics: String, artist: String = "Meera Vale", album: String = "Tidewater", durationMs: Long = 200_000L) =
        LyricsEntry(title, artist, album, durationMs, lyrics)

    private val searches = listOf(
        listOf(hit("Paper Moon Avenue", "Meera Vale", isSong = true), hit("Lanterns drift above the sleeping harbour | status")),
        listOf(hit("Paper Moon Avenue Video Song | Tidewater | Meera Vale"), hit("Tidewater - Paper Moon Avenue (Lyrics)"), hit("Harbour News"))
    )

    @Test
    fun `names come from the video titles, without filler or the line itself`() {
        val names = LyricLineMatch.names(line, searches).map { it.text }
        assertEquals("Paper Moon Avenue", names.first())
        assertTrue("Tidewater" in names)
        assertTrue(names.none { it.contains("lanterns", ignoreCase = true) || it.contains("lyrics", ignoreCase = true) })
    }

    @Test
    fun `the song whose lyrics hold the line is found, even misspelled`() {
        val entries = listOf(entry("Slow Train", "Something else entirely about a slow train"), entry("Paper Moon Avenue", verse))
        assertEquals("Paper Moon Avenue", LyricLineMatch.best(line, searches, entries)?.title)
        assertEquals("Paper Moon Avenue", LyricLineMatch.best("lantarns drft abov the sleepin harbor", searches, entries)?.title)
    }

    @Test
    fun `no song when the lyrics do not hold the line, or no video carries the title`() {
        assertNull(LyricLineMatch.best(line, searches, listOf(entry("Paper Moon Avenue", "Something else entirely"))))
        assertNull(LyricLineMatch.best(line, searches, listOf(entry("Unrelated Tune", verse))))
        assertNull(LyricLineMatch.best(line, emptyList(), emptyList()))
    }

    @Test
    fun `a single entry with a two part title does not fail`() {
        val found = LyricLineMatch.best(line, searches, listOf(entry("Paper Moon Avenue - Tidewater", verse)))
        assertEquals("Paper Moon Avenue", found?.title)
    }

    @Test
    fun `the recording from the right film wins over the same title elsewhere`() {
        val found = LyricLineMatch.best(line, searches, listOf(entry("Paper Moon Avenue", verse)))!!
        val original = Song("1", "Paper Moon Avenue", "Meera Vale", duration = 201_000L, playCount = 900L, album = "Tidewater")
        val other = Song("2", "Paper Moon Avenue", "Someone Else", duration = 150_000L, playCount = 90_000_000L, album = "Desert Road")
        val dub = original.copy(id = "3", title = "Paper Moon Avenue (Telugu)")
        val cover = original.copy(id = "4", title = "Paper Moon Avenue (Piano Version)")
        val upload = Song("yt_5", "Paper Moon Avenue (Lyrics)", "Some Channel", duration = 200_000L, album = LyricLineMatch.UPLOAD)
        assertEquals("1", LyricLineMatch.pickSong(found, searches, listOf(other, dub, cover, upload, original))?.id)
        assertEquals("yt_5", LyricLineMatch.pickSong(found, searches, listOf(upload))?.id)
        assertNull(LyricLineMatch.pickSong(found, searches, listOf(Song("6", "Slow Train", "Meera Vale"))))
    }

    @Test
    fun `short searches are never looked up as lyrics`() {
        assertFalse(LyricLineMatch.couldBeLyrics("anirudh"))
        assertFalse(LyricLineMatch.couldBeLyrics("leo songs"))
        assertTrue(LyricLineMatch.couldBeLyrics(line))
    }

    @Test
    fun `a search that names a found song is not a line of lyrics`() {
        val results = listOf(Song("1", "Paper Moon Avenue (From \"Tidewater\")", "Meera Vale", album = "Tidewater"))
        assertTrue(LyricLineMatch.isExplainedBy("paper moon avenue meera vale", results))
        assertTrue(LyricLineMatch.isExplainedBy("paper moon avenue video song", results))
        assertFalse(LyricLineMatch.isExplainedBy(line, results))
        assertFalse(LyricLineMatch.isExplainedBy(line, emptyList()))
    }

    @Test
    fun `someone who asks for many songs did not type a line`() {
        listOf("sid sriram hits", "new malayalam songs 2026", "90s tamil hits", "late night drive songs").forEach { assertTrue(it, LyricLineMatch.asksForMany(it)) }
        listOf("sing me to sleep tonight", "nee paartha vizhigal").forEach { assertFalse(it, LyricLineMatch.asksForMany(it)) }
    }
}
