package com.shyan.dreamin.data.recommendation

import com.shyan.dreamin.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SameRecordingTest {
    private fun s(id: String, title: String, artist: String, sec: Long = 0L, language: String = "") =
        Song(id, title, artist, duration = sec * 1000L, language = language)

    private val hukum = s("want", "Hukum - Thalaivar Alappara (From \"Jailer\")", "Anirudh Ravichander", 207, "tamil")

    @Test fun anotherSongIsRefused() {
        assertNull(CatalogMatch.pickSameRecording(hukum, listOf(s("1", "Kaavaalaa", "Anirudh Ravichander, Shilpa Rao", 190))))
        assertNull(CatalogMatch.pickSameRecording(hukum, emptyList()))
    }

    @Test fun rightSongIsFoundBelowTheTopHit() {
        val hits = listOf(s("1", "Jailer Theme", "Anirudh Ravichander", 120), s("2", "Hukum - Thalaivar Alappara", "Anirudh Ravichander", 206))
        assertEquals("2", CatalogMatch.pickSameRecording(hukum, hits)?.id)
    }

    @Test fun remixAndCoverAreRefused() {
        val hits = listOf(
            s("1", "Hukum - Thalaivar Alappara (Remix)", "Anirudh Ravichander", 207),
            s("2", "Hukum - Thalaivar Alappara", "Some Cover Band", 188)
        )
        assertNull(CatalogMatch.pickSameRecording(hukum, hits))
        val remix = s("r", "Hukum (Remix)", "Anirudh Ravichander", 207)
        assertEquals("1", CatalogMatch.pickSameRecording(remix, hits.take(1))?.id)
    }

    @Test fun veryDifferentLengthIsRefused() {
        assertNull(CatalogMatch.pickSameRecording(hukum, listOf(s("1", "Hukum - Thalaivar Alappara", "Anirudh Ravichander", 60))))
    }

    @Test fun languageVersionIsKept() {
        val hindi = s("h", "Chaleya", "Arijit Singh", 200, "hindi")
        val tamil = s("t", "Chaleya (Tamil)", "Arijit Singh", 200, "tamil")
        assertEquals("h", CatalogMatch.pickSameRecording(hindi.copy(id = "want"), listOf(tamil, hindi))?.id)
        assertEquals("t", CatalogMatch.pickSameRecording(tamil.copy(id = "want"), listOf(hindi, tamil))?.id)
        assertNull(CatalogMatch.pickSameRecording(tamil.copy(id = "want"), listOf(hindi)))
    }

    @Test fun spellingAndSubtitlesDoNotMatter() {
        val kuthu = s("want", "Arabic Kuthu", "Anirudh Ravichander", 280, "tamil")
        assertEquals("1", CatalogMatch.pickSameRecording(kuthu, listOf(s("1", "Arabic Koothu - Halamithi Habibo", "Anirudh Ravichander", 279)))?.id)
        assertEquals("1", CatalogMatch.pickSameRecording(hukum.copy(title = "Hukum"), listOf(s("1", "Hukum Thalaivar Alappara", "Anirudh Ravichander", 207)))?.id)
    }

    @Test fun anotherSongFromTheSameArtistIsRefused() {
        val vaathi = s("want", "Vaathi Coming", "Anirudh Ravichander", 230, "tamil")
        assertNull(CatalogMatch.pickSameRecording(vaathi, listOf(s("1", "Vaathi Raid", "Anirudh Ravichander", 229))))
        val part1 = s("want", "Theme Part 1", "Anirudh Ravichander", 180)
        assertNull(CatalogMatch.pickSameRecording(part1, listOf(s("1", "Theme Part 2", "Anirudh Ravichander", 181))))
    }

    @Test fun titleInAnotherScriptNeedsTheSameLength() {
        val tamilScript = "\u0bb9\u0bc1\u0b95\u0bc1\u0bae\u0bcd"
        assertEquals("1", CatalogMatch.pickSameRecording(hukum, listOf(s("1", tamilScript, "Anirudh Ravichander", 208)))?.id)
        assertNull(CatalogMatch.pickSameRecording(hukum, listOf(s("1", tamilScript, "Anirudh Ravichander", 220))))
        assertNull(CatalogMatch.pickSameRecording(hukum, listOf(s("1", tamilScript, "Anirudh Ravichander"))))
    }

    @Test fun composerAndSingerCreditsAreTheSameSong() {
        val byComposer = s("want", "New York Nagaram", "A.R. Rahman", 379, "tamil")
        assertEquals("1", CatalogMatch.pickSameRecording(byComposer, listOf(s("1", "Newyork Nagaram", "Tanvi Shah", 380)))?.id)
        assertNull(CatalogMatch.pickSameRecording(byComposer, listOf(s("1", "New York Nagaram", "Tanvi Shah"))))
    }
}
