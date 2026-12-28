package com.shyan.dreamin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.data.model.*
import com.shyan.dreamin.ui.screens.*
import org.junit.Assert.*
import org.junit.Test

@org.junit.runner.RunWith(org.robolectric.RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@org.robolectric.annotation.Config(sdk = [34], application = android.app.Application::class, qualifiers = "w432dp-h960dp-400dpi")
class SearchPageRoboTest : RoboPictures() {
    private var state by mutableStateOf(PlayerUiState(isSearchActive = true))
    private var font by mutableStateOf(1f)
    private val did = mutableListOf<String>()
    private fun s(title: String, artist: String, c: Int, album: String = title) = Song(id = "$title $album", title = title, artist = artist, artworkUrl = covers[c], duration = 200_000, album = album)
    private fun a(title: String, year: String, n: Int, c: Int, artist: String = "Govind Vasantha") = AlbumItem("$title$year", title, covers[c], year, n, artist, "tamil")

    private val film by lazy { a("96 (Original Motion Picture Soundtrack)", "2018", 10, 2) }
    private val others by lazy { listOf(a("96 (Original Background Score)", "2018", 18, 8), a("96 Medley", "2020", 1, 6), a("96 Crore Khalsa", "2023", 1, 9)) }
    private val filmSongs by lazy { listOf("The Life of Ram" to "Govind Vasantha, Pradeep Kumar", "Kaathalae Kaathalae (Version 1)" to "Govind Vasantha, Chinmayi", "Kaathalae Kaathalae (Version 2)" to "Chinmayi Sripaada, Govind Vasantha", "Anthaathi" to "Govind Vasantha, Chinmayi, Bhadra Rajin", "Yaen" to "Govind Vasantha").map { s(it.first, it.second, 2, film.title) } }
    private val found by lazy { listOf(s("96 Medley", "Govind Vasantha", 6), s("96 Get Together", "Govind Vasantha", 0), s("96 Crore Khalsa", "Dhadi Tarsem Singh Moranwali, Anhad Bani", 9)) }
    private val many by lazy { titles.mapIndexed { i, t -> s(t.first, t.second, i) } }

    private fun start() {
        checkNotNull(context); rule.mainClock.autoAdvance = false
        rule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, font)) {
                Box(Modifier.fillMaxSize().background(Color(0xFF07070A))) {
                    HomeScreen(bottomPadding = 90.dp, trendingCharts = many, recommendations = emptyList(), recentlyPlayed = many.take(4), topSongs = emptyList(), currentSong = many[10],
                        isSearchActive = state.isSearchActive, searchQuery = state.searchQuery, searchResults = state.searchResults, albums = state.searchAlbumResults,
                        search = SearchPageState(state.searchFilter, state.searchTop, state.searchMovies, state.searchArtists),
                        searchActions = SearchActions({ did += "filter $it"; state = state.copy(searchFilter = it) }, { did += "retry" }, { al, m, sh -> did += "movie ${al.title} ${m?.songs?.size} $sh" }, { so, m -> did += "in ${so.title} ${m.songs.size}" }, { did += "artist ${it.name}" }),
                        isSearching = state.isSearching, isLoadingChart = false, isLoadingMoreSearch = false, hasMoreSearchResults = state.hasMoreSearchResults, recommendationSeedTitle = null, userName = "Shyan",
                        playlists = emptyList(), recentSearches = listOf("96", "leo"), lastSession = null, onSongClick = { did += "song ${it.title}" }, onAlbumClick = { did += "album ${it.title}" }, onAddToQueue = {},
                        onSearchChange = { did += "typed $it"; state = state.copy(searchQuery = it) }, onClearSearch = { state = PlayerUiState() }, onRefresh = {}, searchError = state.searchError, didYouMeanQuery = state.didYouMeanQuery)
                }
            }
        }
        settle()
    }
    private fun settle() { frames(60); Thread.sleep(250); frames(40) }
    private fun movie(loaded: Boolean) = state.copy(searchQuery = "96", searchResults = found, searchAlbumResults = listOf(film) + others, isSearching = false,
        searchTop = SearchTop("96", BestResult.Movie(film), if (loaded) AlbumDetail(film.id, film.title, film.artist, film.artworkUrl, "2018", 10, "tamil", filmSongs) else null, !loaded))
    private fun y(text: String) = rule.onNodeWithText(text).getUnclippedBoundsInRoot().top.value

    @Test fun movie() {
        start(); shot("a0_empty")
        state = state.copy(searchQuery = "96", isSearching = true); frames(30); shot("a1_first_search")
        state = movie(false); settle(); shot("a2_songs_loading"); val before = listOf("Other songs", "96 Get Together", "Most played").map(::y)
        state = movie(true); settle(); shot("a3_movie"); assertEquals("nothing moved", before, listOf("Other songs", "96 Get Together", "Most played").map(::y))
        rule.onNodeWithText("Play").performClick(); rule.onNodeWithContentDescription("Shuffle").performClick(); rule.onNodeWithText("Anthaathi").performClick(); rule.onNodeWithText("All 10 songs").performClick(); rule.onNodeWithText("Movie, Govind Vasantha, 2018").performClick()
        assertEquals(listOf("movie ${film.title} 5 false", "movie ${film.title} 5 true", "in Anthaathi 5", "album ${film.title}", "album ${film.title}"), did.filter { !it.startsWith("typed") })
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performTouchInput { swipeUp() }; settle(); shot("a4_scrolled")
    }
    @Test fun song() {
        start(); val best = s("Selfie Pulla", "Vijay, Anirudh Ravichander", 3, "Kaththi")
        val from = listOf("Aathi" to "Anirudh Ravichander, Vishal Dadlani", "Pakkam Vanthu" to "Hiphop Tamizha, Anirudh Ravichander", "Paalam" to "Anirudh Ravichander", "Nee Yaaro" to "Anirudh Ravichander, K.J. Yesudas").map { s(it.first, it.second, 3, "Kaththi") }
        state = state.copy(searchQuery = "selfie pulla", searchResults = listOf(best), searchAlbumResults = others, searchTop = SearchTop("selfie pulla", BestResult.Track(best), AlbumDetail("k", "Kaththi", "Anirudh Ravichander", covers[3], "2014", 7, "tamil", from + best)))
        settle(); shot("b1_song"); rule.onNodeWithText("More from Kaththi").assertExists()
        rule.onNodeWithText("Play").performClick(); assertEquals("song Selfie Pulla", did.last())
    }
    @Test fun plain() {
        start(); state = state.copy(searchQuery = "nee", searchResults = many, searchAlbumResults = others, searchTop = SearchTop("nee")); settle(); shot("c1_plain")
        rule.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasText("Albums")); settle(); shot("c2_plain_end")
        rule.onNodeWithText("More songs").performClick(); settle(); shot("c3_songs"); assertEquals(SearchFilter.Songs, state.searchFilter)
        state = state.copy(searchFilter = SearchFilter.All, searchResults = emptyList(), searchAlbumResults = emptyList(), didYouMeanQuery = "neela", searchTop = SearchTop("nee")); settle(); shot("c4_nothing")
        state = state.copy(searchError = "Couldn't reach search. Check your connection.", didYouMeanQuery = null); settle(); shot("c5_error")
    }
    @Test fun lyrics() {
        start(); val line = "the line you remember"
        state = state.copy(searchQuery = line, searchResults = many, searchTop = SearchTop(line, lyrics = LyricLookup.Looking)); settle(); shot("d1_looking"); val before = listOf("Other songs", "Enna Solla", "Oh Oh").map(::y)
        val list = rule.onAllNodes(hasScrollToIndexAction()).onFirst()
        list.performTouchInput { down(center) }; frames(4)
        val match = state.copy(searchTop = SearchTop(line, BestResult.Track(s("En Veetula", "Siddharth Vipin, Gaana Bala", 4), true)))
        val waiting = state; state = match; frames(20)
        rule.onNodeWithText("Looking in the lyrics").assertExists(); rule.onNodeWithText("Matched by lyrics").assertDoesNotExist()
        list.performTouchInput { cancel() }; settle(); shot("d2_found"); assertEquals("nothing moved", before, listOf("Other songs", "Enna Solla", "Oh Oh").map(::y))
        state = waiting.copy(searchTop = SearchTop(line, lyrics = LyricLookup.NotFound)); settle(); shot("d3_not_found"); assertEquals("nothing moved", before, listOf("Other songs", "Enna Solla", "Oh Oh").map(::y))
    }
    @Test fun filters() {
        start(); state = movie(true); settle()
        rule.onNodeWithText("Movies").performClick(); frames(20); state = state.copy(searchMovies = SearchList(isLoading = true)); frames(20); shot("e1_movies_loading")
        state = state.copy(searchMovies = SearchList("96", listOf(film) + others)); settle(); shot("e2_movies"); rule.onNodeWithText("96 (Original Background Score)").performClick(); assertEquals("album 96 (Original Background Score)", did.last())
        rule.onNodeWithText("Artists").performClick(); state = state.copy(searchArtists = SearchList("anirudh", listOf("Anirudh Ravichander", "Vijay Yesudas", "Leon James").mapIndexed { i, n -> ArtistItem("$i", n, covers[i]) })); settle(); shot("e3_artists")
        rule.onNodeWithText("Leon James").performClick(); assertEquals("artist Leon James", did.last())
        state = state.copy(searchArtists = SearchList("96")); settle(); shot("e4_no_artist"); state = state.copy(searchArtists = SearchList("96", hasFailed = true)); settle(); shot("e5_failed"); rule.onNodeWithText("Retry").performClick(); assertEquals("retry", did.last())
    }
    @Test fun largeText() { font = 1.6f; start(); state = movie(true).copy(searchTop = movie(true).searchTop.copy(best = BestResult.Movie(film.copy(title = "Vinnaithaandi Varuvaayaa")))); settle(); shot("f1_large") }
    @Test @org.robolectric.annotation.Config(qualifiers = "w360dp-h720dp-320dpi") fun small() { start(); state = movie(true).copy(searchTop = movie(true).searchTop.copy(best = BestResult.Movie(film.copy(title = "Vinnaithaandi Varuvaayaa", artist = "A.R. Rahman")))); settle(); shot("g1_small") }
    @Test fun home() {
        state = PlayerUiState(); start(); shot("h1_home"); state = state.copy(isSearchActive = true); frames(3); shot("h2_opening"); settle()
        rule.onNode(hasSetTextAction()).performTextInput("le"); frames(2); rule.onNode(hasSetTextAction()).assertTextContains("le"); frames(12); assertEquals("typed le", did.last()); shot("h3_typed")
        rule.onNodeWithContentDescription("Close search").performClick(); settle(); assertFalse(state.isSearchActive); shot("h4_closed")
    }
}
