package com.shyan.dreamin.data.model

import com.shyan.dreamin.ui.screens.movieLine
import com.shyan.dreamin.ui.screens.plainName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchPageTest {
    private fun song(title: String, album: String) = Song(id = "$title/$album", title = title, album = album)
    private val film = AlbumItem(id = "a", title = "Bigil", songCount = 5, artist = "A.R. Rahman", language = "tamil", year = "2019")
    private val filmSongs = listOf("Singappenney", "Verithanam", "Unakaga", "Maathare", "Bigil Bigil Bigiluma").map { song(it, "Bigil") }
    private val found = listOf(song("Bigil Gana", "Bigil Gana"), song("Verithanam (From \"Bigil\")", "Pongal"), filmSongs[0], song("Thalapathy Bigil", "Thalapathy Bigil"))
    private val loading = SearchTop("bigil", BestResult.Movie(film), isMovieLoading = true)
    private val loaded = loading.copy(movie = AlbumDetail(id = "a", title = "Bigil", songs = filmSongs), isMovieLoading = false)

    @Test
    fun `the rows for the film's songs are there before the songs, and nothing below them changes`() {
        val before = loading.sections(found, listOf(film))
        val after = loaded.sections(found, listOf(film))
        assertEquals(4, before.movieRows)
        assertTrue(before.movieSongs.isEmpty())
        assertEquals(before.copy(movieSongs = filmSongs.take(4)), after)
        assertEquals(listOf("Bigil Gana", "Thalapathy Bigil"), after.songs.map { it.title })
        assertTrue(after.albums.isEmpty())
    }

    @Test
    fun `the best song is not listed again, and its film's songs come back when the film did not load`() {
        val best = filmSongs[1]
        val top = SearchTop("verithanam", BestResult.Track(best), movie = loaded.movie)
        assertEquals(listOf("Singappenney", "Unakaga", "Maathare", "Bigil Bigil Bigiluma"), top.sections(filmSongs, emptyList()).movieSongs.map { it.title })
        val failed = top.copy(movie = null).sections(filmSongs, emptyList())
        assertEquals(0, failed.movieRows)
        assertEquals(filmSongs - best, failed.songs)
    }

    @Test
    fun `without a sure answer it is a plain list`() {
        val songs = (1..12).map { song("Nee $it", "Film $it") }
        val page = SearchTop("nee").sections(songs, listOf(film))
        assertEquals(songs.take(8), page.songs)
        assertTrue(page.hasMoreSongs)
        assertEquals(listOf(film), page.albums)
    }

    @Test
    fun `the place for a match by lyrics changes nothing below it`() {
        val songs = (1..9).map { song("Song $it", "Film $it") }
        val waiting = SearchTop("a line of a song", lyrics = LyricLookup.Looking).sections(songs, emptyList())
        assertEquals(waiting, SearchTop("a line of a song", lyrics = LyricLookup.NotFound).sections(songs, emptyList()))
        val match = BestResult.Track(song("The one", "Elsewhere"), isByLyrics = true)
        assertEquals(waiting, SearchTop("a line of a song", best = match).sections(songs, emptyList()))
    }

    @Test
    fun `one film has one year on the whole page`() {
        val put = film.copy(year = "2025")
        val top = SearchTop("kaththi", movie = AlbumDetail(id = film.id, title = film.title, year = "2014"))
        assertEquals("2014", top.withKnownYear(put).year)
        assertEquals("2025", top.withKnownYear(put.copy(id = "other")).year)
        assertEquals("2025", SearchTop("kaththi").withKnownYear(put).year)
    }

    @Test
    fun `tells two languages of one film apart`() {
        val telugu = film.copy(id = "b", language = "telugu")
        assertEquals("Tamil", listOf(film, telugu).languageToShow(film))
        assertEquals("Telugu", listOf(film, telugu).languageToShow(telugu))
        assertEquals("", listOf(film, telugu.copy(title = "Whistle")).languageToShow(film))
    }

    @Test
    fun `says what the card is`() {
        assertEquals("Movie, A.R. Rahman", movieLine(film, ""))
        assertEquals("Movie, Anirudh Ravichander, 2023", movieLine(film.copy(artist = "Various Artists, Anirudh Ravichander"), "2023"))
        assertEquals("Album, Karan Aujla, 2023", movieLine(film.copy(artist = "Karan Aujla", language = "punjabi"), "2023"))
        assertEquals("96", plainName("96 (Original Motion Picture Soundtrack)"))
    }
}
