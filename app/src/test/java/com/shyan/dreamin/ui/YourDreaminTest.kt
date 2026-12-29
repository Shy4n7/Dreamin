package com.shyan.dreamin.ui

import com.shyan.dreamin.data.model.HomeLayout
import com.shyan.dreamin.data.model.HomeSection
import com.shyan.dreamin.data.model.Need
import com.shyan.dreamin.data.model.hasNews
import com.shyan.dreamin.data.model.needsOf
import com.shyan.dreamin.service.EqualizerUiState
import com.shyan.dreamin.ui.screens.backupDay
import com.shyan.dreamin.ui.screens.roomTaken
import com.shyan.dreamin.ui.screens.sectionsShown
import com.shyan.dreamin.ui.screens.soundName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset

class YourDreaminTest {
    private val today = LocalDate.of(2026, 12, 29)
    private fun day(date: LocalDate) = backupDay(date.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli(), today, ZoneOffset.UTC)

    @Test fun `only what is true needs the person`() {
        assertTrue(needsOf(null, isBatteryLimited = false).isEmpty())
        assertEquals(listOf(Need.Update("1.7"), Need.RunInBackground), needsOf("1.7", isBatteryLimited = true))
    }

    @Test fun `the dot goes once the page was seen and comes back for the next version`() {
        val needs = needsOf("1.7", isBatteryLimited = false)
        assertFalse("nothing before it is known what was seen", hasNews(needs, null, wasAskedToRun = true))
        assertTrue(hasNews(needs, emptySet(), wasAskedToRun = true))
        val seen = needs.map { it.key }.toSet()
        assertFalse(hasNews(needs, seen, wasAskedToRun = true))
        assertTrue(hasNews(needsOf("1.8", isBatteryLimited = false), seen, wasAskedToRun = true))
    }

    @Test fun `a new install has no dot before the first song`() {
        val needs = needsOf(null, isBatteryLimited = true)
        assertFalse(hasNews(needs, emptySet(), wasAskedToRun = false))
        assertTrue(hasNews(needs, emptySet(), wasAskedToRun = true))
    }

    @Test fun `the day of the last backup`() {
        assertEquals("Not yet", backupDay(null, today, ZoneOffset.UTC))
        assertEquals("Today", day(today))
        assertEquals("Yesterday", day(today.minusDays(1)))
        assertEquals("Dec 12", day(LocalDate.of(2026, 12, 12)))
        assertEquals("Dec 30, 2025", day(LocalDate.of(2025, 12, 30)))
    }

    @Test fun `the room that downloads take`() {
        assertEquals("None yet", roomTaken(0, 0))
        assertEquals("3 songs", roomTaken(3, 0))
        assertEquals("403 MB", roomTaken(42, 403_000_000))
        assertEquals("3.1 GB", roomTaken(316, 3_060_000_000))
    }

    @Test fun `the sections of Home`() {
        assertEquals("All 5 sections", sectionsShown(HomeLayout()))
        assertEquals("4 of 5 sections", sectionsShown(HomeLayout().hide(HomeSection.Trending)))
    }

    @Test fun `the sound that plays`() {
        assertEquals("Original", soundName(EqualizerUiState(isEnabled = false, selectedPresetName = "Rock")))
        assertEquals("Rock", soundName(EqualizerUiState(isEnabled = true, selectedPresetName = "Rock")))
    }
}
