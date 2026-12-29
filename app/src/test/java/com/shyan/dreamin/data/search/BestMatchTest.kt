package com.shyan.dreamin.data.search

import com.shyan.dreamin.data.model.AlbumItem
import com.shyan.dreamin.data.model.BestResult
import com.shyan.dreamin.data.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BestMatchTest {
    private val spoken = listOf("tamil", "malayalam", "hindi")

    private fun song(title: String, album: String = title, plays: Long = 0, language: String = "tamil", id: String = title + album) =
        Song(id = id, title = title, album = album, playCount = plays, language = language)

    private fun film(title: String, songs: Int = 8, language: String = "tamil", year: String = "2018", artist: String = "Composer") =
        AlbumItem(id = title + language + year, title = title, songCount = songs, language = language, year = year, artist = artist)

    private fun titleOf(best: BestResult?) = when (best) {
        is BestResult.Movie -> "movie ${best.album.title}"
        is BestResult.Track -> "song ${best.song.title}"
        null -> null
    }

    @Test
    fun `a film's name finds the film and not its score`() {
        val albums = listOf(film("96 (Original Background Score)", songs = 18), film("96 (Original Motion Picture Soundtrack)", songs = 10), film("96 Medley", songs = 1))
        val songs = listOf(song("96 Medley", plays = 90_000), song("96 Get Together", plays = 20_000))
        assertEquals("movie 96 (Original Motion Picture Soundtrack)", titleOf(BestMatch.of("96", songs, albums, spoken)))
    }

    @Test
    fun `a film in many languages opens in the one the person listens to`() {
        val albums = listOf(film("Leo (Telugu)", language = "telugu"), film("Leo", language = "tamil"), film("Leo (Kannada)", language = "kannada"))
        assertEquals("movie Leo", titleOf(BestMatch.of("leo", emptyList(), albums, spoken)))
        assertEquals("movie Leo (Telugu)", titleOf(BestMatch.of("leo", emptyList(), albums, listOf("telugu"))))
    }

    @Test
    fun `a song's name finds the most played song`() {
        val songs = listOf(song("Selfie Pulla", "Kaththi", 4_757_706), song("Selfie Pulla (Remix)", "Party", 9_000_000))
        assertEquals("song Selfie Pulla", titleOf(BestMatch.of("selfie pulla", songs, listOf(film("Anirudh Love Anthems", songs = 20)), spoken)))
    }

    @Test
    fun `other spellings of the same sound count`() {
        assertEquals("movie Kadhal Kondaen", titleOf(BestMatch.of("kadhal kondein", emptyList(), listOf(film("Kadhal Kondaen")), spoken)))
    }

    @Test
    fun `a name of an artist, one letter or a word in many songs is no sure answer`() {
        val songs = listOf(song("Birthday", plays = 271_103), song("Birthday Bash", plays = 22_852_286))
        assertNull(BestMatch.of("birthday", songs, emptyList(), spoken))
        assertNull(BestMatch.of("a", listOf(song("A", plays = 50_000_000)), emptyList(), spoken))
        assertNull(BestMatch.of("yuvan shankar raja hits", listOf(song("Pogathey", plays = 9_000_000)), emptyList(), spoken))
        assertNull(BestMatch.of("", emptyList(), emptyList()))
    }

    @Test
    fun `a little known song counts when it is one of their own`() {
        val songs = listOf(song("Luxury", plays = 4_000, id = "own"))
        assertNull(BestMatch.of("luxury", songs, emptyList(), spoken))
        assertEquals("song Luxury", titleOf(BestMatch.of("luxury", songs, emptyList(), spoken, mine = setOf("own"))))
    }

    @Test
    fun `a song out of a collection finds its film among the albums`() {
        val fromMix = Song(id = "1", title = "Selfie Pulla (From \"Kaththi\")", album = "Celebrating Thalapathy Vijay", artist = "Vijay, Anirudh Ravichander", language = "tamil")
        val albums = listOf(film("Kaththi (Telugu)", language = "telugu"), film("Kaththi Sandai"), film("Kaththi"))
        assertEquals("Kaththi", BestMatch.filmOf(fromMix, albums, "mix")?.title)
        assertNull(BestMatch.filmOf(fromMix, albums.take(2), "mix"))
        assertNull(BestMatch.filmOf(fromMix.copy(title = "Selfie Pulla"), albums, "mix"))
        assertEquals("own", BestMatch.filmOf(song("Selfie Pulla", "Kaththi"), emptyList(), "own")?.id)
        assertNull(BestMatch.filmOf(song("Katchi Sera", "Katchi Sera"), albums, "single"))
    }

    @Test
    fun `someone who hears Tamil gets the Tamil film before a song from elsewhere`() {
        val song = song("Raja Rani", album = "Borbaad", plays = 5_000_000, language = "bengali")
        val albums = listOf(film("Raja Rani", language = "telugu"), film("Raja Rani"))
        assertEquals("movie Raja Rani", titleOf(BestMatch.of("raja rani", listOf(song), albums, spoken)))
        assertEquals("song Raja Rani", titleOf(BestMatch.of("raja rani", listOf(song.copy(playCount = 90_000_000)), albums, spoken)))
        // A Tamil song that few people play still keeps a film in another language off the top.
        val roja = song("Chinna Chinna Asai", album = "Roja", plays = 200_000)
        assertNull(BestMatch.of("chinna chinna aasai", listOf(roja), listOf(film("Chinna Chinna Aasai", language = "malayalam")), spoken))
    }

    @Test
    fun `an English song is not taken for a film with its name`() {
        val lovely = song("lovely (with Khalid)", album = "lovely", plays = 60_000_000, language = "english")
        assertEquals("song lovely (with Khalid)", titleOf(BestMatch.of("lovely", listOf(lovely), listOf(film("Lovely")), spoken)))
    }

    @Test
    fun `a film's very name beats a song that only sounds close`() {
        val close = song("Kaaka Kadha", plays = 3_000_000)
        assertEquals("movie Kaakha Kaakha", titleOf(BestMatch.of("kaakka kaakka", listOf(close), listOf(film("Kaakha Kaakha")), spoken)))
    }
}
