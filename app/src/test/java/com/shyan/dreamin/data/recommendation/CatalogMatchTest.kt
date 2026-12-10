package com.shyan.dreamin.data.recommendation

import com.shyan.dreamin.data.model.Song
import org.junit.Assert.*
import org.junit.Test

class CatalogMatchTest {
    private fun s(id: String, t: String, a: String, d: Long = 0L) = Song(id, t, a, duration = d)

    @Test fun wrongTopHitRejected() {
        // search for "Hukum Anirudh" returned an unrelated song first and nothing better
        val hits = listOf(s("1", "Kaavaalaa", "Anirudh Ravichander, Shilpa Rao"))
        assertNull(CatalogMatch.pick("Hukum", "Anirudh Ravichander", hits))
    }
    @Test fun rightSongChosenFromList() {
        val hits = listOf(
            s("1", "Kaavaalaa", "Anirudh Ravichander, Shilpa Rao"),
            s("2", "Hukum - Thalaivar Alappara", "Anirudh Ravichander"),
            s("3", "Jailer Theme", "Anirudh Ravichander")
        )
        assertEquals("2", CatalogMatch.pick("Hukum", "Anirudh Ravichander", hits)?.id)
    }
    @Test fun exactMatchKept() {
        val hits = listOf(s("9", "Blinding Lights", "The Weeknd"))
        assertEquals("9", CatalogMatch.pick("Blinding Lights", "The Weeknd", hits, targetLanguage = "english")?.id)
    }
    @Test fun emptyInputs() {
        assertNull(CatalogMatch.pick("", "x", listOf(s("1", "a", "b"))))
        assertNull(CatalogMatch.pick("a", "b", emptyList()))
    }

    // ---- movie poster matching ----
    @Test fun soundtrackAlbumMatchesMovie() {
        assertTrue(CatalogMatch.movieNameMatches("Jailer (Original Motion Picture Soundtrack)", "Jailer"))
        assertTrue(CatalogMatch.movieNameMatches("Leo - Tamil", "Leo"))
        assertTrue(CatalogMatch.movieNameMatches("96", "96"))
    }
    @Test fun shortMovieNameDoesNotMatchLongerAlbum() {
        assertFalse(CatalogMatch.movieNameMatches("Kolamaavu Kokila (Original Motion Picture Soundtrack)", "Ko"))
        assertFalse(CatalogMatch.movieNameMatches("Vikram Vedha", "Vikram"))
        assertFalse(CatalogMatch.movieNameMatches("1996 Hits", "96"))
    }
    @Test fun stopwordOnlyMovieNeedsExactAlbum() {
        assertFalse(CatalogMatch.movieNameMatches("Soundtrack", "Music"))
    }
    @Test fun originalPreferredOverDubWhenNoLanguage() {
        val hits = listOf(s("d", "Chaleya (Tamil)", "Arijit Singh"), s("o", "Chaleya", "Arijit Singh, Shilpa Rao"))
        assertEquals("o", CatalogMatch.pick("Chaleya", "Arijit Singh", hits, targetLanguage = CatalogMatch.ORIGINAL_LANGUAGE)?.id)
    }
}
