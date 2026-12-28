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
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import coil.Coil
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.shyan.dreamin.R
import com.shyan.dreamin.ui.theme.DreaminMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.random.Random
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val COVER_PX = 128
private const val MAX_SURFACE_WIDTH = 540
private const val SONG_CHANGE_MS = 2400
private const val SHARPEN_MS = 2400
private const val SOFTEN_MS = 800
private const val START_SECONDS = 20.0
private const val SMALLEST_MOVE = 0.03f

/** How much of the screen, from the bottom, Home's view of the light covers. */
private const val HOME_SHARE = 0.7f
/** How far the light rises above the mini player, in screen widths, and how close to it the light is full. */
private const val RISE_HEIGHT = 1.15f
private const val RISE_FULL = 0.05f
/** How bright the light on Home is compared with Now Playing, so the songs above it stay easy to read. */
private const val HOME_LIGHT = 0.75f
private const val HOME_LIGHT_PAUSED = 0.3f
private const val HOME_WAKE_MS = 1200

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
 * The app's light: light falling through glass (caustics), in the colours of the playing song's cover.
 * On Home it rises from the mini player, and on Now Playing it fills the screen from the cover. It is
 * one light with one glass, one drift and one renderer, so opening Now Playing only lets it grow. The
 * lines stay where they are.
 *
 * Create it with [rememberAppLight] and show it with [LightView].
 */
@Stable
class AppLight internal constructor(context: Context) {
    /** False once the phone turned out not to be able to draw it, so the screens show something else. */
    var isAvailable by mutableStateOf(true)
        private set

    val anchors = LightAnchors()

    /** The middle of the mini player, in screen widths from the top of the screen. */
    internal var miniPlayerY by mutableFloatStateOf(1.9f)

    /** The height of the screen in screen widths. */
    internal var aspect by mutableFloatStateOf(2.2f)

    /** From 0 to 1, how much Now Playing quiets the light behind lyrics and the queue. */
    internal var dim: () -> Float by mutableStateOf({ 0f })

    private val shown = mutableStateListOf(*Array(LightPlace.entries.size) { false })

    /** True once the light has been seen, from when on it is there at once wherever it is shown. */
    internal var isWarm = false
        private set

    internal val renderer = LightRenderer(
        shaders = context.lightShaders(),
        onFirstFrame = { place -> shown[place.ordinal] = true; isWarm = true },
        onFailure = { isAvailable = false }
    )

    internal lateinit var clock: PlaybackClock

    /** True while the light waits, so a scrolling Home has the phone to itself. */
    internal var isHeld by mutableStateOf(false)
        private set
    private var heldAt = 0.0
    private var skipped = 0.0

    /** Goes up when the picture has to be drawn again although nothing in it has changed. */
    internal var redraws by mutableIntStateOf(0)

    /** Seconds of drift. The time spent waiting does not count, so the light goes on where it stopped. */
    internal val drift: Double get() = START_SECONDS + (if (isHeld) heldAt else clock.seconds) - skipped

    /** Lets the light on Home wait while [isWaiting]. */
    fun hold(isWaiting: Boolean) {
        if (isWaiting == isHeld) return
        if (isWaiting) heldAt = clock.seconds else skipped += clock.seconds - heldAt
        isHeld = isWaiting
    }

    internal fun isShown(place: LightPlace): Boolean = shown[place.ordinal]

    internal fun viewIsGone(place: LightPlace) {
        shown[place.ordinal] = false
    }
}

/**
 * The app's light, or null while it is switched off ([isEnabled]).
 *
 * It drifts while music plays, and on pause it slows down, sharpens into a still picture and stops
 * drawing. A new song only brings new colours, which blend in slowly. The shapes keep drifting as if
 * nothing had happened, so [isMoving] has to stay true while the next song loads.
 *
 * Only [place] is drawn. Null means that nobody can see the light, and it rests. [isHomeInView] tells
 * that Home comes into view behind Now Playing, where it needs one picture with the colours of now.
 * [isGrown] says whether the light should fill Now Playing or rise from the mini player.
 */
