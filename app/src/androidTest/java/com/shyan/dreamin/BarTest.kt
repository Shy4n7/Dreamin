package com.shyan.dreamin

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.shyan.dreamin.data.model.PlaybackState
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel

private val ins = InstrumentationRegistry.getInstrumentation()
private fun log(s: String) = Log.i("GLASS", s)
private fun shot(name: String, width: Int = 540) {
    val b = ins.uiAutomation.takeScreenshot() ?: return
    val out = java.io.ByteArrayOutputStream()
    Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), width, width * b.height / b.width, true).compress(Bitmap.CompressFormat.JPEG, 90, out)
    android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(12) }
}
private fun touch(action: Int, x: Float, y: Float, down: Long) {
    ins.uiAutomation.injectInputEvent(MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }, false)
}

/** Pictures of the real app with the one bottom bar, with the app's clock moved by hand. */
class BarPictures {
    @get:org.junit.Rule val rule = androidx.compose.ui.test.junit4.createAndroidComposeRule<MainActivity>()
    private lateinit var vm: MusicPlayerViewModel
    private var songs = emptyList<Song>()
    private val w get() = rule.activity.window.decorView.width.toFloat()
    private val h get() = rule.activity.window.decorView.height

    private fun run(ms: Int, restMs: Long = 4) = repeat(ms / 16) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(restMs) }
    private fun barY() = rule.onAllNodesWithContentDescription("Library").fetchSemanticsNodes().first { it.config.contains(SemanticsProperties.Selected) }.boundsInRoot.center.y
    private fun page(name: String) { touchAt(if (name == "Home") w * .1f else w * .9f, barY()); run(700); Thread.sleep(300) }
    private fun touchAt(x: Float, y: Float) { val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, x, y, d); Thread.sleep(50); touch(MotionEvent.ACTION_UP, x, y, d); Thread.sleep(250); run(64) }

    private fun play(k: Int) {
        ins.runOnMainSync { vm.playSongFromList(songs[k], songs) }
        for (i in 0 until 25) { run(160); if (vm.uiState.value.playbackState is PlaybackState.Playing) break; Thread.sleep(400) }
        run(600); Thread.sleep(1200); run(3500); Thread.sleep(400)
        log("playing ${vm.uiState.value.playbackState::class.simpleName} ${vm.uiState.value.currentSong?.title}, light home ${LightCount.drawn.get(0)} now playing ${LightCount.drawn.get(1)}")
    }

    private fun start() {
        rule.mainClock.autoAdvance = false
        vm = ViewModelProvider(rule.activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        for (i in 0 until 40) { run(480); songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(700) }
        log("songs at ${SystemClock.uptimeMillis()} ${songs.size}: ${songs.joinToString { it.title }.take(900)}")
        run(1000); Thread.sleep(1000); run(300)
    }

    /** A finger on the song that moves by [share] of the screen and stays there. */
    private fun hold(share: Float): () -> Unit {
        val y = barY(); val d = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, w * .45f, y, d); Thread.sleep(40); run(16)
        for (i in 1..12) { touch(MotionEvent.ACTION_MOVE, w * (.45f + share * i / 12), y, d); Thread.sleep(30); run(16) }
        for (i in 1..6) { touch(MotionEvent.ACTION_MOVE, w * (.45f + share), y, d); Thread.sleep(40); run(32) }
        return { touch(MotionEvent.ACTION_UP, w * (.45f + share), y, d); Thread.sleep(250) }
    }

    @org.junit.Test
    fun home() {
        start(); shot("a_no_song", 720)
        play(0); play(4); shot("b_playing", 1080)
        ins.runOnMainSync { vm.togglePlayPause() }; run(4500); Thread.sleep(900); shot("c_paused", 720)
        ins.runOnMainSync { vm.togglePlayPause() }; run(2500)
        val before = vm.uiState.value.currentSong?.title
        val up = hold(-.17f); shot("d_swipe_held", 1080); up()
        for (f in 0 until 24) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(120); if (f % 3 == 2) shot("e_swipe_%02d".format(f), 540) }
        run(2500); Thread.sleep(1500); run(600); shot("f_after_swipe")
        log("swipe left: $before -> ${vm.uiState.value.currentSong?.title}")
        val was = vm.uiState.value.currentSong?.title
        hold(.17f).also { shot("g_swipe_right_held", 720) }(); run(3000); Thread.sleep(1000)
        log("swipe right: $was -> ${vm.uiState.value.currentSong?.title}")
        val long = songs.indices.maxByOrNull { songs[it].displayTitle.length }!!; play(long); shot("h_long_title", 720)
    }

    private fun drag(from: Float, to: Float, lift: Boolean = true): () -> Unit {
        val s = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .5f, h * from, s)
        for (i in 1..12) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (from + (to - from) * i / 12), s); Thread.sleep(30); run(16) }
        repeat(6) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * to, s); Thread.sleep(40); run(32) }
        val up = { touch(MotionEvent.ACTION_UP, w * .5f, h * to, s); run(900) }
        if (lift) up()
        return up
    }

    /** Songs that turn up above the list push it down, so go back to the header. */
    private fun toTop() { repeat(3) { drag(.4f, .8f) }; run(1500); Thread.sleep(700); run(300) }
    private fun both(name: String, width: Int) { for (waves in listOf(true, false)) { LightCount.waves = waves; run(900); Thread.sleep(700); run(64); Thread.sleep(300); shot("${name}_${if (waves) "waves" else "plain"}", width) }; LightCount.waves = true }

    /** The light behind the header, in the waves and plain. */
    @org.junit.Test
    fun header() {
        start(); play(4); toTop(); both("b_playing", 1080)
        ins.runOnMainSync { vm.togglePlayPause() }; run(4500); Thread.sleep(900)
        both("c_paused", 1080)
        run(2000); Thread.sleep(4000); val still = LightCount.drawn.get(0); run(2000); Thread.sleep(1500); log("light frames in 2 s of pause ${LightCount.drawn.get(0) - still}")
    }

    @org.junit.Test
    fun headerscroll() {
        start(); play(4); toTop(); shot("d_top", 720)
        val up = drag(.6f, .57f, lift = false); shot("d_folding", 720); up()
        drag(.7f, .4f); Thread.sleep(500); run(300); shot("e_folded", 720)
        toTop(); shot("f_back_at_top", 720)
        runCatching { rule.onAllNodes(hasSetTextAction()).onFirst().performClick(); run(900); Thread.sleep(600); shot("h_search", 720) }.onFailure { log("search: $it") }
    }

    @org.junit.Test
    fun headersongs() { start(); for (k in listOf(2, 0, 6)) { play(k); toTop(); both("g_song$k", 720) } }

    @org.junit.Test
    fun headeropening() {
        start(); play(2); toTop()
        val d = SystemClock.uptimeMillis(); val y = barY()
        touch(MotionEvent.ACTION_DOWN, w * .45f, y, d); Thread.sleep(60); touch(MotionEvent.ACTION_UP, w * .45f, y, d); Thread.sleep(400)
        for (f in 0 until 30) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(150); if (f in listOf(1, 5, 9, 12, 16, 22)) shot("o_open_%02d".format(f)) }
        run(2500); Thread.sleep(300)
        ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(700)
        for (f in 0 until 30) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(150); if (f in listOf(4, 10, 17, 28)) shot("q_close_%02d".format(f)) }
    }

    @org.junit.Test
    fun pages() {
        start(); play(3)
        page("Library"); shot("i_library", 1080)
        val x = vm.uiState.value.currentSong; page("Home")
        runCatching { val n = rule.onNodeWithContentDescription("Recognize music").fetchSemanticsNode().boundsInRoot.center; touchAt(n.x, n.y); run(1200); Thread.sleep(500); shot("l_recognize", 720); page("Library"); shot("m_library_from_recognize"); page("Home") }.onFailure { log("recognize: $it") }
        repeat(5) { val s = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .5f, h * .75f, s); for (i in 1..10) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (.75f - i * .05f), s); Thread.sleep(16); run(16) }; touch(MotionEvent.ACTION_UP, w * .5f, h * .25f, s); run(900) }
        Thread.sleep(500); shot("n_home_end", 720); log("done $x")
        ins.runOnMainSync { vm.createPlaylist("Night drive", null) }; run(1500); Thread.sleep(800)
        val id = vm.uiState.value.playlists.first { it.name == "Night drive" }.id
        ins.runOnMainSync { songs.take(12).forEach { vm.addSongToPlaylist(id, it) } }; run(1500); Thread.sleep(1500); run(500)
        ins.runOnMainSync { vm.openPlaylist(id) }; run(1200); Thread.sleep(900); run(400); shot("j_playlist", 720)
        run(16)
        repeat(3) { val s = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .5f, h * .75f, s); for (i in 1..10) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (.75f - i * .05f), s); Thread.sleep(16); run(16) }; touch(MotionEvent.ACTION_UP, w * .5f, h * .25f, s); run(900) }
        Thread.sleep(500); shot("k_playlist_end", 720)
        log("playlist done"); page("Home"); log("home closes the playlist: ${vm.uiState.value.openPlaylistId == null}")
    }

    @org.junit.Test
    fun opening() {
        start(); play(4)
        val home = LightCount.drawn.get(0)
        val d = SystemClock.uptimeMillis(); val y = barY()
        touch(MotionEvent.ACTION_DOWN, w * .45f, y, d); Thread.sleep(60); touch(MotionEvent.ACTION_UP, w * .45f, y, d); Thread.sleep(400)
        for (f in 0 until 30) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(150); if (f in listOf(1, 3, 5, 7, 9, 12, 16, 22)) shot("o_open_%02d".format(f)) }
        log("light frames on Home while opening ${LightCount.drawn.get(0) - home}")
        run(2500); Thread.sleep(300); shot("p_now_playing")
        ins.uiAutomation.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK); Thread.sleep(700)
        for (f in 0 until 40) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(150); if (f in listOf(1, 4, 7, 10, 13, 17, 22, 30)) shot("q_close_%02d".format(f)) }
        run(1500); Thread.sleep(300); shot("r_home_again")
    }
}
