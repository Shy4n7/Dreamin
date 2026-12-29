package com.shyan.dreamin

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.shyan.dreamin.data.local.AppDatabase
import com.shyan.dreamin.data.model.SpotifyImportState
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** The first opening in the real app, with real playlists. Each test is its own start of the app. */
class FirstOpeningReal {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val device = UiDevice.getInstance(ins); private val context get() = ins.targetContext
    private fun log(s: String) = Log.i("GLASS", s)
    private fun shot(name: String, width: Int = 540) {
        val b = ins.uiAutomation.takeScreenshot() ?: return; val out = java.io.ByteArrayOutputStream()
        Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), width, width * b.height / b.width, true).compress(Bitmap.CompressFormat.JPEG, 86, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(12) }
    }
    private fun has(what: BySelector, wait: Long = 20_000) = device.wait(Until.hasObject(what), wait) == true
    private fun tap(what: BySelector, wait: Long = 20_000) { val o = device.wait(Until.findObject(what), wait); if (o == null) { log("NOT FOUND $what"); shot("missing"); fail("$what") }; o!!.click(); Thread.sleep(1200) }
    private fun open(): MusicPlayerViewModel { val a = ins.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity; return ViewModelProvider(a)[MusicPlayerViewModel::class.java] }
    private fun copy(text: String) { ins.runOnMainSync { (context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("x", text)) }; Thread.sleep(500) }
    private fun playlists() = runBlocking { AppDatabase.getInstance(context).playlistDao().let { d -> d.getPlaylists().map { it.name to d.getSongs(it.id).size } } }

    @Test fun a_wrongLinks() {
        val vm = open(); assertTrue(has(By.text("Bring your music"))); shot("r1_first"); assertFalse("asked for notifications too early", has(By.textContains("send you notifications"), 2500))
        copy(""); tap(By.text("Paste it")); log("empty: ${vm.uiState.value.bringProblem}")
        copy("milk, bread"); tap(By.text("Paste it")); log("other text: ${vm.uiState.value.bringProblem}")
        copy("https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy"); tap(By.text("Paste it")); log("album: ${vm.uiState.value.bringProblem}"); shot("r2_album")
        copy("https://open.spotify.com/playlist/0000000000000000000000"); tap(By.text("Paste it")); assertTrue(has(By.textContains("public"), 30_000)); log("no such playlist: ${vm.uiState.value.bringProblem}")
        device.executeShellCommand("cmd connectivity airplane-mode enable"); Thread.sleep(4000); copy(LONG); tap(By.text("Paste it")); log("offline: ${vm.uiState.value.bringProblem}"); shot("r3_offline")
        device.executeShellCommand("cmd connectivity airplane-mode disable"); Thread.sleep(8000)
        tap(By.text("Start without one")); val asked = has(By.textContains("send you notifications"), 8000); log("notifications asked after it: $asked"); shot("r4_home"); if (asked) tap(By.text(java.util.regex.Pattern.compile("(?i)allow"))); assertTrue(has(By.text("DREAMIN"))); assertTrue(playlists().isEmpty())
    }
    @Test fun b_notAgain() { open(); assertTrue(has(By.text("DREAMIN"))); assertFalse(has(By.text("Bring your music"), 3000)); log("not shown again") }
    /** The test ends in the middle, which closes the app. */
    @Test fun c_leaveMidway() {
        val vm = open(); assertTrue(has(By.text("Bring your music"))); copy("My songs: $LONG"); val t = System.currentTimeMillis(); tap(By.text("Paste it")); shot("s1_reading")
        while ((vm.uiState.value.bringing as? SpotifyImportState.MatchingTracks)?.let { it.currentTrackIndex * 4 >= it.totalTracks } != true) { check(System.currentTimeMillis() - t < 240_000) { "too slow: ${vm.uiState.value.bringing} ${vm.uiState.value.bringProblem}" }; Thread.sleep(200) }
        log("a quarter after ${System.currentTimeMillis() - t} ms: ${vm.uiState.value.bringing}"); Thread.sleep(800); shot("s2_quarter", 720); assertTrue(playlists().isEmpty())
    }
    @Test fun d_carryOn() {
        val vm = open(); val t = System.currentTimeMillis(); assertTrue("goes on by itself", has(By.text("Go to Home while it works"), 30_000)); shot("t1_again"); tap(By.text("Go to Home while it works")); shot("t2_home_meanwhile", 720); if (has(By.textContains("send you notifications"), 4000)) tap(By.text(java.util.regex.Pattern.compile("(?i)allow")))
        while (playlists().isEmpty()) { check(System.currentTimeMillis() - t < 400_000) { "too slow" }; Thread.sleep(500) }
        Thread.sleep(1500); shot("t3_here", 720); log("there after ${System.currentTimeMillis() - t} ms: ${playlists()}"); Thread.sleep(6000); assertEquals(1, playlists().size); shot("t4_home", 720); assertTrue(vm.uiState.value.bringing is SpotifyImportState.Idle); assertTrue(vm.uiState.value.spotifyImportState is SpotifyImportState.Idle)
        tap(By.desc("Library")); Thread.sleep(2500); shot("t5_library"); log("offered again: ${vm.uiState.value.detectedSpotifyClipboardUrl}"); assertNull(vm.uiState.value.detectedSpotifyClipboardUrl)
    }
    @Test fun e_onlyOnce() { open(); assertTrue(has(By.text("DREAMIN"))); Thread.sleep(8000); assertEquals(1, playlists().size); log("still ${playlists()}") }
    /** Waits on the page until the playlist is there. */
    @Test fun f_stay() {
        val vm = open(); assertTrue(has(By.text("Bring your music"))); copy(LONG); val t = System.currentTimeMillis(); tap(By.text("Paste it"))
        while (vm.uiState.value.bringing !is SpotifyImportState.Success) { check(System.currentTimeMillis() - t < 300_000 && vm.uiState.value.bringProblem == null) { "${vm.uiState.value.bringing} ${vm.uiState.value.bringProblem}" }; Thread.sleep(200) }
        Thread.sleep(1500); shot("u1_done", 720); log("done after ${System.currentTimeMillis() - t} ms: ${playlists()}"); tap(By.text("Go to Home")); if (has(By.textContains("send you notifications"), 4000)) tap(By.text(java.util.regex.Pattern.compile("(?i)allow"))); Thread.sleep(3000); shot("u2_home", 720)
    }
    /** A backup from the old phone, and files that aren't one. */
    @Test fun g_backup() {
        val vm = open(); assertTrue(has(By.text("Bring your music"))); fun file(name: String, text: String) = android.net.Uri.fromFile(java.io.File(context.cacheDir, name).apply { writeText(text) })
        ins.runOnMainSync { vm.bringBackup(file("a.json", "hello")) }; Thread.sleep(1500); log("not a backup: ${vm.uiState.value.backupProblem}"); shot("v1_not_a_backup"); assertTrue(vm.uiState.value.isFirstOpening)
        val saved = com.shyan.dreamin.data.local.LibraryBackup(listOf(com.shyan.dreamin.data.local.SavedPlaylist("Old phone", 1L, listOf(com.shyan.dreamin.data.local.SavedSong("a1", "One", "Someone", ""), com.shyan.dreamin.data.local.SavedSong("a2", "Two", "Someone", "")))), listOf(com.shyan.dreamin.data.local.SavedSong("a1", "One", "Someone", "")))
        ins.runOnMainSync { vm.bringBackup(file("b.json", com.shyan.dreamin.data.local.BackupFile.write(saved, 1L))) }; if (has(By.textContains("send you notifications"), 6000)) { shot("v2_question"); tap(By.text(java.util.regex.Pattern.compile("(?i)allow"))) }; shot("v3_restored", 720); assertEquals(listOf("Old phone" to 2), playlists()); log("restored ${playlists()}"); Thread.sleep(2500); shot("v4_purple"); colour(vm, "restored backup"); assertTrue("$wrong", wrong.isEmpty())
    }
    /** Songs that only the second source has: they come in, play and download. */
    @Test fun h_english() {
        val vm = open(); assertTrue(has(By.text("Bring your music"))); copy(SHORT); val t = System.currentTimeMillis(); tap(By.text("Paste it"))
        while (vm.uiState.value.bringing !is SpotifyImportState.Success) { check(System.currentTimeMillis() - t < 200_000 && vm.uiState.value.bringProblem == null) { "${vm.uiState.value.bringing} ${vm.uiState.value.bringProblem}" }; Thread.sleep(200) }
        val done = vm.uiState.value.bringing as SpotifyImportState.Success; Thread.sleep(1500); shot("w1_english", 720); log("english: ${done.matchedCount} of ${done.totalTracks} after ${System.currentTimeMillis() - t} ms, missing ${done.unmatchedTracks.map { it.title }}")
        tap(By.text("Go to Home")); if (has(By.textContains("send you notifications"), 4000)) tap(By.text(java.util.regex.Pattern.compile("(?i)allow"))); shot("w2_home", 720)
        val songs = done.matchedSongs.filter { it.id.startsWith("yt_") }.take(3); var played = 0
        for (s in songs) {
            log("stream for ${s.title}: ${com.shyan.dreamin.data.service.YtMusicFallbackResolver.fetchAudioStreamUrl(s.id.removePrefix("yt_"))?.take(80)}")
            ins.runOnMainSync { vm.playSong(s) }; val p0 = System.currentTimeMillis(); var at = 0L
            while (System.currentTimeMillis() - p0 < 25_000 && at < 4000) { Thread.sleep(500); ins.runOnMainSync { at = vm.position() } }
            log("plays ${s.title} by ${s.artist}: at $at ms, saved length ${s.duration} ms"); if (at >= 4000) played++; shot("w3_${songs.indexOf(s)}")
        }
        val s = songs.first(); ins.runOnMainSync { vm.downloadSong(s) }; val d0 = System.currentTimeMillis(); while (System.currentTimeMillis() - d0 < 60_000 && !vm.uiState.value.downloads.contains(s)) Thread.sleep(500)
        val file = runBlocking { vm.downloadRepo.getLocalFilePath(s.id) }; val length = file?.let { f -> runCatching { android.media.MediaMetadataRetriever().run { setDataSource(f); extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION) } }.getOrElse { it.toString() } }
        log("downloaded ${s.title}: ${file?.let { java.io.File(it).length() }} bytes, length $length of ${s.duration}"); log("played $played of ${songs.size}")
    }
    private val PURPLE = 0xFF6C5CE7.toInt()
    private fun colour(vm: MusicPlayerViewModel, where: String, isOwn: Boolean = true) { val c = vm.uiState.value.dominantColor; log("colour $where: %08X %s".format(c, if ((c == PURPLE) == isOwn) "OK" else "WRONG")); if ((c == PURPLE) != isOwn) wrong += where }
    private val wrong = mutableListOf<String>()
    /** Dreamin's own purple stays until a song plays, whatever is brought or opened. */
    @Test fun i_colours() {
        val vm = open(); assertTrue(has(By.text("Bring your music"))); Thread.sleep(2500); shot("x1_first", 720); colour(vm, "first page"); copy(LONG); tap(By.text("Paste it")); val t = System.currentTimeMillis()
        while ((vm.uiState.value.bringing as? SpotifyImportState.MatchingTracks)?.let { it.currentTrackIndex * 5 >= it.totalTracks * 2 } != true) { check(System.currentTimeMillis() - t < 100_000) { "${vm.uiState.value.bringing}" }; if (vm.uiState.value.bringing is SpotifyImportState.Success) break; Thread.sleep(60) }
        shot("x2_coming", 720); colour(vm, "songs coming in"); while (vm.uiState.value.bringing !is SpotifyImportState.Success) { check(System.currentTimeMillis() - t < 200_000) { "${vm.uiState.value.bringing}" }; Thread.sleep(200) }
        Thread.sleep(3500); shot("x3_done", 720); colour(vm, "all there"); tap(By.text("Go to Home")); if (has(By.textContains("send you notifications"), 4000)) tap(By.text(java.util.regex.Pattern.compile("(?i)allow"))); Thread.sleep(3500); shot("x4_home", 720); colour(vm, "Home")
        val list = vm.uiState.value.playlists.first(); ins.runOnMainSync { vm.openPlaylist(list.id) }; Thread.sleep(3500); shot("x5_playlist"); colour(vm, "playlist open"); device.pressBack(); Thread.sleep(2500); colour(vm, "back from the playlist"); shot("x6_back")
        tap(By.desc("Library")); Thread.sleep(2500); shot("x7_library"); colour(vm, "Library"); tap(By.desc("Home")); Thread.sleep(1500)
        ins.runOnMainSync { vm.setSearchQuery("Saiyaara") }; val a0 = System.currentTimeMillis(); while (vm.uiState.value.searchAlbumResults.isEmpty() && System.currentTimeMillis() - a0 < 20_000) Thread.sleep(300)
        vm.uiState.value.searchAlbumResults.firstOrNull()?.let { a -> ins.runOnMainSync { vm.openAlbum(a) }; Thread.sleep(4000); shot("x8_album"); colour(vm, "album open"); device.pressBack(); Thread.sleep(1500) } ?: log("no album to open"); ins.runOnMainSync { vm.clearSearch() }; Thread.sleep(2500); colour(vm, "back from the album"); shot("x9_home_again")
        val s = runBlocking { AppDatabase.getInstance(context).playlistDao().getSongs(list.id).first() }; ins.runOnMainSync { vm.playSong(com.shyan.dreamin.data.model.Song(id = s.songId, title = s.title, artist = s.artist, artworkUrl = s.artworkUrl)) }; Thread.sleep(9000); shot("y1_playing"); colour(vm, "a song plays", isOwn = false)
        assertTrue("$wrong", wrong.isEmpty())
    }
    private fun MusicPlayerViewModel.position(): Long { val f = MusicPlayerViewModel::class.java.getDeclaredField("controller").apply { isAccessible = true }; return (f.get(this) as? androidx.media3.common.Player)?.currentPosition ?: -1L }
    private companion object { const val LONG = "https://open.spotify.com/playlist/37i9dQZF1DX0XUfTFmNBRM?si=1"; const val SHORT = "https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M" }
}
