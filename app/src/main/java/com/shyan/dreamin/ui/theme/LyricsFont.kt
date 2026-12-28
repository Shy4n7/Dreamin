package com.shyan.dreamin.ui.theme

import android.content.Context
import android.content.res.Resources
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontStyle
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.core.content.res.ResourcesCompat
import com.shyan.dreamin.R

private const val WEIGHT = 800

@Volatile
private var loaded: FontFamily? = null

/**
 * The bold face of the lyrics: Inter, with Noto Sans Tamil for Tamil. Every other script, and Tamil too
 * before Android 10, comes from the phone's own fonts. Both licences are in assets/licenses.
 */
@Composable
fun lyricsFont(): FontFamily {
    val context = LocalContext.current
    return remember { loaded ?: load(context).also { loaded = it } }
}

private fun load(context: Context): FontFamily = try {
    val typeface = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) typefaceOf(context.resources, R.font.lyrics_inter, R.font.lyrics_noto_tamil)
    else ResourcesCompat.getFont(context, R.font.lyrics_inter)
    typeface?.let { FontFamily(it) } ?: DisplayFont
} catch (e: Exception) {
    android.util.Log.w("LyricsFont", "The phone's own font is used instead", e)
    DisplayFont
}

@RequiresApi(Build.VERSION_CODES.Q)
private fun typefaceOf(resources: Resources, main: Int, vararg others: Int): Typeface {
    fun family(id: Int) = android.graphics.fonts.FontFamily.Builder(Font.Builder(resources, id).setWeight(WEIGHT).build()).build()
    return Typeface.CustomFallbackBuilder(family(main))
        .apply { others.forEach { addCustomFallback(family(it)) } }
        .setStyle(FontStyle(WEIGHT, FontStyle.FONT_SLANT_UPRIGHT))
        .setSystemFallback("sans-serif")
        .build()
}
