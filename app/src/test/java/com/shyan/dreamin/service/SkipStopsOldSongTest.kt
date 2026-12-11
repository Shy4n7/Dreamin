package com.shyan.dreamin.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SkipStopsOldSongTest {

    @Test
    fun stopsTheOldSongWhenSkippingWhilePlaying() {
        assertTrue(shouldSilenceOldSong(loadedSongId = "a", nextSongId = "b", isPlaying = true))
    }

    @Test
    fun leavesTheNaturalEndOfASongAlone() {
        assertFalse(shouldSilenceOldSong(loadedSongId = "a", nextSongId = "b", isPlaying = false))
    }

    @Test
    fun leavesTheSameSongPlaying() {
        assertFalse(shouldSilenceOldSong(loadedSongId = "a", nextSongId = "a", isPlaying = true))
    }

    @Test
    fun stopsWhateverIsPlayingWhenNothingIsTracked() {
        assertTrue(shouldSilenceOldSong(loadedSongId = null, nextSongId = "b", isPlaying = true))
    }
}
