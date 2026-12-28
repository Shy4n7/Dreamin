package com.shyan.dreamin

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.shyan.dreamin.data.model.PlaybackProgress
import com.shyan.dreamin.data.model.PlaybackState
import com.shyan.dreamin.data.model.PlayerUiState
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.queue.SkipDirection
import com.shyan.dreamin.data.queue.SkipEvent
import com.shyan.dreamin.ui.screens.NowPlayingScreen
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Rule
import org.junit.Test
import java.io.File

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h914dp-xhdpi")
/** Steps the real screen one frame at a time and says where each cover is. */
class CoverFramesRoboTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val colours = intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), 0xFFFFFF00.toInt(), 0xFFFF00FF.toInt(), 0xFF00FFFF.toInt())
    private val names = listOf("red1", "green2", "blue3", "yellow4", "pink5", "cyan6")
    private lateinit var songs: List<Song>
    private var ui by mutableStateOf(PlayerUiState())
    private val events = MutableSharedFlow<SkipEvent>(extraBufferCapacity = 8)
    private var strip = mutableListOf<Bitmap>()

    private fun open(index: Int) {
        val pictures = HashMap<String, Bitmap>()
        coil.Coil.setImageLoader(coil.ImageLoader.Builder(rule.activity).components {
            add(coil.intercept.Interceptor { chain ->
                kotlinx.coroutines.yield()
                coil.request.SuccessResult(android.graphics.drawable.BitmapDrawable(rule.activity.resources, pictures.getValue(chain.request.data.toString())), chain.request, coil.decode.DataSource.MEMORY_CACHE)
            })
        }.build())
        songs = colours.mapIndexed { i, c ->
            val b = Bitmap.createBitmap(800, 800, Bitmap.Config.ARGB_8888)
            Canvas(b).apply { drawColor(c); drawText("${i + 1}", 250f, 560f, Paint().apply { textSize = 480f; color = Color.BLACK }) }
            Song(id = "s$i", title = "Song ${i + 1}", artist = "Artist", duration = 240_000L, artworkUrl = "https://covers.test/$i.png").also {
                pictures[it.displayArtworkUrl] = b
            }
        }
        ui = at(index)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            NowPlayingScreen(state = ui, progressFlow = MutableStateFlow(PlaybackProgress(1000L, 240_000L)), skipEvents = events, onPlayPause = {},
                onNext = { skip(1) }, onPrevious = { skip(-1) }, onSeek = {}, onToggleShuffle = {}, onToggleRepeat = {}, onToggleFavorite = {},
                onSetSleepTimer = {}, onCancelSleepTimer = {}, onSongSelect = { _, _ -> })
        }
        println("## " + "opened")
        repeat(60) { rule.mainClock.advanceTimeByFrame(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle() }
        for (i in 0 until 40) { if (look() != "NOTHING") break; Thread.sleep(100); repeat(10) { rule.mainClock.advanceTimeByFrame() } }
        strip.clear()
    }

    private fun at(i: Int) = PlayerUiState(currentSong = songs[i], queue = songs, currentQueueIndex = i, playbackState = PlaybackState.Playing,
        lightBackgroundEnabled = false, userName = "Test", dominantColor = 0xFF303030.toInt())

    private fun skip(by: Int) {
        val i = (ui.currentQueueIndex + by).coerceIn(songs.indices)
        events.tryEmit(SkipEvent(if (by > 0) SkipDirection.NEXT else SkipDirection.PREVIOUS, i != ui.currentQueueIndex))
        ui = at(i)
    }

    private fun look(): String {
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        looper.idle()
        val view = rule.activity.window.decorView
        val image = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        var result = -1
        android.view.PixelCopy.request(rule.activity.window, image, { result = it }, android.os.Handler(android.os.Looper.getMainLooper()))
        looper.idle()
        check(result == 0) { "no picture: $result" }
        val w = 108
        val small = Bitmap.createScaledBitmap(image, w, w * image.height / image.width, true)
        strip += Bitmap.createBitmap(small, 0, small.height / 8, w, small.height * 45 / 100)
        val sum = Array(6) { DoubleArray(2) }
        val hsv = FloatArray(3)
        for (y in small.height * 2 / 10 until small.height * 5 / 10) for (x in 0 until w) {
            Color.colorToHSV(small.getPixel(x, y), hsv)
            if (hsv[1] < .5f || hsv[2] < .12f) continue
            val k = when (hsv[0]) { in 0f..12f, in 348f..360f -> 0; in 108f..132f -> 1; in 228f..252f -> 2; in 48f..72f -> 3; in 288f..312f -> 4; in 168f..192f -> 5; else -> continue }
            sum[k][0] += 1.0; sum[k][1] += x - w / 2.0
        }
        return sum.withIndex().filter { it.value[0] > 60 }.joinToString(" ") { (i, v) -> "${names[i]}@%+.0f(%.0f)".format(100 * v[1] / v[0] / w, v[0] / 10) }.ifEmpty { "NOTHING" }
    }

    private fun frames(label: String, count: Int) {
        val seen = StringBuilder()
        repeat(count) { rule.mainClock.advanceTimeByFrame(); seen.append(" | ").append(look()) }
        println("## " + "$label:$seen")
    }

    private fun send(name: String) {
        val cols = 12
        val w = strip[0].width; val h = strip[0].height
        val sheet = Bitmap.createBitmap(cols * w, ((strip.size + cols - 1) / cols) * h, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet)
        strip.forEachIndexed { i, b -> c.drawBitmap(b, (i % cols * w).toFloat(), (i / cols * h).toFloat(), null) }
        strip.clear()
        File("build/frames").mkdirs()
        val out = java.io.ByteArrayOutputStream()
        sheet.compress(Bitmap.CompressFormat.JPEG, 80, out)
        java.util.Base64.getEncoder().encodeToString(out.toByteArray()).chunked(3000).forEachIndexed { i, part -> println("SHOT : $name %03d ".format(i) + part) }
    }

    private fun swipe(dxs: List<Float>, label: String, after: Int, flick: Boolean = false) {
        val node = rule.onRoot()
        node.performTouchInput { down(Offset(width / 2f, height * 0.34f)) }
        for (dx in dxs) { node.performTouchInput { moveBy(Offset(dx * width, 0f), delayMillis = 16) } }
        frames("$label held", 1)
        if (!flick) repeat(6) { node.performTouchInput { moveBy(Offset(0f, 0f), delayMillis = 30) } }
        node.performTouchInput { up() }
        frames("$label let go", after)
    }

    @Test fun next() { open(2); frames("next still", 1); rule.runOnUiThread { skip(1) }; frames("next", 34); send("next") }
    @Test fun previous() { open(2); frames("previous still", 1); rule.runOnUiThread { skip(-1) }; frames("previous", 34); send("previous") }
    @Test fun ending() { open(2); frames("ending still", 1); rule.runOnUiThread { ui = at(3) }; frames("ending", 34); send("ending") }
    @Test fun swipeNext() { open(2); swipe(List(8) { -.05f }, "swipe left", 34); send("swipeleft") }
    @Test fun swipePrevious() { open(2); swipe(List(8) { .05f }, "swipe right", 34); send("swiperight") }
    @Test fun half() { open(2); swipe(List(4) { -.02f }, "half", 22); send("half") }
    @Test fun reversed() { open(2); swipe(List(6) { -.05f } + List(3) { .06f }, "reversed", 22, flick = true); send("reversed") }
    @Test fun quick() {
        open(0)
        repeat(4) { n -> rule.runOnUiThread { skip(1) }; frames("quick ${n + 1}", 22) }
        frames("quick end", 24); send("quick")
    }
    @Test fun there() { open(3); rule.runOnUiThread { skip(1) }; frames("there", 8); rule.runOnUiThread { skip(-1) }; frames("and back", 34); send("back") }
}
