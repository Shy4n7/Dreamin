package com.shyan.dreamin

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel

/** The Library with many playlists, on the real clock. */
class LibraryReal {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(ins)
    private lateinit var activity: MainActivity
    private lateinit var vm: MusicPlayerViewModel
    private val w get() = activity.window.decorView.width
    private val h get() = activity.window.decorView.height
    private fun log(s: String) = Log.i("GLASS", s)
    private fun touch(action: Int, x: Float, y: Float, down: Long) =
        ins.uiAutomation.injectInputEvent(MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0).apply { source = InputDevice.SOURCE_TOUCHSCREEN }, false)
    private fun tap(x: Float, y: Float) { val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, x, y, d); Thread.sleep(60); touch(MotionEvent.ACTION_UP, x, y, d) }
    private fun tab(library: Boolean) = tap(w * (if (library) .9f else .1f), h * .955f)
    private fun swipe(a: Float, b: Float) {
        val d = SystemClock.uptimeMillis(); touch(MotionEvent.ACTION_DOWN, w * .5f, h * a, d)
        for (i in 1..16) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * (a + (b - a) * i / 16), d); Thread.sleep(20) }
        repeat(5) { touch(MotionEvent.ACTION_MOVE, w * .5f, h * b, d); Thread.sleep(30) }
        touch(MotionEvent.ACTION_UP, w * .5f, h * b, d); Thread.sleep(1800)
    }
    private fun shell(c: String) { ins.uiAutomation.executeShellCommand(c).close(); Thread.sleep(400) }
    private fun shot(name: String, width: Int = 720) { val b = ins.uiAutomation.takeScreenshot() ?: return; send(name, b, width) }
    private fun send(name: String, b: Bitmap, width: Int) {
        val out = java.io.ByteArrayOutputStream()
        Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), width, width * b.height / b.width, true).compress(Bitmap.CompressFormat.JPEG, 90, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(8) }
    }
    private fun tapText(text: String, restMs: Long = 2500) {
        val c = (1..5).firstNotNullOfOrNull { runCatching { device.wait(Until.findObject(By.text(text)), 3000)?.visibleCenter }.getOrNull() } ?: run { log("NOT FOUND $text"); return }
        tap(c.x.toFloat(), c.y.toFloat()); Thread.sleep(restMs)
    }
    private fun back(restMs: Long = 2500) { ins.runOnMainSync { activity.onBackPressedDispatcher.onBackPressed() }; Thread.sleep(restMs) }

    private fun start(playlists: Int) {
        Configurator.getInstance().waitForIdleTimeout = 0
        activity = ins.startActivitySync(android.content.Intent(ins.targetContext, MainActivity::class.java).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        var songs = emptyList<Song>()
        for (i in 0 until 40) { songs = vm.uiState.value.trendingCharts; if (songs.size > 8) break; Thread.sleep(1000) }
        fillLibrary(songs, playlists, 24, 7)
        ins.runOnMainSync { vm.playSongFromList(songs[2], songs) }; Thread.sleep(9000)
        log("ready ${songs.size}")
    }

    @org.junit.Test
    fun many() {
        start(9); tab(true); Thread.sleep(3000); shot("g_nine_playlists", 1080)
        swipe(.6f, .55f); shot("h_scrolled_a_little")
        swipe(.8f, .3f); swipe(.8f, .3f); shot("i_scrolled_to_the_end", 1080)
        repeat(4) { swipe(.35f, .8f) }
        tapText("All 9"); shot("j_all_playlists", 1080); swipe(.8f, .3f); swipe(.8f, .3f); shot("j_all_playlists_end", 540); back(); shot("j_back", 540)
        tapText("All 24"); shot("k_all_favourites", 1080); swipe(.8f, .4f); shot("k_all_favourites_scrolled", 540); back()
        tapText("All 7"); shot("l_all_downloads", 1080); tab(true); Thread.sleep(2500); shot("m_library_button_closes_it", 540)
        (1..5).firstNotNullOfOrNull { runCatching { device.findObject(By.desc("More options"))?.visibleCenter }.getOrNull() }?.let { tap(it.x.toFloat(), it.y.toFloat()); Thread.sleep(2500); shot("n_playlist_menu") }
        back(); tapText("Blue Pill"); shot("o_playlist_open"); back(); shot("p_back_from_playlist", 540)
        ins.runOnMainSync { vm.createPlaylist("Brand new", null) }; Thread.sleep(3000); shot("p_new_one_is_first", 540)
        log("many done")
    }

    /** Both pages while they change places and a list as it opens, ten times slower than normal. */
    @org.junit.Test
    fun change() {
        start(3); shell("settings put global animator_duration_scale 10"); Thread.sleep(1500)
        fun frames(name: String, act: () -> Unit) {
            act(); val pics = List(9) { Thread.sleep(120); SystemClock.uptimeMillis() to ins.uiAutomation.takeScreenshot() }
            log("$name at ${pics.map { it.first - pics[0].first }}"); pics.forEachIndexed { i, p -> send("${name}_$i", p.second, 432) }
        }
        frames("q_to_library") { tab(true) }; Thread.sleep(3000)
        frames("q_to_home") { tab(false) }; Thread.sleep(3000)
        tab(true); Thread.sleep(4000)
        frames("r_to_list") { tapText("All 24", 0) }; Thread.sleep(5000)
        frames("r_back") { back(0) }
        shell("settings put global animator_duration_scale 1"); Thread.sleep(3000)
        ins.runOnMainSync { vm.toggleLightBackground() }; Thread.sleep(4000); shot("s_light_off"); tab(false); Thread.sleep(9000); shot("t_home_light_off")
        ins.runOnMainSync { vm.toggleLightBackground() }; Thread.sleep(4000); shot("t_home_light_on_again", 540)
        log("change done")
    }
}
