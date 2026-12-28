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
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import coil.Coil
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.shyan.dreamin.R
import com.shyan.dreamin.ui.theme.DreaminMotion
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.random.Random

private const val COVER_PX = 128
private const val MAX_SURFACE_WIDTH = 540
private const val SONG_CHANGE_MS = 2400
private const val SHARPEN_MS = 2400
private const val SOFTEN_MS = 800
private const val START_SECONDS = 20.0
private const val SMALLEST_MOVE = 0.03f

/** Where the cover and the text sit on Now Playing, in screen widths from the top left corner. */
@Stable
class LightAnchors {
    var coverX by mutableFloatStateOf(0.5f)
        private set
    var coverY by mutableFloatStateOf(0.92f)
        private set
    var coverSize by mutableFloatStateOf(0.8f)
    var headerY by mutableFloatStateOf(0.24f)
    var textY by mutableFloatStateOf(1.42f)

    /**
     * Puts the middle of the glass on the cover. A title in another script can make its line a little
     * taller and push the cover by a few pixels, which is no reason to bend the light.
     */
    fun moveCover(x: Float, y: Float) {
        if (abs(x - coverX) < SMALLEST_MOVE && abs(y - coverY) < SMALLEST_MOVE) return
        coverX = x
        coverY = y
    }
}

/** The shape of a glass: four phases that depend only on [seed]. */
internal fun glassShape(seed: Int): FloatArray {
    val positive = seed and 0xFFFF
    val turn = (2.0 * PI).toFloat()
    return floatArrayOf(positive % 97 / 97f * turn, positive % 89 / 89f * turn, positive % 83 / 83f * turn, positive % 79 / 79f * turn)
}

/** One glass for as long as the app runs. The light changes shape only by drifting, never with the song. */
private val glass = glassShape(Random.nextInt())

/** The covers whose colours the light is moving between while the song changes. */
@Stable
private class LightCovers(val from: Bitmap, val to: Bitmap) {
    val mix = Animatable(if (from === to) 1f else 0f)

    /** Starts from the colours on screen right now, so skipping quickly never makes them jump. */
    fun changeTo(cover: Bitmap) = LightCovers(blend(from, to, mix.value), cover)
}

/**
 * Light falling through glass (caustics) behind Now Playing. The cover is the light source, so its
 * colours paint the pattern. It drifts while music plays, and on pause it slows down, sharpens into
 * a still picture and stops drawing.
 *
 * A new song only brings new colours, which blend in slowly. The shapes keep drifting as if nothing
 * had happened, so [isMoving] has to stay true while the next song loads.
 *
 * [dim] (0 to 1) quiets the light behind lyrics and the queue. It is read per frame without
 * recomposing. [onUnavailable] is called when the phone cannot draw the light, so the caller can show
 * another background.
 */
@Composable
fun LightBackground(
    songId: String?,
    artworkUrl: String?,
    dominantColor: Color,
    secondaryColor: Color,
    backgroundColor: Color,
    isMoving: Boolean,
    anchors: LightAnchors,
    dim: () -> Float,
    onUnavailable: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val colorSpec = tween<Color>(SONG_CHANGE_MS, easing = CubicBezierEasing(0.33f, 0f, 0.20f, 1f))
    val dominant = animateColorAsState(dominantColor, colorSpec, label = "light_dominant")
    val secondary = animateColorAsState(secondaryColor, colorSpec, label = "light_secondary")
    val softness = animateFloatAsState(
        targetValue = if (isMoving && LocalAmbientMotionEnabled.current) 1f else 0f,
        animationSpec = tween(if (isMoving) SOFTEN_MS else SHARPEN_MS, easing = FastOutSlowInEasing),
        label = "light_softness"
    )
    val clock = rememberPlaybackClock(isMoving)
    val currentDim by rememberUpdatedState(dim)
    val currentOnUnavailable by rememberUpdatedState(onUnavailable)

    var covers by remember { mutableStateOf(plainCover(dominantColor, secondaryColor).let { LightCovers(it, it) }) }
    var isFirstSong by remember { mutableStateOf(true) }
    LaunchedEffect(songId, artworkUrl) {
        val cover = loadCover(context, artworkUrl) ?: plainCover(dominantColor, secondaryColor)
        covers = if (isFirstSong) LightCovers(cover, cover) else covers.changeTo(cover)
        isFirstSong = false
    }
    LaunchedEffect(covers) { covers.mix.animateTo(1f, tween(SONG_CHANGE_MS, easing = FastOutSlowInEasing)) }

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
                coverFrom = covers.from,
                coverTo = covers.to,
                coverMix = covers.mix.value,
                glass = glass,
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
            .graphicsLayer { alpha = shownAlpha.value },
        update = { it.post(it::requestHighestFrameRate) }
    )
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
        // Kept out of the memory cache, where this small copy would replace the full cover.
        val request = ImageRequest.Builder(context).data(url).allowHardware(false).size(COVER_PX * 2)
            .memoryCachePolicy(CachePolicy.DISABLED).build()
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

private fun blend(from: Bitmap, to: Bitmap, amount: Float): Bitmap {
    if (amount >= 1f) return to
    if (amount <= 0f) return from
    val mixed = from.copy(Bitmap.Config.ARGB_8888, true)
    Canvas(mixed).drawBitmap(to, 0f, 0f, Paint().apply { alpha = (amount * 255).toInt() })
    return mixed
}
