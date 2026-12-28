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

/** Pictures of the real Library, with the app's clock moved by hand. */
class LibraryPictures {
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

    private fun drag(from: Float, to: Float) {
        val s = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .5f, h * from, s)
        for (i in 1..12) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (from + (to - from) * i / 12), s); Thread.sleep(30); run(16) }
        repeat(6) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * to, s); Thread.sleep(40); run(32) }
        touch(MotionEvent.ACTION_UP, w * .5f, h * to, s); run(900)
    }
    private fun toTop() { repeat(3) { drag(.4f, .8f) }; run(1200); Thread.sleep(600); run(300) }
    private fun settle(name: String, width: Int = 1080) { run(900); Thread.sleep(1200); run(300); Thread.sleep(300); shot(name, width) }
    private fun tapText(text: String) {
        val n = rule.onAllNodesWithText(text).fetchSemanticsNodes().firstOrNull() ?: run { log("no $text"); return }
        val c = n.boundsInRoot.center; touchAt(c.x, c.y); run(600)
    }
    private fun back() { ins.runOnMainSync { rule.activity.onBackPressedDispatcher.onBackPressed() }; run(900); Thread.sleep(300) }
    private fun light() = LightCount.drawn.get(0)

    @org.junit.Test
    fun empty() {
        start(); play(4); toTop(); settle("a_home")
        page("Library"); settle("b_nothing_saved")
        val was = light(); run(1500); Thread.sleep(800); log("light frames in Library in 1.5 s ${light() - was}")
        fillLibrary(songs, 1, 24, 7); settle("c_one_playlist")
        page("Home"); settle("d_home_again", 720)
        page("Library")
        settle("e_library_again", 720)
        ins.runOnMainSync { vm.togglePlayPause() }; run(4500); Thread.sleep(900); settle("f_paused", 720)
    }

    @org.junit.Test
    fun many() {
        start(); fillLibrary(songs, 9, 24, 7); play(2); page("Library"); settle("g_nine_playlists")
        drag(.6f, .5f); settle("h_scrolled_a_little", 720)
        drag(.8f, .3f); drag(.8f, .3f); settle("i_scrolled_to_the_end")
        toTop(); tapText("All 9"); settle("j_all_playlists"); back(); settle("j_back", 540)
        tapText("All 24"); settle("k_all_favourites"); drag(.8f, .4f); settle("k_all_favourites_scrolled", 540); back()
        tapText("All 7"); settle("l_all_downloads"); back(); settle("m_after_back", 540)
        val n = rule.onAllNodesWithContentDescription("More options").fetchSemanticsNodes().firstOrNull()
        n?.boundsInRoot?.center?.let { touchAt(it.x, it.y); settle("n_playlist_menu", 720) }
        back(); tapText("Blue Pill"); settle("o_playlist_open", 720); back(); settle("p_back_from_playlist", 540)
    }

    /** The two pages while they change places, and a full list as it slides in. */
    @org.junit.Test
    fun change() {
        start(); fillLibrary(songs, 3, 24, 7); play(4); toTop()
        touchAt(w * .9f, barY()); for (f in 0 until 10) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(120); shot("q_to_library_%02d".format(f), 540) }
        run(900); Thread.sleep(600)
        tapFrames("All 24", "r_to_list")
        ins.runOnMainSync { vm.toggleLightBackground() }; run(1500); back(); Thread.sleep(1000); settle("s_light_off", 720)
        page("Home"); settle("t_home_light_off", 540)
    }

    private fun tapFrames(text: String, name: String) {
        val c = rule.onAllNodesWithText(text).fetchSemanticsNodes().first().boundsInRoot.center
        val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, c.x, c.y, d); Thread.sleep(50); touch(MotionEvent.ACTION_UP, c.x, c.y, d); Thread.sleep(250)
        for (f in 0 until 16) { rule.mainClock.advanceTimeByFrame(); Thread.sleep(120); if (f % 3 == 2) shot("${name}_%02d".format(f), 540) }
    }
}
