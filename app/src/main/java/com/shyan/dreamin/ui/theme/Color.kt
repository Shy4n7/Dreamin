package com.shyan.dreamin.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color

@Immutable
data class DreaminColors(
    val background: Color,
    val surfaceContainer: Color,
    val surfaceHigh: Color,
    val surfaceHighest: Color,
    val surfaceBright: Color,
    val primary: Color,
    val primaryDim: Color,
    val primaryDeep: Color,
    val secondary: Color,
    val tertiary: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val onSurfaceLow: Color,
    val outlineVariant: Color,
    val error: Color,
    val onErrorContainer: Color,
    val success: Color,
    val onPrimary: Color,
    val scrim: Color,
    val sheenWarm: Color,
    val sheenCool: Color,
    val meshDominant: Color,
    val meshSecondary: Color,
    val meshAccent: Color,
    val brandYoutube: Color
)

val SonicNocturneColors = DreaminColors(
    background = Color(0xFF07070A),
    surfaceContainer = Color(0xFF0F0F16),
    surfaceHigh = Color(0xFF14141E),
    surfaceHighest = Color(0xFF1C1C2A),
    surfaceBright = Color(0xFF242436),
    primary = Color(0xFF8B5CF6),
    primaryDim = Color(0xFF6D28D9),
    primaryDeep = Color(0xFF2E1065),
    secondary = Color(0xFF06B6D4),
    tertiary = Color(0xFFEC4899),
    onSurface = Color.White.copy(alpha = 0.96f),
    onSurfaceVariant = Color.White.copy(alpha = 0.65f),
    onSurfaceLow = Color.White.copy(alpha = 0.38f),
    outlineVariant = Color.White.copy(alpha = 0.08f),
    error = Color(0xFFF43F5E),
    onErrorContainer = Color(0xFFFF8A80),
    success = Color(0xFF00E676),
    onPrimary = Color.White,
    scrim = Color(0xFF080511),
    sheenWarm = Color(0xFFFF80BF),
    sheenCool = Color(0xFF80D8FF),
    meshDominant = Color(0xFF6C5CE7),
    meshSecondary = Color(0xFF8E44AD),
    meshAccent = Color(0xFF4A235A),
    brandYoutube = Color(0xFFFF0000)
)

val LocalDreaminColors = compositionLocalOf { SonicNocturneColors }

/**
 * The song's cover color made safe for text and icons on the app's near black background: hue
 * and saturation stay, and lightness is raised to at least [minLightness] (HSL). Pure Kotlin so
 * it runs in unit tests.
 */
fun readableAccentOnDark(argb: Int, minLightness: Float = 0.62f): Int {
    val r = ((argb shr 16) and 0xFF) / 255f
    val g = ((argb shr 8) and 0xFF) / 255f
    val b = (argb and 0xFF) / 255f
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val l = (max + min) / 2f
    if (l >= minLightness) return argb or (0xFF shl 24)
    val d = max - min
    val s = if (d == 0f) 0f else d / (1f - kotlin.math.abs(2f * l - 1f))
    val h = when {
        d == 0f -> 0f
        max == r -> 60f * (((g - b) / d) % 6f)
        max == g -> 60f * (((b - r) / d) + 2f)
        else -> 60f * (((r - g) / d) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    val newL = minLightness
    val c = (1f - kotlin.math.abs(2f * newL - 1f)) * s
    val x = c * (1f - kotlin.math.abs((h / 60f) % 2f - 1f))
    val m = newL - c / 2f
    val (r1, g1, b1) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun ch(v: Float) = ((v + m) * 255f).let { kotlin.math.round(it) }.toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (ch(r1) shl 16) or (ch(g1) shl 8) or ch(b1)
}
