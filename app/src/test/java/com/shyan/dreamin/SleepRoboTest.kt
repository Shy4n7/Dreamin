package com.shyan.dreamin

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.ui.screens.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w432dp-h960dp-400dpi")
class SleepRoboTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val min = 60_000L
    private val evening = java.util.Calendar.getInstance().apply { set(2026, 11, 28, 23, 35, 0); set(java.util.Calendar.MILLISECOND, 0) }.timeInMillis
    private var now = evening
    private val progress = MutableStateFlow(PlaybackProgress(140_000L, 218_000L))
    private var timer by mutableStateOf(SleepTimer(null, null, false, null))
    private var playback by mutableStateOf<PlaybackState>(PlaybackState.Playing)
    private var light by mutableFloatStateOf(1f)
    private var isOpen by mutableStateOf(true)
    private val set = mutableListOf<Int>(); private var ends = 0; private var offs = 0; private var plays = 0; private var closes = 0
    private val song = Song(id = "a", title = "Thozhi", artist = "Govind Vasantha", duration = 218_000L)

    private fun start(fontScale: Float = 1f) {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF07070A))) {
                    Box(Modifier.fillMaxSize().graphicsLayer { alpha = light }.background(Brush.radialGradient(listOf(Color(0xFF6E5AC8), Color(0xFF2B3A76), Color(0xFF0A0A14)))))
                    if (isOpen) SleepScreen(song, timer, playback, progress, Color(0xFF6E5AC8), Color(0xFF3D4FA0), { set += it; val old = timer.startMs?.takeIf { _ -> timer.endMs != null }; timer = SleepTimer(old ?: now, now + it * min, false, null) },
                        { ends++; timer = SleepTimer(null, null, true, null) }, { offs++; timer = SleepTimer(null, null, false, null) }, { plays++ }, { closes++ }, { light = it }, clock = { now })
                }
            }
        }
        frames(120)
    }
    private fun frames(n: Int) = repeat(n) { rule.mainClock.advanceTimeByFrame(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); if (it % 8 == 0) Thread.sleep(6) }
    private fun pass(ms: Long) { now += ms; rule.mainClock.advanceTimeBy(1_100); frames(100) }
    private fun rest() { rule.mainClock.advanceTimeBy(21_000); frames(110) }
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
    private fun holding(v: android.view.View): Boolean {
        if (v.keepScreenOn) return true
        val group = v as? android.view.ViewGroup ?: return false
        for (i in 0 until group.childCount) { if (holding(group.getChildAt(i))) return true }
        return false
    }
    private fun holds(): Boolean = holding(rule.activity.window.decorView)

    @Test fun aNight() {
        start(); shot("s01_not_set"); assertFalse("no timer, no hold", holds())
        rule.onNodeWithContentDescription("Five minutes more").performClick(); frames(5); rule.onNodeWithText("50 min").assertExists()
        rule.onNodeWithContentDescription("Five minutes less").performClick(); frames(5); assertTrue(set.isEmpty())
        rule.onNodeWithText("Start").performClick(); frames(100); assertEquals(listOf(45), set); assertTrue(holds()); shot("s02_just_started")
        pass(3 * min); rule.onNodeWithText("42 min").assertExists()
        rule.onNodeWithContentDescription("Five minutes more").performClick(); frames(20); assertEquals(45, set.last())
        rest(); shot("s03_resting"); rule.onNodeWithText("45 min left").assertExists(); rule.onNodeWithContentDescription("Pause").assertDoesNotExist()
        pass(22 * min); shot("s04_halfway_resting")
        rule.onRoot().performTouchInput { click(Offset(width * .85f, height * .92f)) }; frames(60); assertEquals("first touch only wakes", 0, plays); shot("s05_halfway_awake")
        rule.onNodeWithContentDescription("Pause").performClick(); frames(5); assertEquals(1, plays)
        pass(21 * min); rest(); shot("s06_nearly")
        now += 3 * min; playback = PlaybackState.Paused; timer = SleepTimer(null, null, false, now); frames(140); shot("s07_stopped"); assertTrue(holds()); assertEquals(0f, light, .001f)
        rule.onRoot().performTouchInput { click(Offset(width * .5f, height * .5f)) }; frames(60); shot("s08_stopped_awake"); rule.onNodeWithText("Start").assertExists()
        rest(); now += 5 * min; rule.mainClock.advanceTimeBy(61_000); frames(20); assertFalse("let go after five minutes", holds()); shot("s09_let_go")
    }
    @Test fun endOfSongAndOff() {
        start(); rule.onNodeWithText("End of song").performClick(); frames(110); assertEquals(1, ends); assertTrue(holds()); shot("s10_end_of_song")
        rule.onNodeWithText("End of song").performClick(); frames(60); assertEquals(1, offs); assertFalse(holds())
        rule.onNodeWithText("Start").performClick(); frames(60); assertTrue(holds()); rule.onNodeWithText("Timer off").performClick(); frames(60); assertFalse(holds()); assertEquals(2, offs)
        rule.onNodeWithText("Start").performClick(); frames(60); assertTrue(holds()); isOpen = false; frames(10); assertFalse("closed", holds())
    }
    @Test fun holdingAStep() {
        start(); val more = rule.onNodeWithContentDescription("Five minutes more")
        more.performTouchInput { down(center) }; rule.mainClock.advanceTimeBy(3_000); more.performTouchInput { up() }; frames(10); rule.onNodeWithText("100 min").assertExists()
        rule.onNodeWithText("Start").performClick(); frames(60); assertEquals(listOf(100), set); shot("s11_hundred")
    }
    @Test fun holdingDownToTheEnd() {
        start(); rule.onNodeWithText("Start").performClick(); frames(30); val less = rule.onNodeWithContentDescription("Five minutes less")
        less.performTouchInput { down(center) }; rule.mainClock.advanceTimeBy(4_000); frames(5); less.performTouchInput { up() }; frames(10)
        assertEquals(5, set.last()); val count = set.size; now += 90_000L; rule.mainClock.advanceTimeBy(5_000); frames(20)
        assertEquals("the button lets go at the end", count, set.size); rule.onNodeWithText("4 min").assertExists()
    }
    @Test fun pausedByHand() {
        start(); rule.onNodeWithText("Start").performClick(); frames(30); playback = PlaybackState.Paused; frames(30); assertTrue(holds()); pass(6 * min); assertFalse("paused for long", holds())
    }
    @Test fun largeText() { start(1.6f); rule.onNodeWithText("Start").performClick(); frames(110); shot("s12_large_text") }
    @Test @org.robolectric.annotation.Config(qualifiers = "w320dp-h568dp-320dpi") fun smallPhone() { start(); rule.onNodeWithText("Start").performClick(); frames(110); shot("s13_small") }
    @Test @org.robolectric.annotation.Config(qualifiers = "w800dp-h360dp-320dpi") fun sideways() { start(); rule.onNodeWithText("Start").performClick(); frames(110); shot("s14_sideways") }
}
