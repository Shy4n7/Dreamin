package com.shyan.dreamin

import android.content.Intent
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.shyan.dreamin.ui.components.LightAnchors
import com.shyan.dreamin.ui.components.LightBackground
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The glass light has one drawing thread, however many songs go by, and none once it is gone. */
@RunWith(AndroidJUnit4::class)
class SongSwitchLeakTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    private fun lightThreads() = Thread.getAllStackTraces().keys.count { it.name == "DreaminLight" && it.isAlive }

    @Test
    fun switchingSongsLeavesNothingBehind() {
        var song by mutableStateOf(0)
        var isOpen by mutableStateOf(true)
        val intent = Intent(instrumentation.targetContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = instrumentation.startActivitySync(intent) as MainActivity
        val anchors = LightAnchors()
        instrumentation.runOnMainSync {
            activity.setContent {
                if (isOpen) {
                    LightBackground(
                        songId = "song-$song", artworkUrl = null, dominantColor = Color(0xFF6C5CE7), secondaryColor = Color(0xFFE17055),
                        backgroundColor = Color.Black, isPlaying = true, anchors = anchors, tilt = { 0f }, dim = { 0f }, onUnavailable = {}
                    )
                }
            }
        }
        repeat(30) {
            instrumentation.runOnMainSync { song++ }
            Thread.sleep(150)
        }
        assertEquals("drawing threads after 30 songs", 1, lightThreads())

        instrumentation.runOnMainSync { isOpen = false }
        Thread.sleep(3000)
        assertEquals("drawing threads after closing", 0, lightThreads())
        activity.finish()
    }
}
