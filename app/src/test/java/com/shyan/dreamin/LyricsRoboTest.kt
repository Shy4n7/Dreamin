package com.shyan.dreamin

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.ui.screens.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w432dp-h960dp-400dpi")
class LyricsRoboTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val words = listOf("The last bus left an hour ago", "I know your window by its light", "Bring the big umbrella", "Stay a while, let it rain", "I will walk you home again",
        "Slowly, by the river road", "Nobody is counting time", "The street lamps count for us and for everyone who is still awake tonight", "Your sleeve is wet, and mine", "Say the name of every shop", "Until we reach your gate",
        "மழை நிற்கும் வரை இங்கே இரு", "உன் ஜன்னல் வெளிச்சம் எனக்குத் தெரியும், நீ இன்னும் விழித்திருக்கிறாய்", "Oh", "கண்ணே", "Incomprehensibilities unaccountably overwhelming", "The last bus left an hour ago", "I know your window by its light")
    private val timed = words.mapIndexed { i, w -> LyricLine(10_000L + i * 7_000L, w) }
    private val progress = MutableStateFlow(PlaybackProgress(0L, 218_000L))
    private var lyrics by mutableStateOf<LyricsState>(LyricsState.Success(timed))
    private var playback by mutableStateOf<PlaybackState>(PlaybackState.Playing)
    private var song by mutableStateOf(Song(id = "a", title = "Thozhi", artist = "Govind Vasantha", duration = 218_000L))
    private var seeks = mutableListOf<Long>(); private var closes = 0; private var nexts = 0; private var plays = 0; private var retries = 0
    private val browsing = LyricsBrowsing()

    private fun start(fontScale: Float = 1f) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF07070A))) {
                    LyricsScreen(song, lyrics, browsing, progress, playback, Color(0xFF3D6F99), Color(0xFF2B4A66), { seeks += it; progress.value = PlaybackProgress(it, 218_000L) }, { plays++ }, { nexts++ }, { retries++ }, { closes++ })
                }
            }
        }
        frames(30)
    }
    private fun frames(n: Int) = repeat(n) { rule.mainClock.advanceTimeByFrame(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); if (it % 8 == 0) Thread.sleep(8) }
    private fun at(line: Int) { progress.value = PlaybackProgress(10_000L + line * 7_000L + 500L, 218_000L); frames(50) }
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
    private fun dragUp(dp: Float) {
        rule.onRoot().performTouchInput { down(Offset(width * .5f, height * .6f)) }
        repeat(10) { rule.onRoot().performTouchInput { moveBy(Offset(0f, -dp.dp.toPx() / 10), delayMillis = 16) }; frames(1) }
        repeat(4) { rule.onRoot().performTouchInput { moveBy(Offset.Zero, delayMillis = 40) }; frames(2) }
        rule.onRoot().performTouchInput { up() }; frames(20)
    }

    @Test fun lines() {
        start(); shot("a0_before_first"); for (i in listOf(0, 3, 7, 11, 12, 13, 14, 15, 17)) { at(i); shot("a%02d_line".format(i + 1)) }
        at(2); progress.value = PlaybackProgress(31_100L, 218_000L); for (i in 0..5) { frames(3); shot("b_change_$i") }
    }
    @Test fun scrollAndTap() {
        start(); at(3); assertFalse(browsing.isActive); dragUp(120f); assertTrue(browsing.isActive); shot("c_scrolled")
        rule.onNodeWithText("Say the name of every shop", substring = true).performClick(); frames(60)
        assertEquals(listOf(10_000L + 9 * 7_000L), seeks); assertFalse(browsing.isActive); shot("c_jumped")
        dragUp(100f); assertTrue(browsing.isActive); rule.mainClock.advanceTimeBy(5_000); frames(5); assertTrue(browsing.isActive); rule.mainClock.advanceTimeBy(2_500); frames(5); assertFalse(browsing.isActive)
        dragUp(100f); rule.onNodeWithText("Back to the song").performClick(); frames(40); assertFalse(browsing.isActive)
        rule.onNodeWithText("Until we reach your gate").performClick(); frames(40); assertEquals(10_000L + 10 * 7_000L, seeks.last())
        dragUp(-9999f); shot("c_top"); dragUp(9999f); shot("c_end")
    }
    @Test fun controls() {
        start(); at(3)
        rule.onNodeWithContentDescription("Pause").performClick(); assertEquals(1, plays)
        rule.onNodeWithContentDescription("Next").performClick(); assertEquals(1, nexts)
        rule.onNodeWithContentDescription("Close lyrics").performClick(); assertEquals(1, closes)
        rule.onNodeWithContentDescription("Back to the cover").performClick(); assertEquals(2, closes)
        rule.onAllNodesWithText("Thozhi")[0].performTouchInput { swipeDown(startY = 5f, endY = 90.dp.toPx()) }; assertEquals(3, closes)
        val pause = rule.onNodeWithContentDescription("Pause").fetchSemanticsNode().boundsInRoot
        rule.onRoot().performTouchInput { click(Offset(width * .5f, pause.center.y - 10.dp.toPx())) }; frames(5); println("## seek to ${seeks.last()}"); assertTrue(seeks.last() in 80_000L..140_000L)
        playback = PlaybackState.Paused; frames(5); rule.onNodeWithContentDescription("Play").assertExists(); playback = PlaybackState.Loading; frames(5); shot("d_loading_song"); playback = PlaybackState.Error("x"); frames(5); rule.onNodeWithContentDescription("Retry playback").assertExists()
    }
    @Test fun otherStates() {
        lyrics = LyricsState.Loading; start(); shot("e1_loading")
        lyrics = LyricsState.NotFound; frames(20); shot("e2_missing"); rule.onNodeWithText("Search again").performClick(); assertEquals(1, retries)
        song = song.copy(id = "b", title = "Tu Mil Jaaye (From \"KING\") Extended Sunset Version"); frames(20); shot("e3_missing_long")
        lyrics = LyricsState.Success(words.map { LyricLine(0L, it) }, isSynced = false); frames(20); shot("e4_untimed")
    }
    @Test fun aShorterSongFollows() {
        start(); at(16); lyrics = LyricsState.Success(timed.take(2)); song = song.copy(id = "short"); frames(1); progress.value = PlaybackProgress(0L, 100_000L); frames(30); shot("j_short_song")
        lyrics = LyricsState.Success(timed); frames(2); at(9); shot("j_long_again"); at(14); shot("j_five_on")
    }
    @Test fun largeText() { start(1.6f); at(3); shot("f1_large_text"); at(12); shot("f2_large_text_tamil") }
    @Test @org.robolectric.annotation.Config(qualifiers = "w320dp-h568dp-320dpi") fun smallPhone() { start(); at(3); shot("g1_small"); at(7); shot("g2_small_long"); dragUp(80f); shot("g3_small_scrolled") }
    @Test @org.robolectric.annotation.Config(qualifiers = "w800dp-h360dp-320dpi") fun sideways() { start(); at(3); shot("h_sideways") }
}
