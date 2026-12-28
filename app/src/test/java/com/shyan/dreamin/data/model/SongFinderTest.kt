package com.shyan.dreamin.data.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class SongFinderTest {
    private fun song(id: String, title: String, artist: String) = Song(id = id, title = title, artist = artist, artworkUrl = "", duration = 200_000L)
    private val songs = listOf(
        song("1", "Kutti Story", "Vijay, Anirudh Ravichander"),
        song("2", "Adiye", "Dhibu Ninan Thomas, Kapil Kapilan"),
        song("3", "Kannazhaga", "Dhanush, Anirudh Ravichander"),
        song("4", "மறுவார்த்தை", "Sid Sriram")
    )
    private fun ids(query: String) = SongFinder(songs).find(query).map { it.id }

    @Test fun `finds by title and by artist, in the order of the list`() {
        assertEquals(listOf("1"), ids("kutti"))
        assertEquals(listOf("1", "3"), ids("ANIRUDH"))
    }

    @Test fun `every word has to be there, wherever it stands`() {
        assertEquals(listOf("3"), ids("dhanush kanna"))
        assertEquals(listOf("1"), ids("anirudh, story"))
        assertEquals(emptyList<String>(), ids("anirudh adiye"))
    }

    @Test fun `finds Tamil titles`() = assertEquals(listOf("4"), ids("மறு"))

    @Test fun `an empty search leaves the list as it is`() {
        assertSame(songs, SongFinder(songs).find("  "))
    }
}
