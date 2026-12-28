package com.shyan.dreamin.ui.components

import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.shyan.dreamin.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

// The logo's drawing is 512 units wide. This part of it holds the cat with its tail.
private const val ART_LEFT = 36f
private const val ART_TOP = 58f
/** The size of the cat with its tail. */
private const val SLEEP_CAT_WIDTH = 446f
private const val SLEEP_CAT_HEIGHT = 348f
private const val HEAD_LEFT = 128
private const val HEAD_TOP = 60
private const val TAIL_LEFT = 38
private const val TAIL_TOP = 200
private const val IMAGE_UNITS = 2f

/** The end of the tail that is always there, as a part of the whole tail. */
private const val TAIL_START = 0.105f
private const val TAIL_CUT_WIDTH = 46f
private const val NEARLY_SHUT = 0.135f
private const val DOT_RADIUS = 4.6f
/** A dot disappears a little before the tail reaches it. */
private const val DOT_GAP = 0.045f

private val TAIL_X = floatArrayOf(399.1f, 413.1f, 427.5f, 442.7f, 457.2f, 465.1f, 462.7f, 454.8f, 443.9f, 431.9f, 419.5f, 406.6f, 393.4f, 379.9f, 366.2f, 352.3f, 338.3f, 324.1f, 309.8f, 295.3f, 280.8f, 266.2f, 251.5f, 236.7f, 221.7f, 206.7f, 191.6f, 176.4f, 161.1f, 145.8f, 130.5f, 115.3f, 100.5f, 86.3f, 73.4f, 63.5f, 57.7f, 55.7f, 59.8f, 68.1f, 76.3f)
private val TAIL_Y = floatArrayOf(230.7f, 224.4f, 219.3f, 220.0f, 224.8f, 237.1f, 252.1f, 265.2f, 276.0f, 285.6f, 294.5f, 302.9f, 310.7f, 317.9f, 324.8f, 331.4f, 337.6f, 343.5f, 349.0f, 354.2f, 359.0f, 363.7f, 368.1f, 372.1f, 375.6f, 378.6f, 381.1f, 383.2f, 384.7f, 385.3f, 384.5f, 382.0f, 378.0f, 372.2f, 364.1f, 352.4f, 338.3f, 323.1f, 308.5f, 295.6f, 282.7f)

/** The upper and lower edge of a closed eye in the logo. */
private class Eye(val isLeft: Boolean, val x: FloatArray, val upper: FloatArray, val lower: FloatArray)

private val EYES = listOf(
    Eye(
        true,
        floatArrayOf(165.8f, 170.3f, 174.9f, 179.5f, 184.0f, 188.6f, 193.2f, 197.8f, 202.3f, 206.9f, 211.5f, 216.0f, 220.6f, 225.2f, 229.8f),
        floatArrayOf(231.0f, 230.6f, 232.6f, 236.1f, 241.3f, 245.3f, 248.5f, 250.8f, 249.7f, 247.7f, 245.3f, 242.7f, 240.9f, 239.9f, 240.6f),
        floatArrayOf(239.5f, 245.7f, 251.2f, 257.3f, 262.0f, 265.0f, 266.8f, 267.0f, 266.3f, 264.7f, 262.6f, 259.9f, 257.0f, 252.5f, 250.1f)
    ),
    Eye(
        false,
        floatArrayOf(277.8f, 282.2f, 286.6f, 291.0f, 295.5f, 299.9f, 304.3f, 308.8f, 313.2f, 317.6f, 322.0f, 326.5f, 330.9f, 335.3f, 339.8f),
        floatArrayOf(238.2f, 237.7f, 238.5f, 240.0f, 242.9f, 245.3f, 246.7f, 247.4f, 245.9f, 242.6f, 237.8f, 233.7f, 230.6f, 228.5f, 229.1f),
        floatArrayOf(246.8f, 250.1f, 253.9f, 256.9f, 259.8f, 262.9f, 264.3f, 264.3f, 263.4f, 261.8f, 259.4f, 254.4f, 248.7f, 243.8f, 240.1f)
    )
)

/**
 * The cat of the app's logo as a timer: its tail grows round it with [passed] (0 to 1), its eyes are open
 * by [eyesOpen] (0 is the logo's own sleeping face), and the picture is as bright as [brightness]. Each of
 * [dots] marks a place on the way of the tail, from 0 to 1.
 */
