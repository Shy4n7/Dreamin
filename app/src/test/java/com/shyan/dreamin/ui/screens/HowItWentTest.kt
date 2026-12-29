package com.shyan.dreamin.ui.screens

import com.shyan.dreamin.data.model.SpotifyImportState
import com.shyan.dreamin.data.service.SpotifyImportedTrack
import org.junit.Assert.assertEquals
import org.junit.Test

class HowItWentTest {
    private fun result(vararg missing: String) =
        SpotifyImportState.Success(1L, "Blue Pill", 40, 40 + missing.size, unmatchedTracks = missing.map { SpotifyImportedTrack(it, "Someone") })

    @Test
    fun `it names what is missing`() {
        assertEquals("It's in your Library now.", howItWent(result()))
        assertEquals("Not found: One, Two", howItWent(result("One", "Two")))
        assertEquals("Not found: One, Two and 3 more", howItWent(result("One", "Two", "Three", "Four", "Five")))
    }

    @Test
    fun `it says that it is looking and how that went`() {
        assertEquals("Looking again for One", howItWent(result("One").copy(isLookingAgain = true)))
        assertEquals("Looking again for 3 songs", howItWent(result("One", "Two", "Three").copy(isLookingAgain = true)))
        assertEquals("Still not found.", howItWent(result("One").copy(secondLook = "Still not found.")))
    }
}
