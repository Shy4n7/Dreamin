package com.shyan.dreamin

import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.FrameMetrics
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Real app, real network, real clock. Test branch only. */
class SearchReal {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val name = InstrumentationRegistry.getArguments().getString("label") ?: "app"
    private lateinit var activity: MainActivity
    private lateinit var vm: MusicPlayerViewModel
    private fun touch(action: Int, x: Float, y: Float, down: Long) =
        ins.uiAutomation.injectInputEvent(MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }, false)

    private fun open(isPlaying: Boolean) {
        activity = ins.startActivitySync(android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        for (i in 0 until 40) { if (vm.uiState.value.userName != null) break; Thread.sleep(250) }; ins.runOnMainSync { vm.finishFirstOpening(); vm.saveUserName("Shyan") }
        var songs = emptyList<Song>()
        for (i in 0 until 40) { songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(1000) }
        if (isPlaying && songs.isNotEmpty()) { ins.runOnMainSync { vm.playSongFromList(songs[2], songs) }; Thread.sleep(12_000) }
        Log.i("GLASS", "$name ${vm.uiState.value.playbackState::class.simpleName}, ${songs.size} charts")
    }
    private fun search() { ins.runOnMainSync { vm.clearSearch() }; Thread.sleep(900); ins.runOnMainSync { vm.activateSearch() }; Thread.sleep(1500) }

    /** Presses the keys of [text], and tells how long each took from the press to the picture that shows it. */
    private fun type(text: String, gapMs: Long): List<Long> {
        val keys = KeyCharacterMap.load(KeyCharacterMap.VIRTUAL_KEYBOARD).getEvents(text.toCharArray()).toList()
        val took = mutableListOf<Long>()
        for (e in keys) {
            val at = SystemClock.uptimeMillis()
            ins.uiAutomation.injectInputEvent(KeyEvent(at, at, e.action, e.keyCode, 0, e.metaState), true)
            if (e.action != KeyEvent.ACTION_DOWN) continue
            val shown = CountDownLatch(1)
            activity.runOnUiThread { val v = activity.window.decorView; v.viewTreeObserver.registerFrameCommitCallback { shown.countDown() }; v.invalidate() }
            shown.await(3, TimeUnit.SECONDS); took += SystemClock.uptimeMillis() - at
            Thread.sleep((gapMs - (SystemClock.uptimeMillis() - at)).coerceAtLeast(0))
        }
        return took
    }

    @org.junit.Test
    fun typing() {
        open(isPlaying = true)
        val totals = Collections.synchronizedList(mutableListOf<Double>()); val thread = HandlerThread("metrics").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, m, _ -> totals += m.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6 }
        search(); type("ayan", 170); Thread.sleep(2500) // warms the code up
        for ((round, queries) in listOf("search opened new" to listOf("96", "selfie pulla", "kaththi", "sirikkadhey", "vikram"), "over results" to listOf("bigil", "mankatha", "arabic kuthu"))) {
            val keys = mutableListOf<Long>(); totals.clear(); val cpu = android.os.Process.getElapsedCpuTime(); var typed = 0L
            ins.runOnMainSync { activity.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
            for (q in queries) {
                if (round != "over results") search()
                val t = SystemClock.uptimeMillis(); keys += type(if (round == "over results") " $q" else q, 170); typed += SystemClock.uptimeMillis() - t
                Thread.sleep(2200)
            }
            ins.runOnMainSync { activity.window.removeOnFrameMetricsAvailableListener(listener) }
            val s = totals.toList().sorted(); keys.sort()
            fun <T> List<T>.at(p: Double) = this[(size * p).toInt().coerceAtMost(size - 1)]
            Log.i("GLASS", "TYPING $name | $round | ${keys.size} keys, ms to the screen p50 ${keys.at(.5)} p90 ${keys.at(.9)} max ${keys.last()} | ${s.size} frames p50 %.0f p90 %.0f, over 100 ms %d | cpu ${android.os.Process.getElapsedCpuTime() - cpu} ms | found ${vm.uiState.value.searchResults.size}".format(s.at(.5), s.at(.9), s.count { it > 100 }))
        }
        thread.quitSafely(); activity.finish()
    }

    private fun shot(name: String) {
        val b = ins.uiAutomation.takeScreenshot() ?: return; val out = java.io.ByteArrayOutputStream()
        android.graphics.Bitmap.createScaledBitmap(b.copy(android.graphics.Bitmap.Config.ARGB_8888, false), 720, 720 * b.height / b.width, true).compress(android.graphics.Bitmap.CompressFormat.JPEG, 88, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(12) }
    }
    private fun tap(x: Float, y: Float) { val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, x, y, d); Thread.sleep(60); touch(MotionEvent.ACTION_UP, x, y, d) }
    private fun hideKeyboard() { ins.runOnMainSync { androidx.core.view.WindowInsetsControllerCompat(activity.window, activity.window.decorView).hide(androidx.core.view.WindowInsetsCompat.Type.ime()) }; Thread.sleep(1800) }

    @org.junit.Test
    fun pages() {
        open(isPlaying = true); val w = activity.window.decorView.width.toFloat(); val h = activity.window.decorView.height.toFloat()
        search(); type("96", 150); Thread.sleep(3500); shot("r1_typing_96"); Thread.sleep(4000); shot("r1b_96_keyboard"); hideKeyboard(); shot("r2_96")
        val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .5f, h * .6f, d); for (i in 1..15) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (.6f - .02f * i), d); Thread.sleep(16) }; Thread.sleep(200); touch(MotionEvent.ACTION_UP, w * .5f, h * .3f, d); Thread.sleep(1500); shot("r3_96_scrolled")
        for ((i, q) in listOf("selfie pulla", "nee", "kaththi").withIndex()) { search(); type(q, 120); Thread.sleep(3000); hideKeyboard(); shot("r${4 + i}_${q.replace(' ', '_')}") }
        for (f in com.shyan.dreamin.data.model.SearchFilter.entries.drop(1)) { ins.runOnMainSync { vm.setSearchFilter(f) }; Thread.sleep(3000); shot("r7_${f.name}") }
        search(); type("anirudh", 120); hideKeyboard(); ins.runOnMainSync { vm.setSearchFilter(com.shyan.dreamin.data.model.SearchFilter.Artists) }; Thread.sleep(3000); shot("r8_anirudh_artists")
        tap(w * .4f, h * .2f); Thread.sleep(4000); shot("r9_artist_page"); ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(1500); shot("r9b_back")
        for ((i, q) in listOf("கத்தி", "ரவுடி பேபி").withIndex()) { val t = SystemClock.uptimeMillis(); ins.runOnMainSync { vm.setSearchFilter(com.shyan.dreamin.data.model.SearchFilter.All); vm.setSearchQuery(q) }
            while ((vm.uiState.value.isSearching || vm.uiState.value.searchTop.query != q) && SystemClock.uptimeMillis() - t < 12000) Thread.sleep(50); Log.i("GLASS", "TAMIL $i ${SystemClock.uptimeMillis() - t} ms ${vm.uiState.value.searchTop.best}"); Thread.sleep(4000); shot("r10_tamil_$i") }
        ins.runOnMainSync { vm.clearSearch() }; Thread.sleep(2500); shot("r9c_home")
        val s = vm.uiState.value; Log.i("GLASS", "end active=${s.isSearchActive} filter=${s.searchFilter}")
        activity.finish()
    }
}
