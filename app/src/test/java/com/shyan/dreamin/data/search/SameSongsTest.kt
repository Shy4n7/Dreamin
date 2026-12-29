package com.shyan.dreamin.data.search

import com.shyan.dreamin.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SameSongsTest {
    private fun song(id: String, title: String, album: String, seconds: Long, plays: Long = 0, language: String = "tamil") =
        Song(id = id, title = title, album = album, duration = seconds * 1000, playCount = plays, language = language)

    private val single = song("1", "Verithanam (From \"Bigil\")", "Namma Pongal Vibes 2026", 246, 15_738_068)
    private val film = song("2", "Verithanam", "Bigil", 246, 15_698_161)

    @Test
    fun `keeps the copy on the film's album, in the place of the first`() {
        val other = song("3", "Unakaga", "Bigil", 266)
        assertEquals(listOf("2", "3"), SameSongs.merge(listOf(single, other, film)).map { it.id })
    }

    @Test
    fun `keeps a copy that the person already has`() {
        assertEquals(listOf("1"), SameSongs.merge(listOf(film, single), mine = setOf("1")).map { it.id })
    }

    @Test
    fun `a collection named after its artist gives way to the film's album`() {
        val mix = song("9", "Selfie Pulla (From \"Kaththi\")", "Celebrating Thalapathy Vijay", 291, 4_757_767).copy(artist = "Vijay, Anirudh Ravichander")
        val own = song("8", "Selfie Pulla", "Kaththi", 291, 4_757_720).copy(artist = "Vijay, Anirudh Ravichander")
        val live = song("7", "Selfie Pulla (Live)", "Kaththi", 330)
        assertEquals("8", SameSongs.bestCopyOf(mix, listOf(live, mix, own)).id)
        assertEquals("9", SameSongs.bestCopyOf(own, listOf(mix, own), mine = setOf("9")).id)
        assertEquals(own, SameSongs.bestCopyOf(own, listOf(own)))
    }

    @Test
    fun `versions, languages and lengths stay apart`() {
        val songs = listOf(
            song("1", "Kaathalae Kaathalae (Version 1)", "96", 200),
            song("2", "Kaathalae Kaathalae (Version 2)", "96", 201),
            song("3", "Kesariya", "Brahmastra", 268, language = "hindi"),
            song("4", "Kesariya", "Brahmastra (Kannada)", 268, language = "kannada"),
            song("5", "Kesariya (Dance Mix)", "Brahmastra", 268, language = "hindi"),
            song("6", "Kesariya", "Gorband", 474, language = "hindi")
        )
        assertEquals(songs, SameSongs.merge(songs))
    }

    @Test
    fun `the next page goes behind without what is there already`() {
        val next = listOf(single, song("7", "Singappenney", "Bigil", 364))
        assertEquals(listOf("2", "7"), SameSongs.append(listOf(film), next).map { it.id })
    }

    @Test
    fun `names the version but not the film`() {
        assertEquals("Version 1", SameSongs.versionOf("Kaathalae Kaathalae (Version 1)"))
        assertEquals("Unplugged", SameSongs.versionOf("Enna Solla (Unplugged) (From \"Thangamagan\")"))
        assertNull(SameSongs.versionOf("Bigil Bigil Bigiluma (From \"Bigil\")"))
        assertNull(SameSongs.versionOf("Aaya Sher (Telugu)"))
    }
}
