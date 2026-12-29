package com.shyan.dreamin

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Window
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.shyan.dreamin.data.local.AppDatabase
import com.shyan.dreamin.data.local.PlayDetailsDatabase
import com.shyan.dreamin.data.local.entity.PlayHistoryEntity
import com.shyan.dreamin.data.model.LyricsState
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.util.Collections
import com.shyan.dreamin.data.local.entity.*
import com.shyan.dreamin.data.queue.PlaybackQueueStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** The search of the full lists in the real app, also without a connection. */
class FinderReal {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private lateinit var activity: MainActivity
    private lateinit var vm: MusicPlayerViewModel
    private var songs = emptyList<Song>()
    private val w get() = activity.window.decorView.width.toFloat()
    private val h get() = activity.window.decorView.height.toFloat()

    private fun log(s: String) = Log.i("GLASS", s)
    private fun shot(name: String, width: Int = 1080) {
        val b = ins.uiAutomation.takeScreenshot() ?: return
        val out = java.io.ByteArrayOutputStream()
        Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), width, width * b.height / b.width, true).compress(Bitmap.CompressFormat.JPEG, 88, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(12) }
    }
    private fun touch(action: Int, x: Float, y: Float, down: Long) =
        ins.uiAutomation.injectInputEvent(MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }, false)
    private fun tapAt(x: Float, y: Float, rest: Long = 1500) { val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, x, y, d); Thread.sleep(60); touch(MotionEvent.ACTION_UP, x, y, d); Thread.sleep(rest) }
    private fun drag(from: Float, to: Float, rest: Long = 900) {
        val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .5f, h * from, d)
        for (i in 1..20) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (from + (to - from) * i / 20), d); Thread.sleep(16) }
        Thread.sleep(120); touch(MotionEvent.ACTION_UP, w * .5f, h * to, d); Thread.sleep(rest)
    }
    /** The same words can be on a page below, which is drawn first, so [last] takes the one on top. */
    private fun find(what: String, last: Boolean = false): Rect? {
        var found: Rect? = null
        fun look(n: AccessibilityNodeInfo?): Rect? {
            if (n == null) return null
            if (n.contentDescription?.toString() == what || n.text?.toString() == what) Rect().also(n::getBoundsInScreen).let { if (!last) return it else found = it }
            for (i in 0 until n.childCount) look(n.getChild(i))?.let { return it }
            return null
        }
        ins.uiAutomation.clearCache()
        return look(ins.uiAutomation.rootInActiveWindow) ?: found
    }
    private fun tap(what: String, rest: Long = 1500, last: Boolean = false): Boolean {
        val r = (0 until 6).firstNotNullOfOrNull { find(what, last) ?: run { Thread.sleep(500); null } } ?: run { log("NOT FOUND $what"); return false }
        tapAt(r.exactCenterX(), r.exactCenterY(), rest); return true
    }
    private fun shell(c: String): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).bufferedReader().readText()
    private fun holding(v: android.view.View): Boolean = v.keepScreenOn || (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).any { i -> holding(g.getChildAt(i)) } } ?: false
    private fun holdsScreen(): Boolean { var r = false; ins.runOnMainSync { r = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any { holding(it.window.decorView) } }; return r }
    private fun lights() = LightCount.drawn.get(1)

    private fun start() {
        activity = ins.startActivitySync(android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        for (i in 0 until 40) { if (vm.uiState.value.userName != null) break; Thread.sleep(250) }; ins.runOnMainSync { vm.finishFirstOpening(); vm.saveUserName("Shyan") }
        for (i in 0 until 150) { songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(1000)
            if (i % 30 == 29) MusicPlayerViewModel::class.java.declaredMethods.first { it.name == "loadChart" }.apply { isAccessible = true }.invoke(vm, true) }
        log("songs ${songs.size}: ${songs.joinToString { it.title }.take(700)}")
    }
    private fun play(k: Int) { ins.runOnMainSync { vm.playSongFromList(songs[k], songs) }; Thread.sleep(9000); log("playing ${vm.uiState.value.playbackState::class.simpleName} ${vm.uiState.value.currentSong?.title}") }
    private fun openNowPlaying() = tapAt(w * .45f, h * .945f, 3000)
    private fun lyricsNow() = vm.uiState.value.lyricsState


    /** A minute of a quiet tone, so a download can really be played. */
    private fun tone(): java.io.File {
        val rate = 8000; val n = rate * 60; val f = java.io.File(ins.targetContext.filesDir, "tone.m4a")
        val b = java.nio.ByteBuffer.allocate(44 + n * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16).put("data".toByteArray()).putInt(n * 2)
        for (i in 0 until n) b.putShort((Math.sin(i * .3) * 900).toInt().toShort())
        f.writeBytes(b.array()); return f
    }
    private fun type(text: String) { shell("input text $text"); Thread.sleep(1800) }
    private fun back() { ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(1500) }
    private fun now() = vm.uiState.value.let { "${it.playbackState::class.simpleName} ${it.currentSong?.title}, queue ${PlaybackQueueStore.state.value.items.size}" }

    @org.junit.Test
    fun finder() {
        start()
        val s = songs.distinctBy { it.id }; val file = tone()
        runBlocking {
            val db = AppDatabase.getInstance(ins.targetContext)
            List(40) { s[it % s.size].copy(id = if (it < s.size) s[it].id else "f$it") }.forEachIndexed { i, x -> db.favoriteDao().insert(FavoriteEntity(x.id, x.title, x.artist, x.artworkUrl, 1000L - i)) }
            s.take(9).forEachIndexed { i, x -> db.downloadDao().insertDownload(DownloadedSongEntity(songId = x.id, title = x.title, artist = x.artist, artworkUrl = x.artworkUrl, duration = 60_000L, localFilePath = file.path, downloadedAt = 1000L - i)) }
        }
        play(2); tap("Library", 4000); drag(.75f, .35f); drag(.75f, .5f); shot("e1_library", 720)
        tap("All 40", 3000); shot("e2_favourites")
        val word = s[3].title.split(' ', '(').first { it.length > 2 }.lowercase().filter { it.isLetter() }
        tap("Search favourites", 2500); shot("e3_keyboard", 720); type(word); shot("e4_found")
        log("typed $word, field ${find("Clear search")}")
        back(); shot("e5_back_hides_keyboard", 540); back(); shot("e6_back_clears", 540)
        repeat(3) { drag(.8f, .3f) }; shot("e7_pinned"); measure("scrolling favourites") { repeat(8) { drag(if (it % 4 < 2) .8f else .35f, if (it % 4 < 2) .35f else .8f, 100) } }
        repeat(6) { drag(.35f, .85f, 300) }
        back(); drag(.75f, .35f); drag(.75f, .35f); shell("svc wifi disable"); shell("svc data disable"); Thread.sleep(6000)
        tap("All 9", 3000); shot("f1_downloads_offline")
        tap("Search downloads", 2000); type(word); shot("f2_found_offline", 720)
        tap("Play these songs", 6000); log("offline, play what was found: ${now()}"); shot("f3_playing", 540); back(); shot("f4_back_on_the_list", 540)
        tap("Clear search", 1200); tap("Shuffle these songs", 6000); log("offline, shuffle all: ${now()}"); back()
        ins.runOnMainSync { vm.playNext() }; Thread.sleep(5000); log("offline, next: ${now()}")
        shell("svc wifi enable"); shell("svc data enable"); Thread.sleep(3000)
        ins.runOnMainSync { vm.toggleLightBackground() }; Thread.sleep(4000); shot("g1_light_off"); drag(.7f, .4f); shot("g2_light_off_pinned"); ins.runOnMainSync { vm.toggleLightBackground() }
        Thread.sleep(1500); activity.finish()
    }

    private fun hold(what: String) { val r = find(what) ?: run { log("NOT FOUND $what"); return }; val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, r.exactCenterX(), r.exactCenterY(), d); Thread.sleep(900); touch(MotionEvent.ACTION_UP, r.exactCenterX(), r.exactCenterY(), d); Thread.sleep(6000) }
    private fun files() = java.io.File(ins.targetContext.filesDir, "downloads").listFiles().orEmpty().filter { it.length() > 0 }.joinToString { "${it.length() / 1000} kB" }
    private fun music() = shell("ls -l /sdcard/Music/Dreamin").lines().count { it.contains("m4a") || it.contains("opus") }
    private fun until(seconds: Int, done: () -> Boolean): Int { val from = SystemClock.uptimeMillis(); while (!done() && SystemClock.uptimeMillis() - from < seconds * 1000L) Thread.sleep(250); return ((SystemClock.uptimeMillis() - from) / 1000).toInt() }
    private fun downloads() = vm.uiState.value.downloadedSongs.size

    /** The playlist page, Home's button, picking favourites and the downloads in the real app. */
    private fun seed(): List<Song> {
        start(); val s = songs.distinctBy { it.id }; val db = AppDatabase.getInstance(ins.targetContext)
        log("before anything is saved: ${find("Shuffle my songs") != null} ${find("Play a random trending song") != null}")
        ins.runOnMainSync { vm.createPlaylist("Gym", null) }; Thread.sleep(1500); ins.runOnMainSync { vm.createPlaylist("Blue Pill", null) }; Thread.sleep(2000)
        val gym = vm.uiState.value.playlists.first { it.name == "Gym" }.id; val pill = vm.uiState.value.playlists.first { it.name == "Blue Pill" }.id
        runBlocking {
            com.shyan.dreamin.data.local.PlaylistRepository(db.playlistDao()).apply { addSongs(gym, s.take(3)); addSongs(pill, List(316) { val x = s[it % s.size]; if (it < s.size) x else x.copy(id = "f$it", title = "${x.title.substringBefore(" (")} ${it / s.size + 1}") }) }
            repeat(3) { n -> s.drop(4).take(6).forEach { db.playHistoryDao().insert(PlayHistoryEntity(songId = it.id, title = it.title, artist = it.artist, artworkUrl = it.artworkUrl, durationMs = 200_000L, playedAt = System.currentTimeMillis() - 86_400_000L * 3 - 3_600_000L * n)) } }
        }
        Thread.sleep(2000); return s
    }
    @org.junit.Test
    fun options() {
        val s = seed()
        shot("h1_home", 540)
        var t = SystemClock.uptimeMillis(); tap("Shuffle my songs", 0); val took = until(20) { PlaybackQueueStore.state.value.items.size > 100 }; val q = PlaybackQueueStore.state.value.items
        log("SHUFFLE ${q.size} songs, ${q.map { it.id }.distinct().size} different, after about ${SystemClock.uptimeMillis() - t} ms ($took s)"); Thread.sleep(9000); log(now()); shot("h2_now_playing", 540)
        back(); Thread.sleep(1200); shot("h3_home_again", 540); hold("Shuffle my songs"); log("held: ${now()}, from the charts ${vm.uiState.value.currentSong?.id in s.map { it.id }}"); back(); Thread.sleep(1500)
        tap("Library", 3000); shot("i1_library", 720); ins.runOnMainSync { vm.openPlaylist(vm.uiState.value.playlists.first { it.name == "Blue Pill" }.id) }; Thread.sleep(250); shot("i2_opening", 540); Thread.sleep(3500); shot("i3_playlist"); lightRuns("playlist page")
        measure("scrolling 316 songs") { repeat(8) { drag(if (it % 4 < 2) .8f else .35f, if (it % 4 < 2) .35f else .8f, 100) } }
        repeat(2) { drag(.8f, .3f) }
        run { val d = SystemClock.uptimeMillis(); val x = w - 25f; var y = h * .135f; touch(MotionEvent.ACTION_DOWN, x, y, d); repeat(25) { y += h * .018f; touch(MotionEvent.ACTION_MOVE, x, y, d); Thread.sleep(40) }; Thread.sleep(700); shot("i4_quick"); touch(MotionEvent.ACTION_UP, x, y, d); Thread.sleep(1200) }
        tap("Search in playlist", 2000); type(s[3].title.split(' ', '(').first { it.length > 2 }.lowercase().filter { it.isLetter() }); shot("i5_search", 720); back(); back(); shot("i6_place_restored", 540)
        repeat(9) { drag(.25f, .9f, 250) }; Thread.sleep(800); tap("Edit playlist", 1800); shot("i7_edit", 720)
        find("Reorder")?.let { r -> val d = SystemClock.uptimeMillis(); val x = r.exactCenterX(); var y = r.exactCenterY(); touch(MotionEvent.ACTION_DOWN, x, y, d); Thread.sleep(700); repeat(20) { y += h * .0105f; touch(MotionEvent.ACTION_MOVE, x, y, d); Thread.sleep(30) }; Thread.sleep(300); shot("i8_dragging", 540); touch(MotionEvent.ACTION_UP, x, y, d); Thread.sleep(1500) } ?: log("NOT FOUND a handle")
        log("order now ${vm.uiState.value.openPlaylistSongs.take(5).joinToString { it.title.take(14) }}"); tap("Done", 1500)
        openNowPlaying(); shot("i9_song_over_playlist", 540); back(); Thread.sleep(300); shot("j1_closing", 540); Thread.sleep(2500); shot("j2_playlist_again", 540); lightRuns("playlist after the song"); back(); Thread.sleep(200); shot("j3_leaving", 540); Thread.sleep(2000); shot("j4_library", 540); lightRuns("library")
        activity.finish()
    }
    @org.junit.Test
    fun phone() {
        val s = seed(); ins.runOnMainSync { vm.playSongFromList(s[2], s) }; Thread.sleep(6000); tap("Library", 3000)
        repeat(2) { drag(.75f, .35f) }; shot("k1_empty_cards", 720); tap("Pick songs", 3500); shot("k2_pick")
        val picks = vm.uiState.value.topSongs.take(3); picks.take(2).forEach { tap(it.displayTitle, 1200) }; shot("k3_picked", 720); log("favourites ${vm.uiState.value.favorites.joinToString { it.title }}"); back()
        repeat(2) { drag(.75f, .35f) }; tap("Download a playlist", 3500); shot("l1_sheet", 720); tap("Gym", 2500); shot("l2_sheet_gym", 720); tap("Download now", 1500); shot("l3_downloading", 720)
        log("DOWNLOADS ${downloads()} after ${until(150) { downloads() == 3 }} s: ${files()}, in Music ${music()}"); Thread.sleep(1500); shot("l4_done", 720)
        tap("All 3", 2500); shot("m1_downloads"); fun remove() { tap("Select songs", 1200); tap("Select all", 1000); shot("m2_selected", 720); tap("Remove 3 from this phone", 1200) }
        remove(); shot("m3_removed", 720); log("removed, files still ${files()}, listed ${downloads()}"); tap("Undo", 2000); log("undone, listed ${downloads()}, ${files()}"); Thread.sleep(3000)
        remove(); Thread.sleep(16_000); log("GONE listed ${downloads()}, files '${files()}', in Music ${music()}"); shot("m4_gone", 540); back()
        shell("cmd netpolicy set metered-network AndroidWifi true"); val net = shell("cmd wifi status").lines().firstOrNull { "SSID" in it }.orEmpty().take(120); log("wifi $net")
        Thread.sleep(3000); repeat(2) { drag(.75f, .35f) }; tap("Download a playlist", 3000); tap("Gym", 2500); shot("n1_metered", 720); tap("Wait for Wi-Fi", 2500); shot("n2_waiting", 720); Thread.sleep(8000); log("WAITING plan ${vm.downloadPlan.value?.songs?.size}, wifi only ${vm.downloadPlan.value?.onlyOnWifi}, listed ${downloads()}")
        shell("cmd netpolicy set metered-network AndroidWifi false"); log("BY ITSELF ${downloads()} after ${until(120) { downloads() == 3 }} s, plan ${vm.downloadPlan.value}"); shot("n3_arrived", 540)
        shell("svc wifi disable"); shell("svc data disable"); Thread.sleep(6000); tap("Home", 3000); shot("o1_home_offline", 540); tap("Shuffle my songs", 8000); val on = vm.uiState.value.downloadedSongs.map { it.id }.toSet()
        log("OFFLINE ${now()}, first three on the phone ${PlaybackQueueStore.state.value.items.take(3).all { it.id in on }}"); shell("svc wifi enable"); shell("svc data enable"); Thread.sleep(3000); activity.finish()
    }
    /** The song's part of the bottom bar: its button and its text, on the screen and near the bottom. */
    private fun bar(where: String): Boolean {
        val text = vm.uiState.value.let { it.currentSong ?: it.lastSession?.song }?.displayTitle
        val b = find("Pause", true) ?: find("Play", true); val shown = text != null && allAt(text).any { it.top > h * .88f }
        log("BAR on $where: song $shown, button ${b != null && b.top > h * .88f}, page ${ins.uiAutomation.rootInActiveWindow?.packageName}"); return shown
    }
    private fun allAt(text: String): List<Rect> {
        val r = mutableListOf<Rect>()
        fun look(n: AccessibilityNodeInfo?) { if (n == null) return; if (n.text?.toString() == text || n.contentDescription?.toString() == text) r += Rect().also(n::getBoundsInScreen); for (i in 0 until n.childCount) look(n.getChild(i)) }
        ins.uiAutomation.clearCache(); look(ins.uiAutomation.rootInActiveWindow); return r
    }
    private fun words(): List<String> {
        val r = mutableListOf<Pair<Int, String>>()
        fun look(n: AccessibilityNodeInfo?) { if (n == null) return; val t = n.text?.toString(); if (t != null) { val b = Rect().also(n::getBoundsInScreen); if (b.top < h * .85f) r += b.top to t }; for (i in 0 until n.childCount) look(n.getChild(i)) }
        ins.uiAutomation.clearCache(); look(ins.uiAutomation.rootInActiveWindow); return r.sortedBy { it.first }.map { it.second }
    }
    /** Opens the song from the bar, closes it again, and looks whether the page is as it was. */
    private fun thereAndBack(where: String, name: String) {
        shot(name, 540); if (!bar(where)) return
        val before = words(); openNowPlaying(); val open = find("Pause", true) ?: find("Play", true); log("tapped: button now at ${open?.top?.div(h)}"); if (name == "p1_playlist") shot("p2_song", 540)
        back(); Thread.sleep(1500); val after = words(); log("BACK to $where: same place ${before == after}" + if (before != after) " $before / $after" else "")
    }
    @org.junit.Test
    fun bar() {
        val s = seed(); ins.runOnMainSync { vm.playSongFromList(s[2], s) }; Thread.sleep(7000)
        ins.runOnMainSync { vm.toggleFavoriteFor(s[0]); vm.toggleFavoriteFor(s[1]); vm.downloadMany(s.take(2), false) }; Thread.sleep(9000)
        tap("Library", 3000); val pill = vm.uiState.value.playlists.first { it.name == "Blue Pill" }.id
        ins.runOnMainSync { vm.openPlaylist(pill) }; Thread.sleep(3000); repeat(2) { drag(.8f, .3f) }; thereAndBack("the playlist", "p1_playlist")
        tap("Edit playlist", 1800); shot("p3_edit", 540); log("edit: ${words().takeLast(3)}"); tap("Done", 1500)
        repeat(24) { drag(.85f, .1f, 40) }; run { val d = SystemClock.uptimeMillis(); val x = w - 25f; var y = h * .16f; touch(MotionEvent.ACTION_DOWN, x, y, d); repeat(50) { y += h * .016f; touch(MotionEvent.ACTION_MOVE, x, y, d); Thread.sleep(20) }; touch(MotionEvent.ACTION_UP, x, y, d); Thread.sleep(1200) }; repeat(4) { drag(.8f, .2f) }; shot("p4_last_song", 540)
        ins.runOnMainSync { vm.openArtistProfile(s[2].artist.substringBefore(",").trim()) }; Thread.sleep(9000); repeat(1) { drag(.8f, .4f) }; thereAndBack("an artist over the playlist", "q1_artist"); repeat(8) { drag(.85f, .2f, 200) }; Thread.sleep(1200); shot("q2_artist_end", 540); back(); log("after back, playlist ${vm.uiState.value.openPlaylistId}, artist ${vm.uiState.value.selectedArtistProfile?.name}")
        ins.runOnMainSync { vm.closePlaylist(); vm.openAlbumForSong(s[2]) }; Thread.sleep(9000); log("album ${vm.uiState.value.selectedAlbum?.title} ${vm.uiState.value.selectedAlbum?.songs?.size}"); drag(.8f, .4f); thereAndBack("an album", "q3_album"); repeat(5) { drag(.85f, .2f, 200) }; Thread.sleep(1200); shot("q4_album_end", 540)
        tap("Library", 2500, last = true); log("Library button closes the album: ${vm.uiState.value.selectedAlbum == null}"); shot("q5_library", 540)
        tap("Friday", 3000); thereAndBack("a night", "r1_night"); back(); Thread.sleep(800)
        repeat(2) { drag(.75f, .35f) }; tap("All 2", 3000); thereAndBack("a full list", "r2_list"); back(); Thread.sleep(6000)
        activity.finish()
    }
    /** After the app was closed: nothing plays yet, and the bar has the last song. */
    @org.junit.Test
    fun again() {
        start(); Thread.sleep(3000); val last = vm.uiState.value.lastSession; log("AGAIN current ${vm.uiState.value.currentSong?.title}, last ${last?.song?.title} at ${last?.positionMs}")
        shot("u1_home", 540); tap("Library", 2500); ins.runOnMainSync { vm.openPlaylist(vm.uiState.value.playlists.first { it.name == "Blue Pill" }.id) }; Thread.sleep(3000); shot("u2_playlist"); bar("the playlist after a restart")
        val b = allAt("Play").filter { it.top > h * .88f }.firstOrNull(); log("play button $b"); if (b != null) tapAt(b.exactCenterX(), b.exactCenterY(), 9000); log("after Play in the bar: ${now()}, at ${vm.progressFlow.value.currentPositionMs}, now playing open ${bar("the playlist, playing")}"); shot("u3_playing", 540)
        activity.finish()
    }
    private fun saved(id: Long) = runBlocking { com.shyan.dreamin.data.local.PlaylistRepository(AppDatabase.getInstance(ins.targetContext).playlistDao()).getSongs(id) }.take(5).joinToString { it.id }
    private fun shown() = vm.uiState.value.openPlaylistSongs.take(5).joinToString { it.id }
    /** Drags the first song down three times: as it is, with a cover arriving halfway, and at once again. */
    @org.junit.Test
    fun dragging() {
        val s = seed(); val pill = vm.uiState.value.playlists.first { it.name == "Blue Pill" }.id
        ins.runOnMainSync { vm.openPlaylist(pill) }; Thread.sleep(3500); tap("Edit playlist", 1800)
        repeat(3) { n ->
            val was = shown(); val r = allAt("Reorder").minByOrNull { it.top } ?: run { log("NOT FOUND a handle"); return@repeat }
            val d = SystemClock.uptimeMillis(); val x = r.exactCenterX(); var y = r.exactCenterY(); touch(MotionEvent.ACTION_DOWN, x, y, d); Thread.sleep(500)
            for (i in 1..20) { y += h * .0105f; touch(MotionEvent.ACTION_MOVE, x, y, d); Thread.sleep(40); if (n == 1 && i == 14) { ins.runOnMainSync { vm.updateSongArtworkAcrossApp(s[5].id, s[0].artworkUrl + "?n") }; Thread.sleep(1500) } }
            Thread.sleep(400); val held = shown(); touch(MotionEvent.ACTION_UP, x, y, d); Thread.sleep(if (n == 0) 3000 else 1200)
            log("DRAG $n: $was | held $held | dropped ${shown()} | saved ${saved(pill)} | kept ${held != was && held == shown() && held == saved(pill)}")
        }
        shot("v1_dragged", 540); activity.finish()
    }
    /** Lyrics open, then through the songs and back again, where the lyrics are there at once and can be shorter. */
    @org.junit.Test
    fun lyricskip() {
        start(); play(0); openNowPlaying(); ins.runOnMainSync { vm.toggleLyricsView() }
        val lines = LinkedHashMap<String, Int>()
        fun look() { val t = vm.uiState.value.currentSong?.title.orEmpty(); val l = lyricsNow(); lines[t] = (l as? LyricsState.Success)?.lines?.size ?: 0 }
        repeat(8) { Thread.sleep(6000); look(); if (it == 1) shot("w1_lyrics", 540); if (it < 7) ins.runOnMainSync { vm.playNext() } }
        log("LYRICS $lines, open ${vm.uiState.value.isLyricsViewOpen}")
        repeat(7) { ins.runOnMainSync { vm.playPrevious() }; Thread.sleep(2600) }; shot("w2_back", 540); repeat(7) { ins.runOnMainSync { vm.playNext() }; Thread.sleep(1500) }
        log("STILL RUNNING ${now()}, lyrics open ${vm.uiState.value.isLyricsViewOpen}"); shot("w3_end", 540); activity.finish()
    }
    /** The parts that were only tried one by one: search, playlists, the page behind the cat, Library's pages and the bar. */
    @org.junit.Test
    fun together() {
        val s = seed(); ins.runOnMainSync { vm.playSongFromList(s[2], s) }; Thread.sleep(8000); ins.runOnMainSync { vm.toggleFavoriteFor(s[0]); vm.toggleFavoriteFor(s[1]) }
        shot("a1_home", 540); thereAndBack("Home", "a2_home"); lightRuns("home after Now Playing")
        val q = "\u0b95\u0ba4\u0bcd\u0ba4\u0bbf"; ins.runOnMainSync { vm.activateSearch(); vm.setSearchQuery(q) }; val t = SystemClock.uptimeMillis()
        until(15) { !vm.uiState.value.isSearching && vm.uiState.value.searchTop.query == q }; log("TAMIL ${SystemClock.uptimeMillis() - t} ms ${vm.uiState.value.searchTop.best}".take(300)); Thread.sleep(4000); shot("b1_tamil", 720)
        thereAndBack("the search", "b2_search")
        ins.runOnMainSync { vm.openPlaylist(vm.uiState.value.playlists.first { it.name == "Blue Pill" }.id) }; Thread.sleep(4000); shot("b3_playlist_over_search", 720); tap("Search 316 songs", 1500); type("luxury"); shot("b4_in_playlist", 540); back(); back(); back(); Thread.sleep(2500)
        log("SEARCH after the playlist: active ${vm.uiState.value.isSearchActive}, same words ${vm.uiState.value.searchQuery == q}, playlist ${vm.uiState.value.openPlaylistId}"); shot("b5_search_again", 720); lightRuns("search again")
        ins.runOnMainSync { vm.closePlaylist(); vm.clearSearch() }; Thread.sleep(2000); if (find("Your Dreamin") == null) repeat(3) { drag(.35f, .85f) }
        tap("Your Dreamin", 2500); thereAndBack("Your Dreamin", "c1_page"); repeat(4) { drag(.8f, .3f) }; shot("c2_page_end", 540); back(); Thread.sleep(800)
        tap("Library", 3000); shot("d1_library", 720); tap("Tonight", 3000); thereAndBack("a night", "d2_night"); back(); Thread.sleep(800); repeat(2) { drag(.75f, .35f) }; tap("All 2", 3000); thereAndBack("all favourites", "d3_favourites"); back()
        tap("Home", 2500); openNowPlaying(); shot("e1_song", 540); ins.runOnMainSync { vm.toggleLyricsView() }; Thread.sleep(9000); shot("e2_lyrics", 720); activity.finish()
    }
    private fun findPart(part: String): Rect? {
        fun look(n: AccessibilityNodeInfo?): Rect? { if (n == null) return null; if (n.text?.contains(part) == true) return Rect().also(n::getBoundsInScreen); for (i in 0 until n.childCount) look(n.getChild(i))?.let { return it }; return null }
        ins.uiAutomation.clearCache(); return look(ins.uiAutomation.rootInActiveWindow)
    }
    private fun where() = vm.uiState.value.let { "playlist ${it.openPlaylistId}, album ${it.selectedAlbum?.title}, artist ${it.selectedArtistProfile?.name}, search ${it.isSearchActive} '${it.searchQuery}' ${it.searchQuery.length}" }
    /** Pages opened over a search, and the back key from each. Then the pages that the first try missed. */
    @org.junit.Test
    fun over() {
        val s = seed(); ins.runOnMainSync { vm.playSongFromList(s[2], s) }; Thread.sleep(8000); ins.runOnMainSync { vm.toggleFavoriteFor(s[0]); vm.toggleFavoriteFor(s[1]) }
        val q = "\u0b95\u0ba4\u0bcd\u0ba4\u0bbf"; ins.runOnMainSync { vm.activateSearch(); vm.setSearchQuery(q) }; until(15) { !vm.uiState.value.isSearching && vm.uiState.value.searchTop.query == q }; Thread.sleep(3000); log("0 ${where()}"); back(); log("keyboard away: ${where()}"); shot("a1_search", 540)
        thereAndBack("the search", "a2_search"); log("1 ${where()}")
        val r = findPart("All 7 songs") ?: findPart("songs"); if (r != null) tapAt(r.exactCenterX(), r.exactCenterY(), 5000); log("album from the search: ${where()}"); shot("b1_album", 540); back(); log("back from it: ${where()}"); shot("b2_back", 540)
        ins.runOnMainSync { vm.openPlaylist(vm.uiState.value.playlists.first { it.name == "Blue Pill" }.id) }; Thread.sleep(3500); log("playlist over it: ${where()}"); tap("Search 316 songs", 1500); type("luxury"); log("typed: ${where()}")
        repeat(4) { back(); log("back ${it + 1}: ${where()}"); if (it > 0) shot("c${it + 1}", 540) }
        ins.runOnMainSync { vm.closePlaylist(); vm.clearSearch() }; Thread.sleep(1500)
        tap("Library", 3000); findPart(" songs, until")?.let { tapAt(w * .4f, it.top - h * .035f, 3500) } ?: log("NOT FOUND a night"); thereAndBack("a night", "d2_night"); back(); Thread.sleep(800); repeat(1) { drag(.75f, .5f) }; tap("All 2", 3500); thereAndBack("all favourites", "d3_favourites"); back(); Thread.sleep(1000)
        tap("Home", 2500); openNowPlaying(); shot("e1_song", 540); ins.runOnMainSync { vm.toggleLyricsView() }; Thread.sleep(9000); shot("e2_lyrics", 720); back(); back(); Thread.sleep(1500); shot("e3_home", 540); log("end ${where()}"); activity.finish()
    }
    /** The Sleep page: opened from the song, the timer running to its end, and the way back. */
    @org.junit.Test
    fun sleeppage() {
        start(); play(2); openNowPlaying(); shot("z0_song", 540); tap("Sleep timer", 2500); if (find("Got it") != null) tap("Got it", 1200); shot("z1_no_timer", 720)
        ins.runOnMainSync { vm.setSleepTimer(1) }; val t = SystemClock.uptimeMillis(); for (i in 1..3) { Thread.sleep(11_000); shot("z2_$i", 540) }
        until(60) { vm.uiState.value.playbackState !is com.shyan.dreamin.data.model.PlaybackState.Playing }; log("SLEEP ended after ${SystemClock.uptimeMillis() - t} ms: ${vm.uiState.value.playbackState::class.simpleName}, done ${vm.uiState.value.sleepTimerDoneMs}"); Thread.sleep(4000); shot("z3_done", 720)
        back(); back(); Thread.sleep(1500); shot("z4_after", 540); log("SLEEP page left, app running ${ins.uiAutomation.rootInActiveWindow?.packageName}"); activity.finish()
    }
    private fun lightRuns(where: String) { val a = LightCount.drawn.get(0); Thread.sleep(3000); log("LIGHT on the $where: ${(LightCount.drawn.get(0) - a) / 3f} pictures/s") }

    private fun measure(label: String, act: () -> Unit) {
        val totals = Collections.synchronizedList(mutableListOf<Double>()); val thread = HandlerThread("metrics").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, m, _ -> totals += m.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6 }
        val from = SystemClock.uptimeMillis(); ins.runOnMainSync { activity.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
        act(); ins.runOnMainSync { activity.window.removeOnFrameMetricsAvailableListener(listener) }
        val s = totals.toList().sorted(); log("SPEED $label | %.1f frames/s | frame ms p50 %.0f p90 %.0f".format(s.size * 1000.0 / (SystemClock.uptimeMillis() - from), s.getOrElse(s.size / 2) { -1.0 }, s.getOrElse(s.size * 9 / 10) { -1.0 })); thread.quitSafely()
    }
}
