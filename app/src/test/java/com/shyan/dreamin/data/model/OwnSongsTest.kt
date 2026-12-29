package com.shyan.dreamin.data.model

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnSongsTest {
    private fun songs(ids: IntRange) = ids.map { Song(id = "s$it", title = "Song $it", artist = "Artist $it") }

    @Test
    fun `each song is in the queue once, whatever list and id it comes from`() {
        val twin = Song(id = "other", title = "song 3 ", artist = "ARTIST 3")
        val queue = shuffleOwnSongs(songs(1..5), songs(3..9) + twin, isOffline = false, random = Random(1))
        assertEquals((1..9).map { "s$it" }.toSet(), queue.map { it.id }.toSet())
        assertEquals(9, queue.size)
        assertNotEquals((1..9).map { "s$it" }, queue.map { it.id })
    }

    @Test
    fun `without a connection the downloads come first`() {
        val queue = shuffleOwnSongs(songs(1..5), songs(3..40), isOffline = true, random = Random(1))
        assertEquals((1..5).map { "s$it" }.toSet(), queue.take(5).map { it.id }.toSet())
        assertEquals(40, queue.size)
    }

    @Test
    fun `nothing saved gives nothing to play`() = assertTrue(shuffleOwnSongs(emptyList(), emptyList(), isOffline = false).isEmpty())

    @Test
    fun `the fifty most played come first and the rest keeps its order`() {
        val plays = mapOf("s60" to 9, "s55" to 4)
        val picked = DownloadOffer.mostPlayed(songs(1..80), plays).map { it.id }
        assertEquals(50, picked.size)
        assertEquals(listOf("s60", "s55", "s1", "s2"), picked.take(4))
        assertTrue(DownloadOffer.mostPlayed(songs(1..50), plays).isEmpty())
    }

    @Test
    fun `the estimate goes by the songs on the phone once there are enough`() {
        assertEquals(DownloadOffer.USUAL_SONG_BYTES, DownloadOffer.bytesPerSong(listOf(4_000_000L)))
        assertEquals(6_000_000L, DownloadOffer.bytesPerSong(List(6) { 6_000_000L }))
    }

    @Test
    fun `a dragged order holds for a list that comes in the old one`() {
        val new = songs(1..5).map { it.copy(artworkUrl = "new") }
        val shown = new.inOrderOf(listOf("s2", "s3", "s1", "s4", "gone"))
        assertEquals(listOf("s2", "s3", "s1", "s4", "s5"), shown.map { it.id })
        assertTrue(shown.all { it.artworkUrl == "new" })
    }
}
