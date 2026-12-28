package com.shyan.dreamin.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.ui.components.AmbientSoundwaveHeader
import com.shyan.dreamin.ui.components.AppLight
import com.shyan.dreamin.ui.components.FluidMeshGradientBackground
import com.shyan.dreamin.ui.components.LightPlace
import com.shyan.dreamin.ui.components.LightView
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.LocalDreaminColors

/** How far the glow reaches from the top edge of the screen. */
private val GLOW_HEIGHT = 240.dp
private const val GLOW = 0.14f
/** How far a list moves until the header above it has folded away. */
internal const val HEADER_FOLD_PX = 110f
/** What the mesh takes for a header that has folded away. */
private const val MESH_FOLDED_PX = 400f

/**
 * The header that has the app's light behind it. Home and Library share one light that stands still while
 * the pages change over it, and the page on screen says here how much of its header is left.
 */
@Stable
class LitHeader {
    private var hiddenByPage: () -> Float by mutableStateOf({ 0f })
    private var scrolledByPage: () -> Boolean by mutableStateOf({ false })
    private var hiddenBefore by mutableFloatStateOf(0f)
    private val change = Animatable(1f)

    /** From 0, all of the light can be seen, to 1, the header has folded away. */
    val hidden: Float
        get() {
            val now = hiddenByPage()
            return if (change.value == 1f) now else hiddenBefore + (now - hiddenBefore) * change.value
        }

    val isScrolling: Boolean get() = scrolledByPage()

    /** Follows another page from now on. Its light fades over from what was on screen. */
    internal suspend fun follow(isScrolling: () -> Boolean, hidden: () -> Float) {
        hiddenBefore = this.hidden
        change.snapTo(0f)
        scrolledByPage = isScrolling
        hiddenByPage = hidden
        change.animateTo(1f, tween(DreaminMotion.DurationMedium, easing = FastOutSlowInEasing))
    }
}

/** Gives the light behind the header to this page while it [isShown]. */
@Composable
internal fun LitHeaderPage(header: LitHeader, isShown: Boolean, isScrolling: () -> Boolean, hidden: () -> Float) {
    val currentScrolling by rememberUpdatedState(isScrolling)
    val currentHidden by rememberUpdatedState(hidden)
    LaunchedEffect(header, isShown) {
        if (isShown) header.follow({ currentScrolling() }, { currentHidden() })
    }
}

/** How much of the header, the first thing in this list, has been scrolled away. */
internal fun LazyListState.headerFold(): Float =
    if (firstVisibleItemIndex == 0) (firstVisibleItemScrollOffset / HEADER_FOLD_PX).coerceIn(0f, 1f) else 1f

/**
 * The app's light behind the [header] of Home and Library. It fades out as the header folds away and
 * rests while the page scrolls. A faint, still glow keeps the header from being plain black then.
 */
@Composable
internal fun HeaderLight(light: AppLight, glowColor: Color, header: LitHeader, modifier: Modifier = Modifier) {
    LaunchedEffect(light, header) {
        try {
            snapshotFlow { header.isScrolling }.collect(light::hold)
        } finally {
            light.hold(false)
        }
    }
    LaunchedEffect(light, header) {
        try {
            snapshotFlow { header.hidden == 1f }.collect { light.isHomeCovered = it }
        } finally {
            light.isHomeCovered = false
        }
    }
    Box(modifier.fillMaxSize()) {
        LightView(light, LightPlace.Home, Modifier.graphicsLayer { alpha = 1f - header.hidden })
        HeaderGlow(glowColor)
    }
}

/**
 * The moving colours behind the [header] of Home and Library when the app's light is off or this phone
 * can't draw it. They dim as the header folds away.
 */
@Composable
internal fun HeaderMesh(
    dominantColor: Color,
    secondaryColor: Color,
    accentColor: Color,
    isPlaying: Boolean,
    header: LitHeader,
    modifier: Modifier = Modifier
) {
    val scrolled = { header.hidden * MESH_FOLDED_PX }
    Box(modifier.fillMaxSize()) {
        FluidMeshGradientBackground(
            dominantColor = dominantColor,
            secondaryColor = secondaryColor,
            accentColor = accentColor,
            backgroundColor = LocalDreaminColors.current.background,
            isPlaying = isPlaying,
            isHeaderMode = true,
            scrollOffsetProvider = scrolled
        )
        AmbientSoundwaveHeader(
            scrollOffsetProvider = scrolled,
            isPlaying = isPlaying,
            dynamicColor = dominantColor,
            primaryGlow = dominantColor,
            midPurple = secondaryColor
        )
    }
}

/** A faint glow from the top edge, in the colour of the playing song. */
@Composable
private fun HeaderGlow(color: Color) {
    val glow by animateColorAsState(color, DreaminMotion.ambient(), label = "header_glow")
    Spacer(
        Modifier
            .fillMaxWidth()
            .height(GLOW_HEIGHT)
            .drawBehind { drawRect(Brush.verticalGradient(listOf(glow.copy(alpha = GLOW), Color.Transparent))) }
    )
}

/**
 * Hides the rows that pass below a bar pinned to the top of a list, once [isPinned]. By then the light has
 * faded, so this paints what is left there, the background with the glow, and no edge of the bar shows.
 */
@Composable
internal fun Modifier.coversRowsWhen(glowColor: Color, isPinned: () -> Boolean): Modifier {
    val background = LocalDreaminColors.current.background
    val top = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
    return drawBehind {
        if (!isPinned()) return@drawBehind
        drawRect(background)
        drawRect(Brush.verticalGradient(listOf(glowColor.copy(alpha = GLOW), Color.Transparent), startY = -top, endY = GLOW_HEIGHT.toPx() - top))
    }
}
