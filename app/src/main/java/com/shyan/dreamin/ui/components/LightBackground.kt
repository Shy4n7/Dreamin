package com.shyan.dreamin.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.SurfaceTexture
import android.graphics.drawable.BitmapDrawable
import android.view.TextureView
import androidx.annotation.RawRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.FloatState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import coil.Coil
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.shyan.dreamin.R
import com.shyan.dreamin.ui.theme.DreaminMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min

private const val COVER_PX = 128
private const val MAX_SURFACE_WIDTH = 540
private const val SONG_CHANGE_MS = 2400
private const val LIGHT_CHANGE_MS = 1200
private const val SHARPEN_MS = 2400
private const val SOFTEN_MS = 800
private const val START_SECONDS = 20.0
private const val TILT_FOLLOW_SECONDS = 0.07f

/** Where the cover and the text sit on Now Playing, in screen widths from the top left corner. */
@Stable
class LightAnchors {
    var coverX by mutableFloatStateOf(0.5f)
    var coverY by mutableFloatStateOf(0.92f)
    var coverSize by mutableFloatStateOf(0.8f)
    var headerY by mutableFloatStateOf(0.24f)
    var textY by mutableFloatStateOf(1.42f)
}

/** The shape of the glass for a song: four phases, always the same for the same song. */
fun glassForSong(songId: String?): FloatArray {
    val seed = songId.orEmpty().hashCode() and 0xFFFF
    val turn = (2.0 * PI).toFloat()
    return floatArrayOf(seed % 97 / 97f * turn, seed % 89 / 89f * turn, seed % 83 / 83f * turn, seed % 79 / 79f * turn)
}

/** One song's cover and glass, and how far its light has replaced the light before it (0 to 1). */
@Stable
private class LightSong(val cover: Bitmap, val glass: FloatArray, arrival: Float) {
    val arrival = Animatable(arrival)
}

/**
 * Light falling through glass (caustics) behind Now Playing. The cover is the light source, so its
 * colours paint the pattern. It drifts while music plays, and on pause it slows down, sharpens into
 * a still picture and stops drawing.
 *
 * [tilt] pushes the light sideways while the cover is dragged, and [dim] (0 to 1) quiets it behind
 * lyrics and the queue. Both are read per frame without recomposing. [onUnavailable] is called when
 * the phone cannot draw it, so the caller can show another background.
 */
@Composable
fun LightBackground(
    songId: String?,
    artworkUrl: String?,
    dominantColor: Color,
    secondaryColor: Color,
    backgroundColor: Color,
    isPlaying: Boolean,
    anchors: LightAnchors,
    tilt: () -> Float,
    dim: () -> Float,
    onUnavailable: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colorSpec = tween<Color>(SONG_CHANGE_MS, easing = CubicBezierEasing(0.33f, 0f, 0.20f, 1f))
    val dominant = animateColorAsState(dominantColor, colorSpec, label = "light_dominant")
    val secondary = animateColorAsState(secondaryColor, colorSpec, label = "light_secondary")
    val softness = animateFloatAsState(
        targetValue = if (isPlaying && LocalAmbientMotionEnabled.current) 1f else 0f,
        animationSpec = tween(if (isPlaying) SOFTEN_MS else SHARPEN_MS, easing = FastOutSlowInEasing),
        label = "light_softness"
    )
    val clock = rememberPlaybackClock(isPlaying)
    val shownTilt = rememberLightTilt(tilt)
    val currentDim by rememberUpdatedState(dim)
    val currentOnUnavailable by rememberUpdatedState(onUnavailable)

    var song by remember { mutableStateOf(LightSong(plainCover(dominantColor, secondaryColor), glassForSong(songId), arrival = 1f)) }
    var isFirstSong by remember { mutableStateOf(true) }
    LaunchedEffect(songId, artworkUrl) {
        val cover = loadCover(context, artworkUrl) ?: plainCover(dominantColor, secondaryColor)
        // Skipping quickly never cuts a change short: the light finishes it and then goes to the latest song.
        snapshotFlow { song.arrival.value }.first { it == 1f }
        song = LightSong(cover, glassForSong(songId), arrival = if (isFirstSong) 1f else 0f)
        isFirstSong = false
    }
    LaunchedEffect(song) { song.arrival.animateTo(1f, tween(LIGHT_CHANGE_MS, easing = LinearEasing)) }

    var isShown by remember { mutableStateOf(false) }
    val renderer = remember {
        LightRenderer(
            shaders = context.lightShaders(),
            onFirstFrame = { isShown = true },
            onFailure = { currentOnUnavailable() }
        )
    }
    DisposableEffect(renderer) { onDispose { renderer.release() } }

    // Sends a new frame only when something it depends on has changed. Once the song is paused and
    // the light has settled, nothing changes and nothing is drawn.
    LaunchedEffect(renderer, backgroundColor) {
        val background = backgroundColor.toRgb()
        snapshotFlow {
            LightFrame(
                time = (START_SECONDS + clock.seconds).toFloat(),
                softness = softness.value,
                dim = currentDim().coerceIn(0f, 1f),
                tilt = shownTilt.floatValue,
                cover = song.cover,
                glass = song.glass,
                arrival = song.arrival.value,
                background = background,
                dominant = dominant.value.toRgb(),
                secondary = secondary.value.toRgb(),
                coverX = anchors.coverX,
                coverY = anchors.coverY,
                coverSize = anchors.coverSize,
                headerY = anchors.headerY,
                textY = anchors.textY
            )
        }.collect { renderer.submit(it) }
    }

    val shownAlpha = animateFloatAsState(
        targetValue = if (isShown) 1f else 0f,
        animationSpec = tween(DreaminMotion.DurationLong, easing = LinearOutSlowInEasing),
        label = "light_fade_in"
    )
    AndroidView(
        factory = { viewContext ->
            TextureView(viewContext).apply { surfaceTextureListener = LightSurfaceListener(renderer) }
        },
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer { alpha = shownAlpha.value }
    )
}

