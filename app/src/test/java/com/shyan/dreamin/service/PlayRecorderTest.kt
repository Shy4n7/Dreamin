package com.shyan.dreamin.service

import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.shyan.dreamin.data.model.Song
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayRecorderTest {
    private class Row(val id: String, val startedAt: Long, var heardMs: Long)

    private val rows = mutableListOf<Row>()
    private val log = object : PlayLog {
        override suspend fun add(song: Song, startedAt: Long, heardMs: Long): Long {
            rows += Row(song.id, startedAt, heardMs)
            return rows.size.toLong()
        }

        override suspend fun goesOn(historyId: Long, startedAt: Long, heardMs: Long) {
            rows[historyId.toInt() - 1].heardMs = heardMs
        }
    }
    private var now = 1_000_000L
    private var current: Song? = null
    private var isPlaying = false
    private var wantsToPlay = true
    private val player = mockk<Player>(relaxed = true) {
        every { currentMediaItem } answers { current?.let { item(it) } }
        every { isPlaying } answers { this@PlayRecorderTest.isPlaying }
        every { playWhenReady } answers { wantsToPlay }
        every { duration } answers { current?.duration ?: 0L }
    }
    private val recorder = PlayRecorder(player, { current }, log, CoroutineScope(Dispatchers.Unconfined), clock = { now }, uptime = { now })

    private fun item(song: Song) = MediaItem.Builder().setMediaId(song.id).build()
    private fun song(id: String, seconds: Long = 200) = Song(id = id, title = id, duration = seconds * 1000)
    private fun hear(seconds: Long) { now += seconds * 1000 }

    private fun play(song: Song, reason: Int = Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
        current = song
        recorder.onMediaItemTransition(item(song), reason)
        if (!isPlaying) resume()
    }

    private fun resume() { wantsToPlay = true; isPlaying = true; recorder.onIsPlayingChanged(true) }
    private fun stop(wantsToPlay: Boolean) { isPlaying = false; this.wantsToPlay = wantsToPlay; recorder.onIsPlayingChanged(false) }

    @Test
    fun aSongIsSavedWithTheTimeItBegan() {
        play(song("a"))
        hear(200)
        play(song("b"), Player.MEDIA_ITEM_TRANSITION_REASON_AUTO)
        assertEquals(listOf(Triple("a", 1_000_000L, 200_000L)), rows.map { Triple(it.id, it.startedAt, it.heardMs) })
        hear(40)
        recorder.release()
        assertEquals(1_200_000L, rows[1].startedAt)
    }

    @Test
    fun theLastSongIsSavedWhenTheSleepTimerPausesIt() {
        play(song("a"))
        hear(90)
        stop(wantsToPlay = false)
        assertEquals(90_000L, rows.single().heardMs)
    }

    @Test
    fun aPauseMakesNoSecondPlay() {
        play(song("a"))
        hear(90)
        stop(wantsToPlay = false)
        hear(3_600)
        resume()
        hear(60)
        stop(wantsToPlay = false)
        assertEquals(1, rows.size)
        assertEquals(1_000_000L, rows[0].startedAt)
        assertEquals(150_000L, rows[0].heardMs)
    }

    @Test
    fun waitingForTheNetworkIsNotHeard() {
        play(song("a"))
        hear(20)
        stop(wantsToPlay = true)
        hear(60)
        resume()
        hear(15)
        assertTrue(rows.isEmpty())
        recorder.release()
        assertEquals(35_000L, rows.single().heardMs)
    }

    @Test
    fun aSongThatWasSkippedSoonDoesNotCount() {
        play(song("a"))
        hear(12)
        play(song("b"))
        hear(10)
        recorder.release()
        assertTrue(rows.isEmpty())
    }

    @Test
    fun halfOfAShortSongCounts() {
        play(song("short", seconds = 40))
        hear(20)
        recorder.release()
        assertEquals("short", rows.single().id)
    }

    @Test
    fun theSameSongAgainIsAnotherPlay() {
        play(song("a"))
        hear(200)
        recorder.onMediaItemTransition(item(song("a")), Player.MEDIA_ITEM_TRANSITION_REASON_REPEAT)
        hear(200)
        recorder.onPlaybackStateChanged(Player.STATE_ENDED)
        assertEquals(listOf(1_000_000L, 1_200_000L), rows.map { it.startedAt })
    }

    @Test
    fun aRestartedSongIsAnotherPlay() {
        play(song("a"))
        hear(100)
        recorder.onPositionDiscontinuity(at(100_000L), at(0L), Player.DISCONTINUITY_REASON_SEEK)
        hear(50)
        recorder.release()
        assertEquals(listOf(100_000L, 50_000L), rows.map { it.heardMs })
    }

    @Test
    fun anotherSourceForTheSameSongIsTheSamePlay() {
        play(song("a"))
        hear(50)
        recorder.onMediaItemTransition(item(song("a")), Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
        hear(50)
        recorder.release()
        assertEquals(100_000L, rows.single().heardMs)
    }

    private fun at(positionMs: Long) = Player.PositionInfo(null, 0, null, null, 0, positionMs, positionMs, -1, -1)
}
