package com.shyan.dreamin

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.data.queue.SkipDirection
import com.shyan.dreamin.data.queue.SkipEvent
import com.shyan.dreamin.ui.screens.*
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w432dp-h360dp-400dpi")
class BottomBarRoboTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val colours = intArrayOf(0xFFB03A48.toInt(), 0xFF3CAA46.toInt(), 0xFF2B59C3.toInt(), 0xFFE0A100.toInt())
    private val titles = listOf("Tu Mil Jaaye (From \"KING\") Extended Sunset Version", "Vellichudare", "Chaleya", "On Top")
    private val songs = titles.mapIndexed { i, t -> Song(id = "s$i", title = t, artist = "Madrashe, Dhibu Ninan Thomas, Arijit Singh", duration = 240_000L, artworkUrl = "https://covers.test/$i.png") }
    private var index by mutableStateOf<Int?>(1)
    private var playback by mutableStateOf<PlaybackState>(PlaybackState.Playing)
    private var page by mutableStateOf(Screen.Home)
    private var isOpen by mutableStateOf(false)
    private var dominant by mutableStateOf(Color(0xFF3CAA46))
    private val events = MutableSharedFlow<SkipEvent>(extraBufferCapacity = 8)
    private var nexts = 0; private var previouses = 0; private var opened = 0; private var toggled = 0

    private fun skip(by: Int) {
        val now = index!!; val next = (now + by).coerceIn(songs.indices)
        if (by > 0) nexts++ else previouses++
        events.tryEmit(SkipEvent(if (by > 0) SkipDirection.NEXT else SkipDirection.PREVIOUS, next != now))
        index = next
    }

    private fun start(fontScale: Float = 1f) {
        val pictures = songs.mapIndexed { i, s ->
            s.displayArtworkUrl to Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888).also { b -> Canvas(b).apply { drawColor(colours[i]); drawText("${i + 1}", 90f, 210f, Paint().apply { textSize = 180f; color = -1 }) } }
        }.toMap()
        coil.Coil.setImageLoader(coil.ImageLoader.Builder(rule.activity).components {
            add(coil.intercept.Interceptor { chain ->
                kotlinx.coroutines.yield()
                coil.request.SuccessResult(android.graphics.drawable.BitmapDrawable(rule.activity.resources, pictures.getValue(chain.request.data.toString())), chain.request, coil.decode.DataSource.MEMORY_CACHE)
            })
        }.build())
        rule.mainClock.autoAdvance = false
        rule.setContent {
            val haze = remember { HazeState() }
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF07070A))) {
                    Column(Modifier.fillMaxSize().hazeSource(haze)) {
                        repeat(4) { r -> Row(Modifier.padding(8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) { repeat(3) { c -> Box(Modifier.size(132.dp, 110.dp).background(Color(colours[(r + c) % 4]))) { Text("Song title", color = Color.White, modifier = Modifier.align(Alignment.BottomStart)) } } } }
                    }
                    BottomBar(page, { page = it }, index?.let { BarSong(songs[it], it, 4) }, playback, remember { MutableStateFlow(PlaybackProgress(90_000L, 240_000L)) },
                        events, isOpen, { opened++ }, { toggled++ }, { skip(1) }, { skip(-1) }, dominant, haze, Modifier.align(Alignment.BottomCenter))
                }
            }
        }
        frames(40)
    }

    private fun frames(n: Int) = repeat(n) { rule.mainClock.advanceTimeByFrame(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); if (it % 8 == 0) Thread.sleep(10) }

    private fun shot(name: String) {
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()); looper.idle()
        val view = rule.activity.window.decorView
        val all = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        var result = -1
        android.view.PixelCopy.request(rule.activity.window, all, { result = it }, android.os.Handler(android.os.Looper.getMainLooper())); looper.idle()
        check(result == 0) { "no picture: $result" }
        val cut = Bitmap.createBitmap(all, 0, all.height * 6 / 10, all.width, all.height * 4 / 10)
        val out = java.io.ByteArrayOutputStream(); cut.compress(Bitmap.CompressFormat.JPEG, 90, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> println("SHOT $name %03d ".format(i) + part) }
    }

    private fun drag(vararg dx: Float, stepMs: Long = 16) {
        val node = rule.onRoot()
        node.performTouchInput { down(Offset(width * .5f, height - 42.dp.toPx())) }
        for (d in dx) { node.performTouchInput { moveBy(Offset(d.dp.toPx(), 0f), delayMillis = stepMs) }; frames(1) }
    }
    private fun rest() { repeat(8) { rule.onRoot().performTouchInput { moveBy(Offset.Zero, delayMillis = 30) }; frames(2) } }
    private fun up() { rule.onRoot().performTouchInput { up() } }

    @Test fun looks() {
        start(); shot("01_playing")
        page = Screen.Library; frames(40); shot("02_library")
        playback = PlaybackState.Paused; frames(20); shot("03_paused")
        playback = PlaybackState.Loading; frames(20); shot("04_loading")
        playback = PlaybackState.Error("x"); frames(20); shot("05_error")
        playback = PlaybackState.Playing; dominant = Color(0xFF2A0508); index = 0; frames(90); shot("06_long_title_dark_cover")
        isOpen = true; frames(40); shot("07_song_open"); isOpen = false; frames(40)
        index = null; frames(60); shot("08_no_song")
        index = 2; for (i in 0..3) { frames(4); shot("09_first_song_$i") }
    }
    @Test fun largeText() { start(fontScale = 2f); shot("10_large_text") }
    @Test @org.robolectric.annotation.Config(qualifiers = "w320dp-h360dp-400dpi") fun smallPhone() { index = 0; start(); shot("11_small_phone") }

    @Test fun swipeToNext() {
        start(); drag(*FloatArray(9) { -10f }); rest(); frames(2); shot("20_held_left"); up()
        for (i in 0..15) { frames(1); shot("21_let_go_%02d".format(i)) }
        frames(60); shot("22_next"); assertEquals(1, nexts); assertEquals(0, opened); assertEquals(2, index)
    }
    @Test fun aboveTheSystemBar() {
        start()
        for (dp in listOf(16, 24, 48)) {
            val px = dp * 5 / 2
            val insets = androidx.core.view.WindowInsetsCompat.Builder().setInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars(), androidx.core.graphics.Insets.of(0, 0, 0, px)).build()
            rule.runOnUiThread { fun give(v: android.view.View) { androidx.core.view.ViewCompat.dispatchApplyWindowInsets(v, insets); if (v is android.view.ViewGroup) for (i in 0 until v.childCount) give(v.getChildAt(i)) }; give(rule.activity.window.decorView) }
            frames(20); shot("50_system_bar_$dp")
            val root = rule.onRoot().fetchSemanticsNode().boundsInRoot; val pill = rule.onNodeWithText("Vellichudare").fetchSemanticsNode().boundsInRoot
            println("## system bar $dp dp: song ends ${(root.bottom - pill.bottom) / 2.5f} dp above the edge")
            assertTrue(root.bottom - pill.bottom >= px)
        }
    }
    @Test fun swipeToPrevious() {
        start(); drag(*FloatArray(9) { 10f }); rest(); frames(2); shot("30_held_right"); up(); frames(6); shot("31_let_go"); frames(60); shot("32_previous")
        assertEquals(1, previouses); assertEquals(0, index)
    }
    @Test fun aShortSwipeComesBack() { start(); drag(*FloatArray(4) { -8f }); rest(); up(); frames(60); assertEquals(0, nexts + previouses + opened); shot("40_back") }
    @Test fun aFlickSkips() { start(); rule.onRoot().performTouchInput { down(Offset(width * .5f, height - 42.dp.toPx())); repeat(6) { moveBy(Offset(-8.dp.toPx(), 0f), delayMillis = 12) }; up() }; frames(60); assertEquals(1, nexts) }
    @Test fun theLastSongComesBack() { index = 3; start(); drag(*FloatArray(9) { -10f }); rest(); up(); frames(80); assertEquals(1, nexts); assertEquals(3, index); shot("41_last_song") }
    @Test fun tapsAndActions() {
        start()
        rule.onNodeWithText("Vellichudare", useUnmergedTree = false).performClick(); frames(5); assertEquals(1, opened)
        rule.onNodeWithContentDescription("Pause").performClick(); frames(5); assertEquals(1, toggled); assertEquals(1, opened)
        rule.onNodeWithContentDescription("Library").performClick(); frames(5); assertEquals(Screen.Library, page)
        rule.onNodeWithContentDescription("Library").assertIsSelected()
        val actions = rule.onNodeWithText("Vellichudare").fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions)!!
        assertEquals(listOf("Next song", "Previous song"), actions.map { it.label })
        actions[0].action(); frames(60); assertEquals(2, index)
        // Under the bar and beside the pill nothing may open.
        rule.onRoot().performTouchInput { click(Offset(width * .5f, height - 3f)) }; frames(5); assertEquals(1, opened)
        println("## bar tree"); rule.onRoot().printToString().lines().forEach { println("## $it") }
    }
}
