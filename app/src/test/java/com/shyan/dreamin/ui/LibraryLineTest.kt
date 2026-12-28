package com.shyan.dreamin.ui

import com.shyan.dreamin.ui.screens.savedLine
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryLineTest {
    @Test
    fun countsEverythingThatIsSaved() {
        assertEquals("3 playlists, 24 favourites, 7 downloads", savedLine(3, 24, 7))
    }

    @Test
    fun leavesOutWhatThereIsNoneOf() {
        assertEquals("1 playlist", savedLine(1, 0, 0))
        assertEquals("1 favourite, 1 download", savedLine(0, 1, 1))
        assertEquals("Nothing saved yet", savedLine(0, 0, 0))
    }
}
