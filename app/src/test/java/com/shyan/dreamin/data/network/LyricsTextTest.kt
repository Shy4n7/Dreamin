package com.shyan.dreamin.data.network

import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsTextTest {

    @Test
    fun keepsWordsThatContainTagLetters() {
        assertEquals("Lost Stars", LyricsText.cleanTitle("Lost Stars"))
        assertEquals("Ghost", LyricsText.cleanTitle("Ghost"))
        assertEquals("Songbird", LyricsText.cleanTitle("Songbird"))
        assertEquals("Away From Me", LyricsText.cleanTitle("Away From Me"))
    }

    @Test
    fun dropsMovieAndQualityTags() {
        assertEquals("Hosanna", LyricsText.cleanTitle("Hosanna (From \"Vinnaithaandi Varuvaayaa\")"))
        assertEquals("Vaathi Coming", LyricsText.cleanTitle("Vaathi Coming (From \"Master\""))
        assertEquals("Why This Kolaveri Di", LyricsText.cleanTitle("Why This Kolaveri Di (Full Song) [HD]"))
        assertEquals("Kanave Kanave", LyricsText.cleanTitle("Kanave Kanave - Official Video"))
        assertEquals("Hosanna", LyricsText.cleanTitle("Hosanna From \"VTV\""))
    }

    @Test
    fun keepsAHyphenatedTitleWithoutTags() {
        assertEquals("Arabic Kuthu - Halamithi Habibo", LyricsText.cleanTitle("Arabic Kuthu - Halamithi Habibo"))
    }

    @Test
    fun fallsBackToTheTitleWhenNothingIsLeft() {
        assertEquals("(Intro)", LyricsText.cleanTitle("(Intro)"))
    }

    @Test
    fun repeatedLineGetsEveryTimestamp() {
        val lines = LyricsText.parseLrc("[00:10.00]Verse\n[00:12.50][01:05.00]Chorus")
        assertEquals(listOf(10_000L, 12_500L, 65_000L), lines.map { it.timestampMs })
        assertEquals(listOf("Verse", "Chorus", "Chorus"), lines.map { it.text })
    }

    @Test
    fun appliesOffsetAndSkipsTagsAndBlankLines() {
        val lines = LyricsText.parseLrc("[ar:Someone]\n[offset:+500]\n[00:01.00]\n[00:02.00]Hello")
        assertEquals(1, lines.size)
        assertEquals(2_500L, lines[0].timestampMs)
    }
}
