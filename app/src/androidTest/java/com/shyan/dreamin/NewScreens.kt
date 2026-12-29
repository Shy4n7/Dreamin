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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking

/** Lyrics, Sleep and Rewind in the real app, with real songs, on the real clock. */
class NewScreens {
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
    private fun openNowPlaying() {
        repeat(3) {
            if (find("Collapse now playing") != null) return
            ins.runOnMainSync { activity.currentFocus?.clearFocus(); activity.window.insetsController?.hide(android.view.WindowInsets.Type.ime()) }; Thread.sleep(1200)
            tapAt(w * .45f, h * .945f, 3000)
        }
        log("now playing open ${find("Collapse now playing") != null}")
    }
    private fun lyricsNow() = vm.uiState.value.lyricsState

    @org.junit.Test
    fun lyrics() {
        start(); play(0); openNowPlaying(); shot("l0_now_playing", 720)
        var shown = 0
        for (k in songs.indices.take(14)) {
            if (k > 0) play(k)
            if (!vm.uiState.value.isLyricsViewOpen) ins.runOnMainSync { vm.toggleLyricsView() }
            for (i in 0 until 12) { if (lyricsNow() !is LyricsState.Loading) break; Thread.sleep(1000) }
            val s = lyricsNow(); log("lyrics of ${songs[k].title}: ${s::class.simpleName} ${(s as? LyricsState.Success)?.let { "${it.lines.size} lines, synced ${it.isSynced}" }}")
            if (s is LyricsState.Success && s.isSynced) {
                val at = s.lines.getOrNull(s.lines.size / 3)?.timestampMs ?: 0L
                ins.runOnMainSync { vm.seekTo(at + 400) }; Thread.sleep(2600); shot("l${k}_timed")
                if (shown++ == 0) { drag(.6f, .45f, 700); shot("l${k}_scrolled"); Thread.sleep(7500); shot("l${k}_back", 540) }
            } else shot("l${k}_${s::class.simpleName}", 720)
            if (shown >= 4) break
        }
        ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(1500); shot("l9_closed", 540)
        activity.finish()
    }

    /** The same page with lines written for the picture. */
    @org.junit.Test
    fun ownlines() {
        start(); play(3); openNowPlaying()
        val words = listOf("The last bus left an hour ago", "I know your window by its light", "Bring the big umbrella", "Stay a while, let it rain", "I will walk you home again", "Slowly, by the river road", "Nobody is counting time", "The street lamps count for us and for everyone who is still awake tonight", "Your sleeve is wet, and mine", "Say the name of every shop",
            "Until we reach your gate", "மழை நிற்கும் வரை இங்கே இரு", "உன் ஜன்னல் வெளிச்சம் எனக்குத் தெரியும்", "மெதுவாக நடப்போம்", "தெரு விளக்குகள் நமக்காக எரிகின்றன", "வீடு வரும் வரை பேசு", "Say it once again")
        @Suppress("UNCHECKED_CAST") val ui = MusicPlayerViewModel::class.java.getDeclaredField("_uiState").apply { isAccessible = true }.get(vm) as kotlinx.coroutines.flow.MutableStateFlow<com.shyan.dreamin.data.model.PlayerUiState>
        fun put(state: LyricsState) = ins.runOnMainSync { ui.value = ui.value.copy(isLyricsViewOpen = true, lyricsState = state) }
        val lines = words.mapIndexed { i, t -> com.shyan.dreamin.data.model.LyricLine(8_000L + i * 7_000L, t) }
        for ((k, at) in listOf(3 to 3, 5 to 12, 4 to 7)) { play(k); put(LyricsState.Success(lines)); ins.runOnMainSync { vm.seekTo(8_000L + at * 7_000L + 300) }; Thread.sleep(3500); shot("o${k}_line$at") }
        for (i in 0..5) { if (i == 0) ins.runOnMainSync { vm.seekTo(8_000L + 6 * 7_000L - 300) }; Thread.sleep(120); shot("o5_glide$i", 540) }; Thread.sleep(3000)
        drag(.6f, .5f, 700); shot("o4_scrolled"); Thread.sleep(8000)
        put(LyricsState.Success(words.map { com.shyan.dreamin.data.model.LyricLine(0L, it) }, isSynced = false)); Thread.sleep(2500); shot("o4_untimed"); put(LyricsState.NotFound); Thread.sleep(2500); shot("o4_missing")
        activity.finish()
    }

