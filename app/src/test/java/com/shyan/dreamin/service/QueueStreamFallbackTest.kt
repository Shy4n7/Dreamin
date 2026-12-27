package com.shyan.dreamin.service

import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import com.shyan.dreamin.data.local.DownloadRepository
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.queue.PlaybackQueueStore
import com.shyan.dreamin.data.queue.QueueSnapshot
import com.shyan.dreamin.data.service.AudioStreamResolver
import com.shyan.dreamin.data.service.JioSaavnStreams
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** What the player does when a song's file isn't there. */
class QueueStreamFallbackTest {

    private val current = Song(id = "a", title = "A", artist = "X")
    private val next = Song(id = "b", title = "B", artist = "Y")
    private val yt = "https://rr1---sn-a.googlevideo.com/videoplayback?itag=251&id=v"

    private fun file(id: String, kbps: Int) = "https://aac.saavncdn.com/1/${id}_$kbps.mp4"

    private val loaded = mutableListOf<MediaItem>()
    private var positionMs = 0L
    private val uris = mutableMapOf<String, Uri>()

    private val player = mockk<Player>(relaxed = true)
    private val resolver = mockk<StreamResolver>()
    private val downloads = mockk<DownloadRepository>(relaxed = true)
    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())
    private val controller = QueueController(
        context = mockk(relaxed = true), player = player, scope = scope, streamResolver = resolver,
        catalog = mockk(relaxed = true), downloadRepo = downloads, clock = { 0L }
    )

    private fun uri(url: String): Uri = uris.getOrPut(url) { mockk<Uri> { every { this@mockk.toString() } returns url } }
    private fun item(id: String, url: String): MediaItem = MediaItem.Builder().setMediaId(id).setUri(uri(url)).build()
    private fun loadedUrl(): String = loaded.first().localConfiguration?.uri.toString()

    private fun httpError(url: String, status: Int) = PlaybackException(
        "Source error",
        HttpDataSource.InvalidResponseCodeException(status, null, null, emptyMap(), DataSpec(uri(url)), ByteArray(0)),
        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
    )

    @Before fun setUp() {
        AudioStreamResolver.clearCache()
        PlaybackQueueStore.publish(QueueSnapshot(items = listOf(current, next), currentIndex = 0, playlistActive = true))
        mockkObject(MediaItemFactory)
        every { MediaItemFactory.build(any(), any()) } answers { item(firstArg<Song>().id, secondArg()) }
        every { player.currentMediaItem } answers { loaded.firstOrNull() }
        every { player.currentMediaItemIndex } returns 0
        every { player.mediaItemCount } answers { loaded.size }
        every { player.getMediaItemAt(any()) } answers { loaded[firstArg()] }
        every { player.currentPosition } answers { positionMs }
        every { player.setMediaItem(any(), any<Long>()) } answers { loaded.clear(); loaded.add(firstArg()); positionMs = secondArg() }
        every { player.setMediaItem(any()) } answers { loaded.clear(); loaded.add(firstArg()); positionMs = 0L }
    }

    @After fun tearDown() {
        unmockkObject(MediaItemFactory)
        AudioStreamResolver.clearCache()
        PlaybackQueueStore.publish(QueueSnapshot())
        PlaybackQueueStore.clearHalt()
    }

    @Test fun missingFileGoesDownStepByStepInsteadOfSkipping() {
        coEvery { resolver.resolve(current) } returnsMany listOf(file("a", 160), yt)
        loaded.add(item("a", file("a", 320)))

        controller.onPlayerError(httpError(file("a", 320), 404))
        assertEquals(file("a", 160), loadedUrl())

        controller.onPlayerError(httpError(file("a", 160), 404))
        assertEquals(yt, loadedUrl())
        assertEquals("a", PlaybackQueueStore.state.value.currentSong?.id)
    }

    @Test fun songThatPlaysNowhereIsSkippedInTheEnd() {
        coEvery { resolver.resolve(current) } returns yt
        coEvery { resolver.resolve(next) } returns file("b", 320)
        loaded.add(item("a", yt))
        controller.onPlayerError(httpError(yt, 403))
        coVerify(exactly = 0) { resolver.resolve(next) }
        controller.onPlayerError(httpError(yt, 403))
        assertEquals("b", PlaybackQueueStore.state.value.currentSong?.id)
        assertEquals(file("b", 320), loadedUrl())
    }

    @Test fun droppedConnectionReloadsTheSameQuality() {
        coEvery { resolver.resolve(current) } returns file("a", 320)
        loaded.add(item("a", file("a", 320)))
        positionMs = 60_000L
        controller.onPlayerError(PlaybackException("offline", null, PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED))
        assertEquals(file("a", 320), loadedUrl())
        assertEquals(60_000L, positionMs)
        assertFalse(JioSaavnStreams.isBroken("a", file("a", 320)))
    }

    @Test fun nextSongsMissingFileIsNotBlamedOnThisSong() {
        loaded.add(item("a", file("a", 320)))
        loaded.add(item("b", file("b", 320)))
        positionMs = 200_000L
        controller.onPlayerError(httpError(file("b", 320), 404))
        assertEquals("the song keeps playing from where it was", file("a", 320), loadedUrl())
        assertEquals(200_000L, positionMs)
        assertFalse(JioSaavnStreams.isBroken("a", file("a", 320)))
        assertTrue(JioSaavnStreams.isBroken("b", file("b", 320)))
    }
}
