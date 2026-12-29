package com.shyan.dreamin.data.local

import com.shyan.dreamin.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadIndexTest {
    private fun song(id: String, title: String, artist: String = "Anirudh Ravichander", sec: Int = 207, language: String = "tamil") =
        Song(id = id, title = title, artist = artist, duration = sec * 1000L, language = language)

    private val hukum = song("dl", "Hukum - Thalaivar Alappara (From \"Jailer\")")
    private val index = DownloadIndex(listOf(hukum, song("other", "Kaavaalaa", "Anirudh Ravichander, Shilpa Rao", 190)))

    @Test fun `the same id is downloaded`() = assertEquals("dl", index.idFor(song("dl", "anything", sec = 0)))

    @Test fun `the same song from another album is found`() {
        assertEquals("dl", index.idFor(song("album", "Hukum - Thalaivar Alappara", "Anirudh Ravichander, Super Subu", 208)))
        assertEquals("dl", index.idFor(song("yt_1", "Hukum - Thalaivar Alappara", language = "")))
        assertEquals("dl", index.resolvedId("album"))
    }

    @Test fun `a song that was looked up is still found by id after the downloads change`() {
        val album = song("album", "Hukum - Thalaivar Alappara", sec = 208)
        val before = DownloadIndex(emptyList<Song>() + song("other", "Kaavaalaa", sec = 190))
        assertNull(before.idFor(album))
        assertEquals("dl", DownloadIndex(listOf(hukum), asked = before.asked).resolvedId("album"))
    }

    @Test fun `another version is not`() {
        assertNull(index.idFor(song("telugu", "Hukum - Thalaivar Alappara (From \"Jailer\")", language = "telugu")))
        assertNull(index.idFor(song("remix", "Hukum - Thalaivar Alappara (Remix)")))
        assertNull(index.idFor(song("short", "Hukum - Thalaivar Alappara", sec = 190)))
        assertNull(index.idFor(song("cover", "Hukum - Thalaivar Alappara", "Some Cover Band")))
        assertNull(index.idFor(song("unknown", "Hukum - Thalaivar Alappara", sec = 0)))
        assertEquals("telugu", index.resolvedId("telugu"))
    }

    @Test fun `another song by the same artist is not`() =
        assertNull(index.idFor(song("x", "Jujubee", sec = 207)))

    @Test fun `a download whose version is unknown only counts for its own id`() {
        val old = DownloadIndex(listOf(hukum.copy(title = "Hukum", language = "")), unsure = setOf("dl"))
        assertTrue(old.contains(hukum))
        assertFalse(old.contains(hukum.copy(id = "album")))
    }
}