@Composable
fun SleepCat(passed: () -> Float, eyesOpen: () -> Float, brightness: () -> Float, dots: List<Float>, modifier: Modifier = Modifier) {
    val head = ImageBitmap.imageResource(R.drawable.sleep_cat_head)
    val tail = ImageBitmap.imageResource(R.drawable.sleep_cat_tail)
    val shape = remember { TailShape() }
    Canvas(modifier) {
        val unit = min(size.width / SLEEP_CAT_WIDTH, size.height / SLEEP_CAT_HEIGHT)
        val light = brightness().coerceIn(0f, 1f)
        val dimmed = if (light < 1f) ColorFilter.tint(Color(light, light, light), BlendMode.Modulate) else null
        val reached = passed().coerceIn(0f, 1f)
        translate((size.width - SLEEP_CAT_WIDTH * unit) / 2f, (size.height - SLEEP_CAT_HEIGHT * unit) / 2f) {
            scale(unit, unit, Offset.Zero) {
                translate(-ART_LEFT, -ART_TOP) {
                    for (dot in dots) {
                        if (dot <= reached + DOT_GAP) continue
                        val at = tailPoint(TAIL_START + (1f - TAIL_START) * dot)
                        drawCircle(Color(0.72f * light, 0.61f * light, 0.98f * light), DOT_RADIUS, at)
                    }
                    image(head, HEAD_LEFT, HEAD_TOP, dimmed)
                    val open = eyesOpen().coerceIn(0f, 1f)
                    for (eye in EYES) eye(eye, open, light)
                    if (reached >= 1f) {
                        image(tail, TAIL_LEFT, TAIL_TOP, dimmed)
                    } else {
                        clipPath(shape.upTo(TAIL_START + (1f - TAIL_START) * reached)) { image(tail, TAIL_LEFT, TAIL_TOP, dimmed) }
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
private class TailShape {
    private var share = -1f
    private var outline = Path()
    private val brush = Paint().apply {
        style = Paint.Style.STROKE
        strokeWidth = TAIL_CUT_WIDTH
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

/** Opens the logo's closed eye. A lid that is half down hangs nearly flat and droops to the outside. */
private fun DrawScope.eye(eye: Eye, open: Float, light: Float) {
    val last = eye.x.lastIndex
    val middle = eye.x.average().toFloat()
    val upper = FloatArray(last + 1)
    val lower = FloatArray(last + 1)
    val x = FloatArray(last + 1)
    val lifted = ((open - 0.115f) / 0.025f).coerceIn(0f, 1f)
    val corners = (eye.upper[0] + eye.upper[last]) / 2f + 2f
    var highest = Float.MAX_VALUE
    for (i in 0..last) {
        val u = i * 2f / last - 1f
        val arch = sqrt(max(0f, 1f - abs(u).pow(2.3f)))
        val outwards = if (eye.isLeft) -u else u
        val flat = corners + (eye.upper[last] - eye.upper[0]) * 0.5f * u + (1f - open) * (5f * outwards + 3f) -
            (open - 0.12f) * 52f * arch.pow(0.9f) + 3f * (1f - arch)
        x[i] = middle + (eye.x[i] - middle) * (1f + 0.10f * open)
        lower[i] = eye.lower[i] + 7f * open * arch
        upper[i] = min(eye.upper[i] * (1f - lifted) + flat * lifted, lower[i] - 2f)
        highest = min(highest, eye.upper[i] - 44f * arch)
    }
    val lid = Path()
    for (i in 0..last) if (i == 0) lid.moveTo(x[0], upper[0]) else lid.lineTo(x[i], upper[i])
    for (i in last downTo 0) lid.lineTo(x[i], lower[i])
    lid.close()
    drawPath(lid, Color.Black)
    drawPath(lid, Color.Black, style = Stroke(2.4f, join = StrokeJoin.Round))
    if (open < NEARLY_SHUT) return
    val centre = Offset(middle, (highest + eye.lower.max() + 7f) / 2f + 6f)
    val radius = 23f + 5.5f * open
    val white = Color(0.9f * light, 0.9f * light, 0.91f * light)
    clipPath(lid) {
        drawCircle(white, radius, centre)
        drawOval(Color.Black, Offset(centre.x - 15f, centre.y - 18f), Size(30f, 36f))
        drawCircle(white, 4.2f, centre - Offset(6f, 9f))
    }
}
