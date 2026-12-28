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
    private fun find(what: String): Rect? {
        fun look(n: AccessibilityNodeInfo?): Rect? {
            if (n == null) return null
            if (n.contentDescription?.toString() == what || n.text?.toString() == what) return Rect().also(n::getBoundsInScreen)
            for (i in 0 until n.childCount) look(n.getChild(i))?.let { return it }
            return null
        }
        return look(ins.uiAutomation.rootInActiveWindow)
    }
    private fun tap(what: String, rest: Long = 1500): Boolean {
        val r = (0 until 6).firstNotNullOfOrNull { find(what) ?: run { Thread.sleep(500); null } } ?: run { log("NOT FOUND $what"); return false }
        tapAt(r.exactCenterX(), r.exactCenterY(), rest); return true
    }
    private fun shell(c: String): String = android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).bufferedReader().readText()
    private fun holding(v: android.view.View): Boolean = v.keepScreenOn || (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).any { i -> holding(g.getChildAt(i)) } } ?: false
    private fun holdsScreen(): Boolean { var r = false; ins.runOnMainSync { r = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).any { holding(it.window.decorView) } }; return r }
    private fun lights() = LightCount.drawn.get(1)

    private fun start() {
        activity = ins.startActivitySync(android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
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

    private fun measure(label: String, act: () -> Unit) {
        val totals = Collections.synchronizedList(mutableListOf<Double>()); val thread = HandlerThread("metrics").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, m, _ -> totals += m.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6 }
        val from = SystemClock.uptimeMillis(); ins.runOnMainSync { activity.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
        act(); ins.runOnMainSync { activity.window.removeOnFrameMetricsAvailableListener(listener) }
        val s = totals.toList().sorted(); log("SPEED $label | %.1f frames/s | frame ms p50 %.0f p90 %.0f".format(s.size * 1000.0 / (SystemClock.uptimeMillis() - from), s.getOrElse(s.size / 2) { -1.0 }, s.getOrElse(s.size * 9 / 10) { -1.0 })); thread.quitSafely()
    }
}
