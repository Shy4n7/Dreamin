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
import androidx.compose.runtime.Immutable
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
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
import kotlin.math.floor

private const val COVER_PX = 128
private const val MAX_SURFACE_WIDTH = 540
private const val SONG_CHANGE_MS = 2400
/** Another page brings its colours with it, so they come faster than those of the next song. */
private const val PAGE_CHANGE_MS = 450
private const val SHARPEN_MS = 2400
private const val SOFTEN_MS = 800
private const val START_SECONDS = 20.0
private const val SMALLEST_MOVE = 0.03f

/** Where the light on Home comes from, in screen widths from the top. */
private const val HOME_SOURCE_Y = 0.16f
private const val HOME_LIGHT_PAUSED = 0.4f
/** How fast the light drifts on pause, compared with a playing song. */
private const val PAUSED_SPEED = 0.4f
private const val HOME_WAKE_MS = 1200

/** Pictures per second on a page where the light is calm. */
private const val CALM_PICTURES = 24.0
/** Where the middle of the glass goes when Now Playing shows no cover, in screen widths from the top. */
private const val ABOVE_THE_SCREEN = -0.3f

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

/** A page that gives the light behind its header the colours of its own cover, in place of the playing song's. */
@Immutable
data class LightPage(val key: Any, val artworkUrl: String?, val dominant: Color, val secondary: Color)

/** The covers whose colours the light is moving between while the song or the page changes. */
@Stable
private class LightCovers(val from: Bitmap, val to: Bitmap, val changeMs: Int = SONG_CHANGE_MS) {
    val mix = Animatable(if (from === to) 1f else 0f)

    /** Starts from the colours on screen right now, so skipping quickly never makes them jump. */
    fun changeTo(cover: Bitmap, changeMs: Int) = LightCovers(blend(from, to, mix.value), cover, changeMs)
}

/**
 * The app's light: light falling through glass (caustics), in the colours of the playing song's cover.
 * On Home it is behind the header, and on Now Playing it fills the screen from the cover. It is one light with one glass, one drift and one
 * renderer, so opening Now Playing only lets it grow. The lines stay where they are.
 *
 * Create it with [rememberAppLight] and show it with [LightView].
 */
@Stable
class AppLight internal constructor(context: Context) {
    /** False once the phone turned out not to be able to draw it, so the screens show something else. */
    var isAvailable by mutableStateOf(true)
        private set

    val anchors = LightAnchors()

    /** Where Home's header ends, in screen widths from the top. The light behind it is gone there. */
    var headerEnd by mutableFloatStateOf(0.44f)

    /** From 0 to 1, how much Now Playing quiets the light behind lyrics and the queue. */
    internal var dim: () -> Float by mutableStateOf({ 0f })

    /** From 0 to 1, how much the light makes way for the words of the lyrics. */
    internal var reading: () -> Float by mutableStateOf({ 0f })

    /** From 0 to 1, how far the middle of the glass has left the cover's place, because no cover is there to hide it. */
    internal var glide: () -> Float by mutableStateOf({ 0f })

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

    /** True while something hides the light on Home completely, so it has no reason to move. */
    var isHomeCovered by mutableStateOf(false)

    /** True while Now Playing shows something that lets none of the light through. */
    var isNowPlayingCovered by mutableStateOf(false)

    /** True on a page that stays open for long, where the light moves in fewer pictures to spare the battery. */
    var isCalm by mutableStateOf(false)
    private var heldAt = 0.0
    private var skipped = 0.0