/**
 * Follows [target] (-1 to 1) a little behind, like liquid, so the light never jumps when the cover
 * does. Runs only while there is something to catch up with.
 */
@Composable
private fun rememberLightTilt(target: () -> Float): FloatState {
    val currentTarget by rememberUpdatedState(target)
    val shown = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        while (true) {
            snapshotFlow { currentTarget().coerceIn(-1f, 1f) }.first { it != shown.floatValue }
            var lastNanos = withFrameNanos { it }
            while (shown.floatValue != currentTarget().coerceIn(-1f, 1f)) {
                withFrameNanos { now ->
                    shown.floatValue = follow(shown.floatValue, currentTarget().coerceIn(-1f, 1f), (now - lastNanos) / 1e9f)
                    lastNanos = now
                }
            }
        }
    }
    return shown
}

/** Moves [shown] toward [target] by what [seconds] allow, and lands on it exactly. */
internal fun follow(shown: Float, target: Float, seconds: Float): Float {
    val next = shown + (target - shown) * (1f - exp(-seconds.coerceIn(0f, 0.05f) / TILT_FOLLOW_SECONDS))
    return if (abs(target - next) < 0.002f) target else next
}

/** Hands the view's surface to the renderer, at a resolution that is kind to the battery. */
private class LightSurfaceListener(private val renderer: LightRenderer) : TextureView.SurfaceTextureListener {

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        val (w, h) = bufferSize(width, height)
        surface.setDefaultBufferSize(w, h)
        renderer.surfaceAvailable(surface, w, h)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        val (w, h) = bufferSize(width, height)
        surface.setDefaultBufferSize(w, h)
        renderer.surfaceResized(w, h)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = !renderer.surfaceDestroyed(surface)

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
}

/** The drawing size for a view: never wider than [MAX_SURFACE_WIDTH], with the same proportions. */
internal fun bufferSize(width: Int, height: Int): Pair<Int, Int> {
    if (width <= MAX_SURFACE_WIDTH) return width.coerceAtLeast(1) to height.coerceAtLeast(1)
    return MAX_SURFACE_WIDTH to (height.toLong() * MAX_SURFACE_WIDTH / width).toInt().coerceAtLeast(1)
}

private fun Color.toRgb(): FloatArray = floatArrayOf(red, green, blue)

private fun Context.lightShaders(): LightShaders {
    fun read(@RawRes id: Int) = resources.openRawResource(id).bufferedReader().use { it.readText() }
    return LightShaders(
        bendVert = read(R.raw.light_bend_vert),
        bendFrag = read(R.raw.light_bend_frag),
        fadeFrag = read(R.raw.light_fade_frag),
        rayVert = read(R.raw.light_ray_vert),
        rayFrag = read(R.raw.light_ray_frag),
        screenVert = read(R.raw.light_screen_vert),
        screenFrag = read(R.raw.light_screen_frag)
    )
}

private suspend fun loadCover(context: Context, url: String?): Bitmap? = withContext(Dispatchers.IO) {
    if (url.isNullOrBlank()) return@withContext null
    try {
        val request = ImageRequest.Builder(context).data(url).allowHardware(false).size(COVER_PX * 2).build()
        val result = Coil.imageLoader(context).execute(request) as? SuccessResult
        (result?.drawable as? BitmapDrawable)?.bitmap?.let(::squareCover)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

private fun squareCover(source: Bitmap): Bitmap {
    val side = min(source.width, source.height)
    val left = (source.width - side) / 2
    val top = (source.height - side) / 2
    val cover = Bitmap.createBitmap(COVER_PX, COVER_PX, Bitmap.Config.ARGB_8888)
    Canvas(cover).drawBitmap(
        source, Rect(left, top, left + side, top + side), Rect(0, 0, COVER_PX, COVER_PX), Paint(Paint.FILTER_BITMAP_FLAG)
    )
    return cover
}

/** Stands in for a cover that is missing or cannot be loaded. */
private fun plainCover(top: Color, bottom: Color): Bitmap {
    val cover = Bitmap.createBitmap(COVER_PX, COVER_PX, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(cover)
    canvas.drawColor(top.toArgb())
    canvas.drawRect(0f, COVER_PX / 2f, COVER_PX.toFloat(), COVER_PX.toFloat(), Paint().apply { color = bottom.toArgb() })
    return cover
}
