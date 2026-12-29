package com.shyan.dreamin.data.recommendation

import com.shyan.dreamin.data.local.dao.ImportMatchDao
import com.shyan.dreamin.data.local.entity.ImportMatchEntity
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.service.SpotifyImportedTrack
import com.shyan.dreamin.data.service.TooManyQuestionsException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackMatcherTest {
    private val saved = mutableMapOf<String, ImportMatchEntity>()
    private val asked = mutableListOf<String>()
    private val track = SpotifyImportedTrack("Espresso", "Sabrina Carpenter", 175_000L, "cover")

    private fun song(id: String, title: String, artist: String, seconds: Int = 175) = Song(id = id, title = title, artist = artist, duration = seconds * 1000L)

    private fun match(catalog: List<Song>, second: List<Song>, of: SpotifyImportedTrack = track) = runBlocking {
        TrackMatcher(FakeMatches(saved), { _, _ -> catalog }, { asked += it; second }).match(of, "english")
    }

    @Test
    fun `the second source isn't asked when the catalog has the song`() {
        assertEquals("right", match(listOf(song("right", "Espresso", "Sabrina Carpenter")), emptyList()).song?.id)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `a song the catalog only has covers of comes from the second source`() {
        val found = match(listOf(song("cover", "Espresso", "Shadow Tower")), listOf(song("yt_1", "Espresso", "Sabrina Carpenter")))
        assertEquals("yt_1", found.song?.id)
        assertEquals("cover", found.song?.artworkUrl)
    }

    @Test
    fun `a sped up version is only suggested`() {
        val found = match(listOf(song("fast", "Espresso (Sped Up)", "Sabrina Carpenter", 150)), emptyList())
        assertNull(found.song)
        assertEquals("fast", found.suggestion?.id)
    }

    @Test
    fun `a longer cut stays when there is nothing closer`() {
        assertEquals("long", match(listOf(song("long", "Espresso", "Sabrina Carpenter", 240)), emptyList()).song?.id)
        saved.clear()
        assertEquals("yt_1", match(listOf(song("long", "Espresso", "Sabrina Carpenter", 240)), listOf(song("yt_1", "Espresso", "Sabrina Carpenter"))).song?.id)
    }

    @Test
    fun `what was found once is remembered`() {
        match(emptyList(), listOf(song("yt_1", "Espresso", "Sabrina Carpenter")))
        asked.clear()
        assertEquals("yt_1", match(emptyList(), emptyList()).song?.id)
        assertTrue(asked.isEmpty())
    }

    @Test
    fun `a source that is asked too much gets a rest and is then left alone`() = runBlocking {
        var turnsAway = 1
        val matcher = TrackMatcher(FakeMatches(saved), { _, _ -> emptyList() }, {
            asked += it
            if (turnsAway-- > 0) throw TooManyQuestionsException()
            listOf(song("yt_1", "Espresso", "Sabrina Carpenter"))
        }, shortRestMs = 20L)
        assertEquals("yt_1", matcher.match(track, "english").song?.id)
        assertEquals(2, asked.size)

        turnsAway = 10
        assertFalse(matcher.needsRest)
        assertNull(matcher.match(track.copy(title = "Taste"), "english").song)
        assertTrue(matcher.needsRest)
        assertEquals(4, asked.size)
        assertNull(matcher.match(track.copy(title = "Juno"), "english").song)
        assertEquals(4, asked.size)
    }

    @Test
    fun `a match picked by hand stays, another version found by itself doesn't`() {
        val fast = ImportMatchEntity("espresso|sabrina carpenter", "fast", "Espresso (Sped Up)", "Sabrina Carpenter", "", 150_000L, TrackMatcher.PICKED_BY_HAND)
        saved[fast.spotifySignature] = fast
        assertEquals("fast", match(emptyList(), emptyList()).song?.id)
        saved[fast.spotifySignature] = fast.copy(confidenceScore = 1_900)
        assertNull(match(emptyList(), emptyList()).song)
    }

    @Test
    fun `nothing anywhere is nothing`() {
        val found = match(emptyList(), emptyList())
        assertNull(found.song)
        assertNull(found.suggestion)
    }
}

private class FakeMatches(private val saved: MutableMap<String, ImportMatchEntity>) : ImportMatchDao {
    override suspend fun getMatch(signature: String): ImportMatchEntity? = saved[signature]
    override suspend fun insertMatch(match: ImportMatchEntity) { saved[match.spotifySignature] = match }
    override suspend fun insertMatches(matches: List<ImportMatchEntity>) = matches.forEach { insertMatch(it) }
    override suspend fun cleanOldMatches(expiryTime: Long) = Unit
}
