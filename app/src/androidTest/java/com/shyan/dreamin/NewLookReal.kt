package com.shyan.dreamin

import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.shyan.dreamin.data.local.*
import com.shyan.dreamin.data.local.entity.*
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.data.service.PaletteMemoryCache
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import java.time.LocalDate
import java.time.ZoneId
import java.util.regex.Pattern
import kotlinx.coroutines.runBlocking
import org.junit.Test

/** Home, Rewind and the song's colour in the real app, with real Tamil songs. */
class NewLookReal {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val device = UiDevice.getInstance(ins); private val context get() = ins.targetContext
    private lateinit var vm: MusicPlayerViewModel
    private fun log(s: String) { Log.i("GLASS", s) }
    private fun shot(name: String, width: Int = 720) {
        Thread.sleep(900); val b = ins.uiAutomation.takeScreenshot() ?: return; val out = java.io.ByteArrayOutputStream()
        Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), width, width * b.height / b.width, true).compress(Bitmap.CompressFormat.JPEG, 86, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(12) }
    }
    private fun has(what: BySelector, wait: Long = 8_000) = device.wait(Until.hasObject(what), wait) == true
    private fun tap(what: BySelector, wait: Long = 8_000): Boolean { val o = device.wait(Until.findObject(what), wait); if (o == null) { log("NOT FOUND $what"); shot("missing_" + System.currentTimeMillis() % 1000); return false }; val c = o.visibleCenter; device.click(c.x, c.y); Thread.sleep(1500); return true }
    private fun hold(what: BySelector) { val o = device.wait(Until.findObject(what), 5000) ?: return log("NOT FOUND $what"); val c = o.visibleCenter; device.swipe(c.x, c.y, c.x, c.y, 160); Thread.sleep(1500) }
    private fun main(run: () -> Unit) = ins.runOnMainSync(run)
    private fun down(n: Int = 1) { repeat(n) { device.swipe(540, 1650, 540, 750, 25) }; Thread.sleep(1200) }
    private fun up(n: Int = 4) { repeat(n) { device.swipe(540, 750, 540, 1700, 12) }; Thread.sleep(1500) }
    private fun find(query: String): List<Song> { main { vm.activateSearch(); vm.setSearchQuery(query) }; Thread.sleep(6000); var r = emptyList<Song>(); for (i in 0 until 15) { r = vm.uiState.value.searchResults; if (r.isNotEmpty()) break; Thread.sleep(1000) }; return r }
    private fun hue(song: Song): FloatArray { val hsv = FloatArray(3); runBlocking { android.graphics.Color.colorToHSV(PaletteMemoryCache.extractPaletteTriad(context, song.artworkUrl).dominant, hsv) }; return hsv }
    private fun play(song: Song, all: List<Song>) { main { vm.playSongFromList(song, all) }; for (i in 0 until 40) { if (vm.uiState.value.playbackState is PlaybackState.Playing) break; Thread.sleep(500) }; Thread.sleep(3000); log("playing ${song.title}: ${vm.uiState.value.playbackState::class.simpleName}, colour ${Integer.toHexString(vm.uiState.value.dominantColor)}") }
    private fun closePopups() { if (has(By.text("Not now"), 2500)) tap(By.text("Not now")) }

    @Test fun look() {
        val a = ins.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity; vm = ViewModelProvider(a)[MusicPlayerViewModel::class.java]
        tap(By.text("Start without one")); main { vm.saveUserName("Shyan") }; Thread.sleep(4000); shot("a0_new_home")
        val songs = (find("Anirudh Ravichander") + find("Govind Vasantha") + find("GV Prakash Tamil")).distinctBy { it.id }; main { vm.clearSearch() }
        log("songs ${songs.size}: ${songs.joinToString { it.title }.take(900)}")
        val hues = songs.associateWith { runCatching { hue(it) }.getOrDefault(floatArrayOf(0f, 0f, 0f)) }
        val red = songs.firstOrNull { it.title.startsWith("Ala Bolelo") } ?: hues.entries.filter { (_, h) -> h[1] > .55f && h[2] > .25f && (h[0] < 14 || h[0] > 346) }.maxByOrNull { it.value[1] * it.value[2] }?.key
        val yellow = hues.entries.filter { (_, h) -> h[1] > .5f && h[2] > .3f && h[0] in 30f..62f }.maxByOrNull { it.value[1] * it.value[2] }?.key
        log("red ${red?.title}, yellow ${yellow?.title}")
        val db = AppDatabase.getInstance(context); val repo = PlaylistRepository(db.playlistDao()); val zone = ZoneId.systemDefault(); val today = LocalDate.now()
        runBlocking {
            val id = repo.createPlaylist("Blue Pill", songs[0].artworkUrl, "37i9dQZF1DX"); repo.addSongs(id, songs)
            suspend fun heard(day: LocalDate, hour: Int, min: Int, s: Song) = db.playHistoryDao().insert(PlayHistoryEntity(songId = s.id, title = s.title, artist = s.artist, artworkUrl = s.artworkUrl, durationMs = 240_000, playedAt = day.atTime(hour, min).atZone(zone).toInstant().toEpochMilli()))
            for ((back, n) in listOf(1 to 25, 2 to 9, 3 to 1, 5 to 14, 8 to 5)) for (i in 0 until n) heard(today.minusDays(back.toLong()), 20 + i * 5 / 60, i * 5 % 60, songs[(i * back + i / 6) % minOf(songs.size, 12)])
            songs.take(4).forEach { s -> main { vm.toggleFavoriteFor(s) } }
        }
        Thread.sleep(6000); shot("a1_home", 1080); log("last three: ${vm.uiState.value.recentlyPlayed.take(3).joinToString { it.title }}; top: ${vm.uiState.value.topSongs.joinToString { it.title }}")
        log("covers read as: ${device.findObjects(By.descContains("one of your top songs")).joinToString { it.contentDescription }}")
        device.findObjects(By.descContains("one of your top songs")).firstOrNull()?.let { val c = it.visibleCenter; device.swipe(c.x, c.y, c.x, c.y, 160); Thread.sleep(2000) }; shot("a2_cover_menu"); device.pressBack(); Thread.sleep(1200)
        down(); shot("a3_home_mid"); down(4); shot("a4_home_end"); if (tap(By.text("Edit Home"))) { shot("a5_your_home"); device.pressBack(); Thread.sleep(1200) }; up()
        tap(By.desc("Library")); Thread.sleep(2000); shot("b1_library", 1080); if (tap(By.text("All nights"))) { shot("b2_rewind", 1080); tap(By.text("Last night")); shot("b3_night"); down(2); shot("b4_night_down"); device.pressBack(); Thread.sleep(1200); device.pressBack(); Thread.sleep(1200) }
        if (tap(By.desc("New playlist"))) { shot("b5_new_playlist"); tap(By.text("From Spotify")); shot("b6_from_spotify"); tap(By.text("Cancel")) }
        for ((name, song) in listOf("red" to red, "yellow" to yellow)) { song ?: continue
            tap(By.desc("Home")); play(song, songs); closePopups(); up(1); shot("c1_${name}_home", 1080); down(); shot("c2_${name}_home_mid")
            tap(By.desc("Library")); Thread.sleep(1500); up(1); shot("c3_${name}_library"); down(2); if (tap(By.textContains("All 4"), 3000)) { shot("c4_${name}_favourites"); device.pressBack(); Thread.sleep(1200) }
            val list = vm.uiState.value.playlists.first().id; main { vm.openPlaylist(list) }; Thread.sleep(2500); shot("c5_${name}_playlist"); if (name == "red") { tap(By.descStartsWith("Sort")); shot("c5b_sort"); device.pressBack(); Thread.sleep(800) }; main { vm.closePlaylist() }; Thread.sleep(1200)
            main { if (!vm.uiState.value.currentSongIsFavorite) vm.toggleFavorite() }; device.click((device.displayWidth * .45).toInt(), (device.displayHeight * .945).toInt()); Thread.sleep(3000); shot("c6_${name}_now_playing"); device.pressBack(); Thread.sleep(1500) }
        main { vm.openArtistProfile("Anirudh Ravichander") }; Thread.sleep(7000); shot("d1_artist"); main { vm.closeArtistProfile() }; Thread.sleep(1000)
        main { vm.openAlbumForSong(songs[0]) }; Thread.sleep(7000); shot("d2_album"); main { vm.closeAlbum() }; Thread.sleep(1000)
        tap(By.desc("Home")); up(1); if (tap(By.desc("Recognize music"))) { shot("d3_recognize"); device.pressBack() }
        log("done")
    }
}
