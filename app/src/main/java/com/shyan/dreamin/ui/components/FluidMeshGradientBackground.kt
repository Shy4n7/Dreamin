package com.shyan.dreamin.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import kotlin.math.cos
import kotlin.math.sin

/**
 * 🌌 Fluid Liquid Mesh Background for NowPlaying & Playlist Screens.
 * 
 * Features:
 * - Harmonic Lissajous Fluid Orbits: Dual-frequency wave motion ($f_1=1.0, f_2=1.618$) for molten liquid deformation.
 * - Out-of-Phase Elliptical Stretch: Dynamic organic morphing simulating liquid surface tension.
 * - Header Mode & Zero-GC Scroll Parallax: Upper hero concentration with phase-deferred scroll offset sampling.
 * - Sub-Surface Atmospheric Blending: Multi-stop non-linear radial vignettes into dark obsidian.
 * - Cached gradients moved with draw transforms, so a frame allocates nothing.
 * - Painted at a quarter of the size and enlarged. Soft gradients look the same, and a phone has to
 *   fill 16 times fewer pixels for each of the layers.
 */
@Composable
fun FluidMeshGradientBackground(
    dominantColor: Color,
    secondaryColor: Color,
    accentColor: Color,
    backgroundColor: Color,
    isPlaying: Boolean = true,
    isHeaderMode: Boolean = false,
    scrollOffsetProvider: (() -> Float)? = null,
    modifier: Modifier = Modifier
) {
    // 🌊 2400ms Serene Liquid Watercolor Color Crossfade when tracks or playlists change
    val smoothColorSpec = tween<Color>(
        durationMillis = 2400,
        easing = CubicBezierEasing(0.33f, 0.0f, 0.20f, 1.0f)
    )

    val animDominant by animateColorAsState(
        targetValue = dominantColor,
        animationSpec = smoothColorSpec,
        label = "mesh_dominant"
    )

    val animSecondary by animateColorAsState(
        targetValue = secondaryColor,
        animationSpec = smoothColorSpec,
        label = "mesh_secondary"
    )

    val animAccent by animateColorAsState(
        targetValue = accentColor,
        animationSpec = smoothColorSpec,
        label = "mesh_accent"
    )

    val clock = rememberPlaybackClock(isPlaying, rampMillis = 1200)

    Box(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds()
            .paintedSmall(MESH_DOWNSCALE)
            .drawWithCache {
                val width = size.width
                val height = size.height

                // Custom non-linear atmospheric vignette depending on header mode
                val vignetteBrush = if (isHeaderMode) {
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to backgroundColor.copy(alpha = 0.05f),
                            0.20f to Color.Transparent,
                            0.45f to backgroundColor.copy(alpha = 0.35f),
                            0.70f to backgroundColor.copy(alpha = 0.70f),
                            0.90f to backgroundColor.copy(alpha = 0.95f),
                            1.00f to backgroundColor
                        ),
                        startY = 0f,
                        endY = height
                    )
                } else {
                    Brush.verticalGradient(
                        colorStops = arrayOf(
                            0.00f to backgroundColor.copy(alpha = 0.12f),
                            0.30f to Color.Transparent,
                            0.60f to backgroundColor.copy(alpha = 0.20f),
                            0.85f to backgroundColor.copy(alpha = 0.36f),
                            1.00f to backgroundColor.copy(alpha = 0.48f)
                        ),
                        startY = 0f,
                        endY = height
                    )
                }

                // In header mode: use only dominantColor (same hue as the waves) at low alpha
                // so the background tint matches the wave colour rather than mixing secondary/accent
                // into a muddy soup. Full-screen NowPlaying mode keeps the rich multi-colour orbs.
                val baseOrb1Alpha = if (isHeaderMode) 0.22f else 0.78f
                val baseOrb2Alpha = if (isHeaderMode) 0.14f else 0.68f
                val baseOrb3Alpha = if (isHeaderMode) 0.10f else 0.58f
                val baseCoreAlpha = if (isHeaderMode) 0.16f else 0.50f

                val orb2Source = if (isHeaderMode) animDominant else animSecondary
                val orb3Source = if (isHeaderMode) animDominant else animAccent
                val coreSource2 = if (isHeaderMode) animDominant else animSecondary

                // Each orb's gradient is built once per size or colour change, around the origin with
                // a fixed radius, and moved, scaled and stretched into place with a draw transform.
                // Scroll dimming goes through the draw alpha, so a frame allocates nothing.
                val orb1Brush = Brush.radialGradient(
                    colors = listOf(
                        animDominant.copy(alpha = baseOrb1Alpha),
                        animDominant.copy(alpha = baseOrb1Alpha * 0.54f),
                        animDominant.copy(alpha = baseOrb1Alpha * 0.18f),
                        Color.Transparent
                    ),
                    center = Offset.Zero,
                    radius = UNIT_RADIUS
                )
                val orb2Brush = Brush.radialGradient(
                    colors = listOf(
                        orb2Source.copy(alpha = baseOrb2Alpha),
                        orb2Source.copy(alpha = baseOrb2Alpha * 0.53f),
                        orb2Source.copy(alpha = baseOrb2Alpha * 0.18f),
                        Color.Transparent
                    ),
                    center = Offset.Zero,
                    radius = UNIT_RADIUS
                )
                val orb3Brush = Brush.radialGradient(
                    colors = listOf(
                        orb3Source.copy(alpha = baseOrb3Alpha),
                        orb3Source.copy(alpha = baseOrb3Alpha * 0.48f),
                        orb3Source.copy(alpha = baseOrb3Alpha * 0.14f),
                        Color.Transparent
                    ),
                    center = Offset.Zero,
                    radius = UNIT_RADIUS
                )
                val coreBrush = Brush.radialGradient(
                    colors = listOf(
                        animDominant.copy(alpha = baseCoreAlpha),
                        coreSource2.copy(alpha = baseCoreAlpha * 0.60f),
                        Color.Transparent
                    ),
                    center = Offset.Zero,
                    radius = UNIT_RADIUS
                )

                onDrawBehind {
                    val time = clock.seconds
                    val t1 = time * (2.0 * Math.PI / 28.0)
                    val t2 = time * (2.0 * Math.PI / 36.0)
                    val t3 = time * (2.0 * Math.PI / 32.0)
                    val pulse1 = (1.0 + 0.04 * sin(time * (2.0 * Math.PI / 10.0))).toFloat()
                    val pulse2 = (1.0 - 0.04 * sin(time * (2.0 * Math.PI / 13.0))).toFloat()

                    // Phase-deferred scroll parallax reading
                    val scrollY = (scrollOffsetProvider?.invoke() ?: 0f) / MESH_DOWNSCALE
                    val parallaxY = if (isHeaderMode) -scrollY * 0.38f else 0f
                    val scrollAlpha = if (isHeaderMode) {
                        (1f - (scrollY / (height * 0.55f))).coerceIn(0.15f, 1f)
                    } else 1.0f

                    // Base atmospheric background
                    drawRect(color = backgroundColor)

                    // Vertical offset anchor adjustments for header vs full screen
                    val yAnchor1 = if (isHeaderMode) 0.14 else 0.20
                    val yAnchor2 = if (isHeaderMode) 0.24 else 0.34
                    val yAnchor3 = if (isHeaderMode) 0.30 else 0.46
                    val coreYAnchor = if (isHeaderMode) 0.20f else 0.32f

                    // 1. Orb 1 (Dominant Color Aura - Closed Harmonic Lissajous Wave)
                    val orb1X = (0.48 + 0.22 * sin(t1) + 0.08 * cos(2.0 * t1)).toFloat() * width
                    val orb1Y = ((yAnchor1 + 0.12 * cos(t1) + 0.05 * sin(2.0 * t1)).toFloat() * height) + parallaxY
                    val orb1Radius = width * (if (isHeaderMode) 0.90f else 0.98f) * pulse1
                    val orb1ScaleX = 1f + 0.06f * sin(2.0 * t1).toFloat()
                    val orb1ScaleY = 1f + 0.06f * cos(2.0 * t1).toFloat()
                    drawOrb(orb1Brush, orb1X, orb1Y, orb1Radius, orb1ScaleX, orb1ScaleY, scrollAlpha)

                    // 2. Orb 2 (Secondary Color Aura - Closed Harmonic Lissajous Wave)
                    val orb2X = (0.58 + 0.20 * cos(t2) - 0.07 * sin(2.0 * t2)).toFloat() * width
                    val orb2Y = ((yAnchor2 + 0.13 * sin(t2) + 0.05 * cos(2.0 * t2)).toFloat() * height) + parallaxY
                    val orb2Radius = width * (if (isHeaderMode) 0.94f else 1.04f) * pulse2
                    val orb2ScaleX = 1f + 0.07f * cos(2.0 * t2).toFloat()
                    val orb2ScaleY = 1f + 0.07f * sin(2.0 * t2).toFloat()
                    drawOrb(orb2Brush, orb2X, orb2Y, orb2Radius, orb2ScaleX, orb2ScaleY, scrollAlpha)

                    // 3. Orb 3 (Accent Color Glow - Closed Harmonic Lissajous Wave)
                    val orb3X = (0.38 - 0.18 * sin(t3) + 0.06 * cos(2.0 * t3)).toFloat() * width
                    val orb3Y = ((yAnchor3 + 0.11 * cos(t3) - 0.05 * sin(2.0 * t3)).toFloat() * height) + parallaxY
                    val orb3Radius = width * (if (isHeaderMode) 0.84f else 0.94f) * pulse1
                    val orb3ScaleX = 1f + 0.05f * sin(2.0 * t3).toFloat()
                    val orb3ScaleY = 1f + 0.05f * cos(2.0 * t3).toFloat()
                    drawOrb(orb3Brush, orb3X, orb3Y, orb3Radius, orb3ScaleX, orb3ScaleY, scrollAlpha)

                    // 4. Luminous Center Ambient Core (Binds all 3 orbs into unified liquid atmosphere)
                    val coreX = width * 0.5f
                    val coreY = (height * coreYAnchor) + parallaxY
                    val coreRadius = width * (if (isHeaderMode) 1.05f else 1.15f)
                    drawOrb(coreBrush, coreX, coreY, coreRadius, 1f, 1f, scrollAlpha)

                    // 5. Atmospheric Vignette Overlay
                    drawRect(
                        brush = vignetteBrush,
                        size = size
                    )
                }
            }
    )
}

