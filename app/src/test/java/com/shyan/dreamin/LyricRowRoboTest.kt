package com.shyan.dreamin

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.ui.screens.SearchResults
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w432dp-h960dp-400dpi")
class LyricRowRoboTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private fun frames(n: Int) = repeat(n) { rule.mainClock.advanceTimeByFrame(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); if (it % 4 == 0) Thread.sleep(8) }
    private fun shot(name: String) {
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()); looper.idle()
        val view = rule.activity.window.decorView
        val all = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888); var result = -1
        android.view.PixelCopy.request(rule.activity.window, all, { result = it }, android.os.Handler(android.os.Looper.getMainLooper())); looper.idle()
        check(result == 0) { "no picture: $result" }
        val out = java.io.ByteArrayOutputStream(); Bitmap.createScaledBitmap(all, 540, 540 * all.height / all.width, true).compress(Bitmap.CompressFormat.JPEG, 88, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> println("SHOT $name %03d ".format(i) + part) }
    }
    private val songs = List(14) { Song("s$it", "Result number $it", "Artist $it", "", 200_000) }
    private val match = Song("m", "En Veetula", "Siddharth Vipin, Gaana Bala", "", 250_000, album = "Idharkuthaane Aasaipattai Balakumara")
    private var found by mutableStateOf<Song?>(null)
    private var list by mutableStateOf(songs)
    private var clicked: Song? = null
    private fun show() {
        rule.mainClock.autoAdvance = false
        rule.setContent { Box(Modifier.fillMaxSize().background(Color(0xFF0B0B10)).padding(16.dp)) {
            SearchResults(songs = list, lyricMatch = found, currentSong = null, onSongClick = { clicked = it }, onAddToQueue = {})
        } }
        frames(60)
    }
    @Test fun arrivesOnTop() {
        show(); shot("1_before"); found = match; frames(60); shot("2_after")
        rule.onNodeWithText("Matched by lyrics").assertIsDisplayed(); rule.onNodeWithText("En Veetula").assertIsDisplayed().performClick(); assertEquals("m", clicked?.id)
        found = null; frames(40); rule.onNodeWithText("Matched by lyrics").assertDoesNotExist(); rule.onNodeWithText("Result number 0").assertIsDisplayed()
    }
    @Test fun leavesAScrolledListAlone() {
        show(); rule.onNode(hasScrollToIndexAction()).performScrollToIndex(6); frames(30)
        found = match; frames(60); rule.onNodeWithText("Result number 6").assertIsDisplayed(); rule.onNodeWithText("Matched by lyrics").assertDoesNotExist()
    }
    @Test fun aloneAndNotTwice() {
        list = emptyList(); show(); rule.onNodeWithText("No results found").assertIsDisplayed()
        found = match; frames(60); rule.onNodeWithText("No results found").assertDoesNotExist(); rule.onNodeWithText("En Veetula").assertIsDisplayed()
        list = listOf(songs[0], match, songs[1]); frames(60); rule.onAllNodesWithText("En Veetula").assertCountEquals(1); shot("3_not_twice")
    }
}
