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
class SearchRoboTest {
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
    private fun song(i: Int) = titles[i % titles.size].let { Song(id = "s$i", title = if (i < titles.size) it.first else "${it.first} ${i / titles.size + 1}", artist = it.second, artworkUrl = covers[i % titles.size], duration = 230_000L) }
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


    private var list by mutableStateOf<LibraryList?>(null)
    private var top by mutableStateOf(true)
    private var state by mutableStateOf(PlayerUiState())
    private val clicked = mutableListOf<String>(); private val played = mutableListOf<String>()
    private fun start(favourites: Int, downloads: Int, fontScale: Float = 1f) {
        checkNotNull(context); rule.mainClock.autoAdvance = false
        state = PlayerUiState(currentSong = song(3), dominantColor = 0xFF2F7BD0.toInt(), favorites = List(favourites, ::song), downloadedSongs = List(downloads) { song(it + 3) })
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF07070A))) {
                    LibraryScreen(bottomPadding = 90.dp, openList = list, onOpenList = { list = it }, isOnTop = top, onPlaySongs = { songs, shuffled -> played += "${songs.size} $shuffled ${songs.first().id}" },
                        state = state, onSongClickInList = { s, all -> clicked += "${s.id} of ${all.size}" })
                }
            }
        }
        frames(100); Thread.sleep(300); frames(40)
    }
    private fun back() { rule.activity.onBackPressedDispatcher.onBackPressed(); frames(20) }
    private fun field(hint: String) = rule.onNode(hasSetTextAction() and hasContentDescription(hint))

    @Test fun favourites() {
        start(40, 3); rule.onNodeWithText("All 40").performClick(); frames(80); shot("a1_favourites")
        field("Search favourites").performClick(); frames(10); field("Search favourites").performTextInput("anirudh"); frames(30); shot("a2_found")
        val hits = state.favorites.count { "Anirudh" in it.artist }
        rule.onNodeWithText("Found $hits of 40 songs").assertExists()
        rule.onNodeWithContentDescription("Play these songs").performClick(); rule.onNodeWithContentDescription("Shuffle these songs").performClick(); frames(10)
        assertEquals(listOf("$hits false s0", "$hits true s0"), played.map { it.take(it.lastIndexOf(' ')) + " s0" })
        field("Search favourites").assertIsNotFocused()
        rule.onAllNodesWithText("Selfie Pulla").onFirst().performClick(); assertEquals("s3 of 40", clicked.single())
        field("Search favourites").performTextInput(" zzz"); frames(30); shot("a3_nothing"); rule.onNodeWithText("No song found").assertExists(); rule.onNodeWithContentDescription("Play these songs").assertIsNotEnabled()
        top = false; frames(20); back(); assertEquals("not ours while covered", LibraryList.Favourites, list)
    }
    @Test fun backAndScroll() {
        start(40, 3); list = LibraryList.Favourites; frames(80)
        repeat(3) { rule.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }; frames(60) }; shot("b1_scrolled")
        field("Search favourites").assertIsDisplayed()
        field("Search favourites").performTextInput("magale"); frames(40); shot("b2_found_from_below")
        rule.onAllNodesWithText("Magale").onFirst().assertIsDisplayed()
        rule.onNodeWithContentDescription("Clear search").performClick(); frames(30); field("Search favourites").performTextInput("oh"); frames(20)
        back(); assertEquals(LibraryList.Favourites, list); rule.onNodeWithText("40 songs").assertExists(); shot("b3_after_back")
    }
    @Test fun downloads() {
        start(1, 3); shot("c1_library"); rule.onNodeWithText("All 3").performClick(); frames(80); shot("c2_downloads")
        rule.onNodeWithContentDescription("Shuffle these songs").performClick(); assertTrue(played.single().startsWith("3 true"))
        state = state.copy(downloadedSongs = emptyList()); frames(40); shot("c3_none"); rule.onNodeWithContentDescription("Play these songs").assertDoesNotExist()
    }
    @Test fun largeText() { start(40, 9, 1.8f); list = LibraryList.Downloads; frames(80); field("Search downloads").performTextInput("vellichudare mahendran"); frames(30); shot("d1_large") }
}
