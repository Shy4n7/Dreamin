package com.shyan.dreamin

import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import com.shyan.dreamin.data.local.AppDatabase
import com.shyan.dreamin.data.local.UserPreferencesDataStore
import com.shyan.dreamin.data.local.entity.DownloadedSongEntity
import com.shyan.dreamin.data.model.PlaybackState
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.regex.Pattern

/** The cat's card and the Sleep page in the real app. device.sh switches the internet between the tests. */
class CatCardReal {
    private val ins = InstrumentationRegistry.getInstrumentation(); private val device = UiDevice.getInstance(ins); private val context get() = ins.targetContext
    private val prefs by lazy { UserPreferencesDataStore(context.applicationContext) }
    private fun log(s: String) = Log.i("GLASS", s)
    private fun shot(name: String, width: Int = 720) {
        Thread.sleep(600); val b = ins.uiAutomation.takeScreenshot() ?: return; val out = java.io.ByteArrayOutputStream()
        Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), width, width * b.height / b.width, true).compress(Bitmap.CompressFormat.JPEG, 86, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(12) }
    }
    private fun has(what: BySelector, wait: Long = 15_000) = device.wait(Until.hasObject(what), wait) == true
    private fun tap(what: BySelector, wait: Long = 15_000) { val o = device.wait(Until.findObject(what), wait); if (o == null) { log("NOT FOUND $what"); shot("missing"); fail("$what") }; try { o!!.click() } catch (e: StaleObjectException) { device.wait(Until.findObject(what), wait).click() }; Thread.sleep(1200) }
    private fun open(): MusicPlayerViewModel { val a = ins.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity; return ViewModelProvider(a)[MusicPlayerViewModel::class.java] }
    private fun allow() { if (has(By.textContains("send you notifications"), 4000)) tap(By.text(Pattern.compile("(?i)allow"))) }
    private fun texts() = device.findObjects(By.pkg(context.packageName)).mapNotNull { runCatching { it.text ?: it.contentDescription }.getOrNull() }.distinct().take(14).joinToString(" | ")
    /** Looks again and again, says what the screen reader's tree holds, and then once more with the tree read anew. */
    private fun until(name: String, check: () -> Boolean) {
        val from = System.currentTimeMillis(); while (System.currentTimeMillis() - from < 12_000) { if (check()) { log("$name after ${System.currentTimeMillis() - from} ms"); return }; Thread.sleep(400) }
        log("$name NOT after 12 s: ${texts()}"); shot("late_" + name)
        val ui = ins.uiAutomation; ui.serviceInfo = ui.serviceInfo; if (android.os.Build.VERSION.SDK_INT >= 34) log("cache cleared ${ui.clearCache()}"); Thread.sleep(500); log("$name read anew: ${check()}: ${texts()}"); assertTrue(name, check())
    }
    private val cat = By.desc("Your Dreamin"); private val bar = By.text("You're offline")

    @Test fun a_offline() {
        val vm = open(); tap(By.text("Start without one")); allow(); assertTrue(has(By.text("No internet. Songs you download play without it."), 40_000)); Thread.sleep(2500); shot("d1_no_downloads"); assertFalse("dead button", device.hasObject(By.text("Your downloads"))); assertFalse("said twice", device.hasObject(bar))
        val dao = AppDatabase.getInstance(context).downloadDao(); val dir = java.io.File(context.filesDir, "t").apply { mkdirs() }
        runBlocking { for (i in 1..42) { val f = java.io.File(dir, "$i.m4a").apply { writeBytes(ByteArray(2000)) }; dao.insertDownload(DownloadedSongEntity("t$i", "Song $i", "Artist", "", 200_000, f.path, 2000)) } }
        until("words42") { device.hasObject(By.text("No internet. You can play your 42 downloads.")) }; shot("d2_42_downloads"); assertEquals(42, vm.uiState.value.downloadedSongs.size)
        tap(By.text("Retry")); Thread.sleep(3000); assertTrue("card after a retry", has(By.textContains("No internet."), 30_000)); until("barGoneAfterRetry") { !device.hasObject(bar) }
        tap(cat); assertTrue(has(By.text("YOUR DREAMIN"))); assertTrue("the bar on other pages", has(bar)); shot("d3_other_page"); device.pressBack(); until("barGone") { !device.hasObject(bar) }; shot("d3b_back")
        tap(By.text("Your downloads")); assertTrue(has(By.text("DOWNLOADS"))); assertTrue(has(bar)); shot("d4_downloads")
    }
    @Test fun b_large() { open(); allow(); assertTrue(has(By.textContains("No internet."), 40_000)); Thread.sleep(2500); shot("d5_large"); assertTrue(has(By.text("Retry"))) }
    @Test fun c_backOnline() { val vm = open(); allow(); val t = System.currentTimeMillis(); while (vm.uiState.value.trendingCharts.isEmpty() && System.currentTimeMillis() - t < 60_000) Thread.sleep(300); log("charts ${vm.uiState.value.trendingCharts.size}"); Thread.sleep(2500); shot("d6_online"); assertFalse(device.hasObject(By.textContains("No internet."))) }
    @Test fun d_update() {
        runBlocking { prefs.saveUpdateCheck(UserPreferencesDataStore.LastUpdateCheck("9.9", System.currentTimeMillis())) }
        open(); allow(); assertTrue(has(cat)); Thread.sleep(2500); tap(cat); assertTrue(has(By.textStartsWith("Dreamin 9.9 is out. You have "))); shot("u1_update"); repeat(3) { device.swipe(540, 1700, 540, 700, 20) }; Thread.sleep(1200); shot("u2_end")
        repeat(3) { device.swipe(540, 700, 540, 1700, 20) }; tap(By.text("Get it")); Thread.sleep(3000); log("in front: ${device.currentPackageName}")
    }
    @Test fun e_sleep() {
        val vm = open(); if (has(By.text("Start without one"), 6000)) tap(By.text("Start without one")); allow(); val t = System.currentTimeMillis(); while (vm.uiState.value.trendingCharts.size < 3) { check(System.currentTimeMillis() - t < 60_000) { "no songs" }; Thread.sleep(300) }
        val songs = vm.uiState.value.trendingCharts; ins.runOnMainSync { vm.playSongFromList(songs[0], songs) }; while (vm.uiState.value.playbackState !is PlaybackState.Playing && System.currentTimeMillis() - t < 90_000) Thread.sleep(300)
        if (has(By.text("Not now"), 5000)) tap(By.text("Not now")); tap(By.text(songs[0].title), 8000); if (!has(By.desc("Sleep timer"), 4000)) { shot("where"); device.click(400, 2150); Thread.sleep(1500) }
        tap(By.desc("Sleep timer")); if (has(By.text("Got it"), 5000)) tap(By.text("Got it")); Thread.sleep(1500); shot("z1_no_timer"); ins.runOnMainSync { vm.setSleepTimer(1) }; for (i in 1..4) { Thread.sleep(12_000); shot("z2_$i") }; Thread.sleep(16_000); shot("z3_done"); log("state ${vm.uiState.value.playbackState} done ${vm.uiState.value.sleepTimerDoneMs}")
    }
    @Test fun f_favourites() {
        val vm = open(); tap(By.text("Start without one")); allow(); tap(By.desc("Library")); until("empty") { device.hasObject(By.text("Tap the heart on songs you like.")) }; Thread.sleep(1500); shot("f1_new")
        val t = System.currentTimeMillis(); while (vm.uiState.value.trendingCharts.size < 3) { check(System.currentTimeMillis() - t < 60_000) { "no songs" }; Thread.sleep(300) }
        val dao = AppDatabase.getInstance(context).downloadDao(); val dir = java.io.File(context.filesDir, "t").apply { mkdirs() }
        runBlocking { vm.uiState.value.trendingCharts.take(3).forEach { s -> val f = java.io.File(dir, "${s.id}.m4a").apply { writeBytes(ByteArray(2000)) }; dao.insertDownload(DownloadedSongEntity(s.id, s.title, s.artist, s.artworkUrl, s.duration, f.path, 2000)) } }
        until("pick") { device.hasObject(By.text("Pick songs")) }; Thread.sleep(2500); shot("f2_pick"); tap(By.text("Pick songs")); Thread.sleep(2000); shot("f3_picker"); device.pressBack(); Thread.sleep(1500)
        val song = vm.uiState.value.trendingCharts[0]; ins.runOnMainSync { vm.toggleFavoriteFor(song) }; until("cat gone") { !device.hasObject(By.textStartsWith("Tap the heart")) }; Thread.sleep(2000); shot("f4_first_favourite")
    }
}
