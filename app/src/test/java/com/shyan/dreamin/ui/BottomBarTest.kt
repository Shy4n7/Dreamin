package com.shyan.dreamin.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.shyan.dreamin.ui.screens.readableOnDark
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomBarTest {
    @Test
    fun coloursOfDarkCoversAreLightenedForTheIcons() {
        for (cover in listOf(Color.Black, Color(0xFF3A0A0E), Color(0xFF10203A), Color(0xFF6C5CE7))) {
            // On the bar, which is nearly black, this is a contrast of at least 4.5 to 1.
            assertTrue("$cover", cover.readableOnDark().luminance() >= 0.26f)
        }
    }

    @Test
    fun coloursThatCanBeSeenStayAsTheyAre() {
        val green = Color(0xFF3CAA46)
        assertEquals(green, green.readableOnDark())
        assertEquals(Color.White, Color.White.readableOnDark())
    }
}
