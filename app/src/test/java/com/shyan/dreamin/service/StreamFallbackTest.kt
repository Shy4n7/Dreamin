package com.shyan.dreamin.service

import com.shyan.dreamin.data.local.DownloadRepository
import com.shyan.dreamin.data.local.UnusableFileException
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.model.StreamSource
import com.shyan.dreamin.data.network.MusicApi
import com.shyan.dreamin.data.network.NetworkService
import com.shyan.dreamin.data.service.AudioStreamResolver
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/** The whole lookup, with JioSaavn and YouTube played by canned answers. */
class StreamFallbackTest {

    private val song = Song(id = "abc", title = "Hukum", artist = "Anirudh Ravichander", duration = 207_000L, language = "tamil")
    private val base = "https://aac.saavncdn.com/123/hash"
    private val ytUrl = "https://rr1---sn-a.googlevideo.com/videoplayback?itag=251&id=v&clen=3312000&dur=207.0"

    private var details: JSONObject? = null
    private var searchHits: List<JSONObject> = emptyList()
    private var ytTitle: String? = null
    private val requests = mutableListOf<String>()

    private val downloads = mockk<DownloadRepository>()
    private val api = mockk<MusicApi>()
    private val resolver = StreamResolver(downloads, api)

    @Before fun setUp() {
        AudioStreamResolver.clearCache()
        coEvery { downloads.getPrefetchedOrDownloadedPath(any()) } returns null
        coEvery { api.recordPlay(any(), any(), any()) } throws java.io.IOException("no server")
        val client = OkHttpClient.Builder().addInterceptor { chain ->
            val url = chain.request().url.toString()
            synchronized(requests) { requests.add(url) }
            val body = when {
                url.contains("song.getDetails") -> details?.let { JSONObject().put("abc", it).toString() } ?: "[]"
                url.contains("search.getResults") -> JSONObject().put("results", JSONArray(searchHits)).toString()
                url.contains("music.youtube.com") -> youTubeSearch()
                url.contains("youtubei/v1/player") -> youTubePlayer()
                else -> "{}"
            }
            Response.Builder().request(chain.request()).protocol(Protocol.HTTP_1_1).code(200).message("OK")
                .body(body.toResponseBody("application/json".toMediaType())).build()
        }.build()
        mockkObject(NetworkService)
        every { NetworkService.httpClient } returns client
    }

    @After fun tearDown() {
        unmockkObject(NetworkService)
        AudioStreamResolver.clearCache()
    }

