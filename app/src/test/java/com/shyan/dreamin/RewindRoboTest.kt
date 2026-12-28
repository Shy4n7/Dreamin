package com.shyan.dreamin

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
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
import com.shyan.dreamin.data.local.entity.PlayHistoryEntity
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.data.rewind.*
import com.shyan.dreamin.ui.screens.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w432dp-h960dp-400dpi")
class RewindRoboTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val context: Context by lazy { rule.activity.applicationContext }
    private val titles = listOf("Enna Solla" to "Anirudh Ravichander", "Oh Oh" to "Anirudh Ravichander, Dhanush", "Magale" to "Sai Abhyankkar, Harini", "Selfie Pulla" to "Vijay, Anirudh Ravichander", "Jodi Nilave" to "Dhanush, Shweta Mohan",
        "Tak Bak" to "Anirudh Ravichander", "Thozhi" to "Govind Vasantha", "Nee Aaro" to "BK Harinarayanan", "Vellichadare" to "Sushin Shyam", "Amar" to "Hesham Abdul Wahab", "Unakke Nizhalaanen" to "Sushin Shyam, Vijaynarain", "Tu Mil Jaaye (From \"KING\") Extended Sunset Version" to "Shreya Ghoshal")
    private val hues = listOf(0xFF605A9E, 0xFF6E9FC9, 0xFFE09512, 0xFFA8BC20, 0xFF3E9A8E, 0xFFC84B77, 0xFFD6B78A, 0xFF8428D4, 0xFF4F8049, 0xFF2E75B6, 0xFFA82020, 0xFF909098)

    private fun cover(i: Int): String {
        val b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(hues[i % hues.size].toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FFFFFF }; c.drawCircle(90f + 12 * i, 120f, 70f, p); p.color = 0x99000000.toInt(); c.drawRect(0f, 230f, 300f, 300f, p)
        val f = java.io.File(context.cacheDir, "cover$i.png"); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; return "file://${f.path}"
    }
    private val covers by lazy { titles.indices.map(::cover) }
    private fun song(i: Int) = titles[i % titles.size].let { Song(id = "s${i % titles.size}", title = it.first, artist = it.second, artworkUrl = covers[i % titles.size], duration = 230_000L) }
    private fun ms(date: LocalDate, h: Int, m: Int) = date.atTime(LocalTime.of(h, m)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun frames(n: Int) = repeat(n) { rule.mainClock.advanceTimeByFrame(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); if (it % 4 == 0) Thread.sleep(8) }
    private fun shot(name: String) {
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()); looper.idle()
        val view = rule.activity.window.decorView
        val all = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        var result = -1
        android.view.PixelCopy.request(rule.activity.window, all, { result = it }, android.os.Handler(android.os.Looper.getMainLooper())); looper.idle()
        check(result == 0) { "no picture: $result" }
        val out = java.io.ByteArrayOutputStream(); Bitmap.createScaledBitmap(all, 540, 540 * all.height / all.width, true).compress(Bitmap.CompressFormat.JPEG, 90, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> println("SHOT $name %03d ".format(i) + part) }
    }

    private val main by lazy { Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).build() }
    private val extra by lazy { Room.inMemoryDatabaseBuilder(context, PlayDetailsDatabase::class.java).build() }

    /** Old rows as v1.5 writes them, only with an end time, and new ones through the recorder's own way in. */
    private fun fill(nights: Int = 9) = runBlocking {
        val today = LocalDate.now().let { if (LocalTime.now().hour < 5) it.minusDays(1) else it }
        val log = PlayHistoryRepository(main.playHistoryDao(), extra.dao())
        val counts = listOf(13, 22, 5, 10, 15, 4, 1, 60, 30)
        for (n in nights downTo 1) {
            val date = today.minusDays(n.toLong()); var t = ms(date, 21, 5 + n)
            repeat(counts[n - 1]) { k ->
                if (n == 2 && k == 5) t += 35 * 60_000L
                val s = song(if (n == 2 && k in listOf(2, 4, 9)) 2 else k * 7 + n)
                if (n >= 4) main.playHistoryDao().insert(PlayHistoryEntity(songId = s.id, title = s.title, artist = s.artist, artworkUrl = s.artworkUrl, durationMs = s.duration, playedAt = t + 230_000L)) else log.add(s, t, 230_000L)
                t += 231_000L
            }
        }
    }

    private var list by mutableStateOf<LibraryList?>(null)
    private var night by mutableStateOf<LocalDate?>(null)
    private val clicked = mutableListOf<String>(); private val played = mutableListOf<Pair<Int, Boolean>>()
    private fun start(fontScale: Float = 1f) {
        checkNotNull(context); val repo = RewindRepository(main.playHistoryDao(), extra.dao())
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val nights by repo.nights.collectAsState(null); val colors by repo.coverColors.collectAsState(emptyMap())
            val scope = rememberCoroutineScope()
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF07070A))) {
                    LibraryScreen(bottomPadding = 90.dp, openList = list, onOpenList = { list = it }, rewind = RewindState(nights, colors) { urls -> scope.launch(kotlinx.coroutines.Dispatchers.IO) { repo.findColors(context, urls) } },
                        openNight = night, onOpenNight = { night = it }, onPlaySongs = { songs, shuffled -> played += songs.size to shuffled },
                        state = PlayerUiState(currentSong = song(10), dominantColor = 0xFFA82020.toInt()), onSongClickInList = { s, all -> clicked += "${s.id} of ${all.size}" })
                }
            }
        }
        frames(120); Thread.sleep(400); frames(60)
    }

    @Test fun nightsOnLibrary() {
        fill(); start(); shot("r1_library")
        rule.onNodeWithText("All nights").performClick(); frames(80); assertEquals(LibraryList.Rewind, list); shot("r2_nights")
        rule.onNodeWithText("22 songs, until", substring = true).performClick(); frames(80); assertNotNull(night); shot("r3_night")
        rule.onNodeWithText("Play").performClick(); rule.onNodeWithContentDescription("Shuffle this night").performClick(); assertEquals(listOf(12 to false, 12 to true), played)
        rule.onAllNodesWithText("Magale").onFirst().performClick(); assertEquals("s2 of 12", clicked.single())
        rule.onNode(hasScrollAction()).performTouchInput { swipeUp() }; frames(60); shot("r4_night_scrolled")
        night = null; frames(60); rule.onNode(hasScrollAction()).performTouchInput { swipeUp() }; frames(80); shot("r5_nights_end")
        list = null; frames(60); rule.onNodeWithText("Last night").performClick(); frames(60); shot("r6_last_night")
    }
    @Test fun nothingYet() { start(); shot("r7_empty"); list = LibraryList.Rewind; frames(60); shot("r8_empty_nights") }
    @Test fun largeText() { fill(); start(1.6f); shot("r9_large_library"); list = LibraryList.Rewind; frames(60); shot("r10_large_nights"); night = LocalDate.now().let { if (LocalTime.now().hour < 5) it.minusDays(1) else it }.minusDays(2); frames(60); shot("r11_large_night") }
    @Test fun longNight() { fill(); list = LibraryList.Rewind; start(); night = LocalDate.now().let { if (LocalTime.now().hour < 5) it.minusDays(1) else it }.minusDays(8); frames(60); shot("r12_sixty") }

    /** A database as the app of today leaves it on the phone, opened again by this version. */
    @Test fun nothingIsLost() = runBlocking<Unit> {
        val name = "dreamin_db"
        fun open() = AppDatabase.getInstance(context)
        val dao = open().playHistoryDao()
        repeat(5) { dao.insert(PlayHistoryEntity(songId = "old$it", title = "Old $it", artist = "x", artworkUrl = "", durationMs = 200_000L, playedAt = 1_000_000L * (it + 1))) }
        val playlist = PlaylistRepository(open().playlistDao()).createPlaylist("Blue Pill")
        assertTrue(playlist > 0)
        assertEquals(8, open().openHelper.readableDatabase.version)
        val log = PlayHistoryRepository(dao, PlayDetailsDatabase.getInstance(context).dao())
        val id = log.add(song(1), 9_000_000L, 60_000L); log.goesOn(id, 9_000_000L, 90_000L)
        assertEquals(6, dao.getAll().first().size); assertEquals(90_000L, PlayDetailsDatabase.getInstance(context).dao().details().first().single().heardMs)
        assertTrue(context.getDatabasePath(name).exists()); assertEquals(1, open().playlistDao().let { PlaylistRepository(it).observePlaylists().first().size })
        println("## schema " + java.io.File("schemas").walk().filter { it.isFile }.joinToString { it.path })
    }
}
