package com.shyan.dreamin

import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.InputDevice
import android.view.MotionEvent
import android.view.Window
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.shyan.dreamin.data.local.AppDatabase
import com.shyan.dreamin.data.local.entity.DownloadedSongEntity
import com.shyan.dreamin.data.local.entity.FavoriteEntity
import com.shyan.dreamin.data.local.entity.PlaylistEntity
import com.shyan.dreamin.data.local.entity.PlaylistSongEntity
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import kotlinx.coroutines.runBlocking
import java.util.Collections

val PLAYLISTS = listOf("Blue Pill", "Night drive", "Gym", "Rain", "Study", "Sunday", "Old Tamil", "Bus rides", "Slow ones")

/** The same Library for every build: playlists, favourites and downloads made from Home's songs. */
fun fillLibrary(songs: List<Song>, playlists: Int, favourites: Int, downloads: Int) = runBlocking {
    val c = InstrumentationRegistry.getInstrumentation().targetContext
    val db = AppDatabase.getInstance(c)
    val s = songs.distinctBy { it.id }
    PLAYLISTS.take(playlists).forEachIndexed { p, name ->
        val id = db.playlistDao().insertPlaylist(PlaylistEntity(name = name, createdAt = 100L - p))
        db.playlistDao().insertSongs(List(minOf(s.size, 6 + p * 3)) { s[(it + p * 4) % s.size] }.distinctBy { it.id }.mapIndexed { i, x -> PlaylistSongEntity(playlistId = id, songId = x.id, title = x.title, artist = x.artist, artworkUrl = x.artworkUrl, position = i) })
    }
    List(favourites) { s[(it + 3) % s.size].copy(id = if (it + 3 < s.size) s[it + 3].id else "f$it") }.forEachIndexed { i, x -> db.favoriteDao().insert(FavoriteEntity(x.id, x.title, x.artist, x.artworkUrl, 1000L - i)) }
    val file = java.io.File(c.filesDir, "test-download.m4a").apply { writeBytes(ByteArray(4096)) }
    List(downloads) { s[(it + 9) % s.size] }.distinctBy { it.id }.forEachIndexed { i, x -> db.downloadDao().insertDownload(DownloadedSongEntity(songId = x.id, title = x.title, artist = x.artist, artworkUrl = x.artworkUrl, duration = 200_000L, localFilePath = file.path, downloadedAt = 1000L - i)) }
}

/** The build before and after, on the real clock. */
class LibrarySpeed {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val name = InstrumentationRegistry.getArguments().getString("label")
    private lateinit var activity: MainActivity
    private val w get() = activity.window.decorView.width
    private val h get() = activity.window.decorView.height
    private fun lights() = LightCount.drawn.get(0) + LightCount.drawn.get(1)
    private fun touch(action: Int, x: Float, y: Float, down: Long) =
        ins.uiAutomation.injectInputEvent(MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }, false)
    private fun tap(x: Float, y: Float) { val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, x, y, d); Thread.sleep(60); touch(MotionEvent.ACTION_UP, x, y, d) }
    private fun tab(library: Boolean) = tap(w * (if (library) .9f else .1f), h * .945f)
    private fun swipe(a: Float, b: Float) {
        val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .5f, h * a, d)
        for (i in 1..14) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (a + (b - a) * i / 14), d); Thread.sleep(16) }
        touch(MotionEvent.ACTION_UP, w * .5f, h * b, d)
    }
    private fun shell(c: String) { ins.uiAutomation.executeShellCommand(c).close() }

    private fun measure(label: String, seconds: Int = 10, during: () -> Unit = {}) {
        val totals = Collections.synchronizedList(mutableListOf<Double>())
        val thread = HandlerThread("metrics").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, m, _ -> totals += m.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6 }
        val light = lights(); val cpu = android.os.Process.getElapsedCpuTime(); val from = SystemClock.uptimeMillis()
        ins.runOnMainSync { activity.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
        while (SystemClock.uptimeMillis() < from + seconds * 1000) { during(); Thread.sleep(50) }
        ins.runOnMainSync { activity.window.removeOnFrameMetricsAvailableListener(listener) }
        val took = (SystemClock.uptimeMillis() - from) / 1000.0
        val s = totals.toList().sorted()
        Log.i("GLASS", "SPEED $name | $label | %.1f frames/s | frame ms p50 %.0f p90 %.0f p99 %.0f | light %.1f/s | cpu %.0f%%".format(s.size / took, s.getOrElse(s.size / 2) { -1.0 }, s.getOrElse(s.size * 9 / 10) { -1.0 }, s.getOrElse(s.size * 99 / 100) { -1.0 }, (lights() - light) / took, (android.os.Process.getElapsedCpuTime() - cpu) / 10.0 / took))
        thread.quitSafely()
    }

    @org.junit.Test
    fun library() {
        activity = ins.startActivitySync(android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        var songs = emptyList<Song>()
        for (i in 0 until 40) { songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(1000) }
        if (vm.uiState.value.playlists.isEmpty()) fillLibrary(songs, 9, 24, 7)
        ins.runOnMainSync { vm.playSongFromList(songs[2], songs) }; Thread.sleep(12_000)
        repeat(3) { swipe(.35f, .75f); Thread.sleep(2000) }
        measure("Home, playing", 8)
        var on = false
        measure("switching Home and Library", 16) { on = !on; tab(on); Thread.sleep(950) }
        if (!on) tab(true); Thread.sleep(3000)
        measure("Library, playing", 8)
        var n = 0
        measure("scrolling Library, playing", 14) { val up = (n++ / 3) % 2 == 0; if (up) swipe(.7f, .35f) else swipe(.35f, .7f) }
        repeat(4) { swipe(.75f, .3f); Thread.sleep(500) }; Thread.sleep(2500)
        measure("Library, scrolled away from the header", 6)
        repeat(5) { swipe(.35f, .75f); Thread.sleep(500) }; Thread.sleep(2500)
        ins.runOnMainSync { vm.togglePlayPause() }; Thread.sleep(6000)
        measure("Library, paused", 8)
        ins.runOnMainSync { vm.togglePlayPause() }; Thread.sleep(3000)
        shell("input keyevent 223"); Thread.sleep(4000); measure("Library, screen off, playing", 6)
        shell("input keyevent 224"); Thread.sleep(1500); shell("wm dismiss-keyguard"); Thread.sleep(4000)
        measure("Library, screen on again, playing", 6)
        ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); Thread.sleep(4000)
        measure("app hidden from Library, playing", 6)
        activity.finish()
    }
}
