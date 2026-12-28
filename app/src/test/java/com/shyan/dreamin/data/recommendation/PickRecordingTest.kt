package com.shyan.dreamin.data.recommendation

import com.shyan.dreamin.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PickRecordingTest {
    private fun song(id: String, title: String, artist: String, seconds: Int) = Song(id = id, title = title, artist = artist, duration = seconds * 1000L)
    private fun pick(title: String, artist: String, seconds: Int, vararg candidates: Song) =
        CatalogMatch.pickRecording(title, artist, seconds * 1000L, candidates.toList())?.id

    @Test
    fun `the artist's own recording wins over covers and other versions`() {
        assertEquals(
            "right",
            pick(
                "Espresso", "Sabrina Carpenter", 175,
                song("cover", "Espresso", "Shadow Tower", 175),
                song("sped", "Espresso (Sped Up)", "Sabrina Carpenter", 150),
                song("karaoke", "Espresso (Originally Performed by Sabrina Carpenter) (Karaoke Version)", "Sing King", 175),
                song("right", "Espresso", "Sabrina Carpenter", 176)
            )
        )
    }

    @Test
    fun `only covers is nothing found, even at the same length`() {
        assertNull(pick("Blinding Lights", "The Weeknd", 200, song("a", "Blinding Lights", "Error404, Glowave Town", 200), song("b", "Blinding Lights", "ZZang KARAOKE", 200)))
    }

    @Test
    fun `a very different length is another recording`() {
        assertNull(pick("Golden", "HUNTR/X, EJAE", 194, song("a", "Golden", "HUNTR/X", 420)))
    }

    @Test
    fun `a remaster is the same recording and its year is no part of the title`() {
        assertEquals("a", pick("Bohemian Rhapsody - Remastered 2011", "Queen", 354, song("a", "Bohemian Rhapsody", "Queen", 355)))
        assertEquals("a", pick("Dreams - 2004 Remaster", "Fleetwood Mac", 257, song("a", "Dreams (2004 Remaster)", "Fleetwood Mac", 258)))
        assertEquals("1979", CatalogMatch.withoutRemaster("1979 - Remastered 2012"))
        assertEquals("Master of Puppets", CatalogMatch.withoutRemaster("Master of Puppets (Remastered)"))
    }

    @Test
    fun `a live take is only itself`() {
        assertNull(pick("Wonderwall", "Oasis", 258, song("a", "Wonderwall (Live)", "Oasis", 258)))
        assertEquals("a", pick("Wonderwall - Live", "Oasis", 258, song("a", "Wonderwall (Live)", "Oasis", 258)))
    }

    @Test
    fun `names with accents and several artists still match`() {
        assertEquals("a", pick("APT.", "ROSÉ, Bruno Mars", 170, song("a", "APT.", "Rose & Bruno Mars", 170)))
        assertEquals("a", pick("Tum Ho Toh", "Vishal Mishra, Hansika Pareek", 305, song("a", "Tum Ho Toh", "Vishal Mishra", 304)))
    }

    @Test
    fun `versions are told apart by their words`() {
        assertFalse(CatalogMatch.isSameVersion("Espresso", "Espresso (Nightcore)"))
        assertTrue(CatalogMatch.isSameVersion("Levitating - Remix", "Levitating (Remix)"))
    }
}
