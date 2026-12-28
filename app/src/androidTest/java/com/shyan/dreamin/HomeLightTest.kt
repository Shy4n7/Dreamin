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
import com.shyan.dreamin.data.model.PlaybackState
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import java.util.Collections

private val ins = InstrumentationRegistry.getInstrumentation()
private fun log(s: String) = Log.i("GLASS", s)

private fun shot(name: String, width: Int = 540) {
    val b = ins.uiAutomation.takeScreenshot() ?: return
    val out = java.io.ByteArrayOutputStream()
    Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), width, width * b.height / b.width, true).compress(Bitmap.CompressFormat.JPEG, 90, out)
    android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(12) }
}

private fun touch(action: Int, x: Float, y: Float, down: Long) {
    val e = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }
    ins.uiAutomation.injectInputEvent(e, false)
}

private fun find(node: AccessibilityNodeInfo?, text: String): Rect? {
    node ?: return null
    if (node.contentDescription?.contains(text) == true) return Rect().also { node.getBoundsInScreen(it) }
    for (i in 0 until node.childCount) find(node.getChild(i), text)?.let { return it }
    return null
}

private fun counts() = "light frames home ${LightCount.drawn.get(0)} now playing ${LightCount.drawn.get(1)}"

/** Pictures of the real app, with the app's clock moved by hand and real time given to the light in between. */
class HomeLightPictures {
    @get:org.junit.Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<MainActivity>()

    private fun run(ms: Int, restMs: Long = 4) = repeat(ms / 16) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(restMs) }

    private lateinit var vm: MusicPlayerViewModel

    private fun start(plays: List<Int>, noSong: Boolean = false) {
        rule.mainClock.autoAdvance = false
        vm = ViewModelProvider(rule.activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        var songs = emptyList<Song>()
        for (i in 0 until 40) { run(480); songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(700) }
        log("songs ${songs.size}")
        if (noSong) { run(2000); Thread.sleep(1500); run(300); shot("a_nosong") }
        for (k in plays) {
            ins.runOnMainSync { vm.playSongFromList(songs[k], songs) }
            for (i in 0 until 25) { run(160); if (vm.uiState.value.playbackState is PlaybackState.Playing) break; Thread.sleep(400) }
            run(600); Thread.sleep(1200)
        }
        run(4500); Thread.sleep(400)
        log("playing ${vm.uiState.value.playbackState::class.simpleName} ${vm.uiState.value.currentSong?.title}, ${counts()}")
    }

    private fun away() {
        ins.targetContext.startActivity(android.content.Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)); Thread.sleep(6000)
        val back = android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        ins.targetContext.startActivity(back); Thread.sleep(2500); run(1200); Thread.sleep(900)
    }

    @org.junit.Test
    fun home() {
        start(listOf(2, 11, 3, 6, 0, 4), noSong = true)
        shot("b_playing")
        LightCount.waves = true; run(400); Thread.sleep(300); shot("c_playing_waves"); LightCount.waves = false
        ins.runOnMainSync { vm.togglePlayPause() }; run(4500); Thread.sleep(900)
        shot("d_paused")
        val before = LightCount.drawn.get(0); run(2000); Thread.sleep(500); log("frames in 2 s of pause: ${LightCount.drawn.get(0) - before}")
        away(); shot("k_paused_after_background")
        ins.runOnMainSync { vm.togglePlayPause() }; run(3500); Thread.sleep(300)
        val w = rule.activity.window.decorView.width; val h = rule.activity.window.decorView.height
        val d2 = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, w * .02f, h * .7f, d2)
        for (i in 1..4) { touch(MotionEvent.ACTION_MOVE, w * .02f, h * (.7f - i * .02f), d2); run(16); Thread.sleep(60) }
        val held = LightCount.drawn.get(0)
        for (i in 5..18) { touch(MotionEvent.ACTION_MOVE, w * .02f, h * (.7f - i * .02f), d2); run(16); Thread.sleep(60) }
        log("light frames while scrolling ${LightCount.drawn.get(0) - held}")
        touch(MotionEvent.ACTION_UP, w * .02f, h * .34f, d2); run(1500); Thread.sleep(300); shot("j_scrolled")
        away(); shot("k_playing_after_background"); log("done ${counts()}")
    }

    @org.junit.Test
    fun opening() {
        start(listOf(2, 4))
        val w = rule.activity.window.decorView.width; val h = rule.activity.window.decorView.height
        val down = SystemClock.uptimeMillis()
        val home = LightCount.drawn.get(0)
        touch(MotionEvent.ACTION_DOWN, w * .3f, h * .888f, down); Thread.sleep(60); touch(MotionEvent.ACTION_UP, w * .3f, h * .888f, down); Thread.sleep(400)
        for (f in 0 until 30) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(150); if (f in listOf(1, 3, 5, 7, 9, 11, 14, 18, 22, 28)) { shot("f_open_%02d".format(f)); log("open $f: ${counts()}") } }
        log("home frames while opening ${LightCount.drawn.get(0) - home}, ${counts()}")
        run(2500); Thread.sleep(300); shot("g_nowplaying")
        val near = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, w * .5f, h * .2f, near)
        for (i in 1..12) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (.2f + i * .02f), near); run(16); Thread.sleep(40) }
        run(100); Thread.sleep(300); shot("g_pulled")
        touch(MotionEvent.ACTION_UP, w * .5f, h * .44f, near); Thread.sleep(200)
        for (f in 0 until 30) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(150); if (f in listOf(1, 5, 9, 13, 18, 24)) { shot("h_close_%02d".format(f)); log("close $f: ${counts()}") } }
        run(1500); Thread.sleep(300); shot("i_home_again"); log("closed, ${counts()}")
    }
}

