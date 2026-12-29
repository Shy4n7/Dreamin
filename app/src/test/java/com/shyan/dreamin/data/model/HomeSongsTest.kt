package com.shyan.dreamin.data.model

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeSongsTest {
    private fun songs(vararg names: String) = names.map { Song(id = it, title = "Song $it") }
    private fun names(songs: List<Song>) = songs.joinToString("") { it.id }

    @Test
    fun `no song is in both places`() {
        val home = HomeSongs.of(songs("a", "b", "c", "d"), songs("b", "x", "a", "y", "z", "w", "v"))
        assertEquals("abc", names(home.last))
        assertEquals("xyzw", names(home.top))
    }

    @Test
    fun `the same song from another album counts as the same`() {
        val top = listOf(Song(id = "9", title = "Song a (From \"Master\")")) + songs("x", "y", "z", "w")
        assertEquals("xyzw", names(HomeSongs.of(songs("a", "b", "c"), top).top))
    }

    @Test
    fun `two covers that look the same are not next to each other when others can be shown`() {
        val top = songs("x", "y", "z", "w", "v").map { if (it.id in "xy") it.copy(title = "Song ${it.id} (From \"96\")") else it }
        assertEquals("xzwv", names(HomeSongs.of(emptyList(), top).top))
        assertEquals("xzwy", names(HomeSongs.of(emptyList(), top.dropLast(1)).top))
    }

    @Test
    fun `one song in two versions gives one cover`() {
        val top = listOf(Song(id = "1", title = "Kaathalae (Version 1)"), Song(id = "2", title = "Kaathalae (From \"96\")")) + songs("x", "y", "z")
        assertEquals("1xyz", names(HomeSongs.of(emptyList(), top).top))
    }

    @Test
    fun `with few songs the covers stay away and the last ones are still there`() {
        val home = HomeSongs.of(songs("a", "b"), songs("a", "b", "x", "y", "z"))
        assertEquals("ab", names(home.last))
        assertEquals("", names(home.top))
        assertEquals(HomeSongs(emptyList(), emptyList()), HomeSongs.of(emptyList(), emptyList()))
    }
}
