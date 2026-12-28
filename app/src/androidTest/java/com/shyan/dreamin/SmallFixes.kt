package com.shyan.dreamin

import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.shyan.dreamin.data.local.AppDatabase
import com.shyan.dreamin.data.local.entity.*
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** The four small fixes in the real app: the check asks the real GitHub, the files go through Android's own picker. */
class SmallFixes {
    private val ins = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(ins)
    private val context get() = ins.targetContext
    private fun log(s: String) = Log.i("GLASS", s)
    private fun shot(name: String, width: Int = 720) {
        val b = ins.uiAutomation.takeScreenshot() ?: return
        val out = java.io.ByteArrayOutputStream()
        Bitmap.createScaledBitmap(b.copy(Bitmap.Config.ARGB_8888, false), width, width * b.height / b.width, true).compress(Bitmap.CompressFormat.JPEG, 88, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> Log.i("SHOT", "$name %03d ".format(i) + part); Thread.sleep(12) }
    }
    private fun tap(what: BySelector, wait: Long = 15_000): Boolean { val o = device.wait(Until.findObject(what), wait) ?: run { log("NOT FOUND $what"); shot("missing_${what.hashCode()}", 540); return false }; o.click(); Thread.sleep(1500); return true }
    private fun state(vm: MusicPlayerViewModel) = vm.uiState.value

    @Test fun all() {
        val db = AppDatabase.getInstance(context)
        runBlocking {
            val id = db.playlistDao().insertPlaylist(PlaylistEntity(name = "Night drive", createdAt = 100))
            db.playlistDao().insertSongs(List(5) { PlaylistSongEntity(playlistId = id, songId = "p$it", title = "Song $it", artist = "A & B", artworkUrl = "", position = it) })
            repeat(3) { db.favoriteDao().insert(FavoriteEntity("f$it", "Fav $it", "C", "", 100L + it)) }
        }
        val activity = ins.startActivitySync(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) as MainActivity
        val vm = ViewModelProvider(activity)[MusicPlayerViewModel::class.java]
        ins.runOnMainSync { vm.saveUserName("Shyan") }
        val from = System.currentTimeMillis()
        while (state(vm).updateVersion == null && System.currentTimeMillis() - from < 60_000) Thread.sleep(200)
        log("installed ${BuildConfig.VERSION_NAME}, update ${state(vm).updateVersion} after ${System.currentTimeMillis() - from} ms")
        Thread.sleep(6000); shot("a1_home_update", 1080)
        assertEquals("1.5", state(vm).updateVersion)
        tap(By.text("Update to 1.5")); Thread.sleep(8000); log("opened ${device.currentPackageName}"); shot("a2_opened", 540)
        fun front() { context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)); device.wait(Until.hasObject(By.pkg(context.packageName)), 10_000); Thread.sleep(3000) }
        front()

        tap(By.clazz("android.widget.EditText")); Thread.sleep(2500); device.executeShellCommand("input text anirudh"); Thread.sleep(4000); shot("b1_search_key", 1080)
        val ime = device.executeShellCommand("dumpsys input_method"); log("ime ${Regex("imeOptions=\\S+").findAll(ime).map { it.value }.toSet()} shown ${ime.contains("mInputShown=true")}")
        device.pressEnter(); Thread.sleep(2500); log("after the key, shown ${device.executeShellCommand("dumpsys input_method").contains("mInputShown=true")}, query ${state(vm).searchQuery}, results ${state(vm).searchResults.size}"); shot("b2_after_key", 540)
        ins.runOnMainSync { vm.clearSearch() }; Thread.sleep(2000)

        tap(By.desc("App info")); Thread.sleep(1000); shot("c1_info", 1080)
        tap(By.text("Save to a file")); Thread.sleep(4000); shot("c2_save_picker", 720)
        tap(By.text(java.util.regex.Pattern.compile("(?i)save"))); Thread.sleep(1500); shot("c3_saved", 1080)
        runBlocking { db.playlistDao().getPlaylists().forEach { db.playlistDao().deletePlaylist(it.id) }; repeat(3) { db.favoriteDao().delete("f$it") } }
        Thread.sleep(6000); log("deleted, now ${state(vm).playlists.size} playlists, ${state(vm).favorites.size} favourites")
        tap(By.desc("App info")); tap(By.text("Save to a file")); Thread.sleep(500); shot("c4_nothing_to_save", 540); Thread.sleep(5000)
        repeat(2) { round ->
            tap(By.desc("App info")); tap(By.text("Restore")); Thread.sleep(4000); shot("d${round}_open_picker", 540)
            tap(By.textStartsWith("Dreamin backup")); Thread.sleep(700); shot("d${round}_restored", 1080); Thread.sleep(5000)
            log("restored, now ${state(vm).playlists.map { "${it.name} ${it.songCount}" }}, ${state(vm).favorites.size} favourites")
        }
        assertEquals(listOf(5), state(vm).playlists.map { it.songCount }); assertEquals(3, state(vm).favorites.size)
        // The next start knows the version without asking, and does not ask again today.
        val checked = runBlocking { com.shyan.dreamin.data.local.UserPreferencesDataStore(context).lastUpdateCheck() }
        device.pressHome(); Thread.sleep(2000); front(); Thread.sleep(9000)
        assertEquals(checked, runBlocking { com.shyan.dreamin.data.local.UserPreferencesDataStore(context).lastUpdateCheck() }); log("not asked again: $checked")
        activity.finish()
    }
}