    private fun encrypted(url: String): String {
        val cipher = Cipher.getInstance("DES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec("38346591".toByteArray(), "DES"))
        return Base64.getEncoder().encodeToString(cipher.doFinal(url.toByteArray()))
    }

    private fun jioSaavnSong(id: String = "abc", title: String = "Hukum", artist: String = "Anirudh Ravichander", has320: String? = null, file: String = base) =
        JSONObject().put("id", id).put("title", title).put("subtitle", artist).put(
            "more_info",
            JSONObject().put("encrypted_media_url", encrypted("${file}_96.mp4")).put("duration", "207").put("language", "tamil")
                .apply { if (has320 != null) put("320kbps", has320) }
        )

    private fun youTubeSearch(): String {
        val title = ytTitle ?: return "{}"
        fun column(vararg texts: String) = JSONObject().put(
            "musicResponsiveListItemFlexColumnRenderer",
            JSONObject().put("text", JSONObject().put("runs", JSONArray(texts.map { JSONObject().put("text", it) })))
        )
        val item = JSONObject().put("musicResponsiveListItemRenderer", JSONObject()
            .put("flexColumns", JSONArray(listOf(column(title), column("Anirudh Ravichander", " • ", "Jailer", " • ", "3:27"))))
            .put("overlay", JSONObject().put("musicItemThumbnailOverlayRenderer", JSONObject().put("content",
                JSONObject().put("musicPlayButtonRenderer", JSONObject().put("playNavigationEndpoint",
                    JSONObject().put("watchEndpoint", JSONObject().put("videoId", "v"))))))))
        val shelf = JSONObject().put("musicShelfRenderer", JSONObject().put("contents", JSONArray(listOf(item))))
        val section = JSONObject().put("sectionListRenderer", JSONObject().put("contents", JSONArray(listOf(shelf))))
        val tab = JSONObject().put("tabRenderer", JSONObject().put("content", section))
        return JSONObject().put("contents", JSONObject().put("tabbedSearchResultsRenderer", JSONObject().put("tabs", JSONArray(listOf(tab))))).toString()
    }

    private fun youTubePlayer(): String = JSONObject().put("streamingData", JSONObject().put("adaptiveFormats",
        JSONArray(listOf(JSONObject().put("mimeType", "audio/webm; codecs=\"opus\"").put("url", ytUrl).put("bitrate", 140000).put("itag", 251))))).toString()

    @Test fun plays320WhenJioSaavnHasIt() = runBlocking {
        details = jioSaavnSong(has320 = "true")
        assertEquals("${base}_320.mp4", resolver.resolve(song))
        assertEquals(1, requests.size) // no extra request that would delay the start
        assertEquals(320, StreamResolver.streamInfo("abc")?.bitrateKbps)
    }

    @Test fun goesStraightTo160WhenJioSaavnSaysThereIsNo320() = runBlocking {
        details = jioSaavnSong(has320 = "false")
        assertEquals("${base}_160.mp4", resolver.resolve(song))
        assertEquals(1, requests.size)
        assertEquals(160, StreamResolver.streamInfo("abc")?.bitrateKbps)
    }

    @Test fun missing320DropsTo160ThenYouTube() = runBlocking {
        details = jioSaavnSong() // no flag, so 320 is tried first
        ytTitle = "Hukum - Thalaivar Alappara"
        val first = resolver.resolve(song)
        assertEquals("${base}_320.mp4", first)
        assertTrue(AudioStreamResolver.giveUpOnFile(song.id, first))
        val second = resolver.resolve(song)
        assertEquals("${base}_160.mp4", second)
        assertTrue(AudioStreamResolver.giveUpOnFile(song.id, second))
        assertEquals(ytUrl, resolver.resolve(song))
        assertEquals(StreamSource.YOUTUBE, StreamResolver.streamInfo("abc")?.source)
        assertEquals(128, StreamResolver.streamInfo("abc")?.bitrateKbps)
        assertFalse("a YouTube link is never blamed", AudioStreamResolver.giveUpOnFile(song.id, ytUrl))
        assertFalse("known missing files don't cost a search", requests.any { it.contains("search.getResults") })
    }

    @Test fun missingPreviewUpgradeAlsoDrops() = runBlocking {
        details = JSONObject().put("media_preview_url", "https://preview.saavncdn.com/123/hash_96_p.mp4")
        assertEquals("${base}_320.mp4", resolver.resolve(song))
        AudioStreamResolver.giveUpOnFile(song.id, "${base}_320.mp4")
        assertEquals("${base}_160.mp4", resolver.resolve(song))
    }

    @Test fun downloadFallsBackToo() = runBlocking {
        details = jioSaavnSong()
        val tried = mutableListOf<String>()
        val result = resolver.withPlayableFile(song) { url ->
            tried.add(url)
            if (url.endsWith("_320.mp4")) Result.failure(UnusableFileException("404")) else Result.success(url)
        }
        assertEquals("${base}_160.mp4", result.getOrNull())
        assertEquals(listOf("${base}_320.mp4", "${base}_160.mp4"), tried)
    }

    @Test fun downloadNetworkFailureKeepsTheQuality() = runBlocking {
        details = jioSaavnSong()
        var tries = 0
        val result = resolver.withPlayableFile(song) { tries++; Result.failure<String>(java.io.IOException("timeout")) }
        assertTrue(result.isFailure)
        assertEquals(1, tries)
        assertEquals("${base}_320.mp4", resolver.resolve(song))
    }

    @Test fun downloadThatNeverWorksEnds() = runBlocking {
        details = jioSaavnSong()
        ytTitle = "Hukum"
        val tried = mutableListOf<String>()
        val result = resolver.withPlayableFile(song) { tried.add(it); Result.failure<String>(UnusableFileException("404")) }
        assertTrue(result.isFailure)
        assertEquals(listOf("${base}_320.mp4", "${base}_160.mp4", ytUrl), tried)
    }

    @Test fun wrongSearchResultIsNotPlayed() = runBlocking {
        searchHits = listOf(jioSaavnSong("x", "Kaavaalaa", "Shilpa Rao", file = "https://aac.saavncdn.com/9/wrong"))
        ytTitle = "Hukum"
        assertEquals(ytUrl, resolver.resolve(song))
        coVerify(exactly = 0) { api.recordPlay(any(), any(), any()) }
    }

    @Test fun matchingSearchResultIsPlayedEvenBelowTheTop() = runBlocking {
        searchHits = listOf(
            jioSaavnSong("x", "Kaavaalaa", "Shilpa Rao", file = "https://aac.saavncdn.com/9/wrong"),
            jioSaavnSong("y", "Hukum", "Anirudh Ravichander", has320 = "true")
        )
        assertEquals("${base}_320.mp4", resolver.resolve(song))
    }

    @Test fun wrongYouTubeResultIsNotPlayedEither() = runBlocking {
        ytTitle = "Kaavaalaa Dance Mix"
        try {
            val url = resolver.resolve(song)
            fail("played $url")
        } catch (e: IllegalStateException) {
            assertTrue(e.message.orEmpty().contains("Hukum"))
        }
    }

    @Test fun missingFileMarkExpires() {
        val now = 1_000L
        val url = "${base}_320.mp4"
        val marks = com.shyan.dreamin.data.service.JioSaavnStreams
        assertTrue(marks.markBroken("abc", url, now))
        assertFalse(marks.markBroken("abc", url, now + 1))
        assertTrue(marks.isBroken("abc", "$url?token=1", now + 1))
        assertFalse(marks.isBroken("abc", url, now + marks.BROKEN_TTL_MS))
    }
}
