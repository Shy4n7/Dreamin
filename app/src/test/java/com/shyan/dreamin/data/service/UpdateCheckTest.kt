package com.shyan.dreamin.data.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckTest {
    @Test fun onlyANewerVersionIsAnUpdate() {
        assertEquals("1.6", UpdateCheck.updateFor("1.6", "1.5"))
        assertEquals("1.10", UpdateCheck.updateFor("1.10", "1.9"))
        assertEquals("1.5.1", UpdateCheck.updateFor("1.5.1", "1.5"))
        assertEquals("2", UpdateCheck.updateFor("2", "1.9.9"))
        assertNull(UpdateCheck.updateFor("1.5", "1.5"))
        assertNull(UpdateCheck.updateFor("1.5.0", "1.5"))
        assertNull(UpdateCheck.updateFor("1.5", "1.6"))
        assertNull(UpdateCheck.updateFor("", "1.5"))
        assertNull(UpdateCheck.updateFor("1.6", "debug"))
    }

    @Test fun versionComesFromTheReleaseAddress() {
        assertEquals("1.5", UpdateCheck.versionIn("https://github.com/Shy4n7/Dreamin/releases/tag/v1.5"))
        // Where GitHub goes when there is no release, and other answers without a version.
        listOf("https://github.com/Shy4n7/Dreamin/releases", "https://github.com/login", "/releases/tag/v1.6-beta", null)
            .forEach { assertNull(UpdateCheck.versionIn(it)) }
    }

    @Test fun asksOnceADay() {
        val day = 24 * 60 * 60 * 1000L
        assertTrue(UpdateCheck.isDue(0L, 1_800_000_000_000L))
        assertFalse(UpdateCheck.isDue(1000L, 1000L + day - 1))
        assertTrue(UpdateCheck.isDue(1000L, 1000L + day))
        assertTrue("clock set back", UpdateCheck.isDue(day, 1000L))
    }

    @Test fun theAppKnowsItsOwnVersion() {
        assertEquals(java.io.File("../release/VERSION").readText().trim(), com.shyan.dreamin.BuildConfig.VERSION_NAME)
    }
}
