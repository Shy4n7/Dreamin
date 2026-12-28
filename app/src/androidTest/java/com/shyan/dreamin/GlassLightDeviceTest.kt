package com.shyan.dreamin

import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Choreographer
import android.view.FrameMetrics
import android.view.Window
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.shyan.dreamin.data.model.PlaybackProgress
import com.shyan.dreamin.data.model.PlaybackState
import com.shyan.dreamin.data.model.PlayerUiState
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.ui.screens.NowPlayingScreen
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

@RunWith(AndroidJUnit4::class)
class GlassLightDeviceTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val progress = MutableStateFlow(PlaybackProgress(30_000L, 240_000L))
    private var open by mutableStateOf(true)
    private var ui by mutableStateOf(state(0, light = true))

    private fun state(n: Int, light: Boolean, playing: Boolean = true, lyrics: Boolean = false) = PlayerUiState(
        currentSong = Song(id = "song-$n", title = "Song $n", artist = "Artist", duration = 240_000L),
        playbackState = if (playing) PlaybackState.Playing else PlaybackState.Paused,
        lightBackgroundEnabled = light, isLyricsViewOpen = lyrics, userName = "Test",
        dominantColor = listOf(0xFF6C5CE7, 0xFFE17055, 0xFF00B894)[n % 3].toInt()
    )

    private fun start(): MainActivity {
        val intent = android.content.Intent(ins.targetContext, MainActivity::class.java)
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = ins.startActivitySync(intent) as MainActivity
        ins.runOnMainSync {
            activity.setContent {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    AnimatedVisibility(open, enter = slideInVertically { it }, exit = slideOutVertically { it }) {
                        NowPlayingScreen(state = ui, progressFlow = progress, onPlayPause = {}, onNext = {}, onPrevious = {},
                            onSeek = {}, onToggleShuffle = {}, onToggleRepeat = {}, onToggleFavorite = {}, onSetSleepTimer = {},
                            onCancelSleepTimer = {}, onSongSelect = { _, _ -> })
                    }
                }
            }
        }
        return activity
    }

    private fun measure(activity: MainActivity, label: String) {
        val totals = Collections.synchronizedList(mutableListOf<Double>())
        val thread = HandlerThread("metrics").apply { start() }
        val listener = Window.OnFrameMetricsAvailableListener { _, m, _ -> totals += m.getMetric(FrameMetrics.TOTAL_DURATION) / 1e6 }
        val late = mutableListOf<Double>()
        var last = 0L
        var on = true
        val callback = object : Choreographer.FrameCallback {
            override fun doFrame(t: Long) {
                if (last != 0L) late += (t - last) / 1e6
                last = t
                if (on) Choreographer.getInstance().postFrameCallback(this)
            }
        }
        ins.runOnMainSync {
            activity.window.addOnFrameMetricsAvailableListener(listener, Handler(thread.looper))
            Choreographer.getInstance().postFrameCallback(callback)
        }
        Thread.sleep(12_000)
        ins.runOnMainSync { on = false; activity.window.removeOnFrameMetricsAvailableListener(listener) }
        val s = totals.toList().sorted()
        fun p(x: Double) = s.getOrNull((s.size * x).toInt().coerceAtMost(s.size - 1)) ?: -1.0
        Log.i("GLASS", "$label: ${s.size / 12.0} app frames a second, frame ms p50 %.1f p90 %.1f p99 %.1f, over 33 ms %.0f%%".format(p(.5), p(.9), p(.99), 100.0 * s.count { it > 33 } / s.size.coerceAtLeast(1)))
        thread.quitSafely()
    }

    private fun shot(name: String) {
        val b = ins.uiAutomation.takeScreenshot() ?: return
        val out = java.io.ByteArrayOutputStream()
        Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), 432, 432 * b.height / b.width, true).compress(Bitmap.CompressFormat.JPEG, 82, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(20) }
    }

    @Test
    fun a_smoothness() {
        val activity = start()
        ins.runOnMainSync { ui = state(0, light = false) }
        Thread.sleep(6_000)
        measure(activity, "light off")
        ins.runOnMainSync { ui = state(0, light = true) }
        Thread.sleep(6_000)
        shot("playing")
        measure(activity, "light on")
        ins.runOnMainSync { ui = state(0, light = true, playing = false) }
        Thread.sleep(6_000)
        shot("paused")
        activity.finish()
    }

    @Test
    fun b_stress() {
        val activity = start()
        repeat(30) { i ->
            ins.runOnMainSync { open = true; ui = state(i, true) }
            Thread.sleep(if (i % 3 == 0) 1500L else 300L)
            repeat(4) { k -> ins.runOnMainSync { ui = state(i * 4 + k, true, playing = k % 2 == 0, lyrics = k == 3) }; Thread.sleep(120) }
            if (i % 5 == 0) ins.runOnMainSync { ui = state(i, false) }
            ins.runOnMainSync { open = false }
            Thread.sleep(if (i % 2 == 0) 700L else 60L)
        }
        ins.runOnMainSync { open = true; ui = state(1, true) }
        Thread.sleep(4000)
        val threads = Thread.getAllStackTraces().keys.count { it.name == "DreaminLight" }
        Log.i("GLASS", "stress done, light threads alive: $threads, native heap MB: ${android.os.Debug.getNativeHeapAllocatedSize() / 1_000_000}")
        activity.finish()
    }

    private fun roots() = ins.uiAutomation.run {
        serviceInfo = serviceInfo.apply { flags = flags or android.accessibilityservice.AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        windows.mapNotNull { it.root }
    }

    private fun find(node: android.view.accessibility.AccessibilityNodeInfo?, text: String): android.graphics.Rect? {
        node ?: return null
        if (node.contentDescription?.contains(text) == true) return android.graphics.Rect().also { node.getBoundsInScreen(it) }
        for (i in 0 until node.childCount) find(node.getChild(i), text)?.let { return it }
        return null
    }

    @Test
    fun c_wholeApp() {
        val intent = android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = ins.startActivitySync(intent) as MainActivity
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.shyan.dreamin.viewmodel.MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Test") }
        var songs = emptyList<Song>()
        for (i in 0 until 20) { songs = vm.uiState.value.trendingCharts; if (songs.isNotEmpty()) break; Thread.sleep(1000) }
        Log.i("GLASS", "songs from the catalogue: ${songs.size}")
        ins.runOnMainSync { vm.playSong(songs.firstOrNull() ?: Song(id = "x", title = "Song", artist = "Artist", duration = 200_000L)) }
        Thread.sleep(12_000)
        var next: android.graphics.Rect? = null
        for (i in 0 until 10) { next = roots().firstNotNullOfOrNull { find(it, "Skip to next track") }; if (next != null) break; Thread.sleep(1000) }
        if (next == null) { Log.i("GLASS", "windows ${roots().map { it.packageName }}"); shot("stuck") }
        Log.i("GLASS", "mini player at $next, playback ${vm.uiState.value.playbackState::class.simpleName}")
        val at = next ?: return
        val now = android.os.SystemClock.uptimeMillis()
        for ((action, dt) in listOf(0 to 0L, 1 to 60L)) {
            val e = android.view.MotionEvent.obtain(now, now + dt, action, at.left / 3f, at.exactCenterY(), 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }
            ins.uiAutomation.injectInputEvent(e, true)
        }
        Thread.sleep(8_000)
        shot("light")
        measure(activity, "whole app, light on")
        ins.runOnMainSync { vm.toggleLightBackground() }
        Thread.sleep(5_000)
        shot("mesh")
        measure(activity, "whole app, light off")
        ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        Thread.sleep(5_000)
        shot("home")
        Log.i("GLASS", "playback at the end ${vm.uiState.value.playbackState::class.simpleName}")
        activity.finish()
    }

    private fun mem(label: String) {
        val rt = Runtime.getRuntime()
        val status = java.io.File("/proc/self/status").readLines().filter { it.startsWith("VmRSS") || it.startsWith("VmSize") || it.startsWith("Threads") }.joinToString(" ") { it.replace(Regex("\\s+"), "") }
        val maps = java.io.File("/proc/self/maps").readLines()
        val kinds = maps.groupingBy { it.split(Regex("\\s+"), 6).getOrElse(5) { "none" }.replace(Regex("[0-9]+"), "#").takeLast(40) }.eachCount().entries.sortedByDescending { it.value }.take(7).joinToString { "${it.key}=${it.value}" }
        val fds = java.io.File("/proc/self/fd").list()?.size
        Log.i("GLASS", "MEM $label native ${android.os.Debug.getNativeHeapAllocatedSize() / 1_000_000} java ${(rt.totalMemory() - rt.freeMemory()) / 1_000_000} $status fds $fds maps ${maps.size} | $kinds")
    }

    private fun watch(label: String, seconds: Int, every: Int = 15, tick: (Int) -> Unit = {}) {
        for (t in 0 until seconds step every) { tick(t / every); Thread.sleep(every * 1000L); mem("$label ${t + every}s") }
    }

    @Test
    fun d_memory() {
        val intent = android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = ins.startActivitySync(intent) as MainActivity
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.shyan.dreamin.viewmodel.MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Test") }
        var songs = emptyList<Song>()
        for (i in 0 until 20) { songs = vm.uiState.value.trendingCharts; if (songs.isNotEmpty()) break; Thread.sleep(1000) }
        mem("start")
        ins.runOnMainSync { vm.playSongFromList(songs.first(), songs) }
        watch("home", 45)
        val at = roots().firstNotNullOfOrNull { find(it, "Skip to next track") }
        Log.i("GLASS", "mini player at $at")
        if (at == null) { shot("stuck"); return }
        val now = android.os.SystemClock.uptimeMillis()
        for ((action, dt) in listOf(0 to 0L, 1 to 60L)) {
            val e = android.view.MotionEvent.obtain(now, now + dt, action, at.left / 3f, at.exactCenterY(), 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }
            ins.uiAutomation.injectInputEvent(e, true)
        }
        watch("light on, one song", 90)
        watch("light on, skipping", 120, 12) { ins.runOnMainSync { vm.playSongFromList(songs[it % songs.size], songs) } }
        ins.runOnMainSync { vm.toggleLightBackground() }
        watch("light off, one song", 60)
        watch("light off, skipping", 96, 12) { ins.runOnMainSync { vm.playSongFromList(songs[(it + 7) % songs.size], songs) } }
        Runtime.getRuntime().gc(); Thread.sleep(3000); mem("after gc")
        Log.i("GLASS", "threads " + Thread.getAllStackTraces().keys.groupingBy { it.name.replace(Regex("[0-9]+"), "#") }.eachCount().entries.sortedByDescending { it.value }.take(12).joinToString { "${it.key}=${it.value}" })
        activity.finish()
    }

    private fun songs(n: Int) = (0 until n).map { i ->
        Song(id = "syn$i", title = "Song number $i of the evening (From \"Movie $i\")", artist = "Artist ${i % 40}, Singer ${i % 23}", duration = 200_000L)
    }

    /** What one check of a linked playlist does with [n] tracks and [n] saved songs, a few checks at once. */
    @Test
    fun e_compare() {
        val n = 300
        val saved = songs(n)
        mem("compare start")
        val began = android.os.SystemClock.elapsedRealtime()
        val busy = java.util.concurrent.atomic.AtomicInteger(3)
        repeat(3) {
            Thread {
                saved.forEach { com.shyan.dreamin.data.recommendation.IntelliMatchEngine.isSameSongAsAny("New " + it.title.reversed(), it.artist, saved) }
                busy.decrementAndGet()
            }.start()
        }
        for (i in 0 until 12) { Thread.sleep(3000); mem("compare ${i * 3 + 3}s busy ${busy.get()}"); if (busy.get() == 0) break }
        Log.i("GLASS", "compare took ${android.os.SystemClock.elapsedRealtime() - began} ms, still busy ${busy.get()}")
    }

    /** A linked Spotify playlist in the real app: open it, then change covers as playing songs does. */
    @Test
    fun f_spotify() {
        val ctx = ins.targetContext
        var details: com.shyan.dreamin.data.service.SpotifyPlaylistDetails? = null
        var id = ""
        for (p in listOf("37i9dQZF1DWXRqgorJj26U", "37i9dQZF1DX5Ejj0EkURtP", "37i9dQZF1DX4UtSsGT1Sbe", "37i9dQZF1DXcBWIGoYBM5M")) {
            val d = kotlinx.coroutines.runBlocking { com.shyan.dreamin.data.service.SpotifyImportService.fetchPlaylistDetails(p, ctx) }
            Log.i("GLASS", "playlist $p: ${d?.tracks?.size} tracks")
            if ((d?.tracks?.size ?: 0) > (details?.tracks?.size ?: 0)) { details = d; id = p }
        }
        val found = details ?: return
        val repo = com.shyan.dreamin.data.local.PlaylistRepository(com.shyan.dreamin.data.local.AppDatabase.getInstance(ctx).playlistDao())
        kotlinx.coroutines.runBlocking {
            val pl = repo.createPlaylist("Linked", null, id)
            repo.addSongs(pl, found.tracks.mapIndexed { i, t -> Song(id = "sp$i", title = t.title, artist = t.artist, artworkUrl = t.artworkUrl) })
        }
        mem("before the app opens")
        val intent = android.content.Intent(ctx, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = ins.startActivitySync(intent) as MainActivity
        watch("opened", 20, 5)
        watch("covers changing", 60, 5) { k -> kotlinx.coroutines.runBlocking { repo.updateSongArtwork("sp$k", "https://i.scdn.co/image/x$k") } }
        watch("after", 20, 5)
        activity.finish()
    }

    private val counted = listOf(
        "com.shyan.dreamin.ui.components.LightRenderer", "com.shyan.dreamin.ui.components.LightSong", "android.view.TextureView",
        "android.graphics.SurfaceTexture", "android.opengl.EGLContext", "android.graphics.Bitmap", "coil.compose.AsyncImagePainter",
        "androidx.compose.ui.node.LayoutNode", "kotlinx.coroutines.StandaloneCoroutine", "com.shyan.dreamin.data.model.PlayerUiState"
    )

    private fun counts(label: String, vm: com.shyan.dreamin.viewmodel.MusicPlayerViewModel) {
        repeat(3) { Runtime.getRuntime().gc(); System.runFinalization(); Thread.sleep(400) }
        val count = Class.forName("dalvik.system.VMDebug").getDeclaredMethod("countInstancesOfClass", Class::class.java, Boolean::class.javaPrimitiveType)
        val all = counted.joinToString { name -> name.substringAfterLast('.') + "=" + runCatching { count.invoke(null, Class.forName(name), true) }.getOrElse { it.javaClass.simpleName } }
        val threads = Thread.getAllStackTraces().keys
        fun jobs(j: kotlinx.coroutines.Job): Int = j.children.sumOf { 1 + jobs(it) }
        val live = jobs(vm.viewModelScope.coroutineContext[kotlinx.coroutines.Job]!!)
        Log.i("GLASS", "COUNT $label: light threads ${threads.count { it.name == "DreaminLight" }}, threads ${threads.size}, app jobs $live, $all")
        mem("$label")
    }

    /** Switches songs on Now Playing and counts what stays alive, and how frames look right after a switch. */
    @Test
    fun g_switching() {
        val intent = android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = ins.startActivitySync(intent) as MainActivity
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.shyan.dreamin.viewmodel.MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Test") }
        var songs = emptyList<Song>()
        for (i in 0 until 20) { songs = vm.uiState.value.trendingCharts; if (songs.isNotEmpty()) break; Thread.sleep(1000) }
        ins.runOnMainSync { vm.playSongFromList(songs.first(), songs) }
        Thread.sleep(8_000)
        val now = android.os.SystemClock.uptimeMillis()
        for ((action, dt) in listOf(0 to 0L, 1 to 60L)) {
            ins.uiAutomation.injectInputEvent(android.view.MotionEvent.obtain(now, now + dt, action, 309f, 2130f, 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }, true)
        }
        Thread.sleep(8_000)
        shot("nowplaying")
        counts("before", vm)
        measure(activity, "same song")
        var n = 0
        fun switch(times: Int, gap: Long) = repeat(times) { ins.runOnMainSync { vm.playNext() }; n++; Thread.sleep(gap) }
        switch(1, 6_000); counts("after $n", vm)
        Thread { switch(9, 1_300) }.start()
        measure(activity, "while switching")
        Thread.sleep(6_000); counts("after $n", vm)
        switch(20, 1_000)
        Thread.sleep(6_000); counts("after $n", vm)
        measure(activity, "after 30 switches")
        ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
        Thread.sleep(5_000); counts("Now Playing closed", vm)
        activity.finish()
    }

    /** Samples every running thread while songs switch, to see where the time goes. */
    @Test
    fun i_profile() {
        val intent = android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = ins.startActivitySync(intent) as MainActivity
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.shyan.dreamin.viewmodel.MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Test") }
        var songs = emptyList<Song>()
        for (i in 0 until 20) { songs = vm.uiState.value.trendingCharts; if (songs.isNotEmpty()) break; Thread.sleep(1000) }
        ins.runOnMainSync { vm.playSongFromList(songs.first(), songs) }
        Thread.sleep(8_000)
        val now = android.os.SystemClock.uptimeMillis()
        for ((action, dt) in listOf(0 to 0L, 1 to 60L)) {
            ins.uiAutomation.injectInputEvent(android.view.MotionEvent.obtain(now, now + dt, action, 309f, 2130f, 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }, true)
        }
        Thread.sleep(12_000)
        fun cpu() = java.io.File("/proc/self/task").listFiles().orEmpty().mapNotNull { t ->
            runCatching {
                val stat = java.io.File(t, "stat").readText()
                val rest = stat.substringAfterLast(") ").split(" ")
                (stat.substringAfter("(").substringBeforeLast(")").replace(Regex("[0-9]+"), "#") + "/" + t.name) to rest[11].toLong() + rest[12].toLong()
            }.getOrNull()
        }.toMap()
        fun phase(label: String, switching: Boolean) {
            val before = cpu()
            val tops = HashMap<String, Int>()
            val end = android.os.SystemClock.uptimeMillis() + 13_000
            var next = 0L
            var samples = 0
            while (android.os.SystemClock.uptimeMillis() < end) {
                if (switching && android.os.SystemClock.uptimeMillis() > next) { next = android.os.SystemClock.uptimeMillis() + 2600; ins.runOnMainSync { vm.playNext() } }
                for ((t, st) in Thread.getAllStackTraces()) {
                    if (t.state != Thread.State.RUNNABLE || st.isEmpty() || t === Thread.currentThread()) continue
                    if (st[0].methodName in listOf("nativePollOnce", "epollWait", "poll", "accept", "socketRead0", "recvfromBytes")) continue
                    val own = st.firstOrNull { it.className.startsWith("com.shyan") }
                    val key = t.name.replace(Regex("[0-9]+"), "#") + " | " + st[0].className.substringAfterLast('.') + "." + st[0].methodName + " < " + (own?.let { it.className.substringAfterLast('.') + "." + it.methodName + ":" + it.lineNumber } ?: st.getOrNull(3)?.let { it.className.substringAfterLast('.') + "." + it.methodName })
                    tops.merge(key, 1, Int::plus)
                }
                samples++
                Thread.sleep(40)
            }
            val after = cpu()
            Log.i("GLASS", "CPU $label (ticks of 10 ms in 13 s): " + after.map { (k, v) -> k.substringBeforeLast("/") to v - (before[k] ?: 0L) }.groupBy({ it.first }, { it.second }).mapValues { it.value.sum() }.entries.sortedByDescending { it.value }.take(22).joinToString { "${it.key}=${it.value}" })
            tops.entries.sortedByDescending { it.value }.take(28).forEach { Log.i("GLASS", "TOP $label ${it.value}/$samples ${it.key}") }
        }
        phase("steady", false)
        phase("switching", true)
        activity.finish()
    }

    /** Many old-style checks at once, as a fast phone with eight cores runs them after a few song switches. */
    @Test
    fun j_storm() {
        val saved = songs(300)
        mem("storm start")
        val stop = java.util.concurrent.atomic.AtomicBoolean(false)
        repeat(32) {
            Thread { while (!stop.get()) for (t in saved) { if (stop.get()) break; com.shyan.dreamin.data.recommendation.IntelliMatchEngine.isSameSongAsAny("New " + t.title.reversed(), t.artist, saved) } }.start()
        }
        for (i in 1..20) { Thread.sleep(2000); mem("storm ${i * 2}s") }
        stop.set(true)
        Thread.sleep(3000); mem("storm over")
    }

    /** A linked playlist of 200 songs whose covers change quickly, as during song switches. */
    @Test
    fun k_covers() {
        val ctx = ins.targetContext
        val id = "37i9dQZF1DWXRqgorJj26U"
        val found = kotlinx.coroutines.runBlocking { com.shyan.dreamin.data.service.SpotifyImportService.fetchPlaylistDetails(id, ctx) } ?: return
        val repo = com.shyan.dreamin.data.local.PlaylistRepository(com.shyan.dreamin.data.local.AppDatabase.getInstance(ctx).playlistDao())
        kotlinx.coroutines.runBlocking {
            val pl = repo.createPlaylist("Linked", null, id)
            repo.addSongs(pl, found.tracks.mapIndexed { i, t -> Song(id = "sp$i", title = t.title, artist = t.artist, artworkUrl = t.artworkUrl) })
        }
        val intent = android.content.Intent(ctx, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = ins.startActivitySync(intent) as MainActivity
        Thread.sleep(8000)
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.shyan.dreamin.viewmodel.MusicPlayerViewModel::class.java]
        fun cpuMs() = android.os.Process.getElapsedCpuTime()
        var at = cpuMs()
        repeat(6) { round ->
            repeat(10) { k -> kotlinx.coroutines.runBlocking { repo.updateSongArtwork("sp${round * 10 + k}", "https://i.scdn.co/image/x$round$k") }; Thread.sleep(300) }
            fun jobs(j: kotlinx.coroutines.Job): Int = j.children.sumOf { 1 + jobs(it) }
            Log.i("GLASS", "COVERS after ${(round + 1) * 10}: app jobs ${jobs(vm.viewModelScope.coroutineContext[kotlinx.coroutines.Job]!!)}, processor ${cpuMs() - at} ms")
            at = cpuMs()
            mem("covers ${(round + 1) * 10}")
        }
        activity.finish()
    }

    /** Drags the cover sideways and the page down, skips a song, and takes pictures on the way. */
    @Test
    fun l_swipes() {
        val intent = android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = ins.startActivitySync(intent) as MainActivity
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.shyan.dreamin.viewmodel.MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Test") }
        var songs = emptyList<Song>()
        for (i in 0 until 20) { songs = vm.uiState.value.trendingCharts; if (songs.isNotEmpty()) break; Thread.sleep(1000) }
        ins.runOnMainSync { vm.playSongFromList(songs.first(), songs) }
        Thread.sleep(8_000)
        var downAt = 0L
        fun touch(action: Int, x: Float, y: Float) {
            val now = android.os.SystemClock.uptimeMillis()
            if (action == 0) downAt = now
            ins.uiAutomation.injectInputEvent(android.view.MotionEvent.obtain(downAt, now, action, x, y, 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }, false)
        }
        touch(0, 309f, 2130f); Thread.sleep(60); touch(1, 309f, 2130f)
        Thread.sleep(9_000)
        val taken = mutableListOf<Pair<String, Bitmap>>()
        var from = 0L
        fun take(name: String) {
            val ms = android.os.SystemClock.uptimeMillis() - from
            Log.i("GLASS", "picture $name $ms")
            ins.uiAutomation.takeScreenshot()?.let { taken += "${name}_${ms}" to Bitmap.createScaledBitmap(it.copy(Bitmap.Config.ARGB_8888, false), 432, 432 * it.height / it.width, true) }
        }
        fun drag(dx: Float, dy: Float, steps: Int, name: String) {
            touch(0, 540f, 900f)
            for (i in 1..steps) { touch(2, 540f + dx * i / steps, 900f + dy * i / steps); Thread.sleep(120) }
            Thread.sleep(3_500); take(name)
        }
        take("still")
        drag(-150f, 0f, 12, "side")
        for (i in 12 downTo 0) { touch(2, 540f - 150f * i / 12, 900f); Thread.sleep(25) }
        touch(1, 540f, 900f)
        Thread.sleep(3_000)
        drag(0f, 420f, 14, "down")
        for (i in 14 downTo 0) { touch(2, 540f, 900f + 420f * i / 14); Thread.sleep(25) }
        touch(1, 540f, 900f)
        Thread.sleep(3_000)
        val before = vm.uiState.value.currentSong?.id
        ins.runOnMainSync { vm.playNext() }
        from = android.os.SystemClock.uptimeMillis()
        Thread.sleep(2_200); repeat(16) { take("next"); Thread.sleep(60) }
        Thread.sleep(4_000); take("after")
        Log.i("GLASS", "song changed ${before != vm.uiState.value.currentSong?.id}")
        measure(activity, "after")
        for ((name, b) in taken) {
            val out = java.io.ByteArrayOutputStream()
            Bitmap.createScaledBitmap(b, 432, 432 * b.height / b.width, true).compress(Bitmap.CompressFormat.JPEG, 82, out)
            android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(20) }
        }
        activity.finish()
    }

    /** Changes songs in every way and checks that nothing which shapes the light notices. */
    @Test
    fun m_shape() {
        val intent = android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = ins.startActivitySync(intent) as MainActivity
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.shyan.dreamin.viewmodel.MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Test") }
        var songs = emptyList<Song>()
        for (i in 0 until 90) { songs = vm.uiState.value.trendingCharts; if (songs.isNotEmpty()) break; Thread.sleep(1000) }
        ins.runOnMainSync { vm.playSongFromList(songs[1], songs) }
        Thread.sleep(8_000)
        var downAt = 0L
        fun touch(action: Int, x: Float, y: Float) {
            val now = android.os.SystemClock.uptimeMillis()
            if (action == 0) downAt = now
            ins.uiAutomation.injectInputEvent(android.view.MotionEvent.obtain(downAt, now, action, x / 2, y / 2, 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }, false)
        }
        val frames = Collections.synchronizedList(mutableListOf<Pair<Long, com.shyan.dreamin.ui.components.LightFrame>>())
        TestReadout.onLight = { frames += android.os.SystemClock.uptimeMillis() to it }
        for (i in 0 until 6) { touch(0, 309f, 2130f); Thread.sleep(60); touch(1, 309f, 2130f); Thread.sleep(8_000); if (frames.isNotEmpty()) break }
        Log.i("GLASS", "opened: ${frames.size} frames, ${vm.uiState.value.playbackState.javaClass.simpleName}, ${vm.uiState.value.currentSong?.title}")
        Thread.sleep(3_000)
        val taken = mutableListOf<Pair<String, Bitmap>>()
        fun take(name: String) { ins.uiAutomation.takeScreenshot()?.let { taken += name to Bitmap.createScaledBitmap(it.copy(Bitmap.Config.ARGB_8888, false), 432, 432 * it.height / it.width, true) } }
        fun watch(name: String, pictures: Boolean = false, change: () -> Unit) {
            val before = vm.uiState.value.currentSong?.id
            Thread.sleep(1_000); frames.clear()
            if (pictures) take("${name}0")
            val states = Collections.synchronizedSet(linkedSetOf<String>())
            val from = android.os.SystemClock.uptimeMillis()
            change()
            var n = 0
            while (android.os.SystemClock.uptimeMillis() - from < 9_000) {
                states += vm.uiState.value.playbackState.javaClass.simpleName
                if (pictures && android.os.SystemClock.uptimeMillis() - from > 700 + 700 * n && n < 7) take("$name${++n}")
                Thread.sleep(20)
            }
            val f = frames.toList()
            if (f.isEmpty()) { Log.i("GLASS", "$name: no frames, states $states"); take("empty$name"); return }
            val rates = f.zipWithNext().filter { (a, b) -> b.first > a.first }.map { (a, b) -> (b.second.time - a.second.time) }
            Log.i("GLASS", "$name: song changed ${before != vm.uiState.value.currentSong?.id}, states $states, ${f.size} frames, glasses ${f.map { it.second.glass.toList() }.toSet().size}, " +
                "centres ${f.map { it.second.coverX to it.second.coverY }.toSet()}, sizes ${f.map { it.second.coverSize }.toSet().size}, softness ${f.minOf { it.second.softness }}..${f.maxOf { it.second.softness }}, " +
                "drift %.2f s in %.2f s, biggest step %.3f, covers ${f.map { it.second.coverTo }.toSet().size}".format(f.last().second.time - f.first().second.time, (f.last().first - f.first().first) / 1000.0, rates.maxOrNull() ?: 0f))
        }
        fun swipe(dx: Float) { touch(0, 540f, 900f); for (i in 1..8) { Thread.sleep(16); touch(2, 540f + dx * i / 8, 900f) }; touch(1, 540f + dx, 900f) }
        watch("nothing") {}
        watch("button", pictures = true) { touch(0, 822f, 2025f); Thread.sleep(50); touch(1, 822f, 2025f) }
        watch("left") { swipe(-420f) }
        watch("right") { swipe(420f) }
        watch("ending") { ins.runOnMainSync { vm.seekTo((vm.uiState.value.currentSong?.duration ?: 200_000L) - 3_000L) } }
        watch("quick") { repeat(4) { ins.runOnMainSync { vm.playNext() }; Thread.sleep(500) } }
        TestReadout.onLight = null
        for ((name, b) in taken) {
            val out = java.io.ByteArrayOutputStream()
            b.compress(Bitmap.CompressFormat.JPEG, 82, out)
            android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(20) }
        }
        activity.finish()
    }

    @Test
    fun n_background() {
        val intent = android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = ins.startActivitySync(intent) as MainActivity
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.shyan.dreamin.viewmodel.MusicPlayerViewModel::class.java]
        fun sh(c: String) = String(android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).readBytes()).trim()
        ins.runOnMainSync { vm.saveUserName("Test") }
        var songs = emptyList<Song>()
        for (i in 0 until 90) { songs = vm.uiState.value.trendingCharts; if (songs.isNotEmpty()) break; Thread.sleep(1000) }
        ins.runOnMainSync { vm.playSongFromList(songs[1], songs) }
        Thread.sleep(12_000)
        var light = 0; var app = 0
        TestReadout.onLight = { light++ }
        val thread = HandlerThread("n").apply { start() }
        ins.runOnMainSync { activity.window.addOnFrameMetricsAvailableListener({ _, _, _ -> app++ }, Handler(thread.looper)) }
        for (n in 0 until 6) {
            val now = android.os.SystemClock.uptimeMillis()
            for ((a, dt) in listOf(0 to 0L, 1 to 60L)) { ins.uiAutomation.injectInputEvent(android.view.MotionEvent.obtain(now, now + dt, a, 154f, 1065f, 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }, false); Thread.sleep(60) }
            Thread.sleep(8_000)
            if (light > 0) break
        }
        val cache = coil.Coil.imageLoader(ins.targetContext).memoryCache
        val all = ArrayList<String>()
        fun phase(name: String, seconds: Int, during: () -> Unit = {}) {
            during(); Thread.sleep(3_000); light = 0; app = 0
            val from = vm.uiState.value.currentSong?.title
            val cpu = android.os.Process.getElapsedCpuTime(); val t = android.os.SystemClock.elapsedRealtime()
            Thread.sleep(seconds * 1000L)
            val s = (android.os.SystemClock.elapsedRealtime() - t) / 1000.0
            val info = android.os.Debug.MemoryInfo().also { android.os.Debug.getMemoryInfo(it) }
            Log.i("GLASS", "BG $name: processor %.1f%%, light $light frames, app $app frames in $seconds s, song '$from' then '${vm.uiState.value.currentSong?.title}', ${vm.uiState.value.playbackState.javaClass.simpleName} at ${vm.progressFlowMs()} s, memory ${info.totalPss / 1024} MB, covers held ${(cache?.size ?: 0) / 1_000_000} of ${(cache?.maxSize ?: 0) / 1_000_000} MB".format((android.os.Process.getElapsedCpuTime() - cpu) / 10.0 / s))
        }
        fun nearEnd() = ins.runOnMainSync { vm.seekTo(((vm.uiState.value.currentSong?.duration ?: 200_000L) - 4_000L).coerceAtLeast(0)) }
        phase("on screen, light still", 10)
        sh("settings put global animator_duration_scale 1")
        phase("on screen", 8)
        phase("home button", 15) { sh("input keyevent 3") }
        phase("home, next song", 15) { nearEnd() }
        phase("screen off", 15) { sh("input keyevent 223") }
        repeat(4) { phase("screen off, song ${it + 1} ends", 15) { nearEnd() } }
        sh("dumpsys battery unplug"); Log.i("GLASS", "BG " + sh("dumpsys deviceidle force-idle"))
        repeat(3) { phase("phone asleep, song ${it + 1} ends", 15) { nearEnd() } }
        Log.i("GLASS", "BG service: " + sh("dumpsys activity services com.shyan.dreamin").lines().filter { it.contains("isForeground") }.joinToString { it.trim() })
        Log.i("GLASS", "BG importance: " + sh("dumpsys activity oom").lines().filter { it.contains("com.shyan.dreamin") }.joinToString { it.trim() }.take(300))
        phase("long wait asleep", 60)
        sh("dumpsys deviceidle unforce"); sh("dumpsys battery reset")
        sh("settings put global animator_duration_scale 0")
        phase("back on screen", 12) { sh("input keyevent 224"); sh("input keyevent 82"); sh("am start -n com.shyan.dreamin/.MainActivity") }
        TestReadout.onLight = null
        shot("background")
        activity.finish()
    }

    private fun com.shyan.dreamin.viewmodel.MusicPlayerViewModel.progressFlowMs() = progressFlow.value.currentPositionMs / 1000

    @Test
    fun o_network() {
        val ctx = ins.targetContext
        val intent = android.content.Intent(ctx, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = ins.startActivitySync(intent) as MainActivity
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.shyan.dreamin.viewmodel.MusicPlayerViewModel::class.java]
        fun sh(c: String) = String(android.os.ParcelFileDescriptor.AutoCloseInputStream(ins.uiAutomation.executeShellCommand(c)).readBytes()).trim()
        fun log(m: String) = Log.i("GLASS", "NET $m")
        val cm = ctx.getSystemService(android.net.ConnectivityManager::class.java)
        fun net() = cm.getNetworkCapabilities(cm.activeNetwork)?.let { (if (it.hasTransport(0)) "mobile" else "wifi") + (if (cm.isActiveNetworkMetered) " metered" else " free") } ?: "none"
        fun go(wifi: Boolean, data: Boolean) { sh("svc wifi ${if (wifi) "enable" else "disable"}"); sh("svc data ${if (data) "enable" else "disable"}"); for (i in 0 until 40) { Thread.sleep(500); if (if (wifi) net().startsWith("wifi") else if (data) net().startsWith("mobile") else net() == "none") break }; Thread.sleep(2000); log("now on ${net()}") }
        ins.runOnMainSync { vm.saveUserName("Test") }
        var songs = emptyList<Song>()
        for (i in 0 until 90) { songs = vm.uiState.value.trendingCharts; if (songs.size > 9) break; Thread.sleep(1000) }
        log("${songs.size} songs, on ${net()}, preload on mobile data ${com.shyan.dreamin.service.PreBufferManager.preBufferOnMetered.value}")
        ins.runOnMainSync { vm.downloadSong(songs[3]); vm.downloadSong(songs[6]) }
        for (i in 0 until 90) { if (vm.uiState.value.downloadedSongs.size == 2) break; Thread.sleep(1000) }
        log("downloaded ${vm.uiState.value.downloadedSongs.map { it.title }}, known versions ${ctx.getSharedPreferences("dreamin_download_versions", 0).all.values}")
        val twin = songs[3].copy(id = "TwinId01")
        val queue = songs.take(9) + twin
        log("same song under another id: downloaded ${vm.uiState.value.downloads.contains(twin)}, other songs ${songs.filterIndexed { i, _ -> i != 3 && i != 6 }.count { vm.uiState.value.downloads.contains(it) }} wrongly")
        val saved = setOf(songs[3].id, songs[6].id, twin.id)
        fun from(id: String): String { val u = com.shyan.dreamin.data.service.AudioStreamResolver.getCachedStreamUrl(id) ?: return "no link"; return if (u.startsWith("/")) "phone" else "stream" }
        fun held(song: Song): String {
            val u = com.shyan.dreamin.data.service.AudioStreamResolver.getCachedStreamUrl(song.id) ?: return "-"
            if (u.startsWith("/")) return "phone"
            val key = com.shyan.dreamin.service.MediaCacheKeys.forStream(song.id, u) ?: return "?"
            return "${com.shyan.dreamin.service.ExoPlayerCacheManager.getSimpleCache(ctx).getCachedBytes(key, 0, 50_000_000L) / 1024} KB"
        }
        fun state() = vm.uiState.value.let { "${it.currentQueueIndex} '${it.currentSong?.title}' ${from(it.currentSong?.id ?: "")} ${it.playbackState.javaClass.simpleName} at ${vm.progressFlow.value.currentPositionMs / 1000} s, queue ${it.queue.size}" }
        fun waitPlaying(not: String?): Long { val t = android.os.SystemClock.uptimeMillis(); while (android.os.SystemClock.uptimeMillis() - t < 20_000) { val s = vm.uiState.value; if (s.currentSong?.id != not && s.playbackState == PlaybackState.Playing && vm.progressFlow.value.currentPositionMs > 0) break; Thread.sleep(10) }; return android.os.SystemClock.uptimeMillis() - t }
        fun next(label: String) { val was = vm.uiState.value.currentSong?.id; ins.runOnMainSync { vm.playNext() }; val ms = waitPlaying(was); log("$label: next plays after $ms ms: ${state()}") }
        fun end(label: String) { val was = vm.uiState.value.currentSong?.id; ins.runOnMainSync { vm.seekTo((vm.uiState.value.currentSong?.duration ?: 200_000L) - 3_000L) }; Thread.sleep(3_000); val ms = waitPlaying(was); Thread.sleep(1500); log("$label: song ends, next after ${3000 + ms} ms: ${state()}") }
        fun play(i: Int) { ins.runOnMainSync { vm.playSongFromList(queue[i], queue) }; waitPlaying(null); Thread.sleep(3000) }

        for (kind in listOf("mobile", "wifi")) {
            com.shyan.dreamin.data.service.AudioStreamResolver.clearCache()
            go(kind == "wifi", true)
            val rx = android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid())
            play(0); log("$kind: playing ${state()}")
            for (i in 0 until 4) { Thread.sleep(6_000); log("$kind ${(i + 1) * 6} s: ahead ${queue.subList(1, 6).map { held(it) }}, playing song ${held(queue[0])}, received ${(android.net.TrafficStats.getUidRxBytes(android.os.Process.myUid()) - rx) / 1024} KB") }
            repeat(5) { next(kind); Thread.sleep(500) }
            repeat(2) { val was = vm.uiState.value.currentSong?.id; ins.runOnMainSync { vm.playPrevious() }; log("$kind: previous plays after ${waitPlaying(was)} ms: ${state()}"); Thread.sleep(500) }
            Thread.sleep(12_000); log("$kind after skips: ahead ${queue.subList(4, 9).map { held(it) }}, ${state()}")
            if (kind == "mobile") ctx.cacheDir.resolve("media3_audio_cache").let { log("audio cache ${it.walk().filter { f -> f.isFile }.sumOf { f -> f.length() } / 1024} KB") }
        }
        com.shyan.dreamin.data.service.AudioStreamResolver.clearCache()
        com.shyan.dreamin.service.ExoPlayerCacheManager.getSimpleCache(ctx).let { c -> c.keys.toList().forEach { k -> c.removeResource(k) } }
        play(0); Thread.sleep(1_000)
        go(false, false); log("offline: ${state()}")
        end("offline"); end("offline"); end("offline")
        ins.runOnMainSync { vm.playPrevious() }; Thread.sleep(3000); log("offline previous: ${state()}")
        ins.runOnMainSync { vm.playSongFromList(queue[7], queue) }; Thread.sleep(1500); log("offline tap on a song that isn't downloaded: ${state()} ${(vm.uiState.value.playbackState as? PlaybackState.Error)?.message}")
        go(false, true); play(5); Thread.sleep(6_000)
        end("back on mobile data"); next("back on mobile data")
        play(0); Thread.sleep(4000)
        ins.runOnMainSync { vm.playNext(songs[8]) }; Thread.sleep(9_000); log("menu, play next: queue ${vm.uiState.value.queue.take(4).map { it.title }}, that song ${held(songs[8])}")
        ins.runOnMainSync { vm.playNext(twin) }; Thread.sleep(3_000); next("menu, play next on a downloaded song")
        ins.runOnMainSync { vm.addToQueue(songs[9]) }; Thread.sleep(9_000); log("menu, add to queue: that song ${held(songs[9])}")
        ins.runOnMainSync { vm.download(com.shyan.dreamin.data.model.SongSource.One(twin)) }; Thread.sleep(5_000); log("menu, download the twin again: ${vm.uiState.value.downloadedSongs.size} downloads, downloading ${vm.uiState.value.downloadingSongIds}")
        ins.runOnMainSync { vm.download(com.shyan.dreamin.data.model.SongSource.One(songs[1])) }; for (i in 0 until 60) { if (vm.uiState.value.downloads.contains(songs[1])) break; Thread.sleep(1000) }; log("menu, download: ${vm.uiState.value.downloadedSongs.map { it.title }}")
        ins.runOnMainSync { vm.deleteDownload(twin.id) }; Thread.sleep(2_000); log("menu, delete the twin's download: ${vm.uiState.value.downloadedSongs.map { it.title }}, twin downloaded ${vm.uiState.value.downloads.contains(twin)}")
        val file = ctx.filesDir.resolve("downloads").listFiles()?.firstOrNull { it.name.startsWith(songs[6].id) }
        log("removed the file of song 6: ${file?.delete()}")
        play(5); Thread.sleep(5_000); next("file missing"); log("downloads left ${vm.uiState.value.downloadedSongs.size}")
        go(true, true); mem("network end")
        activity.finish()
    }

    /** Mean brightness of 4 by 8 blocks, top to bottom, with the cover and buttons in it. */
    private fun lightMap(label: String) {
        val b = ins.uiAutomation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        val rows = (0 until 8).joinToString(" / ") { y -> (0 until 4).joinToString(" ") { x ->
            var sum = 0L; var n = 0
            for (py in b.height * y / 8 until b.height * (y + 1) / 8 step 6) for (px in b.width * x / 4 until b.width * (x + 1) / 4 step 6) { val c = b.getPixel(px, py); sum += android.graphics.Color.red(c) + android.graphics.Color.green(c) + android.graphics.Color.blue(c); n += 3 }
            "%3d".format(sum / n) } }
        Log.i("GLASS", "LIGHT $label ${b.width}x${b.height}: $rows"); shot(label)
    }

    /** Leaves the app and comes back, in every way that takes the drawing surface or its layer away. */
    @Test
    fun p_comeback() {
        val activity = start()
        val long = Song(id = "long", title = "Aeroplane (From \"Think Indie\") The Longest Title In The Whole Queue", artist = "BK Harinarayanan, Sai Prakash, Srinidhi, Someone Else", duration = 240_000L)
        ins.runOnMainSync { ui = state(0, light = true).copy(currentSong = long) }
        fun sh(c: String) = ins.uiAutomation.executeShellCommand(c).use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
        fun away(ms: Long, meanwhile: () -> Unit = {}) { sh("input keyevent 3"); Thread.sleep(ms / 2); ins.runOnMainSync(meanwhile); Thread.sleep(ms / 2); sh("am start -n com.shyan.dreamin/.MainActivity --activity-reorder-to-front"); Thread.sleep(5_000) }
        Thread.sleep(9_000); lightMap("1start")
        away(3_000); lightMap("2back")
        ins.runOnMainSync { ui = ui.copy(playbackState = PlaybackState.Paused, downloadingSongIds = setOf("long")) }; Thread.sleep(4_000)
        away(3_000); lightMap("3paused")
        away(20_000) { ui = state(1, light = true) }; lightMap("4newsong")
        sh("input keyevent 223"); Thread.sleep(15_000); sh("input keyevent 224"); sh("wm dismiss-keyguard"); Thread.sleep(5_000); lightMap("5screenoff")
        away(6_000) { sh("am send-trim-memory com.shyan.dreamin COMPLETE") }; lightMap("6trim")
        ins.runOnMainSync { open = false }; Thread.sleep(3_000); ins.runOnMainSync { open = true }; Thread.sleep(6_000); lightMap("7reopened")
        away(60_000); lightMap("8minute")
        activity.finish()
    }

    /** The download button in the real app. */
    @Test
    fun q_button() {
        val intent = android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = ins.startActivitySync(intent) as MainActivity
        val vm = androidx.lifecycle.ViewModelProvider(activity)[com.shyan.dreamin.viewmodel.MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Test"); if (vm.uiState.value.lightBackgroundEnabled) vm.toggleLightBackground() }
        var songs = emptyList<Song>()
        for (i in 0 until 40) { songs = vm.uiState.value.trendingCharts; if (songs.size > 3) break; Thread.sleep(1000) }
        ins.runOnMainSync { vm.playSongFromList(songs[0], songs) }
        Thread.sleep(9_000)
        fun tap(x: Float, y: Float) { val now = android.os.SystemClock.uptimeMillis(); for ((a, dt) in listOf(0 to 0L, 1 to 60L)) ins.uiAutomation.injectInputEvent(android.view.MotionEvent.obtain(now, now + dt, a, x, y, 0).apply { source = android.view.InputDevice.SOURCE_TOUCHSCREEN }, true) }
        fun byText(n: android.view.accessibility.AccessibilityNodeInfo?, t: String): android.graphics.Rect? { n ?: return null; if (n.text?.toString() == t) return android.graphics.Rect().also { n.getBoundsInScreen(it) }; for (i in 0 until n.childCount) byText(n.getChild(i), t)?.let { return it }; return null }
        roots().firstNotNullOfOrNull { byText(it, "Not now") }?.let { tap(it.exactCenterX(), it.exactCenterY()); Thread.sleep(2_000) }
        val mini = roots().firstNotNullOfOrNull { find(it, "Skip to next track") } ?: run { shot("stuck"); return }
        tap(mini.left / 3f, mini.exactCenterY()); Thread.sleep(5_000)
        fun names() = roots().flatMap { r -> val out = mutableListOf<String>(); fun walk(n: android.view.accessibility.AccessibilityNodeInfo?) { n ?: return; n.contentDescription?.let { if (it.startsWith("Download")) out += it.toString() }; n.text?.let { if (it.contains("ownload")) out += "text:" + it }; for (i in 0 until n.childCount) walk(n.getChild(i)) }; walk(r); out }
        fun say(l: String) = Log.i("GLASS", "BUTTON $l: ${vm.uiState.value.currentSong?.title} shows ${names()}, downloads ${vm.uiState.value.downloadedSongs.size}, busy ${vm.uiState.value.downloadingSongIds.size}")
        say("before"); shot("b1")
        val at = roots().firstNotNullOfOrNull { find(it, "Download") } ?: return
        Log.i("GLASS", "BUTTON at $at")
        tap(at.exactCenterX(), at.exactCenterY()); tap(at.exactCenterX(), at.exactCenterY())
        for (i in 0 until 5) { Thread.sleep(150); say("tapped twice, ${(i + 1) * 150} ms") }
        for (i in 0 until 60) { if (vm.uiState.value.downloads.contains(songs[0])) break; Thread.sleep(500) }
        Thread.sleep(800); say("done"); shot("b2")
        tap(at.exactCenterX(), at.exactCenterY()); Thread.sleep(700); say("tapped again"); shot("b3")
        Thread.sleep(3_000); ins.runOnMainSync { vm.playNext() }; Thread.sleep(3_000); say("next song")
        ins.runOnMainSync { vm.playPrevious() }; Thread.sleep(3_000); if (vm.uiState.value.currentSong?.id != songs[0].id) { ins.runOnMainSync { vm.playPrevious() }; Thread.sleep(3_000) }; say("back")
        activity.finish()
    }

    /** What size of picture the view's surface asks for, before and after the app was away. */
    @Test
    fun r_layer() {
        val intent = android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = ins.startActivitySync(intent) as MainActivity
        lateinit var view: android.view.TextureView
        val calls = java.util.concurrent.atomic.AtomicInteger()
        ins.runOnMainSync {
            view = android.view.TextureView(activity)
            view.surfaceTextureListener = object : android.view.TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(t: android.graphics.SurfaceTexture, w: Int, h: Int) { calls.incrementAndGet(); t.setDefaultBufferSize(540, 1200) }
                override fun onSurfaceTextureSizeChanged(t: android.graphics.SurfaceTexture, w: Int, h: Int) { calls.incrementAndGet(); t.setDefaultBufferSize(540, 1200) }
                override fun onSurfaceTextureDestroyed(t: android.graphics.SurfaceTexture) = true
                override fun onSurfaceTextureUpdated(t: android.graphics.SurfaceTexture) = Unit
            }
            activity.setContentView(view)
        }
        Thread.sleep(3_000)
        fun size(): String { val surface = android.view.Surface(view.surfaceTexture); val c = surface.lockCanvas(null); val r = "${c.width}x${c.height}"; surface.unlockCanvasAndPost(c); surface.release(); return r }
        fun sh(c: String) = ins.uiAutomation.executeShellCommand(c).use { android.os.ParcelFileDescriptor.AutoCloseInputStream(it).readBytes() }
        Log.i("GLASS", "LAYER start: view ${view.width}x${view.height}, picture ${size()}, told ${calls.get()} times")
        for (round in 1..3) {
            val before = view.surfaceTexture
            sh("input keyevent 3"); Thread.sleep(4_000); sh("am start -n com.shyan.dreamin/.MainActivity --activity-reorder-to-front"); Thread.sleep(4_000)
            Log.i("GLASS", "LAYER back $round: view ${view.width}x${view.height}, picture ${size()}, told ${calls.get()} times, same surface ${before === view.surfaceTexture}")
            view.surfaceTexture!!.setDefaultBufferSize(540, 1200)
            Log.i("GLASS", "LAYER set again $round: picture ${size()}")
        }
        activity.finish()
    }
}
