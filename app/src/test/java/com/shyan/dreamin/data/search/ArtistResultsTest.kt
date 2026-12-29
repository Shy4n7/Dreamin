package com.shyan.dreamin.data.search

import org.junit.Assert.assertEquals
import org.junit.Test

class ArtistResultsTest {
    private val photo = "https://c.saavncdn.com/artists/someone_500x500.jpg"
    private val noPhoto = "https://www.jiosaavn.com/_i/artist-default-music.png"
    private fun hit(name: String, popularity: Int, image: String = photo) = ArtistHit(id = name, name = name, imageUrl = image, popularity = popularity)
    private fun names(query: String, vararg hits: ArtistHit) = ArtistResults.pick(query, hits.toList()).map { it.name }

    @Test
    fun `leaves out song credits, names without a photo and names that nobody follows`() {
        val found = names(
            "anirudh",
            hit("Anirudh Ravichander", 7108),
            hit("Anirudh", 7, noPhoto),
            hit("Anuradha Sriram", 80),
            hit("Anirudh Ravichander Feat. Dhanush & Anirudh Ravichander", 25),
            hit("Anirudh Bhola", 0),
            hit("Anirudh Ravichander, Jonita Gandhi", 12)
        )
        assertEquals(listOf("Anirudh Ravichander"), found)
    }

    @Test
    fun `a duo is an artist, two artists on one song are not`() {
        assertEquals(listOf("Vishal & Shekhar", "Shekhar Ravjiani"), names("vishal shekhar", hit("Vishal & Shekhar", 346), hit("Shekhar Ravjiani", 29)))
        assertEquals(listOf("Sid Sriram"), names("sid sriram", hit("Sid Sriram", 900), hit("Sid Sriram & Chinmayi", 3)))
    }

    @Test
    fun `initials find the full name`() {
        assertEquals(listOf("S. P. Balasubrahmanyam"), names("spb", hit("S. P. Balasubrahmanyam", 1681), hit("Ilaiyaraaja", 2580)))
    }

    @Test
    fun `a band without followers here is found by its exact name only`() {
        assertEquals(listOf("Simon & Garfunkel"), names("simon and garfunkel", hit("Simon & Garfunkel", 0), hit("Simon & Garfunkel Experience", 0)))
        assertEquals(emptyList<String>(), names("96", hit("Hypermarket 96-97", 0), hit("Tommy 96", 0, noPhoto)))
    }
}
