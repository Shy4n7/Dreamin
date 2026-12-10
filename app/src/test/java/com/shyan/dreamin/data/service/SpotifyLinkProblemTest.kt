package com.shyan.dreamin.data.service

import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SpotifyLinkProblemTest {

    @Test
    fun `blank text asks for a link`() {
        assertEquals("Paste a Spotify playlist link", SpotifyImportService.linkProblem("   "))
    }

    @Test
    fun `playlist links in every accepted form pass`() {
        listOf(
            "https://open.spotify.com/playlist/37i9dQZF1DX4WYpdgoIcn6?si=abc123",
            "open.spotify.com/intl-de/playlist/37i9dQZF1DX4WYpdgoIcn6",
            "spotify:playlist:37i9dQZF1DX4WYpdgoIcn6",
            "Check this out https://open.spotify.com/playlist/37i9dQZF1DX4WYpdgoIcn6 so good",
            "https://spotify.link/AbCdEf123",
            "https://spoti.fi/3xyz"
        ).forEach { assertNull(SpotifyImportService.linkProblem(it), it) }
    }

    @Test
    fun `other Spotify links say what they are`() {
        assertEquals(
            "That's an album link. Paste a playlist link instead.",
            SpotifyImportService.linkProblem("https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy")
        )
        assertEquals(
            "That's a track link. Paste a playlist link instead.",
            SpotifyImportService.linkProblem("https://open.spotify.com/intl-en/track/4uLU6hMCjMI75M1A2tKUQC?si=x")
        )
        assertEquals(
            "That's an artist link. Paste a playlist link instead.",
            SpotifyImportService.linkProblem("spotify:artist:0OdUWJ0sBjDrqHygGUXeCF")
        )
    }

    @Test
    fun `anything else is refused, including a playlist id that is too short`() {
        assertEquals("That isn't a Spotify playlist link", SpotifyImportService.linkProblem("https://example.com/playlist"))
        assertEquals("That isn't a Spotify playlist link", SpotifyImportService.linkProblem("https://open.spotify.com/playlist/short"))
        assertEquals("That isn't a Spotify playlist link", SpotifyImportService.linkProblem("hello"))
    }
}
