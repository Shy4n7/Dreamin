package com.shyan.dreamin

import com.shyan.dreamin.data.local.dao.ImportMatchDao
import com.shyan.dreamin.data.local.entity.ImportMatchEntity
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.recommendation.*
import com.shyan.dreamin.data.repository.CatalogRepository
import com.shyan.dreamin.data.service.*
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.*
import org.junit.Test

/** How much of real playlists is found, before and after the second source. Needs the internet. */
@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class)
class ShareFoundNetTest {
    private class Matches : ImportMatchDao { val m = ConcurrentHashMap<String, ImportMatchEntity>(); override suspend fun getMatch(signature: String) = m[signature]; override suspend fun insertMatch(match: ImportMatchEntity) { m[match.spotifySignature] = match }; override suspend fun insertMatches(matches: List<ImportMatchEntity>) = Unit; override suspend fun cleanOldMatches(expiryTime: Long) = Unit }
    private fun s(x: Song?) = x?.let { "${it.id} | ${it.title} | ${it.artist} | ${it.duration / 1000}s" } ?: "-"
    private fun share(name: String, id: String) = runBlocking(Dispatchers.IO) {
        val t0 = System.currentTimeMillis(); val d = SpotifyImportService.fetchPlaylistDetails(id) ?: run { println("NET $name: no playlist"); return@runBlocking }
        val language = IntelliMatchEngine.detectDominantPlaylistLanguage(d.tracks, d.title); val catalog = CatalogRepository(); val cache = ConcurrentHashMap<String, List<Song>>(); val before = ConcurrentHashMap<Int, Song>(); val after = ConcurrentHashMap<Int, Song>(); val maybe = ConcurrentHashMap<Int, Song>(); val gate = Semaphore(5)
        val matcher = TrackMatcher(Matches(), { q, l -> catalog.searchOnDevice(q, limit = 8, targetLanguage = l, rejectHindi = false) })
        coroutineScope { d.tracks.forEachIndexed { i, t -> launch { gate.withPermit {
            val m = matcher.match(t, language, cache); m.song?.let { after[i] = it }; m.suggestion?.let { maybe[i] = it }
            val (base, full) = IntelliMatchEngine.decomposeTitle(t.title); val first = t.artist.split(",", "&", "feat.", "ft.", "/", ";").first().trim()
            val c = listOf("$base $first".trim(), base, full).firstNotNullOfOrNull { cache[it]?.takeIf { l -> l.isNotEmpty() } }.orEmpty()
            IntelliMatchEngine.findBestMatch(t.title, t.artist, t.durationMs, c, Regex("(?i)\\b(tamil|telugu|hindi|malayalam|kannada|punjabi|english)\\b").find(t.title)?.value?.lowercase() ?: language)?.takeIf { it.confidence != IntelliMatchEngine.MatchConfidence.LOW }?.let { before[i] = it.song }
        } } } }
        println("NET == $name '${d.title}' language $language: ${d.tracks.size} of ${d.totalTracks} read, before ${before.size}, after ${after.size}, second source ${after.values.count { it.id.startsWith("yt_") }}, ${(System.currentTimeMillis() - t0) / 1000}s")
        d.tracks.forEachIndexed { i, t ->
            val a = after[i]; val b = before[i]; val line = "${t.title} | ${t.artist} | ${t.durationMs / 1000}s"
            if (a == null) println("NET MISS $line   maybe ${s(maybe[i])}   before ${s(b)}") else if (a.id != b?.id) println("NET NEW $line   -> ${s(a)}   before ${s(b)}")
            else if (kotlin.math.abs(a.duration - t.durationMs) > 8000) println("NET LENGTH $line -> ${s(a)}")
        }
        after.values.filter { it.id.startsWith("yt_") }.take(3).forEach { y ->
            val url = YtMusicFallbackResolver.fetchAudioStreamUrl(y.id.removePrefix("yt_")); val code = url?.let { u -> runCatching { (java.net.URL(u).openConnection() as java.net.HttpURLConnection).run { setRequestProperty("Range", "bytes=0-2047"); "$responseCode $contentType ${inputStream.readBytes().size}" } }.getOrElse { it.toString() } }
            println("NET PLAY ${s(y)} length in stream ${url?.let { Regex("[?&/]dur[=/]([\\d.]+)").find(it)?.groupValues?.get(1) }} $code")
        }
    }
    private fun ask(q: String) = runBlocking(Dispatchers.IO) { val r = YouTubeTrackResolver.searchYouTubeMusic(q); println("NET ASK $q: ${r.size}"); r.take(8).forEach { println("NET   ${s(it)}") } }
    @Test fun a_ask() { org.robolectric.shadows.ShadowLog.stream = System.out; listOf("One Dance Drake", "Hotline Bling Drake", "Veezha Veera (From \"O.M: Operation Mole\") Sai Abhyankkar", "Veezha Veera Sai Abhyankkar", "FA FA FA Sai Abhyankkar", "Vari Vari (Unna Kaadhaliche) Dhee", "Aasa Pulla G. V. Prakash", "Kannukulla Sai Abhyankkar").forEach(::ask)
        listOf("w1Smzzw_w7Q", "LJzp_mDxaT0").forEach { println("NET STREAM $it ${YtMusicFallbackResolver.fetchAudioStreamUrl(it)?.take(120)}") } }
    @Test fun b_tamil() = share("tamil", "37i9dQZF1DX1i3hvzHpcQV")
    @Test fun c_trending() = share("tamil 2", "37i9dQZF1DX4Im4BTs2WMg")
}
