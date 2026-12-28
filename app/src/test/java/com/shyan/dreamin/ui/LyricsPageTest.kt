package com.shyan.dreamin.ui

import com.shyan.dreamin.data.model.LyricLine
import com.shyan.dreamin.data.model.LyricsState
import com.shyan.dreamin.ui.screens.LyricsPage
import com.shyan.dreamin.ui.screens.needsTallLines
import com.shyan.dreamin.ui.screens.sungAt
import com.shyan.dreamin.ui.screens.toPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LyricsPageTest {
    private val lines = listOf(LyricLine(5_000L, "one"), LyricLine(9_000L, "two"), LyricLine(14_000L, "three"))

    @Test
    fun timedLinesFollowTheSong() {
        assertEquals(LyricsPage.Timed(lines), LyricsState.Success(lines).toPage())
        assertEquals(-1, lines.sungAt(4_999L))
        assertEquals(0, lines.sungAt(5_000L))
        assertEquals(1, lines.sungAt(13_999L))
        assertEquals(2, lines.sungAt(60_000L))
    }

    @Test
    fun wordsWithoutTimesAreOnlyShown() {
        assertEquals(LyricsPage.Untimed(listOf("one", "two", "three")), LyricsState.Success(lines, isSynced = false).toPage())
        assertEquals(LyricsPage.Untimed(listOf("one", "two")), LyricsState.Plain(" one\n\n two \n").toPage())
    }

    @Test
    fun nothingToReadIsMissing() {
        listOf(LyricsState.NotFound, LyricsState.Success(emptyList()), LyricsState.Success(emptyList(), isSynced = false), LyricsState.Plain(" \n "))
            .forEach { assertEquals(LyricsPage.Missing, it.toPage()) }
        listOf(LyricsState.Idle, LyricsState.Loading).forEach { assertEquals(LyricsPage.Loading, it.toPage()) }
    }

    @Test
    fun indianScriptsGetTallerLines() {
        assertTrue("மழை நிற்கும் வரை".needsTallLines())
        assertTrue("Oh மழை".needsTallLines())
        assertFalse("Stay a while, let it rain".needsTallLines())
    }
}
