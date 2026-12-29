package com.shyan.dreamin.viewmodel

import com.shyan.dreamin.data.service.SpotifyImportService
import com.shyan.dreamin.ui.screens.coversAcross
import com.shyan.dreamin.ui.screens.coversAfter
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FirstOpeningTest {
    private val id = "37i9dQZF1DX0XUfTFmNBRM"

    @Test
    fun `only a new install without anything in it gets the first opening`() = runTest {
        assertTrue(isNewInstall(5, 5, hasUsedApp = false) { false })
        assertFalse("updated", isNewInstall(5, 9, hasUsedApp = false) { false })
        assertFalse("a name or a song from before", isNewInstall(5, 5, hasUsedApp = true) { false })
        assertFalse("a playlist from before", isNewInstall(5, 5, hasUsedApp = false) { true })
    }

    @Test
    fun `finds the link in a text around it`() {
        val link = "https://open.spotify.com/playlist/$id?si=abc"
        assertEquals(link, SpotifyImportService.linkIn("Listen to this: $link"))
        assertEquals("https://spotify.link/xYz", SpotifyImportService.linkIn("mine\nhttps://spotify.link/xYz\nbye"))
        assertEquals("spotify:playlist:$id", SpotifyImportService.linkIn(" spotify:playlist:$id "))
        assertNull(SpotifyImportService.linkProblem(SpotifyImportService.linkIn("Listen to this: $link")))
        assertEquals("That isn't a Spotify playlist link", SpotifyImportService.linkProblem(SpotifyImportService.linkIn("see https://example.com/a")))
    }

    @Test
    fun `the sleeve fits short and long playlists`() {
        assertEquals(listOf(1, 1, 2, 2, 3, 4, 4), listOf(1, 3, 4, 8, 9, 16, 5000).map(::coversAcross))
        assertEquals(listOf(0, 5, 16), listOf(0, 118, 316).map { coversAfter(it, 316) })
        assertEquals(1, coversAfter(3, 3))
        assertEquals(0, coversAfter(0, 0))
        assertEquals(16, coversAfter(5000, 5000))
    }
}