/** How fast the real app is on Home with the light on and off, on the real clock. */
class HomeLightSpeed {
    private fun measure(activity: MainActivity, label: String, seconds: Int = 8, during: () -> Unit = {}) {
        val totals = Collections.synchronizedList(mutableListOf<Double>()); val gpu = Collections.synchronizedList(mutableListOf<Double>())
        val thread = HandlerThread("metrics").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, m, _ -> totals += m.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6; gpu += m.getMetric(FrameMetrics.GPU_DURATION) / 1e6 }
        val home = LightCount.drawn.get(0); val np = LightCount.drawn.get(1)
        val cpu = android.os.Process.getElapsedCpuTime()
        ins.runOnMainSync { activity.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
        val end = SystemClock.uptimeMillis() + seconds * 1000
        while (SystemClock.uptimeMillis() < end) { during(); Thread.sleep(50) }
        ins.runOnMainSync { activity.window.removeOnFrameMetricsAvailableListener(listener) }
        val s = totals.toList().sorted(); val g = gpu.toList().sorted()
        fun p(l: List<Double>, x: Double) = l.getOrNull((l.size * x).toInt().coerceAtMost(l.size - 1)) ?: -1.0
        log("$label: %.1f app frames a second, frame ms p50 %.1f p90 %.1f, gpu p50 %.1f, light frames a second home %.1f now playing %.1f, cpu %.0f%%".format(
            s.size / seconds.toDouble(), p(s, .5), p(s, .9), p(g, .5), (LightCount.drawn.get(0) - home) / seconds.toDouble(), (LightCount.drawn.get(1) - np) / seconds.toDouble(),
            (android.os.Process.getElapsedCpuTime() - cpu) / 10.0 / seconds))
        thread.quitSafely()
    }

    private fun swipe(w: Int, h: Int, up: Boolean) {
        val d = SystemClock.uptimeMillis(); val from = if (up) .62f else .3f; val to = if (up) .3f else .62f
        touch(MotionEvent.ACTION_DOWN, w * .02f, h * from, d)
        for (i in 1..20) { touch(MotionEvent.ACTION_MOVE, w * .02f, h * (from + (to - from) * i / 20), d); Thread.sleep(16) }
        touch(MotionEvent.ACTION_UP, w * .02f, h * to, d)
    }

    @org.junit.Test
    fun speed() {
        val intent = android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = ins.startActivitySync(intent) as MainActivity
        val vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        var songs = emptyList<Song>()
        for (i in 0 until 40) { songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(1000) }
        ins.runOnMainSync { vm.playSongFromList(songs[0], songs) }
        Thread.sleep(15_000)
        log("songs ${songs.size}, ${vm.uiState.value.playbackState::class.simpleName}, ${counts()}")
        val w = activity.window.decorView.width; val h = activity.window.decorView.height
        fun round(name: String) {
            measure(activity, "$name, playing")
            var up = false
            measure(activity, "$name, playing and scrolling") { up = !up; swipe(w, h, up) }
        }
        repeat(2) { n ->
            round("light on $n")
            ins.runOnMainSync { vm.toggleLightBackground() }; Thread.sleep(3000)
            round("light off $n")
            ins.runOnMainSync { vm.toggleLightBackground() }; Thread.sleep(3000)
        }
        ins.runOnMainSync { vm.togglePlayPause() }; Thread.sleep(6000)
        measure(activity, "light on, paused")
        ins.runOnMainSync { vm.toggleLightBackground() }; Thread.sleep(3000)
        measure(activity, "light off, paused")
        log("state ${vm.uiState.value.playbackState::class.simpleName}")
        activity.finish()
    }
}
