package com.shyan.dreamin.ui

import com.shyan.dreamin.ui.components.shouldAskForBackgroundPlayback
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackgroundPlaybackPromptTest {

    @Test
    fun asksWhenMusicPlaysAndPhoneMayCloseTheApp() {
        assertTrue(shouldAskForBackgroundPlayback(isUnrestricted = false, alreadyAsked = false, isPlaying = true))
    }

    @Test
    fun neverAsksTwice() {
        assertFalse(shouldAskForBackgroundPlayback(isUnrestricted = false, alreadyAsked = true, isPlaying = true))
    }

    @Test
    fun skipsWhenAlreadyUnrestricted() {
        assertFalse(shouldAskForBackgroundPlayback(isUnrestricted = true, alreadyAsked = false, isPlaying = true))
    }

    @Test
    fun waitsUntilMusicPlays() {
        assertFalse(shouldAskForBackgroundPlayback(isUnrestricted = false, alreadyAsked = false, isPlaying = false))
    }
}
