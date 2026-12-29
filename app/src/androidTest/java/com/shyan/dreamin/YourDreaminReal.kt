package com.shyan.dreamin

import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.shyan.dreamin.data.local.UserPreferencesDataStore
import com.shyan.dreamin.data.model.PlaybackState
import com.shyan.dreamin.service.AudioFxManager
import com.shyan.dreamin.service.PreBufferManager
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.regex.Pattern

/** The page behind the cat in the real app. Each test is its own start of the app. */
class YourDreaminReal {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val device = UiDevice.getInstance(ins); private val context get() = ins.targetContext
    private val prefs by lazy { UserPreferencesDataStore(context.applicationContext) }
    private fun log(s: String) = Log.i("GLASS", s)
    private fun shot(name: String, width: Int = 720) {
        Thread.sleep(600); val b = ins.uiAutomation.takeScreenshot() ?: return; val out = java.io.ByteArrayOutputStream()
        Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), width, width * b.height / b.width, true).compress(Bitmap.CompressFormat.JPEG, 86, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(12) }
    }
    private fun has(what: BySelector, wait: Long = 15_000) = device.wait(Until.hasObject(what), wait) == true
    private fun tap(what: BySelector, wait: Long = 15_000) { val o = device.wait(Until.findObject(what), wait); if (o == null) { log("NOT FOUND $what"); shot("missing"); fail("$what") }; o!!.click(); Thread.sleep(1200) }
    private fun open(): MusicPlayerViewModel { val a = ins.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity; return ViewModelProvider(a)[MusicPlayerViewModel::class.java] }
    private fun allow() { if (has(By.textContains("send you notifications"), 4000)) tap(By.text(Pattern.compile("(?i)allow"))) }
    private val cat = By.desc("Your Dreamin")

    @Test fun a_newInstall() {
        val vm = open(); tap(By.text("Start without one")); allow(); assertTrue(has(cat)); shot("r1_home"); assertNull("no dot yet", device.findObject(cat).let { it.children.firstOrNull { c -> c.contentDescription != null } })
        tap(cat); assertTrue(has(By.text("YOUR DREAMIN"))); shot("r2_page")
        tap(By.text("Moving light")); Thread.sleep(1500); assertFalse(vm.uiState.value.lightBackgroundEnabled); shot("r3_light_off"); tap(By.text("Moving light")); assertTrue(vm.uiState.value.lightBackgroundEnabled)
        tap(By.text("Preload on mobile data")); assertFalse(PreBufferManager.preBufferOnMetered.value); tap(By.text("Preload on mobile data")); assertTrue(PreBufferManager.preBufferOnMetered.value)
        tap(By.text("Sound")); assertTrue(has(By.text("PRESET"))); shot("r4_sound"); tap(By.desc("Sound effects")); tap(By.text("Bass Heavy")); device.pressBack(); Thread.sleep(1200); assertTrue(has(By.text("Bass Heavy"))); shot("r5_bass"); assertTrue(AudioFxManager.uiState.value.isEnabled)
        tap(By.text("Your Home")); assertTrue(has(By.text("Drag to move, tap the eye to hide"))); shot("r6_edit_home"); tap(By.desc("Show Trending now on Home")); device.pressBack(); Thread.sleep(1200); assertTrue(has(By.text("5 of 6 sections"))); shot("r7_five")
        tap(By.text("Backup")); shot("r8_backup"); tap(By.text("Save to a file")); shot("r9_nothing"); assertTrue("still open", has(By.text("YOUR DREAMIN")))
        tap(By.text("Add your name")); device.findObject(By.clazz("android.widget.EditText")).text = "Maya"; tap(By.text("Save")); assertTrue(has(By.text("Maya")))
        tap(By.text("What's new")); shot("r10_new"); device.pressBack(); Thread.sleep(1000)
        device.pressBack(); Thread.sleep(1200); assertTrue(has(By.textContains(", Maya"))); assertFalse(device.hasObject(By.text("YOUR DREAMIN"))); shot("r11_back_home")
        tap(cat); tap(By.text("Downloads")); assertTrue(has(By.text("DOWNLOADS"))); shot("r12_downloads"); device.pressBack(); Thread.sleep(1000); tap(By.desc("Home")); assertTrue(has(cat)); assertFalse("page came back", device.hasObject(By.text("YOUR DREAMIN")))
        homeCloses()
    }
    @Test fun d_homeButton() { open(); allow(); assertTrue(has(cat)); homeCloses() }
    private fun homeCloses() {
        tap(cat); assertTrue(has(By.text("YOUR DREAMIN"))); val h = device.findObjects(By.desc("Home")); log("home buttons: ${h.map { "${it.visibleBounds} ${it.isClickable} ${it.isSelected}" }}"); val c = h.last().visibleCenter; device.click(c.x, c.y)
        for (i in 1..8) { Thread.sleep(400); log("page open after ${i * 400} ms: ${device.hasObject(By.text("YOUR DREAMIN"))}") }; shot("r13_home_button"); assertFalse("the Home button closes it", device.hasObject(By.text("YOUR DREAMIN")))
    }
    @Test fun b_needs() {
        runBlocking { prefs.saveUpdateCheck(UserPreferencesDataStore.LastUpdateCheck("9.9", System.currentTimeMillis())) }
        open(); assertTrue(has(cat)); Thread.sleep(2500); shot("s1_dot"); tap(cat); assertTrue(has(By.text("Dreamin 9.9 is out"))); val limited = has(By.text("Your phone may stop the music"), 2000); log("battery row: $limited"); shot("s2_needs")
        device.pressBack(); Thread.sleep(1500); shot("s3_dot_gone"); log("seen: ${runBlocking { prefs.seenNeeds.let { f -> f.first() } }}")
        tap(cat); if (limited) { tap(By.text("Allow")); shot("s4_android_asks"); if (has(By.text(Pattern.compile("(?i)allow")), 3000)) tap(By.text(Pattern.compile("(?i)allow"))); Thread.sleep(2500); assertFalse("row stays", device.hasObject(By.text("Your phone may stop the music"))); shot("s5_allowed") }
        tap(By.text("Get it")); Thread.sleep(3000); shot("s6_release_page", 360); log("in front: ${device.currentPackageName}")
    }
    /** With a song playing: the page's colours, the bar, Now Playing over it, and the tip after the menu. */
    @Test fun c_song() {
        runBlocking { prefs.saveUpdateCheck(UserPreferencesDataStore.LastUpdateCheck("", System.currentTimeMillis())) }
        val vm = open(); assertTrue(has(cat)); val t = System.currentTimeMillis(); while (vm.uiState.value.trendingCharts.size < 3) { check(System.currentTimeMillis() - t < 60_000) { "no songs" }; Thread.sleep(300) }
        val songs = vm.uiState.value.trendingCharts; ins.runOnMainSync { vm.playSongFromList(songs[0], songs) }; while (vm.uiState.value.playbackState !is PlaybackState.Playing && System.currentTimeMillis() - t < 90_000) Thread.sleep(300)
        log("playing: ${vm.uiState.value.playbackState}"); if (has(By.text("Not now"), 5000)) tap(By.text("Not now")); if (!has(cat, 3000)) { log("Home was not at its top"); device.swipe(540, 900, 540, 1900, 20); Thread.sleep(2500) }; tap(cat); Thread.sleep(2500); shot("t1_playing")
        tap(By.text("Moving light")); Thread.sleep(1500); shot("t2_waves"); tap(By.text("Moving light")); device.pressBack(); Thread.sleep(1000)
        tap(By.text("Search songs, artists...").let { By.clazz("android.widget.EditText") }); device.findObject(By.clazz("android.widget.EditText")).text = "Anirudh"; Thread.sleep(6000); device.pressKeyCode(android.view.KeyEvent.KEYCODE_BACK); Thread.sleep(800)
        val row = device.wait(Until.findObjects(By.desc("More options")), 10_000).filter { it.visibleCenter.y < 1700 }.last(); row.click(); Thread.sleep(1500); tap(By.text("Add to queue"), 5000); shot("t3_tip"); log("tip: ${device.hasObject(By.textContains("swipe the song"))}")
    }
}