private const val UNIT_RADIUS = 1000f
private const val MESH_DOWNSCALE = 4

/** Fills the space, but draws into a picture [factor] times smaller that is then enlarged smoothly. */
private fun Modifier.paintedSmall(factor: Int): Modifier = this
    .layout { measurable, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        // Rounded up, so the enlarged picture always reaches the edges.
        val small = measurable.measure(Constraints.fixed((width + factor - 1) / factor, (height + factor - 1) / factor))
        layout(width, height) {
            small.placeWithLayer(0, 0) {
                scaleX = factor.toFloat()
                scaleY = factor.toFloat()
                transformOrigin = TransformOrigin(0f, 0f)
                compositingStrategy = CompositingStrategy.Offscreen
            }
        }
    }

/**
 * Draws a cached, origin-centred radial gradient as a circle of [radius] at ([x], [y]), stretched by
 * [scaleX]/[scaleY] around its centre. Gradient and circle are transformed together, which gives
 * exactly the same pixels as building a new gradient at that position.
 */
private fun DrawScope.drawOrb(
    brush: Brush,
    x: Float,
    y: Float,
    radius: Float,
    scaleX: Float,
    scaleY: Float,
    alpha: Float
) {
    val unit = radius / UNIT_RADIUS
    withTransform({
        translate(left = x, top = y)
        scale(scaleX = scaleX * unit, scaleY = scaleY * unit, pivot = Offset.Zero)
    }) {
        drawCircle(brush = brush, radius = UNIT_RADIUS, center = Offset.Zero, alpha = alpha)
    }
}
