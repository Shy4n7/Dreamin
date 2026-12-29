package com.shyan.dreamin.data.service

import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.recommendation.IntelliMatchEngine
import com.shyan.dreamin.data.recommendation.IntelliMatchEngine.MatchConfidence
import org.junit.Assert.*
import org.junit.Test

/** Edge cases found while testing playlist import and Spotify sync. */
class ImportEdgeCaseTest {

    // ---------- links ----------
    @Test
    fun clipboardBannerAcceptsEveryPlaylistLinkTheImporterAccepts() {
        val id = "37i9dQZF1DXcBWIGoYBM5M"
        for (link in listOf(
            "https://open.spotify.com/playlist/$id",
            "https://open.spotify.com/intl-ta/playlist/$id",
            "https://open.spotify.com/intl-pt-BR/playlist/$id?si=x",
            "spotify:playlist:$id",
            "Check this https://spotify.link/AbCdEf1234",
            "https://spoti.fi/3xyz",
        )) assertTrue("for $link", SpotifyImportService.looksLikePlaylistLink(link))
    }

    @Test
    fun clipboardBannerIgnoresAlbumsAndTracks() {
        assertFalse(SpotifyImportService.looksLikePlaylistLink("https://open.spotify.com/album/4aawyAB9vmqN3uQ7FjRGTy"))
        assertFalse(SpotifyImportService.looksLikePlaylistLink("https://open.spotify.com/track/11dFghVXANMlKmJXsNCbNl"))
    }

    @Test
    fun shortLinksAreRecognisedSoAnOfflineFailureIsNotCalledAnInvalidLink() {
        assertTrue(SpotifyImportService.isShortLink("https://spotify.link/AbCdEf1234"))
        assertFalse(SpotifyImportService.isShortLink("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M"))
    }

    // ---------- oEmbed fallback ----------
    @Test
    fun songTitlesContainingByStayWhole() {
        for (t in listOf("Stand By Me", "Bye Bye Bye", "Passing By", "Killing Me Softly - Sung by the Fugees cover")) {
            assertEquals("for \"$t\"", t, SpotifyImportService.parseOembedTitle(t).first)
        }
    }

    @Test
    fun oembedTitleWithSongByStillSplits() {
        assertEquals("Believer" to "Imagine Dragons",
            SpotifyImportService.parseOembedTitle("Believer - song and lyrics by Imagine Dragons"))
    }

    // ---------- pagination past the embed's 100 rows ----------
    @Test
    fun paginationStartsAfterEveryEmbedRowEvenWhenOneWasSkipped() {
        val all = (0 until 150).map { "spotify:track:${it.toString().padStart(22, '0')}" }
        // The embed covered 100 rows; one had a blank title and was skipped, so only 99 tracks were kept.
        val rest = SpotifyImportService.trackIdsBeyondEmbed(all, embedItemCount = 100)
        assertEquals(50, rest.size)
        assertEquals("100".padStart(22, '0'), rest.first())
    }

    // ---------- Spotify sync: is this track already in the playlist ----------
    private fun s(title: String, artist: String) = Song(id = title, title = title, artist = artist)

    @Test
    fun syncAddsANewSongWhoseTitleContainsAnExistingTitle() {
        assertFalse(IntelliMatchEngine.isSameSongAsAny("Love Story", "Taylor Swift", listOf(s("Love", "Taylor Swift"))))
        assertFalse(IntelliMatchEngine.isSameSongAsAny("Hello Again", "Adele", listOf(s("Hello", "Adele"))))
    }

    @Test
    fun aSavedSongWithNoArtistDoesNotHideEveryNewSong() {
        assertFalse(IntelliMatchEngine.isSameSongAsAny("Kadhal Rojave", "A.R. Rahman", listOf(s("Kadhal", ""))))
    }

    @Test
    fun syncStillRecognisesTheSameSong() {
        assertTrue(IntelliMatchEngine.isSameSongAsAny("Believer", "Imagine Dragons", listOf(s("Believer", "Imagine Dragons"))))
        assertTrue(IntelliMatchEngine.isSameSongAsAny("Kannaana Kanney", "D. Imman, Sid Sriram",
            listOf(s("Kannaana Kanne", "Sid Sriram, D. Imman"))))
    }

    @Test
    fun aPreparedPlaylistAnswersForEveryTrackLikeASingleLookup() {
        val songs = listOf(s("Believer", "Imagine Dragons"), s("Kannaana Kanne", "Sid Sriram, D. Imman"), s("Love", "Taylor Swift"), s("Kadhal", ""))
        val tracks = listOf("Believer (Remastered)" to "Imagine Dragons", "Kannaana Kanney" to "D. Imman, Sid Sriram",
            "Love Story" to "Taylor Swift", "Kadhal Rojave" to "A.R. Rahman", "Hello" to "Adele")
        val known = IntelliMatchEngine.KnownSongs(songs)
        assertEquals(listOf(true, true, false, false, false), tracks.map { (title, artist) -> known.contains(title, artist) })
        assertEquals(tracks.map { (title, artist) -> IntelliMatchEngine.isSameSongAsAny(title, artist, songs) },
            tracks.map { (title, artist) -> known.contains(title, artist) })
    }

    // ---------- learning memory ----------
    @Test
    fun learningKeyUsesTheSpotifyTitleAndPrimaryArtist() {
        assertEquals("kannaana kanney|d. imman",
            IntelliMatchEngine.learnedMatchSignature("Kannaana Kanney", "D. Imman, Sid Sriram"))
    }

    // ---------- matcher ----------
    @Test
    fun sameTitleByADifferentArtistIsOnlyASuggestion() {
        val c = Song(id = "z", title = "Stand", artist = "Patti Smith", duration = 200_000, language = "english")
        val res = IntelliMatchEngine.findBestMatch("Stand", "R.E.M.", 0L, listOf(c), "english")
        assertTrue("got ${res?.confidence}", res == null || res.confidence == MatchConfidence.LOW)
    }

    @Test
    fun coverWithTheSameLengthIsOnlyASuggestion() {
        val c = Song(id = "z", title = "Believer", artist = "Some Cover Band", duration = 204_000, language = "english")
        val res = IntelliMatchEngine.findBestMatch("Believer", "Imagine Dragons", 204_000, listOf(c), "english")
        assertTrue("got ${res?.confidence}", res == null || res.confidence == MatchConfidence.LOW)
    }

    @Test
    fun candidateWithNoArtistIsNotAnArtistMatch() {
        val c = Song(id = "z", title = "Kadhal Rojave", artist = "", duration = 0, language = "tamil")
        val res = IntelliMatchEngine.findBestMatch("Kadhal Rojave", "A.R. Rahman", 0L, listOf(c), "tamil")
        assertTrue("got ${res?.confidence}", res == null || res.confidence == MatchConfidence.LOW)
    }

    @Test
    fun rightSongByTheRightArtistIsStillAutoMatched() {
        val c = Song(id = "ok", title = "Believer", artist = "Imagine Dragons", duration = 204_000, language = "english")
        val res = IntelliMatchEngine.findBestMatch("Believer", "Imagine Dragons", 204_000, listOf(c), "english")
        assertEquals(MatchConfidence.HIGH, res?.confidence)
    }

    @Test
    fun unknownArtistFromTheFallbackCanStillAutoMatch() {
        val c = Song(id = "ok", title = "Believer", artist = "Imagine Dragons", duration = 204_000, language = "english")
        val res = IntelliMatchEngine.findBestMatch("Believer", "Unknown Artist", 204_000, listOf(c), "english")
        assertNotEquals(MatchConfidence.LOW, res?.confidence)
    }
}