@Composable
fun rememberAppLight(
    isEnabled: Boolean,
    songId: String?,
    artworkUrl: String?,
    dominantColor: Color,
    secondaryColor: Color,
    backgroundColor: Color,
    isMoving: Boolean,
    place: LightPlace?,
    isGrown: Boolean,
    isHomeInView: Boolean
): AppLight? {
    if (!isEnabled) return null
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    val light = remember(attempt) { AppLight(context) }
    DisposableEffect(light) { onDispose { light.renderer.release() } }
    // Now Playing gives a phone that failed once another try.
    LaunchedEffect(isGrown) { if (isGrown && !light.isAvailable) attempt++ }

    val colorSpec = tween<Color>(SONG_CHANGE_MS, easing = CubicBezierEasing(0.33f, 0f, 0.20f, 1f))
    val dominant = animateColorAsState(dominantColor, colorSpec, label = "light_dominant")
    val secondary = animateColorAsState(secondaryColor, colorSpec, label = "light_secondary")
    val softness = animateFloatAsState(
        targetValue = if (isMoving && LocalAmbientMotionEnabled.current) 1f else 0f,
        animationSpec = tween(if (isMoving) SOFTEN_MS else SHARPEN_MS, easing = FastOutSlowInEasing),
        label = "light_softness"
    )
    val homeLight = animateFloatAsState(
        targetValue = when {
            songId == null -> 0f
            isMoving -> HOME_LIGHT
            else -> HOME_LIGHT_PAUSED
        },
        animationSpec = tween(HOME_WAKE_MS, easing = FastOutSlowInEasing),
        label = "light_on_home"
    )
    val grown = animateFloatAsState(if (isGrown) 1f else 0f, DreaminMotion.standard(), label = "light_grown")
    light.clock = rememberPlaybackClock(isMoving && place != null)

    var covers by remember { mutableStateOf(plainCover(dominantColor, secondaryColor).let { LightCovers(it, it) }) }
    var isFirstSong by remember { mutableStateOf(true) }
    LaunchedEffect(songId, artworkUrl) {
        if (songId == null) return@LaunchedEffect
        val cover = loadCover(context, artworkUrl) ?: plainCover(dominantColor, secondaryColor)
        covers = if (isFirstSong) LightCovers(cover, cover) else covers.changeTo(cover)
        isFirstSong = false
    }
    LaunchedEffect(covers) { covers.mix.animateTo(1f, tween(SONG_CHANGE_MS, easing = FastOutSlowInEasing)) }

    val background = remember(backgroundColor) { backgroundColor.toRgb() }
    fun frameFor(where: LightPlace, grownNow: Float): LightFrame {
        val anchors = light.anchors
        val rise = homeRise(light.miniPlayerY, light.aspect)
        return LightFrame(
            place = where,
            time = light.drift.toFloat(),
            softness = softness.value,
            dim = if (where == LightPlace.NowPlaying) light.dim().coerceIn(0f, 1f) else 0f,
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
            textY = anchors.textY,
            sourceX = lerp(0.5f, anchors.coverX, grownNow),
            sourceY = lerp(light.miniPlayerY, anchors.coverY, grownNow),
            grown = grownNow,
            riseEnd = rise.start,
            riseStart = rise.endInclusive,
            riseLight = homeLight.value
        )
    }

    // Sends a new frame only when something it depends on has changed. Once the song is paused and
    // the light has settled, nothing changes and nothing is drawn.
    val currentPlace by rememberUpdatedState(place)
    LaunchedEffect(light, background) {
        snapshotFlow {
            light.redraws
            currentPlace?.takeUnless { it == LightPlace.Home && light.isHeld }?.let { frameFor(it, grown.value.coerceIn(0f, 1f)) }
        }.collect { frame -> if (frame != null) light.renderer.submit(frame) }
    }
    // Android drops the picture when the app goes to the background, also that of a paused song.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { light.redraws++ }
    LaunchedEffect(light, isHomeInView) {
        if (isHomeInView) light.renderer.submitOnce(frameFor(LightPlace.Home, 0f))
    }
    return light
}