    /** True on pause, when the light needs no high refresh rate. */
    internal var isSlow by mutableStateOf(false)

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
 * It drifts while music plays, and on pause it sharpens and drifts on more slowly. It stops drawing when
 * nobody can see it, and stands still where animations are switched off. A new song only brings new colours, which blend in slowly. The shapes keep drifting as if
 * nothing had happened, so [isMoving] has to stay true while the next song loads.
 *
 * Only [place] is drawn. Null means that nobody can see the light, and it rests. [isHomeInView] tells
 * that Home can be seen behind Now Playing, which slides in or out over it. The light then goes on there too.
 * [isGrown] says whether the light should fill Now Playing or stay behind the header on Home.
 * While a [page] is open, the light behind the header has its colours. Now Playing always has the song's.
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
    isHomeInView: Boolean,
    page: LightPage? = null
): AppLight? {
    if (!isEnabled) return null
    val context = LocalContext.current
    var attempt by remember { mutableIntStateOf(0) }
    val light = remember(attempt) { AppLight(context) }
    DisposableEffect(light) { onDispose { light.renderer.release() } }
    // Now Playing gives a phone that failed once another try.
    LaunchedEffect(isGrown) { if (isGrown && !light.isAvailable) attempt++ }

    val shownPage = page?.takeUnless { isGrown }
    // Which page the colours on screen belong to, so that a change of page can be told from a new song.
    val colorsOf = remember { arrayOfNulls<Any>(2) }
    val changeMs = if (colorsOf[0] == shownPage?.key) SONG_CHANGE_MS else PAGE_CHANGE_MS
    SideEffect { colorsOf[0] = shownPage?.key }
    val colorSpec = tween<Color>(changeMs, easing = CubicBezierEasing(0.33f, 0f, 0.20f, 1f))
    val dominant = animateColorAsState(shownPage?.dominant ?: dominantColor, colorSpec, label = "light_dominant")
    val secondary = animateColorAsState(shownPage?.secondary ?: secondaryColor, colorSpec, label = "light_secondary")
    val softness = animateFloatAsState(
        targetValue = if (isMoving && LocalAmbientMotionEnabled.current) 1f else 0f,
        animationSpec = tween(if (isMoving) SOFTEN_MS else SHARPEN_MS, easing = FastOutSlowInEasing),
        label = "light_softness"
    )
    // Without a song there is still a little light behind the header, as on pause.
    val headerLight = animateFloatAsState(
        targetValue = if (isMoving) 1f else HOME_LIGHT_PAUSED,
        animationSpec = tween(HOME_WAKE_MS, easing = FastOutSlowInEasing),
        label = "light_behind_header"
    )
    val grown = animateFloatAsState(if (isGrown) 1f else 0f, DreaminMotion.standard(), label = "light_grown")
    val isSeen = when (place) {
        LightPlace.Home -> !light.isHomeCovered
        LightPlace.NowPlaying -> isHomeInView || !light.isNowPlayingCovered
        null -> false
    }
    light.clock = rememberPlaybackClock(isMoving && isSeen, restSpeed = if (isSeen) PAUSED_SPEED else 0f)
    light.isSlow = !isMoving || light.isCalm

    var covers by remember { mutableStateOf(plainCover(dominantColor, secondaryColor).let { LightCovers(it, it) }) }
    var isFirstCover by remember { mutableStateOf(true) }
    var songCover by remember { mutableStateOf(covers.to) }
    var pageCover by remember { mutableStateOf<Pair<Any, Bitmap>?>(null) }
    LaunchedEffect(songId, artworkUrl) {
        if (songId == null) return@LaunchedEffect
        songCover = loadCover(context, artworkUrl) ?: plainCover(dominantColor, secondaryColor)
    }
    LaunchedEffect(page?.key, page?.artworkUrl) {
        pageCover = page?.let { it.key to (loadCover(context, it.artworkUrl) ?: plainCover(it.dominant, it.secondary)) }
    }
    // Null while the page's cover is still loading. The light keeps its colours until then.
    val wantedCover = if (shownPage == null) songCover else pageCover?.takeIf { it.first == shownPage.key }?.second
    LaunchedEffect(wantedCover) {
        if (wantedCover == null || wantedCover === covers.to) return@LaunchedEffect
        val isOtherPage = colorsOf[1] != shownPage?.key
        colorsOf[1] = shownPage?.key
        covers = if (isFirstCover) LightCovers(wantedCover, wantedCover) else covers.changeTo(wantedCover, if (isOtherPage) PAGE_CHANGE_MS else SONG_CHANGE_MS)
        isFirstCover = false
    }
    LaunchedEffect(covers) { covers.mix.animateTo(1f, tween(covers.changeMs, easing = FastOutSlowInEasing)) }

    val background = remember(backgroundColor) { backgroundColor.toRgb() }
    val isHomeBehind by rememberUpdatedState(isHomeInView)
    fun frameFor(where: LightPlace, grownNow: Float): LightFrame {
        val anchors = light.anchors
        return LightFrame(
            place = where,
            alsoOnHome = where == LightPlace.NowPlaying && isHomeBehind && !light.isHomeCovered,
            time = light.drift.let { if (light.isCalm) floor(it * CALM_PICTURES) / CALM_PICTURES else it }.toFloat(),
            softness = softness.value,
            dim = if (where == LightPlace.NowPlaying) light.dim().coerceIn(0f, 1f) else 0f,
            reading = if (where == LightPlace.NowPlaying) light.reading().coerceIn(0f, 1f) else 0f,
            coverFrom = covers.from,
            coverTo = covers.to,
            coverMix = covers.mix.value,
            glass = glass,
            background = background,
            dominant = dominant.value.toRgb(),
            secondary = secondary.value.toRgb(),
            coverX = anchors.coverX,
            coverY = if (where == LightPlace.NowPlaying) lerp(anchors.coverY, ABOVE_THE_SCREEN, light.glide() * grownNow) else anchors.coverY,
            coverSize = anchors.coverSize,
            headerY = anchors.headerY,
            textY = anchors.textY,
            sourceX = lerp(0.5f, anchors.coverX, grownNow),
            sourceY = lerp(HOME_SOURCE_Y, anchors.coverY, grownNow),
            grown = grownNow,
            headerLight = headerLight.value,
            headerEnd = light.headerEnd,
            speed = light.clock.intensity
        )
    }

    // Sends a new frame only when something it depends on has changed. Once nobody can see the light,
    // its clock stops, nothing changes and nothing is drawn.
    val currentPlace by rememberUpdatedState(place)
    LaunchedEffect(light, background) {
        snapshotFlow {
            light.redraws
            currentPlace?.takeUnless { if (it == LightPlace.Home) light.isHeld else light.isNowPlayingCovered && !isHomeBehind }?.let { frameFor(it, grown.value.coerceIn(0f, 1f)) }
        }.collect { frame -> if (frame != null) light.renderer.submit(frame) }
    }
    // Android drops the picture when the app goes to the background, also that of a paused song.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { light.redraws++ }
    return light
}

/** Shows [light] on one of its screens. Give it the whole screen, also on Home, where it uses the top part. */
@Composable
fun LightView(light: AppLight, place: LightPlace, modifier: Modifier = Modifier) {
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
        val screenHeight = constraints.maxHeight
        val share = if (place == LightPlace.Home) homeViewHeight(light.headerEnd) * constraints.maxWidth / screenHeight.coerceAtLeast(1) else 1f
        key(light) {
            val listener = remember { LightSurfaceListener(light.renderer, place) }
            listener.screenHeight = screenHeight
            AndroidView(
                factory = { viewContext -> TextureView(viewContext).apply { surfaceTextureListener = listener } },
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(share.coerceAtMost(1f))
                    .graphicsLayer { alpha = shownAlpha.value },
                update = { view ->
                    val needsHighRate = !light.isSlow
                    view.post { view.requestHighestFrameRate(needsHighRate) }
                }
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
