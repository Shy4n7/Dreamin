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
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import java.util.Collections

/** The same measurement for the build before and after, on the real clock. */
class BarSpeed {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val name = InstrumentationRegistry.getArguments().getString("label")
    private fun touch(action: Int, x: Float, y: Float, down: Long) =
        ins.uiAutomation.injectInputEvent(MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }, false)

    private fun measure(activity: MainActivity, label: String, seconds: Int = 10, during: () -> Unit = {}) {
        val totals = Collections.synchronizedList(mutableListOf<Double>())
        val thread = HandlerThread("metrics").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, m, _ -> totals += m.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6 }
        fun lights() = LightCount.drawn.get(0) + LightCount.drawn.get(1)
        val light = lights(); val cpu = android.os.Process.getElapsedCpuTime(); val from = SystemClock.uptimeMillis()
        ins.runOnMainSync { activity.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
        while (SystemClock.uptimeMillis() < from + seconds * 1000) { during(); Thread.sleep(50) }
        ins.runOnMainSync { activity.window.removeOnFrameMetricsAvailableListener(listener) }
        val took = (SystemClock.uptimeMillis() - from) / 1000.0
        val s = totals.toList().sorted()
        Log.i("GLASS", "SPEED $name | $label | %.1f frames/s | frame ms p50 %.0f p90 %.0f | light %.1f/s | cpu %.0f%%".format(s.size / took, s.getOrElse(s.size / 2) { -1.0 }, s.getOrElse(s.size * 9 / 10) { -1.0 }, (lights() - light) / took, (android.os.Process.getElapsedCpuTime() - cpu) / 10.0 / took))
        thread.quitSafely()
    }

    @org.junit.Test
    fun speed() {
        val activity = ins.startActivitySync(android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        var songs = emptyList<Song>()
        for (i in 0 until 40) { songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(1000) }
        ins.runOnMainSync { vm.playSongFromList(songs[0], songs) }; Thread.sleep(15_000)
        Log.i("GLASS", "$name ${vm.uiState.value.playbackState::class.simpleName} ${songs[0].title}")
        val w = activity.window.decorView.width; val h = activity.window.decorView.height
        var up = false
        measure(activity, "playing")
        measure(activity, "playing and scrolling") {
            up = !up; val d = SystemClock.uptimeMillis(); val a = if (up) .62f else .3f; val b = if (up) .3f else .62f
            touch(MotionEvent.ACTION_DOWN, w * .5f, h * a, d)
            for (i in 1..20) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (a + (b - a) * i / 20), d); Thread.sleep(16) }
            touch(MotionEvent.ACTION_UP, w * .5f, h * b, d)
        }
        ins.runOnMainSync { vm.togglePlayPause() }; Thread.sleep(6000)
        measure(activity, "paused", 8)
        fun tap(x: Float, y: Float) { val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, x, y, d); Thread.sleep(60); touch(MotionEvent.ACTION_UP, x, y, d) }
        fun shell(c: String) { ins.uiAutomation.executeShellCommand(c).close() }
        tap(w * .45f, h * .945f); Thread.sleep(6000)
        Log.i("GLASS", "$name now playing frames so far ${LightCount.drawn.get(1)}")
        measure(activity, "Now Playing, paused", 8)
        shell("input keyevent 223"); Thread.sleep(4000); measure(activity, "screen off, paused", 6)
        shell("input keyevent 224"); Thread.sleep(1500); shell("wm dismiss-keyguard"); Thread.sleep(3000)
        measure(activity, "screen on again, paused", 4)
        ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); Thread.sleep(4000)
        measure(activity, "app hidden, paused", 6)
        activity.finish()
    }

    /** What the light costs with the header in view and on Now Playing, playing and paused. */
    @org.junit.Test
    fun pausecost() {
        val activity = ins.startActivitySync(android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        var songs = emptyList<Song>()
        for (i in 0 until 40) { songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(1000) }
        ins.runOnMainSync { vm.playSongFromList(songs[2], songs) }; Thread.sleep(12_000)
        val w = activity.window.decorView.width; val h = activity.window.decorView.height
        repeat(3) { val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .5f, h * .35f, d); for (i in 1..20) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (.35f + .02f * i), d); Thread.sleep(16) }; touch(MotionEvent.ACTION_UP, w * .5f, h * .75f, d); Thread.sleep(2500) }
        Thread.sleep(3000); measure(activity, "Home with header, playing", 8)
        ins.runOnMainSync { vm.togglePlayPause() }; Thread.sleep(6000); measure(activity, "Home with header, paused", 8)
        val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .45f, h * .945f, d); Thread.sleep(60); touch(MotionEvent.ACTION_UP, w * .45f, h * .945f, d); Thread.sleep(6000)
        measure(activity, "Now Playing, paused", 8)
        ins.runOnMainSync { vm.togglePlayPause() }; Thread.sleep(5000); measure(activity, "Now Playing, playing", 8)
        activity.finish()
    }

    /** The app away from the screen for a while with a song playing, and what the light does afterwards. */
    @org.junit.Test
    fun comeback() {
        fun native() = android.os.Debug.getNativeHeapAllocatedSize() / 1_000_000
        fun java() = Runtime.getRuntime().let { (it.totalMemory() - it.freeMemory()) / 1_000_000 }
        val activity = ins.startActivitySync(android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        var songs = emptyList<Song>()
        for (i in 0 until 40) { songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(1000) }
        ins.runOnMainSync { vm.playSongFromList(songs[2], songs) }; Thread.sleep(12_000)
        val w = activity.window.decorView.width; val h = activity.window.decorView.height
        repeat(3) { val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .5f, h * .35f, d); for (i in 1..20) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (.35f + .02f * i), d); Thread.sleep(16) }; touch(MotionEvent.ACTION_UP, w * .5f, h * .75f, d); Thread.sleep(2500) }
        Thread.sleep(3000); measure(activity, "Home with header, playing", 6)
        fun leave() { ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME); Thread.sleep(3000) }
        fun back() { ins.targetContext.startActivity(android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); Thread.sleep(3000) }
        leave()
        for (i in 0..6) { Log.i("GLASS", "$name away ${i * 12} s, ${vm.uiState.value.playbackState::class.simpleName}: native ${native()} MB, java ${java()} MB, light frames ${LightCount.drawn.get(0)}"); Thread.sleep(12_000) }
        back(); measure(activity, "back, playing", 6)
        ins.runOnMainSync { vm.togglePlayPause() }; Thread.sleep(3000); leave(); Thread.sleep(8000); back(); measure(activity, "back, paused", 6)
        ins.runOnMainSync { LightCount.still = true }; Thread.sleep(3000); measure(activity, "paused, light still", 6)
        ins.runOnMainSync { LightCount.still = false }; Thread.sleep(3000); measure(activity, "paused, light moving", 6)
        repeat(3) { val n = android.os.Debug.getNativeHeapAllocatedSize(); val lines = java.io.File("/proc/self/maps").useLines { it.count() }; val k = TestReadout.mapKindsBefore(); Log.i("GLASS", "old readout took ${(android.os.Debug.getNativeHeapAllocatedSize() - n) / 1000} KB native for $lines lines: $k") }
        repeat(3) { val n = android.os.Debug.getNativeHeapAllocatedSize(); val k = TestReadout.mapKinds(); Log.i("GLASS", "new readout took ${(android.os.Debug.getNativeHeapAllocatedSize() - n) / 1000} KB native: $k") }
        Runtime.getRuntime().gc(); Thread.sleep(4000); Log.i("GLASS", "after a clean-up native ${native()} MB, java ${java()} MB")
        activity.finish()
    }

    /** How long the light behind the header stands still after Now Playing starts to close, on the real clock. */
    @org.junit.Test
    fun closing() {
        val activity = ins.startActivitySync(android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        var songs = emptyList<Song>()
        for (i in 0 until 40) { songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(1000) }
        ins.runOnMainSync { vm.playSongFromList(songs[2], songs) }; Thread.sleep(12_000)
        val w = activity.window.decorView.width; val h = activity.window.decorView.height
        fun tap(x: Float, y: Float) { val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, x, y, d); Thread.sleep(50); touch(MotionEvent.ACTION_UP, x, y, d) }
        fun swipe(a: Float, b: Float, steps: Int = 20) {
            val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .5f, h * a, d)
            for (i in 1..steps) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (a + (b - a) * i / steps), d); Thread.sleep(16) }
            touch(MotionEvent.ACTION_UP, w * .5f, h * b, d)
        }
        fun find(node: android.view.accessibility.AccessibilityNodeInfo?, label: String): android.graphics.Rect? {
            if (node == null) return null
            if (node.contentDescription?.toString() == label || node.text?.toString() == label) return android.graphics.Rect().also { node.getBoundsInScreen(it) }
            for (i in 0 until node.childCount) find(node.getChild(i), label)?.let { return it }
            return null
        }
        fun press(label: String): Boolean { val r = find(ins.uiAutomation.rootInActiveWindow, label) ?: return false.also { Log.i("GLASS", "$name nothing called $label") }; tap(r.exactCenterX(), r.exactCenterY()); return true }
        fun report(what: String, from: Long) {
            val all = LightCount.shown.filter { it.at >= from - 1500 }; val home = all.filter { it.place == com.shyan.dreamin.ui.components.LightPlace.Home && it.at >= from }
            val end = from + 3000; val seen = home.filter { it.at <= end }; val points = listOf(from) + seen.map { it.at } + end
            val gaps = points.zipWithNext { a, b -> b - a }; val steps = seen.zipWithNext { a, b -> b.time - a.time }
            val later = home.filter { it.at > end }.map { it.at }.zipWithNext { a, b -> b - a }
            Log.i("GLASS", "CLOSE $name | $what | still for ${gaps.max()} ms, from ${points[gaps.indexOf(gaps.max())] - from} ms on | pictures ${seen.size} | biggest step %.3f, usual %.3f | afterwards usual gap ${later.sorted().getOrNull(later.size / 2)} ms, longest ${later.maxOrNull()} ms".format(steps.maxOrNull() ?: 0f, steps.sorted().getOrElse(steps.size / 2) { 0f }))
        }
        for (page in listOf("Home", "Library")) {
            press(page); Thread.sleep(2500)
            repeat(3) { swipe(.35f, .75f); Thread.sleep(2000) }
            for (paused in listOf(false, true)) {
                if ((vm.uiState.value.playbackState::class.simpleName != "Playing") != paused) { ins.runOnMainSync { vm.togglePlayPause() }; Thread.sleep(4000) }
                for (way in listOf("Back", "arrow", "swipe")) {
                    val before = SystemClock.uptimeMillis(); tap(w * .45f, h * .945f); Thread.sleep(5000)
                    val open = LightCount.shown.filter { it.at > before }
                    val covered = open.count { it.place == com.shyan.dreamin.ui.components.LightPlace.Home && it.at > before + 3500 }
                    if (find(ins.uiAutomation.rootInActiveWindow, "Collapse now playing") == null) { Log.i("GLASS", "$name Now Playing did not open"); continue }
                    val top = find(ins.uiAutomation.rootInActiveWindow, "Collapse now playing")!!.exactCenterY() / h
                    val from = SystemClock.uptimeMillis()
                    when (way) { "Back" -> ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); "arrow" -> press("Collapse now playing"); else -> swipe(top, top + .5f, 14) }
                    Thread.sleep(5500)
                    val gone = find(ins.uiAutomation.rootInActiveWindow, "Collapse now playing") == null
                    report("$page, ${if (paused) "paused" else "playing"} (${vm.uiState.value.playbackState::class.simpleName}), $way${if (gone) "" else ", NOT CLOSED"}", from)
                    if (covered > 0) Log.i("GLASS", "$name $covered pictures for the covered header")
                    if (!gone) { ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(3000) }
                }
            }
        }
        activity.finish()
    }

    /** How long the light behind the header stands still while Home and Library are pulled, refreshed, scrolled and covered. */
    @org.junit.Test
    fun moments() {
        val activity = ins.startActivitySync(android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        var songs = emptyList<Song>()
        for (i in 0 until 40) { songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(1000) }
        Thread.sleep(3000)
        val w = activity.window.decorView.width; val h = activity.window.decorView.height
        fun tap(x: Float, y: Float) { val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, x, y, d); Thread.sleep(50); touch(MotionEvent.ACTION_UP, x, y, d) }
        fun drag(from: Float, by: Float, steps: Int, holdMs: Long, back: Boolean = false) {
            val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .5f, from, d)
            for (i in 1..steps) { touch(MotionEvent.ACTION_MOVE, w * .5f, from + by * i / steps, d); Thread.sleep(16) }
            Thread.sleep(holdMs)
            if (back) for (i in steps downTo 0) { touch(MotionEvent.ACTION_MOVE, w * .5f, from + by * i / steps, d); Thread.sleep(16) }
            touch(MotionEvent.ACTION_UP, w * .5f, if (back) from else from + by, d)
        }
        fun labels(node: android.view.accessibility.AccessibilityNodeInfo?): List<String> = if (node == null) listOf("no window") else listOfNotNull(node.contentDescription?.toString(), node.text?.toString()) + (0 until node.childCount).flatMap { if (node.getChild(it) == null) emptyList() else labels(node.getChild(it)) }
        fun find(node: android.view.accessibility.AccessibilityNodeInfo?, label: String): android.graphics.Rect? {
            if (node == null) return null
            if (node.contentDescription?.toString()?.startsWith(label) == true || node.text?.toString()?.startsWith(label) == true) return android.graphics.Rect().also { node.getBoundsInScreen(it) }
            for (i in 0 until node.childCount) find(node.getChild(i), label)?.let { return it }
            return null
        }
        fun press(label: String): Boolean {
            var r: android.graphics.Rect? = null; for (i in 0 until 10) { r = find(ins.uiAutomation.rootInActiveWindow, label); if (r != null) break; Thread.sleep(300) }
            if (r == null) return false.also { Log.i("GLASS", "$name nothing called $label in ${labels(ins.uiAutomation.rootInActiveWindow).take(14)}") }; tap(r.exactCenterX(), r.exactCenterY()); return true
        }
        fun back() { ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK) }
        fun report(what: String, from: Long, end: Long = SystemClock.uptimeMillis()) {
            val seen = LightCount.shown.filter { it.place == com.shyan.dreamin.ui.components.LightPlace.Home && it.at in from..end }
            var was = LightCount.covers.lastOrNull { it.first <= from }?.second ?: false; var since = from; val hidden = mutableListOf<LongRange>()
            for ((at, now) in LightCount.covers.filter { it.first in from..end }) { if (was) hidden += since..at; was = now; since = at }
            if (was) hidden += since..end
            fun covered(a: Long, b: Long) = hidden.sumOf { (minOf(b, it.last) - maxOf(a, it.first)).coerceAtLeast(0) }
            val points = listOf(from) + seen.map { it.at } + end
            val gaps = points.zipWithNext { a, b -> b - a - covered(a, b) }; val steps = seen.zipWithNext { a, b -> b.time - a.time }
            val worst = gaps.indexOf(gaps.max())
            Log.i("GLASS", "MOMENT $name | $what | still for ${gaps.max()} ms, from ${points[worst] - from} of ${end - from} ms on | second longest ${gaps.sortedDescending().getOrNull(1)} | usual gap ${gaps.sorted()[gaps.size / 2]} ms | light moved %.2f, biggest step %.3f | header folded ${covered(from, end)} ms".format((seen.lastOrNull()?.time ?: 0f) - (seen.firstOrNull()?.time ?: 0f), steps.maxOrNull() ?: 0f))
        }
        fun during(what: String, ms: Long, act: () -> Unit) { val from = SystemClock.uptimeMillis(); act(); Thread.sleep(ms); report(what, from) }
        fun state() = vm.uiState.value.playbackState::class.simpleName
        during("the first song ever starts", 12_000) { ins.runOnMainSync { vm.playSongFromList(songs[2], songs) } }
        repeat(3) { drag(h * .35f, h * .4f, 20, 0); Thread.sleep(2500) }
        run {
            during("Home, listening page opens", 1000) { press("Recognize music") }; Thread.sleep(3000); during("Home, listening page closes", 3500) { back() }
            for (n in 1..2) { var up = false
                measure(activity, "scrolling the header in and out, $n", 10) { up = !up; drag(if (up) h * .6f else h * .45f, if (up) -h * .15f else h * .15f, 14, 0) }
                repeat(2) { drag(h * .35f, h * .4f, 20, 0); Thread.sleep(2500) } }
            during("Home to Library", 3000) { press("Library") }; during("Library to Home", 3000) { press("Home") }
        }
        for (page in listOf("Library")) {
            if (page == "Library") { press(page); Thread.sleep(3000) }
            for (paused in listOf(false, true)) {
                if ((state() != "Playing") != paused) { ins.runOnMainSync { vm.togglePlayPause() }; Thread.sleep(4000) }
                val at = "$page, ${if (paused) "paused" else "playing"} (${state()})"
                during("$at, nothing happens", 5000) { }
                during("$at, pulled down 1.5 s and let go", 6000) { drag(h * .4f, h * .3f, 30, 1500) }
                Log.i("GLASS", "$name loading ${vm.uiState.value.isLoadingChart}")
                for (i in 0 until 40) { if (!vm.uiState.value.isLoadingChart) break; Thread.sleep(1000) }
                Thread.sleep(2000)
                during("$at, pulled a little and put back", 3000) { drag(h * .4f, h * .1f, 20, 800, back = true) }
                during("$at, header half folded, held", 1500) { drag(h * .6f, -h * .04f, 20, 1500, back = true) }
                during("$at, scrolled away and back", 3500) { drag(h * .7f, -h * .35f, 16, 300); Thread.sleep(1500); drag(h * .35f, h * .5f, 16, 0) }
                repeat(2) { drag(h * .35f, h * .4f, 20, 0); Thread.sleep(2500) }
            }
            if (page == "Home") {
                ins.runOnMainSync { vm.togglePlayPause() }; Thread.sleep(4000)
                during("Home, song menu", 3000) { press("More options") }; during("Home, song menu closes", 3000) { back() }
                during("Home, search opens", 4000) { tap(w * .5f, w * .33f) }; during("Home, search closes", 4000) { if (!press("Close search")) back() }
                if (find(ins.uiAutomation.rootInActiveWindow, "Recognize music") == null) back(); Thread.sleep(2000)
                during("Home, listening page opens", 1000) { press("Recognize music") }; Thread.sleep(3000); during("Home, listening page closes", 3500) { back() }
                var up = false
                measure(activity, "scrolling the header in and out", 10) { up = !up; drag(if (up) h * .6f else h * .45f, if (up) -h * .15f else h * .15f, 14, 0) }
                repeat(2) { drag(h * .35f, h * .4f, 20, 0); Thread.sleep(2500) }
                during("Home to Library", 3000) { press("Library") }; during("Library to Home", 3000) { tap(w * .1f, h * .945f) }
            }
        }
        activity.finish()
    }

    private fun shot(name: String) {
        val b = ins.uiAutomation.takeScreenshot() ?: return; val out = java.io.ByteArrayOutputStream()
        b.copy(android.graphics.Bitmap.Config.ARGB_8888, false).compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(12) }
    }

    /** Scrolls away from the header and back, and opens and closes the search, on the real clock. */
    @org.junit.Test
    fun header() {
        val activity = ins.startActivitySync(android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        var songs = emptyList<Song>()
        for (i in 0 until 40) { songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(1000) }
        ins.runOnMainSync { vm.playSongFromList(songs[2], songs) }; Thread.sleep(12_000)
        val w = activity.window.decorView.width; val h = activity.window.decorView.height
        fun swipe(a: Float, b: Float) {
            val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .5f, h * a, d)
            for (i in 1..20) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (a + (b - a) * i / 20), d); Thread.sleep(16) }
            touch(MotionEvent.ACTION_UP, w * .5f, h * b, d); Thread.sleep(2500)
        }
        repeat(3) { swipe(.35f, .75f) }; Thread.sleep(2000); shot("x1_top")
        swipe(.75f, .35f); Thread.sleep(3000); val far = LightCount.drawn.get(0); Thread.sleep(3000); Log.i("GLASS", "light frames in 3 s while scrolled away ${LightCount.drawn.get(0) - far}"); shot("x2_folded")
        repeat(3) { swipe(.35f, .75f) }; Thread.sleep(1500); shot("x3_back_at_top")
        val t = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .5f, w * .33f, t); Thread.sleep(60); touch(MotionEvent.ACTION_UP, w * .5f, w * .33f, t); Thread.sleep(4000); shot("x4_search")
        ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(1500); shot("x4_search_no_keyboard")
        ins.runOnMainSync { if (vm.uiState.value.toString().contains("isSearchActive=true")) activity.onBackPressedDispatcher.onBackPressed() }
        Thread.sleep(2500); shot("x5_search_closed")
        ins.runOnMainSync { vm.togglePlayPause() }; Thread.sleep(6000); shot("y1_paused"); Thread.sleep(25_000); shot("y2_paused_later")
        val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .45f, h * .945f, d); Thread.sleep(60); touch(MotionEvent.ACTION_UP, w * .45f, h * .945f, d); Thread.sleep(6000)
        shot("z1_now_playing_paused"); Thread.sleep(25_000); shot("z2_now_playing_paused_later")
        activity.finish()
    }

    /** A playlist of 15 songs, scrolled to its end and back on the real clock while a song plays. */
    @org.junit.Test
    fun playlist() {
        val activity = ins.startActivitySync(android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        var songs = emptyList<Song>()
        for (i in 0 until 40) { songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(1000) }
        ins.runOnMainSync { vm.playSongFromList(songs[0], songs) }; Thread.sleep(8_000)
        ins.runOnMainSync { vm.createPlaylist("Night drive", null) }; Thread.sleep(2000)
        val id = vm.uiState.value.playlists.first { it.name == "Night drive" }.id
        ins.runOnMainSync { songs.take(15).forEach { vm.addSongToPlaylist(id, it) } }; Thread.sleep(4000)
        ins.runOnMainSync { vm.openPlaylist(id) }; Thread.sleep(5000)
        val w = activity.window.decorView.width; val h = activity.window.decorView.height
        measure(activity, "playlist open")
        var n = 0
        measure(activity, "scrolling the playlist", 20) {
            val up = (n++ / 4) % 2 == 0; val d = SystemClock.uptimeMillis(); val a = if (up) .72f else .3f; val b = if (up) .3f else .72f
            touch(MotionEvent.ACTION_DOWN, w * .5f, h * a, d)
            for (i in 1..12) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (a + (b - a) * i / 12), d); Thread.sleep(16) }
            touch(MotionEvent.ACTION_UP, w * .5f, h * b, d)
        }
        ins.runOnMainSync { }
        Log.i("GLASS", "$name playlist done")
        activity.finish()
    }
}