/** Where the light on Home has faded away (start) and where it is full (end). It never leaves Home's view. */
internal fun homeRise(miniPlayerY: Float, aspect: Float): ClosedFloatingPointRange<Float> {
    val full = miniPlayerY - RISE_FULL
    val gone = maxOf(miniPlayerY - RISE_HEIGHT, aspect * (1f - HOME_SHARE)).coerceAtMost(full - 0.1f)
    return gone..full
}

/**
 * Shows [light] on one of its screens. Give it the whole screen, also on Home, where it uses the bottom
 * part and rises from [riseFrom] above the bottom edge.
 */
@Composable
fun LightView(light: AppLight, place: LightPlace, modifier: Modifier = Modifier, riseFrom: Dp = 0.dp) {
    val isShown = light.isShown(place)
    // Only the very first light fades in. After that it moves between the screens without a gap.
    val fadeIn = remember(light, place) { !light.isWarm }
    val shownAlpha = animateFloatAsState(
        targetValue = if (isShown || !fadeIn) 1f else 0f,
        animationSpec = tween(DreaminMotion.DurationLong, easing = LinearOutSlowInEasing),
        label = "light_fade_in"
    )
    DisposableEffect(light, place) { onDispose { light.viewIsGone(place) } }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val screenWidth = constraints.maxWidth
        val screenHeight = constraints.maxHeight
        val riseFromPx = with(LocalDensity.current) { riseFrom.toPx() }
        SideEffect {
            if (screenWidth > 0) {
                light.aspect = screenHeight.toFloat() / screenWidth
                if (place == LightPlace.Home) light.miniPlayerY = (screenHeight - riseFromPx) / screenWidth
            }
        }
        key(light) {
            val listener = remember { LightSurfaceListener(light.renderer, place) }
            listener.screenHeight = screenHeight
            AndroidView(
                factory = { viewContext -> TextureView(viewContext).apply { surfaceTextureListener = listener } },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .fillMaxHeight(if (place == LightPlace.Home) HOME_SHARE else 1f)
                    .graphicsLayer { alpha = shownAlpha.value },
                update = { it.post(it::requestHighestFrameRate) }
            )
        }
    }
}

/**
 * Keeps the content where it is on the screen while the page around it slides. [pagePull] is how far
 * the page is pulled down by a finger, which has to be read here because it does not move the layout.
 */
fun Modifier.staysOnScreen(pagePull: () -> Float): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) {
        val pull = pagePull()
        val pageY = coordinates?.takeIf { it.isAttached }?.positionInRoot()?.y ?: pull
        placeable.place(0, -pageY.roundToInt())
    }
}

/** Hands the view's surface to the renderer, at a resolution that is kind to the battery. */
private class LightSurfaceListener(
    private val renderer: LightRenderer,
    private val place: LightPlace
) : TextureView.SurfaceTextureListener {
    var screenHeight = 0

    private fun sizeFor(width: Int, height: Int): LightSurfaceSize {
        val (w, h) = bufferSize(width, height)
        return LightSurfaceSize(w, h, bufferSize(width, screenHeight).second)
    }

    override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
        val size = sizeFor(width, height)
        surface.setDefaultBufferSize(size.width, size.height)
        renderer.surfaceAvailable(place, surface, size)
    }

    override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
        val size = sizeFor(width, height)
        surface.setDefaultBufferSize(size.width, size.height)
        renderer.surfaceResized(place, size)
    }

    override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean = !renderer.surfaceDestroyed(place, surface)

    override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
}

/** The drawing size for a view: never wider than [MAX_SURFACE_WIDTH], with the same proportions. */
internal fun bufferSize(width: Int, height: Int): Pair<Int, Int> {
    if (width <= MAX_SURFACE_WIDTH) return width.coerceAtLeast(1) to height.coerceAtLeast(1)
    return MAX_SURFACE_WIDTH to (height.toLong() * MAX_SURFACE_WIDTH / width).toInt().coerceAtLeast(1)
}

private fun lerp(from: Float, to: Float, amount: Float): Float = from + (to - from) * amount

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
