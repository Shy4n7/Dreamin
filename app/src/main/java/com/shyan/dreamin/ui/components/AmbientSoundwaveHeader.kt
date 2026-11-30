package com.shyan.dreamin.ui.components

import com.shyan.dreamin.ui.theme.LocalDreaminColors

import com.shyan.dreamin.ui.theme.DreaminMotion

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.blur
import androidx.compose.foundation.background
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * High-Performance Liquid Aurora Soundwave Header
 * 
 * 100% Mathematically Seamless & Continuous Animation:
 * - Monotonic Frame-Time Clock: Eliminates all loop resets and pop glitches.
 * - Inertial Speed Morphing: Play/pause state transitions accelerate/decelerate smoothly without restarting.
 * - Cached brushes and reused Path instances, so a frame allocates nothing.
 * - Stops its frame loop while Home is covered or reduced motion is on.
 * - Scroll Parallax: Compresses upward with graceful alpha fade on LazyColumn scroll.
 */
@Composable
fun AmbientSoundwaveHeader(
    modifier: Modifier = Modifier,
    height: Dp = 280.dp,
    scrollOffsetProvider: () -> Float = { 0f },
    isPlaying: Boolean = false,
    dynamicColor: Color? = null,
    primaryGlow: Color = LocalDreaminColors.current.primary,
    midPurple: Color = LocalDreaminColors.current.primaryDim,
    deepIndigo: Color = LocalDreaminColors.current.primaryDeep
) {
    val scrim = LocalDreaminColors.current.scrim
    // 1. Smooth Energy & Speed Interpolation (Inertial, no state resets)
    val targetSpeed = if (isPlaying) 1.25f else 0.72f
    val animatedSpeed by animateFloatAsState(
        targetValue = targetSpeed,
        animationSpec = tween(durationMillis = DreaminMotion.DurationAmbient, easing = FastOutSlowInEasing),
        label = "aurora_speed"
    )

    val targetEnergy = if (isPlaying) 1.20f else 0.80f
    val energyMultiplier by animateFloatAsState(
        targetValue = targetEnergy,
        animationSpec = tween(durationMillis = DreaminMotion.DurationAmbient, easing = FastOutSlowInEasing),
        label = "aurora_energy"
    )

    val targetPrimary = dynamicColor ?: primaryGlow
    val animatedPrimary by animateColorAsState(
        targetValue = targetPrimary,
        animationSpec = tween(durationMillis = DreaminMotion.DurationAmbient, easing = FastOutSlowInEasing),
        label = "aurora_primary"
    )

    val animatedMid by animateColorAsState(
        targetValue = dynamicColor?.copy(alpha = 0.85f) ?: midPurple,
        animationSpec = tween(durationMillis = DreaminMotion.DurationAmbient, easing = FastOutSlowInEasing),
        label = "aurora_mid"
    )

    // 2. Monotonic, pause-aware time. The frame loop stops entirely while Home is covered or the
    // system asks for reduced motion; the waves simply hold their shape until it resumes.
    val elapsedTime = rememberAmbientTime(active = LocalAmbientMotionEnabled.current) { animatedSpeed }

    // Pre-allocated reusable Path objects
    val backFill = remember { Path() }
    val backRidge = remember { Path() }
    val midFill = remember { Path() }
    val midRidge = remember { Path() }
    val frontFill = remember { Path() }
    val frontRidge = remember { Path() }

    val currentScrollOffset by rememberUpdatedState(scrollOffsetProvider)

    Box(modifier = modifier.fillMaxWidth().height(height)) {
        Spacer(
            modifier = Modifier
                .matchParentSize()
                .drawWithCache {
                    val width = size.width
                    val totalHeight = size.height
                    val k = density / DESIGN_DENSITY

                    // Brushes only change when the size or the song colours change. Scroll dimming is
                    // applied through the draw alpha instead of being baked into new brushes.
                    val glowBrush = Brush.radialGradient(
                        colors = listOf(
                            animatedPrimary.copy(alpha = 0.35f),
                            deepIndigo.copy(alpha = 0.18f),
                            Color.Transparent
                        ),
                        center = Offset(width * 0.5f, 0f),
                        radius = width * 0.95f
                    )
                    val backFillBrush = Brush.verticalGradient(
                        colors = listOf(
                            deepIndigo.copy(alpha = 0.72f),
                            animatedMid.copy(alpha = 0.35f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = totalHeight * 0.85f
                    )
                    val backRidgeBrush = Brush.horizontalGradient(
                        colors = listOf(
                            animatedMid.copy(alpha = 0.35f),
                            animatedMid.copy(alpha = 0.82f),
                            animatedPrimary.copy(alpha = 0.72f),
                            animatedMid.copy(alpha = 0.35f)
                        )
                    )
                    val midFillBrush = Brush.verticalGradient(
                        colors = listOf(
                            animatedMid.copy(alpha = 0.82f),
                            animatedPrimary.copy(alpha = 0.52f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = totalHeight * 0.72f
                    )
                    val midRidgeBrush = Brush.horizontalGradient(
                        colors = listOf(
                            animatedMid.copy(alpha = 0.55f),
                            animatedPrimary.copy(alpha = 1.0f),
                            animatedMid.copy(alpha = 0.60f)
                        )
                    )
                    val frontFillBrush = Brush.verticalGradient(
                        colors = listOf(
                            animatedPrimary.copy(alpha = 0.94f),
                            animatedPrimary.copy(alpha = 0.62f),
                            Color.Transparent
                        ),
                        startY = 0f,
                        endY = totalHeight * 0.58f
                    )
                    val bloomBrush = Brush.horizontalGradient(
                        colors = listOf(
                            animatedPrimary.copy(alpha = 0.40f),
                            animatedPrimary.copy(alpha = 0.85f),
                            animatedPrimary.copy(alpha = 0.40f)
                        )
                    )
                    // Specular sweep, centred on x = 0 and moved into place with a translation.
                    val sweepBrush = Brush.horizontalGradient(
                        colors = listOf(
                            animatedPrimary.copy(alpha = 0.6f),
                            Color.White.copy(alpha = 0.98f),
                            animatedPrimary.copy(alpha = 0.95f),
                            Color.White.copy(alpha = 0.85f),
                            animatedPrimary.copy(alpha = 0.5f)
                        ),
                        startX = -0.25f * width,
                        endX = 0.25f * width
                    )
                    val thinStroke = Stroke(width = 2.2.dp.toPx())
                    val midStroke = Stroke(width = 2.8.dp.toPx())
                    val bloomStroke = Stroke(width = 6.5.dp.toPx())

                    onDrawBehind {
                        val scrollOffset = currentScrollOffset()
                        // Extra dim when scrolled down (drops down to 0.28f, calm and moody)
                        val scrollAlpha = (1f - (scrollOffset / 200f) * 0.72f).coerceIn(0.28f, 1f)
                        // Gently anchored parallax, max 22% of total height
                        val parallaxY = -(scrollOffset * 0.10f).coerceIn(0f, totalHeight * 0.22f)

                        // Continuous time harmonic phases
                        val t = elapsedTime.doubleValue
                        val phase1 = t * 0.65
                        val phase2 = t * 0.92
                        val phase3 = t * 1.25

                        // Continuous specular shimmer sweep
                        val sweepProgress = ((t * 0.32) % 2.2).toFloat() - 0.6f
                        val energy = energyMultiplier

                        fun fourierOffset(phase: Double, harmonicOffset: Double, amp: Float): Float {
                            val theta = phase + harmonicOffset
                            val fundamental = sin(theta) * amp
                            val secondHarmonic = sin(theta * 2.2 + 1.3) * (amp * 0.28)
                            val thirdHarmonic = cos(theta * 3.6 + 2.7) * (amp * 0.14)
                            return ((fundamental + secondHarmonic + thirdHarmonic) * energy * k).toFloat()
                        }

                        // 0. Ambient sub-surface atmospheric glow
                        translate(top = parallaxY) {
                            drawRect(
                                brush = glowBrush,
                                topLeft = Offset(0f, -parallaxY),
                                size = size,
                                alpha = scrollAlpha
                            )
                        }

                        // Layer 1: back wave ribbon
                        backFill.reset()
                        backRidge.reset()
                        val baseBackY = (totalHeight * 0.56f) + parallaxY
                        val bStartY = baseBackY + fourierOffset(phase1, 0.0, 24f)
                        backFill.moveTo(0f, 0f)
                        backFill.lineTo(0f, bStartY)
                        backRidge.moveTo(0f, bStartY)
                        val bCp1x = width * 0.24f
                        val bCp1y = baseBackY + fourierOffset(phase1, 1.2, 48f) + 40f * k
                        val bCp2x = width * 0.72f
                        val bCp2y = baseBackY + fourierOffset(phase1, 2.8, 52f) - 45f * k
                        val bEndY = baseBackY + fourierOffset(phase1, 4.2, 30f)
                        backFill.cubicTo(bCp1x, bCp1y, bCp2x, bCp2y, width, bEndY)
                        backRidge.cubicTo(bCp1x, bCp1y, bCp2x, bCp2y, width, bEndY)
                        backFill.lineTo(width, 0f)
                        backFill.close()
                        drawPath(path = backFill, brush = backFillBrush, alpha = scrollAlpha)
                        drawPath(path = backRidge, brush = backRidgeBrush, alpha = scrollAlpha, style = thinStroke)

                        // Layer 2: mid wave ribbon
                        midFill.reset()
                        midRidge.reset()
                        val baseMidY = (totalHeight * 0.42f) + parallaxY
                        val mStartY = baseMidY + fourierOffset(phase2, 0.8, 30f)
                        midFill.moveTo(0f, 0f)
                        midFill.lineTo(0f, mStartY)
                        midRidge.moveTo(0f, mStartY)
                        val mCp1x = width * 0.32f
                        val mCp1y = baseMidY + fourierOffset(phase2, 2.2, 58f) - 50f * k
                        val mCp2x = width * 0.76f
                        val mCp2y = baseMidY + fourierOffset(phase2, 3.9, 52f) + 48f * k
                        val mEndY = baseMidY + fourierOffset(phase2, 5.1, 35f)
                        midFill.cubicTo(mCp1x, mCp1y, mCp2x, mCp2y, width, mEndY)
                        midRidge.cubicTo(mCp1x, mCp1y, mCp2x, mCp2y, width, mEndY)
                        midFill.lineTo(width, 0f)
                        midFill.close()
                        drawPath(path = midFill, brush = midFillBrush, alpha = scrollAlpha)
                        drawPath(path = midRidge, brush = midRidgeBrush, alpha = scrollAlpha, style = midStroke)

                        // Layer 3: front wave ribbon with specular shimmer
                        frontFill.reset()
                        frontRidge.reset()
                        val baseFrontY = (totalHeight * 0.28f) + parallaxY
                        val fStartY = baseFrontY + fourierOffset(phase3, 1.4, 28f)
                        frontFill.moveTo(0f, 0f)
                        frontFill.lineTo(0f, fStartY)
                        frontRidge.moveTo(0f, fStartY)
                        val fCp1x = width * 0.28f
                        val fCp1y = baseFrontY + fourierOffset(phase3, 3.1, 55f) + 46f * k
                        val fCp2x = width * 0.68f
                        val fCp2y = baseFrontY + fourierOffset(phase3, 4.6, 60f) - 44f * k
                        val fEndY = baseFrontY + fourierOffset(phase3, 0.2, 32f)
                        frontFill.cubicTo(fCp1x, fCp1y, fCp2x, fCp2y, width, fEndY)
                        frontRidge.cubicTo(fCp1x, fCp1y, fCp2x, fCp2y, width, fEndY)
                        frontFill.lineTo(width, 0f)
                        frontFill.close()
                        drawPath(path = frontFill, brush = frontFillBrush, alpha = scrollAlpha)

                        // Pass 1: diffuse ambient neon bloom
                        drawPath(path = frontRidge, brush = bloomBrush, alpha = scrollAlpha, style = bloomStroke)

                        // Pass 2: white-hot specular core. The ridge is shifted into the sweep's
                        // frame so the cached gradient can be reused every frame.
                        val sweepX = sweepProgress * width
                        frontRidge.translate(Offset(-sweepX, 0f))
                        translate(left = sweepX) {
                            drawPath(path = frontRidge, brush = sweepBrush, alpha = scrollAlpha, style = thinStroke)
                        }
                    }
                }
        )

        // Frosted dark vignette overlay on scroll. Only its visibility is decided in composition;
        // the alpha follows the scroll in the draw phase.
        val showFrost by remember { derivedStateOf { currentScrollOffset() / 140f > 0.01f } }
        if (showFrost) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { alpha = (currentScrollOffset() / 140f).coerceIn(0f, 0.78f) }
                    .blur(24.dp)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                scrim.copy(alpha = 0.70f),
                                scrim.copy(alpha = 0.50f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }
    }
}
