package com.shyan.dreamin

import android.content.Intent
import android.graphics.Rect
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.shyan.dreamin.data.local.AppDatabase
import com.shyan.dreamin.data.local.UserPreferencesDataStore
import com.shyan.dreamin.data.local.entity.DownloadedSongEntity
import com.shyan.dreamin.data.local.entity.FavoriteEntity
import com.shyan.dreamin.data.local.entity.PlayHistoryEntity
import com.shyan.dreamin.data.local.entity.PlaylistEntity
import com.shyan.dreamin.data.local.entity.PlaylistSongEntity
import com.shyan.dreamin.data.local.entity.RecognizedSongEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Uses the menu of every row and card the way a finger does, and checks what ends up in the database. */
@RunWith(AndroidJUnit4::class)
class ItemMenuTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val device = UiDevice.getInstance(instrumentation)
    private val db = AppDatabase.getInstance(context)
    private var gym = 0L
    private var chill = 0L

    @Before
    fun startWithKnownData() {
        Configurator.getInstance().waitForIdleTimeout = 500
        runBlocking {
            // The glass light is not part of this test, and software graphics can't always take it.
            UserPreferencesDataStore(context).apply { saveUserName("Test"); saveLightBackground(false) }
            db.clearAllTables()
            chill = db.playlistDao().insertPlaylist(PlaylistEntity(name = "Chill", createdAt = 1))
            gym = db.playlistDao().insertPlaylist(PlaylistEntity(name = "Gym", createdAt = 2))
            db.playlistDao().insertSongs(listOf("Gamma", "Delta").mapIndexed { i, name ->
                PlaylistSongEntity(playlistId = gym, songId = "id-$name", title = "$name Song", artist = "Artist $name", artworkUrl = "", position = i)
            })
            listOf("Beta", "Alpha").forEachIndexed { i, name ->
                db.playHistoryDao().insert(PlayHistoryEntity(songId = "id-$name", title = "$name Song", artist = "Artist $name", artworkUrl = "", playedAt = 1000L + i))
            }
            db.favoriteDao().insert(FavoriteEntity("id-Fav", "Loved Song", "Artist Fav", ""))
            val file = java.io.File(context.filesDir, "test-download.m4a").apply { writeBytes(ByteArray(4096)) }
            db.downloadDao().insertDownload(DownloadedSongEntity(songId = "id-Down", title = "Saved Song", artist = "Artist Down", artworkUrl = "", duration = 200_000L, localFilePath = file.path))
            db.recognizedSongDao().insert(RecognizedSongEntity(title = "Heard Song", artist = "Artist Heard", songId = "id-Heard"))
        }
        context.startActivity(Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        see(By.text("DREAMIN"))
        see(By.text("Gym"))
    }

    private fun see(what: BySelector, timeoutMs: Long = 15_000): UiObject2 {
        var found = device.wait(Until.findObject(what), timeoutMs)
        if (found == null && device.hasObject(By.textEndsWith("isn't responding"))) {
            // A slow emulator puts the launcher's own warning over the app.
            device.findObject(By.text("Wait"))?.click()
            found = device.wait(Until.findObject(what), timeoutMs)
        }
        if (found == null) shot("missing")
        assertNotNull("should be on screen: $what", found)
        return found
    }

    private fun tapText(text: String) = see(By.text(text)).click()

    private fun tapDesc(description: String) = see(By.desc(description)).click()

    /** The three dots that belong to the row or card showing [title]: at its height and closest to it. */
    private fun dotsOf(title: String): UiObject2 {
        val anchor = see(By.text(title)).visibleBounds
        fun distance(r: Rect) = kotlin.math.abs(r.centerY() - anchor.centerY()) * 4 + kotlin.math.abs(r.centerX() - anchor.right)
        return device.findObjects(By.desc("More options")).minByOrNull { distance(it.visibleBounds) }
            ?: throw AssertionError("no dots for $title")
    }

    private fun options(vararg labels: String) = labels.forEach { see(By.text(it), 5_000) }

    private fun songIds(playlist: Long) = runBlocking { db.playlistDao().getSongs(playlist).map { it.songId } }

    /** Says whether the song itself went missing or only its message was not seen. */
    private fun waitForSongs(playlist: Long, count: Int) {
        val end = System.currentTimeMillis() + 10_000
        while (songIds(playlist).size != count && System.currentTimeMillis() < end) Thread.sleep(100)
        assertEquals("songs in the playlist", count, songIds(playlist).size)
    }

    private fun shot(name: String) {
        Thread.sleep(700)
        val full = instrumentation.uiAutomation.takeScreenshot() ?: return
        val soft = full.copy(android.graphics.Bitmap.Config.ARGB_8888, false)
        val small = android.graphics.Bitmap.createScaledBitmap(soft, 360, 360 * soft.height / soft.width, true)
        val bytes = java.io.ByteArrayOutputStream().also { small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 78, it) }.toByteArray()
        android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP).chunked(3000)
            .forEachIndexed { i, part -> android.util.Log.i("SHOT", "$name %03d $part".format(i)); Thread.sleep(15) }
    }

    @Test
    fun aHomeCardAddsItsSongAndSaysWhenItIsAlreadyThere() {
        shot("home")
        dotsOf("Beta Song").click()
        options("Add to playlist", "Play next", "Add to queue", "Add to favourites", "Download", "Go to album", "Go to artist")
        shot("home-song-menu")
        tapDesc("Add to Gym")
        see(By.text("Added to Gym"))
        assertEquals(listOf("id-Gamma", "id-Delta", "id-Beta"), songIds(gym))

        see(By.text("Beta Song")).longClick()
        tapDesc("Already in Gym")
        see(By.text("Already in Gym"))
        assertEquals(3, songIds(gym).size)

        dotsOf("Alpha Song").click()
        tapText("Add to favourites")
        see(By.text("Added to favourites"))
        dotsOf("Alpha Song").click()
        see(By.text("Remove from favourites"))
        device.pressBack()
    }

    @Test
    fun aNewPlaylistCanBeMadeFromAnySong() {
        dotsOf("Alpha Song").click()
        tapText("Add to playlist")
        see(By.text("2 songs"))
        shot("picker")
        tapText("New playlist")
        val name = see(By.clazz("android.widget.EditText"))
        assertFalse("importing has no place here", device.hasObject(By.text("Spotify import")))
        name.text = "Road trip"
        shot("new-playlist")
        tapText("Create")
        see(By.text("Added to Road trip"))
        val made = runBlocking { db.playlistDao().observePlaylists().first() }.single { it.name == "Road trip" }
        assertEquals(listOf("id-Alpha"), songIds(made.id))
        // The playlist used last is offered first.
        dotsOf("Beta Song").click()
        val trip = see(By.desc("Add to Road trip")).visibleBounds
        assertTrue(trip.left < see(By.desc("Add to Gym")).visibleBounds.left)
        device.pressBack()
    }

    @Test
    fun aPlaylistPillOffersWhatAPlaylistNeeds() {
        dotsOf("Gym").click()
        options("Play", "Shuffle", "Add to queue", "Add to another playlist", "Download", "Rename", "Delete playlist")
        shot("playlist-menu")
        tapText("Add to another playlist")
        see(By.text("Add to playlist"))
        tapText("Chill")
        see(By.text("Added 2 songs to Chill"))
        assertEquals(songIds(gym), songIds(chill))

        see(By.text("Gym")).longClick()
        tapText("Add to queue")
        see(By.text("Added 2 songs to queue"))

        dotsOf("Gym").click()
        tapText("Rename")
        see(By.clazz("android.widget.EditText")).text = "Gym 2"
        tapText("Save")
        see(By.text("Gym 2"))

        dotsOf("Gym 2").click()
        tapText("Delete playlist")
        see(By.text("Delete Gym 2?"))
        shot("delete-playlist")
        tapText("Cancel")
        assertEquals(2, songIds(gym).size)
        dotsOf("Gym 2").click()
        tapText("Delete playlist")
        tapText("Delete")
        assertTrue(device.wait(Until.gone(By.text("Gym 2")), 5_000))
        assertEquals(0, songIds(gym).size)
    }

    @Test
    fun libraryRowsAndCards() {
        tapDesc("Library")
        see(By.text("2 playlists"))
        dotsOf("Gym").click()
        options("Shuffle", "Rename", "Delete playlist")
        device.pressBack()

        tapText("Favourites")
        dotsOf("Loved Song").click()
        shot("favourites-menu")
        tapText("Remove from favourites")
        assertTrue(device.wait(Until.gone(By.text("Loved Song")), 5_000))

        tapText("Downloads")
        dotsOf("Saved Song").click()
        see(By.text("Delete download"))
        tapDesc("Add to Gym")
        see(By.text("Added to Gym"))
        assertTrue("id-Down" in songIds(gym))
        dotsOf("Saved Song").click()
        tapText("Delete download")
        assertTrue(device.wait(Until.gone(By.text("Saved Song")), 5_000))
        assertFalse(runBlocking { db.downloadDao().isDownloaded("id-Down") })
    }

    @Test
    fun songsInAPlaylistCanGoToAnother() {
        tapText("Gym")
        see(By.text("Gamma Song"))
        dotsOf("Gamma Song").click()
        options("Add to playlist", "Play next", "Change poster", "Remove from playlist")
        shot("playlist-song-menu")
        tapDesc("Add to Chill")
        see(By.text("Added to Chill"))
        assertEquals(listOf("id-Gamma"), songIds(chill))

        see(By.text("Gamma Song")).longClick()
        tapText("Delta Song")
        see(By.text("2 selected"))
        shot("selection")
        tapDesc("Add selected to playlist")
        tapText("Chill")
        see(By.text("Added 1 song to Chill, 1 was already there"))
        assertEquals(listOf("id-Gamma", "id-Delta"), songIds(chill))

        dotsOf("Gamma Song").click()
        tapText("Remove from playlist")
        assertTrue(device.wait(Until.gone(By.text("Gamma Song")), 5_000))
        assertEquals(listOf("id-Delta"), songIds(gym))
    }

    @Test
    fun theMiniPlayerAndTheQueueHaveTheMenuToo() {
        tapText("Alpha Song")
        see(By.desc("More options"))
        Thread.sleep(1_500)
        device.pressBack()
        see(By.desc("Skip to next track"))
        val title = device.findObjects(By.text("Alpha Song")).maxByOrNull { it.visibleBounds.centerY() }!!
        title.longClick()
        see(By.text("Go to artist"))
        assertFalse("it already plays", device.hasObject(By.text("Play next")))
        shot("mini-player-menu")
        tapDesc("Add to Chill")
        see(By.text("Added to Chill"))
        assertEquals(listOf("id-Alpha"), songIds(chill))

        device.findObjects(By.text("Alpha Song")).maxByOrNull { it.visibleBounds.centerY() }!!.click()
        Thread.sleep(1_500)
        device.findObject(By.desc("Queue"))?.click() ?: device.swipe(device.displayWidth / 2, device.displayHeight - 60, device.displayWidth / 2, device.displayHeight / 4, 20)
        see(By.text("Next up"))
        dotsOf("Beta Song").click()
        see(By.text("Remove from queue"))
        shot("queue-menu")
        tapDesc("Add to Chill")
        see(By.text("Added to Chill"))
        assertEquals(listOf("id-Alpha", "id-Beta"), songIds(chill))
        dotsOf("Beta Song").click()
        tapText("Remove from queue")
        assertTrue(device.wait(Until.gone(By.text("Beta Song")), 5_000))
    }

    @Test
    fun recognizedSongs() {
        tapDesc("Recognize music")
        tapDesc("Recognition history")
        dotsOf("Heard Song").click()
        see(By.text("Go to artist"))
        tapDesc("Add to Gym")
        see(By.text("Added to Gym"))
        assertTrue("id-Heard" in songIds(gym))
    }

    private fun watchMessage(text: String) {
        val start = System.currentTimeMillis()
        for (i in 0..7) {
            val at = System.currentTimeMillis() - start
            val b = instrumentation.uiAutomation.takeScreenshot()
            val t2 = System.currentTimeMillis() - start
            val has = device.hasObject(By.text(text))
            android.util.Log.i("SHOT", "WATCH $i shot at $at took ${t2 - at} found=$has at ${System.currentTimeMillis() - start} in=${songIds(chill)}")
            if (b != null) {
                val small = android.graphics.Bitmap.createScaledBitmap(b.copy(android.graphics.Bitmap.Config.ARGB_8888, false), 270, 600, true)
                val o = java.io.ByteArrayOutputStream().also { small.compress(android.graphics.Bitmap.CompressFormat.JPEG, 60, it) }.toByteArray()
                kept += "w$i" to o
            }
            Thread.sleep(150)
        }
        kept.forEach { (n, o) -> android.util.Base64.encodeToString(o, android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { k, part -> android.util.Log.i("SHOT", "$n %03d $part".format(k)); Thread.sleep(10) } }
    }
    private val kept = mutableListOf<Pair<String, ByteArray>>()

    @Test
    fun messageAfterRowPicker() {
        see(By.clazz("android.widget.EditText")).click()
        see(By.clazz("android.widget.EditText")).text = "Leo"
        assumeTrue("no catalog", device.wait(Until.hasObject(By.text("Movie albums")), 40_000) == true)
        device.pressBack().let { Thread.sleep(1_000) }
        see(By.desc("Add to playlist")).click()
        see(By.text("New playlist"))
        Thread.sleep(1500)
        tapText("Chill")
        watchMessage("Added to Chill")
    }

    @Test
    fun messageAfterChip() {
        dotsOf("Beta Song").click()
        val chip = see(By.desc("Add to Chill"))
        Thread.sleep(1500)
        chip.click()
        watchMessage("Added to Chill")
    }

    /** Needs the music catalog, so it is skipped where that can't be reached. */
    @Test
    fun searchAlbumsAndArtists() {
        see(By.clazz("android.widget.EditText")).click()
        see(By.clazz("android.widget.EditText")).text = "Leo"
        assumeTrue("no catalog", device.wait(Until.hasObject(By.text("Movie albums")), 40_000) == true)
        device.pressBack().let { Thread.sleep(1_000) }
        shot("search")
        val rowIcon = see(By.desc("Add to playlist"))
        rowIcon.click()
        see(By.text("New playlist"))
        shot("picker-from-row")
        tapText("Chill")
        waitForSongs(chill, 1)
        see(By.text("Added to Chill"))

        val rowDots = device.findObjects(By.desc("More options")).filter { it.visibleBounds.centerX() > device.displayWidth * 4 / 5 }
            .maxByOrNull { it.visibleBounds.centerY() }!!
        rowDots.click()
        tapText("Play next")
        see(By.text("Will play next"))

        device.findObjects(By.desc("More options")).minByOrNull { it.visibleBounds.centerY() }!!.click()
        options("Play", "Shuffle", "Add to playlist", "Add to queue", "Download")
        shot("album-menu")
        tapText("Add to playlist")
        tapText("Gym")
        see(By.textStartsWith("Added "), 30_000)
        assertTrue("an album has several songs", songIds(gym).size > 3)

        see(By.desc("Add to playlist"))
        device.findObjects(By.desc("More options")).filter { it.visibleBounds.centerX() > device.displayWidth * 4 / 5 }
            .maxByOrNull { it.visibleBounds.centerY() }!!.click()
        tapText("Go to album")
        see(By.desc("Album options"), 30_000)
        see(By.desc("More options"), 30_000).click()
        options("Add to playlist", "Add to favourites", "Go to artist")
        assertFalse("already on this album", device.hasObject(By.text("Go to album")))
        shot("album-song-menu")
        tapDesc("Add to Chill")
        see(By.text("Added to Chill"))
        shot("album-message")
        see(By.desc("More options")).click()
        tapText("Go to artist")
        see(By.text("Popular releases"), 30_000)
        see(By.desc("More options"), 30_000).click()
        see(By.text("Go to album"))
        shot("artist-song-menu")
        tapText("Go to album")
        see(By.desc("Album options"), 30_000)
        shot("album-from-artist")
    }
}