    /** Nothing may move when Sleep opens and closes. */
    @org.junit.Test
    fun jump() {
        start(); play(1); openNowPlaying()
        for (round in 1..6) {
            val cover = find("Collapse now playing"); tap("Sleep timer", 700); val early = find("Close sleep"); Thread.sleep(2500); val late = find("Close sleep"); tap("Close sleep", 2500)
            log("round $round: now playing ${cover?.top}, sleep ${early?.top} then ${late?.top}, now playing again ${find("Collapse now playing")?.top}")
        }
        activity.finish()
    }

    @org.junit.Test
    fun sleep() {
        start(); play(1); openNowPlaying(); tap("Sleep timer", 2500); shot("s1_not_set")
        log("holds the screen without a timer: ${holdsScreen()}")
        repeat(8) { tap("Five minutes less", 120) }; Thread.sleep(400); tap("Start", 2500); shot("s2_started")
        val set = SystemClock.elapsedRealtime(); fun waitUntil(s: Int) { while (SystemClock.elapsedRealtime() - set < s * 1000L) Thread.sleep(200) }
        log("holds the screen with a timer: ${holdsScreen()}")
        val a = lights(); Thread.sleep(5000); log("light pictures per second on Sleep ${(lights() - a) / 5}")
        waitUntil(60); shot("s3_resting"); val b = lights(); Thread.sleep(5000); log("light pictures per second resting ${(lights() - b) / 5}")
        ins.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_90); Thread.sleep(5000); shot("s3_sideways", 1200); ins.uiAutomation.setRotation(android.app.UiAutomation.ROTATION_FREEZE_0); Thread.sleep(4000); shot("s3_upright", 540)
        waitUntil(165); shot("s4_half"); waitUntil(270); shot("s5_nearly")
        waitUntil(306); log("after the timer: ${vm.uiState.value.playbackState::class.simpleName}, done ${vm.uiState.value.sleepTimerDoneMs}, holds ${holdsScreen()}"); shot("s6_stopped")
        val c = lights(); val cpu = android.os.Process.getElapsedCpuTime(); Thread.sleep(20_000); log("light pictures in 20 s after the music ${lights() - c}, cpu ${(android.os.Process.getElapsedCpuTime() - cpu) / 200.0} %")
        rows("after the sleep timer")
        waitUntil(306 + 330); log("five and a half minutes after the music, holds ${holdsScreen()}"); shot("s7_let_go", 540)
        shell("input keyevent 224"); tapAt(w * .5f, h * .5f, 1500); shot("s8_awake", 720)
        tap("End of song", 1500); shot("s9_end_of_song", 540); log("holds with end of song, music paused: ${holdsScreen()}"); tap("End of song", 1000); log("holds after turning it off: ${holdsScreen()}")
        tap("Close sleep", 1500); shot("s10_closed", 540); log("holds after closing: ${holdsScreen()}")
        activity.finish()
    }

    private fun rows(label: String) = runBlocking {
        val r = AppDatabase.getInstance(ins.targetContext).playHistoryDao().getAll().first(); val d = PlayDetailsDatabase.getInstance(ins.targetContext).dao().details().first()
        log("$label: ${r.takeLast(4).joinToString { "${it.title} from ${java.util.Date(it.playedAt)} heard ${d.firstOrNull { x -> x.historyId == it.id }?.heardMs}" }}")
    }

    @org.junit.Test
    fun rewind() {
        start()
        runBlocking {
            val dao = AppDatabase.getInstance(ins.targetContext).playHistoryDao(); val today = LocalDate.now(); val counts = listOf(13, 22, 5, 10, 0, 15, 4, 0, 8, 31)
            for (n in counts.size downTo 1) { var t = today.minusDays(n.toLong()).atTime(LocalTime.of(21, 10 + n * 4)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                repeat(counts[n - 1]) { k -> if (n == 2 && k == 5) t += 35 * 60_000L; val s = songs[if (n == 2 && k in listOf(2, 4, 11)) 2 else (k * 5 + n * 3) % songs.size]; t += 200_000L + 13_000L * (k % 5); dao.insert(PlayHistoryEntity(songId = s.id, title = s.title, artist = s.artist, artworkUrl = s.displayArtworkUrl, durationMs = 200_000L + 13_000L * (k % 5), playedAt = t)) } }
        }
        play(3); Thread.sleep(30_000); rows("still playing")
        tap("Library", 6000); shot("r1_library")
        tap("All nights", 9000); shot("r2_nights")
        find("Rewind"); val name = LocalDate.now().minusDays(2).dayOfWeek.getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.getDefault()); tap(name, 5000); shot("r3_night")
        drag(.8f, .35f); shot("r4_scrolled", 720); drag(.35f, .8f); drag(.35f, .8f)
        tap("Add this night to a playlist", 1500); shot("r5_add", 720); ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(1200)
        ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(1200); shot("r6_back_on_nights", 540)
        ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(1200); shot("r7_back_on_library", 540)
        ins.runOnMainSync { vm.togglePlayPause() }; Thread.sleep(2000); rows("after a pause"); ins.runOnMainSync { vm.togglePlayPause() }; Thread.sleep(8000)
        ins.runOnMainSync { vm.playNext() }; Thread.sleep(8000); rows("after a skip")
        tap("Rewind", 100); activity.finish()
    }

    private fun measure(label: String, seconds: Int = 10) {
        val totals = Collections.synchronizedList(mutableListOf<Double>()); val thread = HandlerThread("metrics").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, m, _ -> totals += m.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6 }
        val light = lights(); val took = LightCount.ms.get(); val cpu = android.os.Process.getElapsedCpuTime(); val from = SystemClock.uptimeMillis()
        ins.runOnMainSync { activity.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper)) }
        Thread.sleep(seconds * 1000L)
        ins.runOnMainSync { activity.window.removeOnFrameMetricsAvailableListener(listener) }
        val t = (SystemClock.uptimeMillis() - from) / 1000.0; val s = totals.toList().sorted(); val n = lights() - light
        log("SPEED $label | %.1f frames/s | frame ms p50 %.0f p90 %.0f | light %.1f/s, %.1f ms each | cpu %.0f%%".format(s.size / t, s.getOrElse(s.size / 2) { -1.0 }, s.getOrElse(s.size * 9 / 10) { -1.0 }, n / t, (LightCount.ms.get() - took).toDouble() / n.coerceAtLeast(1), (android.os.Process.getElapsedCpuTime() - cpu) / 10.0 / t))
        thread.quitSafely()
    }

    /** Lyrics with normal, fast and long lines, on their own, in the app that is given by the label. */
    @org.junit.Test
    fun lyricscost() {
        val label = InstrumentationRegistry.getArguments().getString("label"); val blur = InstrumentationRegistry.getArguments().getString("blur")
        runCatching { Class.forName("com.shyan.dreamin.ui.screens.LyricsTune").getField("mode").setInt(null, blur?.toInt() ?: 1) }
        start(); play(3); openNowPlaying()
        @Suppress("UNCHECKED_CAST") val ui = MusicPlayerViewModel::class.java.getDeclaredField("_uiState").apply { isAccessible = true }.get(vm) as kotlinx.coroutines.flow.MutableStateFlow<com.shyan.dreamin.data.model.PlayerUiState>
        val short = listOf("The last bus left an hour ago", "I know your window by its light", "மழை நிற்கும் வரை இங்கே இரு", "Stay a while, let it rain", "Slowly, by the river road")
        val long = listOf("The street lamps count for us and for everyone who is still awake tonight by the river", "உன் ஜன்னல் வெளிச்சம் எனக்குத் தெரியும், நீ இன்னும் விழித்திருக்கிறாய் என்று நினைக்கிறேன்")
        fun run(name: String, words: List<String>, every: Long) {
            val lines = List((200_000 / every).toInt()) { i -> com.shyan.dreamin.data.model.LyricLine(5_000L + i * every, words[i % words.size]) }
            ins.runOnMainSync { ui.value = ui.value.copy(isLyricsViewOpen = true, lyricsState = LyricsState.Success(lines)); vm.seekTo(20_000L) }; Thread.sleep(5000)
            measure("$label | $name", 12)
        }
        run("a line in 3 s", short, 3000); run("two lines a second", short, 500); run("long lines in 2 s", long, 2000)
        activity.finish()
    }

    @org.junit.Test
    fun cost() {
        start(); play(0); openNowPlaying(); Thread.sleep(3000)
        repeat(2) { round ->
            measure("Now Playing $round")
            ins.runOnMainSync { vm.toggleLyricsView() }; Thread.sleep(6000); measure("Lyrics $round, ${lyricsNow()::class.simpleName}"); ins.runOnMainSync { vm.toggleLyricsView() }; Thread.sleep(2500)
            tap("Sleep timer", 2500); if (round == 0) tap("Start", 1500); measure("Sleep $round"); Thread.sleep(24_000); measure("Sleep resting $round"); tapAt(w * .5f, h * .5f, 1000); tap("Close sleep", 2500)
        }
        activity.finish()
    }

    /** How long the app stands still when Lyrics opens for the first time, and again, and what it does then. */
    @org.junit.Test
    fun lyricsopen() {
        val label = InstrumentationRegistry.getArguments().getString("label"); val blur = InstrumentationRegistry.getArguments().getString("blur")
        runCatching { Class.forName("com.shyan.dreamin.ui.screens.LyricsTune").getField("mode").setInt(null, blur?.toInt() ?: 1) }
        start(); play(3); openNowPlaying(); Thread.sleep(3000)
        @Suppress("UNCHECKED_CAST") val ui = MusicPlayerViewModel::class.java.getDeclaredField("_uiState").apply { isAccessible = true }.get(vm) as kotlinx.coroutines.flow.MutableStateFlow<com.shyan.dreamin.data.model.PlayerUiState>
        val words = listOf("The last bus left an hour ago", "I know your window by its light", "மழை நிற்கும் வரை இங்கே இரு", "Stay a while, let it rain", "ਮੈਂ ਤੇਰੀ ਖਿੜਕੀ ਜਾਣਦਾ ਹਾਂ")
        val main = android.os.Looper.getMainLooper().thread
        fun opened(name: String, ms: Long = 5000, change: () -> Unit) {
            val seen = HashMap<String, Int>(); var longest = 0L; val still = mutableListOf<Long>()
            val beat = java.util.concurrent.atomic.AtomicLong(SystemClock.uptimeMillis()); val handler = Handler(android.os.Looper.getMainLooper())
            var on = true
            val ping = object : Runnable { override fun run() { val now = SystemClock.uptimeMillis(); val gap = now - beat.getAndSet(now); if (gap > longest) longest = gap; if (gap > 100) still += gap; if (on) handler.postDelayed(this, 4) } }
            handler.post(ping); Thread.sleep(300); longest = 0; still.clear()
            ins.runOnMainSync(change)
            val until = SystemClock.uptimeMillis() + ms
            while (SystemClock.uptimeMillis() < until) {
                if (SystemClock.uptimeMillis() - beat.get() > 60) main.stackTrace.let { t ->
                    val app = t.firstOrNull { it.className.startsWith("com.shyan") }?.let { "${it.fileName}:${it.lineNumber}" }
                    val low = t.firstOrNull()?.let { "${it.className.substringAfterLast('.')}.${it.methodName}" }
                    seen.merge("$app < $low", 1, Int::plus)
                }
                Thread.sleep(10)
            }
            on = false; Thread.sleep(50)
            log("OPEN $label | $name | longest stop $longest ms | stops over 100 ms: $still")
            seen.entries.sortedByDescending { it.value }.take(14).forEach { log("OPEN   $label $name ${it.value} x ${it.key}") }
        }
        fun lines(n: Int) = LyricsState.Success(List(n) { i -> com.shyan.dreamin.data.model.LyricLine(5_000L + i * 60_000L, words[i % words.size]) })
        opened("first time", 14_000) { ui.value = ui.value.copy(isLyricsViewOpen = true, lyricsState = lines(20)) }
        opened("another song") { ui.value = ui.value.copy(lyricsState = lines(21)) }
        opened("closed") { ui.value = ui.value.copy(isLyricsViewOpen = false) }
        opened("again") { ui.value = ui.value.copy(isLyricsViewOpen = true) }
        activity.finish()
    }
}
