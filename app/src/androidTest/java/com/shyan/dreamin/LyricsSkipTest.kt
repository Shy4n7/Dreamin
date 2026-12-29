package com.shyan.dreamin

import android.content.Intent
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import android.view.InputDevice
import android.view.MotionEvent
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.shyan.dreamin.data.network.LyricsService
import com.shyan.dreamin.data.network.LyricsText
import com.shyan.dreamin.data.model.LyricLine
import com.shyan.dreamin.data.model.LyricsState
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import org.junit.Test

/** Skips between a song with many lines and one with two, as a person would, with Lyrics open. */
class LyricsSkipTest {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private fun shot(name: String) {
        val b = ins.uiAutomation.takeScreenshot() ?: return; val out = java.io.ByteArrayOutputStream()
        b.copy(android.graphics.Bitmap.Config.ARGB_8888, false).compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(12) }
    }
    private fun log(s: String) = Log.i("GLASS", s)

    @Test
    fun skip() {
        val activity = ins.startActivitySync(Intent(ins.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        var songs = emptyList<Song>()
        for (i in 0 until 150) { songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(1000)
            if (i % 30 == 29) MusicPlayerViewModel::class.java.declaredMethods.first { it.name == "loadChart" }.apply { isAccessible = true }.invoke(vm, true) }
        val (long, short) = songs.take(2)
        // Both songs were played before, so their lyrics are in the app's own memory.
        @Suppress("UNCHECKED_CAST")
        val cache = LyricsService::class.java.getDeclaredField("lyricsCache").apply { isAccessible = true }.get(LyricsService) as LruCache<String, LyricsState>
        fun words(n: Int, every: Long): LyricsState = LyricsState.Success(List(n) { LyricLine(1_000L + it * every, "Line number ${it + 1} of $n") })
        fun remember(song: Song, state: LyricsState) = cache.put("${LyricsText.cleanTitle(song.title)}-${song.artist.split(",").firstOrNull()?.trim() ?: song.artist}".lowercase(), state)
        remember(long, words(40, 1_000)); remember(short, words(2, 1_000))
        fun play(song: Song, rest: Long) { ins.runOnMainSync { vm.playSongFromList(song, songs.take(2)) }; Thread.sleep(rest) }
        play(long, 9000)
        val d = SystemClock.uptimeMillis(); val v = activity.window.decorView
        for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) { ins.uiAutomation.injectInputEvent(MotionEvent.obtain(d, SystemClock.uptimeMillis(), a, v.width * .45f, v.height * .945f, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }, false); Thread.sleep(60) }
        Thread.sleep(3000)
        ins.runOnMainSync { if (!vm.uiState.value.isLyricsViewOpen) vm.toggleLyricsView() }; Thread.sleep(2500)
        log("open ${vm.uiState.value.isLyricsViewOpen} lines ${(vm.uiState.value.lyricsState as? LyricsState.Success)?.lines?.size} of ${long.title}")
        // What each frame gets to draw, whenever that changes.
        var last = ""; var frames = 0
        val watch = object : android.view.Choreographer.FrameCallback { override fun doFrame(now: Long) {
            frames++
            val st = vm.uiState.value; val l = st.lyricsState
            val at = vm.progressFlow.value.currentPositionMs
            val what = "${st.currentSong?.title?.take(12)} | ${l::class.simpleName} ${(l as? LyricsState.Success)?.lines?.size ?: ""} | ${st.playbackState::class.simpleName} | sung ${at / 1000 - 1}"
            if (what != last) { log("FRAME $frames $what"); last = what }
            android.view.Choreographer.getInstance().postFrameCallback(this)
        } }
        ins.runOnMainSync { android.view.Choreographer.getInstance().postFrameCallback(watch) }
        shot("open")
        repeat(8) { n ->
            ins.runOnMainSync { vm.seekTo(20_000L + n * 1_000L) }; Thread.sleep(3000)
            ins.runOnMainSync { vm.playNext() }; Thread.sleep(3500)
            log("skip $n to ${vm.uiState.value.currentSong?.title} lines ${(vm.uiState.value.lyricsState as? LyricsState.Success)?.lines?.size}")
            play(long, 7000)
        }
        log("ALIVE after 8 skips"); activity.finish()
    }

    /** The next song's lyrics come in while a line is being sung, with nothing in between. */
    @Test
    fun swap() {
        val activity = ins.startActivitySync(Intent(ins.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        var songs = emptyList<Song>()
        for (i in 0 until 150) { songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(1000)
            if (i % 30 == 29) MusicPlayerViewModel::class.java.declaredMethods.first { it.name == "loadChart" }.apply { isAccessible = true }.invoke(vm, true) }
        ins.runOnMainSync { vm.playSongFromList(songs[0], songs.take(2)) }; Thread.sleep(9000)
        val d = SystemClock.uptimeMillis(); val v = activity.window.decorView
        for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) { ins.uiAutomation.injectInputEvent(MotionEvent.obtain(d, SystemClock.uptimeMillis(), a, v.width * .45f, v.height * .945f, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }, false); Thread.sleep(60) }
        Thread.sleep(3000)
        @Suppress("UNCHECKED_CAST") val ui = MusicPlayerViewModel::class.java.getDeclaredField("_uiState").apply { isAccessible = true }.get(vm) as kotlinx.coroutines.flow.MutableStateFlow<com.shyan.dreamin.data.model.PlayerUiState>
        fun put(n: Int) { ui.value = ui.value.copy(isLyricsViewOpen = true, lyricsState = LyricsState.Success(List(n) { LyricLine(1_000L + it * 1_000L, "Line number ${it + 1} of $n") })) }
        repeat(5) { n -> if (n == 1) shot("swapped")
            ins.runOnMainSync { put(60 + n) }; Thread.sleep(1500); ins.runOnMainSync { vm.seekTo(20_000L) }; Thread.sleep(3000)
            log("swap $n at ${vm.progressFlow.value.currentPositionMs}"); ins.runOnMainSync { put(2) }; Thread.sleep(2500)
        }
        log("SWAPS DONE"); activity.finish()
    }
}
