package com.shyan.dreamin.ui

import com.shyan.dreamin.ui.screens.notLoadedWords
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CatCardTest {
    @Test fun `without internet it says what still plays`() {
        assertEquals("No internet. You can play your 42 downloads.", notLoadedWords(isOnline = false, downloads = 42))
        assertEquals("No internet. You can play your 1 download.", notLoadedWords(isOnline = false, downloads = 1))
        assertEquals("No internet. Songs you download play without it.", notLoadedWords(isOnline = false, downloads = 0))
    }

    @Test fun `ten words are enough`() {
        for (isOnline in listOf(true, false)) for (downloads in listOf(0, 1, 1000)) {
            assertTrue(notLoadedWords(isOnline, downloads).split(' ').size <= 10)
        }
    }
}
