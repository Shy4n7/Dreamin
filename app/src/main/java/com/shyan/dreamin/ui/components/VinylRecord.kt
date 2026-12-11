package com.shyan.dreamin.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp

/** Turntable speed: a calm 20 turns a minute, slower than a real 33 so the label stays readable. */
private const val RECORD_DEGREES_PER_SECOND = 120.0
private const val LABEL_FRACTION = 0.42f
private const val SPINDLE_FRACTION = 0.035f
private const val GROOVE_COUNT = 26

/** Rotation of the record after [seconds] of playback, kept in 0 until 360. */
fun recordAngle(seconds: Double): Float = ((seconds * RECORD_DEGREES_PER_SECOND) % 360.0).toFloat()

/**
 * A vinyl record whose center label is [label] (the song's cover). It turns while music plays and
 * stops where it is on pause. The light on the grooves does not turn, so the record reads as
 * spinning under a fixed lamp. [accent] tints the rim light and the label ring.
 */
@Composable
fun VinylRecord(
    isPlaying: Boolean,
    accent: Color,
    modifier: Modifier = Modifier,
    label: @Composable () -> Unit
) {
    val clock = rememberPlaybackClock(isPlaying = isPlaying)
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val labelSize = maxWidth * LABEL_FRACTION
        // The turning part: grooves, label and spindle.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    rotationZ = recordAngle(clock.seconds)
                    transformOrigin = TransformOrigin.Center
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = size.minDimension / 2f
                val c = center
                drawCircle(
                    brush = Brush.radialGradient(
                        0f to Color(0xFF1A1A24),
                        0.55f to Color(0xFF0E0E14),
                        1f to Color(0xFF07070A),
                        center = c,
                        radius = r
                    ),
                    radius = r,
                    center = c
                )
                val inner = r * (LABEL_FRACTION + 0.06f)
                val outer = r * 0.96f
                for (i in 0 until GROOVE_COUNT) {
                    val t = i / (GROOVE_COUNT - 1f)
                    drawCircle(
                        color = Color.White.copy(alpha = if (i % 5 == 0) 0.07f else 0.035f),
                        radius = inner + (outer - inner) * t,
                        center = c,
                        style = Stroke(width = 1.dp.toPx())
                    )
                }
                // A short marker so the turning is visible even on a plain label.
                drawLine(
                    color = Color.White.copy(alpha = 0.10f),
                    start = Offset(c.x, c.y - outer),
                    end = Offset(c.x, c.y - inner),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            Box(
                modifier = Modifier
                    .size(labelSize)
                    .clip(CircleShape),
                contentAlignment = Alignment.Center
            ) {
                label()
            }
            Canvas(modifier = Modifier.size(labelSize)) {
                val r = size.minDimension / 2f
                drawCircle(color = accent.copy(alpha = 0.85f), radius = r - 1.dp.toPx(), style = Stroke(width = 2.dp.toPx()))
                drawCircle(color = Color(0xFF07070A), radius = r * SPINDLE_FRACTION / LABEL_FRACTION * 2f)
                drawCircle(color = Color.White.copy(alpha = 0.55f), radius = r * SPINDLE_FRACTION / LABEL_FRACTION)
            }
        }
        // The fixed lamp: two soft highlights across the grooves and an accent rim.
        Canvas(modifier = Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            val c = center
            drawArc(
                brush = Brush.sweepGradient(
                    0.00f to Color.Transparent,
                    0.08f to Color.White.copy(alpha = 0.10f),
                    0.16f to Color.Transparent,
                    0.50f to Color.Transparent,
                    0.58f to Color.White.copy(alpha = 0.07f),
                    0.66f to Color.Transparent,
                    1.00f to Color.Transparent,
                    center = c
                ),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = true,
                topLeft = Offset(c.x - r, c.y - r),
                size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f)
            )
            drawCircle(
                color = lerp(accent, Color.White, 0.2f).copy(alpha = 0.35f),
                radius = r - 1.dp.toPx(),
                center = c,
                style = Stroke(width = 1.5.dp.toPx())
            )
        }
    }
}

/**
 * A tonearm that rests on the record while music plays and lifts off on pause. Its pivot sits at
 * the top right corner of the box it is given.
 */
@Composable
fun Tonearm(
    engaged: Boolean,
    modifier: Modifier = Modifier
) {
    val reduced = LocalReducedMotion.current
    val swing by animateFloatAsState(
        targetValue = if (engaged) 0f else -14f,
        animationSpec = if (reduced) spring(stiffness = Spring.StiffnessHigh) else spring(
            dampingRatio = Spring.DampingRatioLowBouncy,
            stiffness = Spring.StiffnessVeryLow
        ),
        label = "tonearm_swing"
    )
    Canvas(
        modifier = modifier.graphicsLayer {
            rotationZ = swing
            transformOrigin = TransformOrigin(0.86f, 0.10f)
        }
    ) {
        val pivot = Offset(size.width * 0.86f, size.height * 0.10f)
        val elbow = Offset(size.width * 0.80f, size.height * 0.62f)
        val head = Offset(size.width * 0.58f, size.height * 0.86f)
        val armColor = Color(0xFFC9C6D6)
        val armWidth = 4.dp.toPx()
        drawCircle(color = Color(0xFF242436), radius = 14.dp.toPx(), center = pivot)
        drawCircle(color = armColor, radius = 8.dp.toPx(), center = pivot)
        drawLine(armColor, pivot, elbow, strokeWidth = armWidth, cap = StrokeCap.Round)
        drawLine(armColor, elbow, head, strokeWidth = armWidth, cap = StrokeCap.Round)
        // Headshell.
        val shellEnd = Offset(head.x - 10.dp.toPx(), head.y + 6.dp.toPx())
        drawLine(armColor, head, shellEnd, strokeWidth = 9.dp.toPx(), cap = StrokeCap.Round)
    }
}

/** The small square sleeve that sits beside the record, with a thin edge so it reads as card. */
@Composable
fun RecordSleeve(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(10.dp))
            .background(Color(0xFF14141E)),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
