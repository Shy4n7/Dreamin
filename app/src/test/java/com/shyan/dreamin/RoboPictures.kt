package com.shyan.dreamin

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.room.Room
import com.shyan.dreamin.data.local.*
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.data.rewind.*
import com.shyan.dreamin.ui.screens.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

abstract class RoboPictures {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    protected val context: Context by lazy { rule.activity.applicationContext }
    protected val titles = listOf("Enna Solla" to "Anirudh Ravichander", "Oh Oh" to "Anirudh Ravichander, Dhanush", "Magale" to "Sai Abhyankkar, Harini", "Selfie Pulla" to "Vijay, Anirudh Ravichander", "Jodi Nilave" to "Dhanush, Shweta Mohan",
        "Tak Bak" to "Anirudh Ravichander", "Thozhi" to "Govind Vasantha", "Nee Aaro" to "BK Harinarayanan", "Vellichadare" to "Sushin Shyam", "Amar" to "Hesham Abdul Wahab", "Unakke Nizhalaanen" to "Sushin Shyam, Vijaynarain", "Tu Mil Jaaye (From \"KING\") Extended Sunset Version" to "Shreya Ghoshal")
    protected val hues = listOf(0xFF605A9E, 0xFF6E9FC9, 0xFFE09512, 0xFFA8BC20, 0xFF3E9A8E, 0xFFC84B77, 0xFFD6B78A, 0xFF8428D4, 0xFF4F8049, 0xFF2E75B6, 0xFFA82020, 0xFF909098)

    protected fun cover(i: Int): String {
        val b = Bitmap.createBitmap(300, 300, Bitmap.Config.ARGB_8888); val c = Canvas(b); c.drawColor(hues[i % hues.size].toInt())
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66FFFFFF }; c.drawCircle(90f + 12 * i, 120f, 70f, p); p.color = 0x99000000.toInt(); c.drawRect(0f, 230f, 300f, 300f, p)
        val f = java.io.File(context.cacheDir, "cover$i.png"); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }; return "file://${f.path}"
    }
    protected val covers by lazy { titles.indices.map(::cover) }
    protected fun song(i: Int) = titles[i % titles.size].let { Song(id = "s$i", title = if (i < titles.size) it.first else "${it.first} ${i / titles.size + 1}", artist = it.second, artworkUrl = covers[i % titles.size], duration = 230_000L) }
    protected fun ms(date: LocalDate, h: Int, m: Int) = date.atTime(LocalTime.of(h, m)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    protected fun frames(n: Int) = repeat(n) { rule.mainClock.advanceTimeByFrame(); org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle(); if (it % 4 == 0) Thread.sleep(8) }
    protected fun shot(name: String) {
        val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()); looper.idle()
        val view = rule.activity.window.decorView
        val all = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        var result = -1
        android.view.PixelCopy.request(rule.activity.window, all, { result = it }, android.os.Handler(android.os.Looper.getMainLooper())); looper.idle()
        check(result == 0) { "no picture: $result" }
        val out = java.io.ByteArrayOutputStream(); Bitmap.createScaledBitmap(all, 720, 720 * all.height / all.width, true).compress(Bitmap.CompressFormat.JPEG, 90, out)
        android.util.Base64.encodeToString(out.toByteArray(), android.util.Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part -> println("SHOT $name %03d ".format(i) + part) }
    }


    /** Finger swipes, because performScrollTo waits for ever while the clock stands still. */
    protected fun toEnd() { repeat(5) { rule.onAllNodes(isRoot()).onLast().performTouchInput { swipeUp(startY = height * 0.7f, endY = height * 0.2f, durationMillis = 120) }; frames(40) } }
    protected fun back() { rule.activity.onBackPressedDispatcher.onBackPressed(); frames(20) }
    protected fun field(hint: String) = rule.onNode(hasSetTextAction() and hasContentDescription(hint))
}
