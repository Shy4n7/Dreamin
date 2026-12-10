package com.shyan.dreamin.data.service

import com.shyan.dreamin.data.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test

class AudioStreamResolverTest {

    @Before
    fun setUp() {
        AudioStreamResolver.clearCache()
    }

    @Test
    fun testCachePutAndGet() {
        val songId = "testSong123"
        val expectedUrl = "https://ac.cf.saavncdn.com/test_320.mp4"

        assertNull(AudioStreamResolver.getCachedStreamUrl(songId))
        AudioStreamResolver.putCachedStreamUrl(songId, expectedUrl)
        assertEquals(expectedUrl, AudioStreamResolver.getCachedStreamUrl(songId))
    }

    @Test
    fun testOfflineLocalDownloadResolution() = runBlocking {
        val song = Song(
            id = "offlineSong1",
            title = "Test Song",
            artist = "Test Artist",
            artworkUrl = ""
        )
        // The cached path must point at a real file: the resolver drops cached paths whose file is gone.
        val file = java.io.File.createTempFile("song", ".mp3").apply { writeBytes(ByteArray(1024)); deleteOnExit() }
        AudioStreamResolver.putCachedStreamUrl(song.id, file.absolutePath)

        val resolved = AudioStreamResolver.resolveStreamUrl(song)
        assertEquals(file.absolutePath, resolved)
    }

    @Test
    fun testDesDecryptionSanity() {
        // Encrypted URL sample with standard DES encryption
        val encryptedSample = "3mBfW5aK57o="
        // Ensures decryptJioSaavnMediaUrl doesn't crash on arbitrary inputs
        val result = AudioStreamResolver.decryptJioSaavnMediaUrl(encryptedSample)
        // If not valid URL, it safely returns null
        assertTrue(result == null || result.startsWith("http"))
    }

    @Test
    fun youtubeUrlExpiresBeforeItsExpireParameter() {
        val now = 1_000_000_000_000L
        val expireSec = now / 1000L + 6 * 3600L // six hours out, beyond the 5 h cap
        val url = "https://rr1---sn-abc.googlevideo.com/videoplayback?expire=$expireSec&itag=251"
        assertEquals(now + AudioStreamResolver.YOUTUBE_MAX_TTL_MS, AudioStreamResolver.cacheExpiryMs(url, now))

        val soon = now / 1000L + 3600L
        val soonUrl = "https://rr1---sn-abc.googlevideo.com/videoplayback?itag=251&expire=$soon"
        assertEquals(soon * 1000L - AudioStreamResolver.YOUTUBE_EXPIRY_MARGIN_MS, AudioStreamResolver.cacheExpiryMs(soonUrl, now))
    }

    @Test
    fun youtubeUrlWithoutExpireUsesDefaultTtlAndOthersNeverExpire() {
        val now = 5_000L
        assertEquals(
            now + AudioStreamResolver.YOUTUBE_DEFAULT_TTL_MS,
            AudioStreamResolver.cacheExpiryMs("https://rr1---sn-abc.googlevideo.com/videoplayback?itag=251", now)
        )
        assertEquals(Long.MAX_VALUE, AudioStreamResolver.cacheExpiryMs("https://aac.saavncdn.com/x_320.mp4", now))
        assertEquals(Long.MAX_VALUE, AudioStreamResolver.cacheExpiryMs("/data/downloads/a.m4a", now))
    }

    @Test
    fun expiredYoutubeUrlIsDroppedFromCache() {
        val now = 10_000L
        val url = "https://rr1---sn-abc.googlevideo.com/videoplayback?itag=251"
        AudioStreamResolver.putCachedStreamUrl("yt_a", url, nowMs = now)
        assertEquals(url, AudioStreamResolver.getCachedStreamUrl("yt_a", nowMs = now + AudioStreamResolver.YOUTUBE_DEFAULT_TTL_MS - 1))
        assertNull(AudioStreamResolver.getCachedStreamUrl("yt_a", nowMs = now + AudioStreamResolver.YOUTUBE_DEFAULT_TTL_MS))
        assertNull(AudioStreamResolver.getCachedStreamUrl("yt_a", nowMs = now))
    }
}
