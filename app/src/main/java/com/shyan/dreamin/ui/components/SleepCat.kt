package com.shyan.dreamin.ui.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.shyan.dreamin.R
import kotlin.math.min

// The logo's drawing is 512 units wide. This part of it holds the cat with its tail.
private const val ART_LEFT = 36f
private const val ART_TOP = 58f
/** The size of the cat with its tail. */
private const val SLEEP_CAT_WIDTH = 446f
private const val SLEEP_CAT_HEIGHT = 348f
private const val HEAD_LEFT = 118
private const val HEAD_TOP = 54
private const val TAIL_LEFT = 38
private const val TAIL_TOP = 200
private const val IMAGE_UNITS = 2f

/** The end of the tail that is always there, as a part of the whole tail. */
private const val TAIL_START = 0.105f
private const val TAIL_CUT_WIDTH = 46f
/** The tail with the bare strip on both sides of it, where it passes in front of the face. */
private const val TAIL_ROOM_WIDTH = 57f
private const val DOT_RADIUS = 4.6f
/** A dot disappears a little before the tail reaches it. */
private const val DOT_GAP = 0.045f

private val TAIL_X = floatArrayOf(399.1f, 413.1f, 427.5f, 442.7f, 457.2f, 465.1f, 462.7f, 454.8f, 443.9f, 431.9f, 419.5f, 406.6f, 393.4f, 379.9f, 366.2f, 352.3f, 338.3f, 324.1f, 309.8f, 295.3f, 280.8f, 266.2f, 251.5f, 236.7f, 221.7f, 206.7f, 191.6f, 176.4f, 161.1f, 145.8f, 130.5f, 115.3f, 100.5f, 86.3f, 73.4f, 63.5f, 57.7f, 55.7f, 59.8f, 68.1f, 76.3f)
private val TAIL_Y = floatArrayOf(230.7f, 224.4f, 219.3f, 220.0f, 224.8f, 237.1f, 252.1f, 265.2f, 276.0f, 285.6f, 294.5f, 302.9f, 310.7f, 317.9f, 324.8f, 331.4f, 337.6f, 343.5f, 349.0f, 354.2f, 359.0f, 363.7f, 368.1f, 372.1f, 375.6f, 378.6f, 381.1f, 383.2f, 384.7f, 385.3f, 384.5f, 382.0f, 378.0f, 372.2f, 364.1f, 352.4f, 338.3f, 323.1f, 308.5f, 295.6f, 282.7f)

/**
 * The cat of the app's logo as a timer. It sleeps all the time, and its tail grows round it with [passed]
 * (0 to 1), until it is the logo. The picture is as bright as [brightness]. Each of [dots] marks a place on
 * the way of the tail, from 0 to 1.
 */
@Composable
fun SleepCat(passed: () -> Float, brightness: () -> Float, dots: List<Float>, modifier: Modifier = Modifier) {
    val head = ImageBitmap.imageResource(R.drawable.sleep_cat_head)
    val tail = ImageBitmap.imageResource(R.drawable.sleep_cat_tail)
    val shape = remember { TailShape(TAIL_CUT_WIDTH) }
    val room = remember { TailShape(TAIL_ROOM_WIDTH) }
    // The tail cuts its way out of the face, so the cat needs a layer of its own.
    Canvas(modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
        val unit = min(size.width / SLEEP_CAT_WIDTH, size.height / SLEEP_CAT_HEIGHT)
        val light = brightness().coerceIn(0f, 1f)
        val dimmed = if (light < 1f) ColorFilter.tint(Color(light, light, light), BlendMode.Modulate) else null
        val reached = passed().coerceIn(0f, 1f)
        translate((size.width - SLEEP_CAT_WIDTH * unit) / 2f, (size.height - SLEEP_CAT_HEIGHT * unit) / 2f) {
            scale(unit, unit, Offset.Zero) {
                translate(-ART_LEFT, -ART_TOP) {
                    val end = TAIL_START + (1f - TAIL_START) * reached
                    image(head, HEAD_LEFT, HEAD_TOP, dimmed)
                    drawPath(room.upTo(end), Color.Black, blendMode = BlendMode.Clear)
                    if (reached >= 1f) {
                        image(tail, TAIL_LEFT, TAIL_TOP, dimmed)
                    } else {
                        clipPath(shape.upTo(end)) { image(tail, TAIL_LEFT, TAIL_TOP, dimmed) }
                    }
                    // Above the face, in the tail's own colour, which can be seen on the white and on the dark.
                    for (dot in dots) {
                        if (dot <= reached + DOT_GAP) continue
                        drawCircle(Color(0.55f * light, 0.36f * light, 0.96f * light), DOT_RADIUS, tailPoint(TAIL_START + (1f - TAIL_START) * dot))
                    }
                }
            }
        }
    }
}

private fun DrawScope.image(image: ImageBitmap, left: Int, top: Int, filter: ColorFilter?) = drawImage(
    image,
    dstOffset = IntOffset(left, top),
    dstSize = IntSize((image.width / IMAGE_UNITS).toInt(), (image.height / IMAGE_UNITS).toInt()),
    colorFilter = filter
)

private fun tailPoint(share: Float): Offset {
    val place = share.coerceIn(0f, 1f) * TAIL_X.lastIndex
    val i = place.toInt().coerceAtMost(TAIL_X.lastIndex - 1)
    val rest = place - i
    return Offset(TAIL_X[i] + (TAIL_X[i + 1] - TAIL_X[i]) * rest, TAIL_Y[i] + (TAIL_Y[i + 1] - TAIL_Y[i]) * rest)
}

/** The outline of the first part of the tail, with a round end like the logo's own. */
private class TailShape(width: Float) {
    private var share = -1f
    private var outline = Path()
    private val brush = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }

    fun upTo(newShare: Float): Path {
        if (newShare == share) return outline
        share = newShare
        val line = Path()
        val count = (newShare * TAIL_X.lastIndex).toInt()
        for (i in 0..count) if (i == 0) line.moveTo(TAIL_X[0], TAIL_Y[0]) else line.lineTo(TAIL_X[i], TAIL_Y[i])
        tailPoint(newShare).let { line.lineTo(it.x, it.y) }
        outline = android.graphics.Path().also { brush.getFillPath(line.asAndroidPath(), it) }.asComposePath()
        return outline
    }
}
