package com.shyan.dreamin

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import com.shyan.dreamin.data.local.*
import com.shyan.dreamin.data.local.entity.*
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.ui.components.*
import com.shyan.dreamin.ui.screens.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w432dp-h960dp-400dpi")
class BackupRoboTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context: Context by lazy { rule.activity.applicationContext }

    private fun frames(n: Int) = repeat(n) { rule.mainClock.advanceTimeByFrame(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); if (it % 4 == 0) Thread.sleep(8) }
    private fun shot(name: String, window: android.view.Window = rule.activity.window) {
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()); looper.idle()
        val view = window.decorView
        val all = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); var result = -1
        android.view.PixelCopy.request(window, all, { result = it }, android.os.Handler(android.os.Looper.getMainLooper())); looper.idle()
        check(result == 0) { "no picture: $result" }
        val out = java.io.ByteArrayOutputStream(); Bitmap.createScaledBitmap(all, 720, 720 * all.height / all.width, true).compress(Bitmap.CompressFormat.JPEG, 90, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> println("SHOT $name %03d ".format(i) + part) }
    }
    /** Off the main thread, which has to be free for the picture loader. */
    private fun off(act: suspend () -> Unit) {
        checkNotNull(context); var failure: Throwable? = null
        val t = Thread { try { runBlocking { act() } } catch (e: Throwable) { failure = e } }.apply { start() }
        while (t.isAlive) { org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); Thread.sleep(10) }
        failure?.let { throw it }
    }
    private fun db(name: String) = Room.databaseBuilder(context, AppDatabase::class.java, name).allowMainThreadQueries().build()

    @Test fun backupComesBack() = off {
        val db = db("a"); val dao = db.playlistDao()
        val cover = File(context.filesDir, "playlist_covers/mine.jpg").apply { parentFile!!.mkdirs(); outputStream().use { Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFF336699.toInt()) }.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
        fun songs(list: Long, vararg ids: String) = ids.mapIndexed { i, id -> PlaylistSongEntity(playlistId = list, songId = id, title = "Title $id", artist = "Artist & Co", artworkUrl = "https://x/$id.jpg", position = i) }
        val night = dao.insertPlaylist(PlaylistEntity(name = "Night", coverUrl = cover.path, createdAt = 100)); dao.insertSongs(songs(night, "c", "a", "b"))
        val mix = dao.insertPlaylist(PlaylistEntity(name = "Mix", coverUrl = "https://x/mix.jpg", createdAt = 200, spotifyPlaylistId = "sp")); dao.insertSongs(songs(mix, "d"))
        dao.insertPlaylist(PlaylistEntity(name = "Empty", createdAt = 300)); dao.insertPlaylist(PlaylistEntity(name = "Lost cover", coverUrl = "/nowhere.jpg", createdAt = 400))
        listOf("f1", "f2").forEachIndexed { i, id -> db.favoriteDao().insert(FavoriteEntity(id, "Fav $id", "B", "", 1000L + i)) }
        val file = File(context.cacheDir, "b.json").apply { writeText("x".repeat(500_000)) }; val uri = Uri.fromFile(file)
        BackupRepository(context, db).saveTo(uri)
        println("## backup ${file.length()} bytes: ${file.readText().replace(Regex("\"coverPicture\": \"[^\"]{40,}\""), "\"coverPicture\": \"...\"").take(900)}")

        // The same phone: nothing is new.
        assertEquals(Restored(0, 0, 0), BackupRepository(context, db).restoreFrom(uri))
        // Some of it was deleted since, some was added.
        dao.removeSong(night, "a"); dao.insertSong(songs(night, "new").first().copy(position = 9)); dao.deletePlaylist(mix); db.favoriteDao().delete("f1"); dao.renamePlaylist(night, "Late night")
        assertEquals(Restored(1, 1, 1), BackupRepository(context, db).restoreFrom(uri))
        assertEquals(listOf("c", "b", "new", "a"), dao.getSongs(night).map { it.songId })
        assertEquals(listOf("Lost cover", "Empty", "Mix", "Late night"), dao.getPlaylists().map { it.name })
        assertEquals(listOf("f2", "f1"), db.favoriteDao().getAll().map { it.songId })

        // A new phone.
        cover.delete()
        val other = db("b"); assertEquals(Restored(4, 0, 2), BackupRepository(context, other).restoreFrom(uri))
        val lists = other.playlistDao().getPlaylists(); assertEquals(listOf("Lost cover", "Empty", "Mix", "Night"), lists.map { it.name })
        assertEquals(listOf("c", "a", "b"), other.playlistDao().getSongs(lists[3].id).map { it.songId }); assertEquals("sp", lists[2].spotifyPlaylistId); assertEquals("https://x/mix.jpg", lists[2].coverUrl)
        val back = android.graphics.BitmapFactory.decodeFile(lists[3].coverUrl); println("## cover back ${back.width}x${back.height} at ${lists[3].coverUrl}"); assertNull(lists[0].coverUrl)
        assertEquals(Restored(0, 0, 0), BackupRepository(context, other).restoreFrom(uri))

        // A failure in the middle changes nothing.
        val third = db("c"); third.openHelper.writableDatabase.execSQL("CREATE TRIGGER t BEFORE INSERT ON favorites BEGIN SELECT RAISE(ABORT, 'no'); END")
        val pictures = File(context.filesDir, "playlist_covers").list()!!.size
        assertTrue(runCatching { BackupRepository(context, third).restoreFrom(uri) }.isFailure); assertEquals(0, third.playlistDao().getPlaylists().size); assertEquals(pictures, File(context.filesDir, "playlist_covers").list()!!.size)
        // A big file of something else.
        val film = File(context.cacheDir, "film.mp4").apply { java.io.RandomAccessFile(this, "rw").use { it.setLength(200L * 1024 * 1024) } }
        assertEquals(BackupProblem.NotABackup, (runCatching { BackupRepository(context, third).restoreFrom(Uri.fromFile(film)) }.exceptionOrNull() as BackupException).problem)
        listOf(db, other, third).forEach { it.close() }
    }

    @Test fun savedNamesAreCleaned() = off {
        val name = "dreamin_db"
        db(name).apply {
            favoriteDao().insert(FavoriteEntity("1", "T", "Dev Prakash, &, Baby", "")); favoriteDao().insert(FavoriteEntity("2", "T2", "Simon & Garfunkel", ""))
            playHistoryDao().insert(PlayHistoryEntity(songId = "1", title = "T", artist = "A, ,, B, &, C", artworkUrl = "")); close()
        }
        val app = AppDatabase.getInstance(context); val t = System.nanoTime()
        assertEquals(setOf("Dev Prakash, Baby", "Simon & Garfunkel"), app.favoriteDao().getAll().map { it.artist }.toSet())
        app.openHelper.readableDatabase.query("SELECT artist FROM play_history").use { it.moveToFirst(); assertEquals("A, B, C", it.getString(0)) }
        app.openHelper.writableDatabase.run { beginTransaction(); repeat(20_000) { execSQL("INSERT INTO play_history (songId,title,artist,artworkUrl,durationMs,playedAt) VALUES ('s$it','Some title $it','Some Artist, Another One','https://x',1,$it)") }; setTransactionSuccessful(); endTransaction()
            val from = System.nanoTime(); SavedArtists.CLEAN_UP_SQL.forEach(::execSQL); println("## clean-up of 20000 plays with nothing to do: ${(System.nanoTime() - from) / 1_000_000.0} ms") }
    }

    private fun home(update: String?, name: String = "Shyan", fontScale: Float = 1f, content: (@Composable () -> Unit)? = null) {
        checkNotNull(context); rule.mainClock.autoAdvance = false
        val songs = List(8) { Song("s$it", "Song $it", "Artist $it", "", 200_000) }
        rule.setContent { CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) { Box(Modifier.fillMaxSize().background(Color(0xFF3A2A66))) {
            content?.invoke() ?: HomeScreen(bottomPadding = 90.dp, trendingCharts = songs, recommendations = songs, recentlyPlayed = songs, topSongs = songs, currentSong = null, isSearchActive = false, searchQuery = "", searchResults = emptyList(), isLoadingChart = false,
                isLoadingMoreSearch = false, hasMoreSearchResults = false, recommendationSeedTitle = null, userName = name, playlists = emptyList(), recentSearches = emptyList(), lastSession = null, onSongClick = {}, onAddToQueue = {}, onSearchChange = {}, onClearSearch = {}, onRefresh = {}, updateVersion = update)
        } } }
        frames(80); Thread.sleep(200); frames(20)
    }
    @Test fun homeWithoutUpdate() { home(null); shot("h0_none"); rule.onNodeWithText("Update to", substring = true).assertDoesNotExist() }
    @Test fun homeWithUpdate() { home("1.6"); shot("h1_update"); rule.onNodeWithText("Update to 1.6").performClick(); val i = org.robolectric.Shadows.shadowOf(rule.activity).nextStartedActivity; assertEquals("https://github.com/Shy4n7/Dreamin/releases/latest", i.dataString) }
    @Test fun homeLongName() { home("1.10", "Shyan Paul Somebody With A Really Long Name"); shot("h2_long_name") }
    @Test fun homeLargeText() { home("1.6", fontScale = 1.8f); shot("h3_large_text") }
    private val done = mutableListOf<String>()
    private fun info(scale: Float) = home(null, fontScale = 1f) { CompositionLocalProvider(LocalBackupActions provides BackupActions({ done += "save" }, { done += "restore" })) { DreaminInfoSheet { done += "closed" } } }
    private fun dialogWindow() = org.robolectric.shadows.ShadowDialog.getLatestDialog().window!!
    @Test fun infoSheet() { info(1f); shot("i1_info", dialogWindow()); rule.onNodeWithText("Save to a file").performClick(); rule.onNodeWithText("Restore").performClick(); assertEquals(listOf("closed", "save", "closed", "restore"), done) }
    @org.robolectric.annotation.Config(fontScale = 1.8f) @Test fun infoSheetLargeText() { info(1.8f); shot("i2_info_large", dialogWindow()); repeat(3) { rule.onNode(hasScrollAction()).performTouchInput { swipeUp() }; frames(60) }; rule.onNodeWithText("Restore").assertIsDisplayed(); shot("i3_info_large_end", dialogWindow()) }
}
