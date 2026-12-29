package com.shyan.dreamin.data.model

import androidx.compose.runtime.Immutable

/** What the search page shows. Everything but [All] and [Songs] loads only once it is tapped. */
enum class SearchFilter(val label: String) { All("All"), Songs("Songs"), Movies("Movies"), Artists("Artists") }

/** The one result that a search was most likely for. It opens in place, at the top of the page. */
@Immutable
sealed interface BestResult {
    val key: String

    data class Movie(val album: AlbumItem) : BestResult {
        override val key get() = "movie_${album.id}"
    }

    /** [isByLyrics] says that the typed words are a line of the song, not its name. */
    data class Track(val song: Song, val isByLyrics: Boolean = false) : BestResult {
        override val key get() = "song_${song.id}"
    }
}

/** How the look for a song with the typed line of lyrics is going. It takes longer than the normal search. */
enum class LyricLookup { None, Looking, NotFound }

/** What belongs to the search for [query] besides its songs and albums. */
@Immutable
data class SearchTop(
    val query: String = "",
    val best: BestResult? = null,
    /** The best movie, or the one that the best song is from, with its songs, the most played first. */
    val movie: AlbumDetail? = null,
    val isMovieLoading: Boolean = false,
    val lyrics: LyricLookup = LyricLookup.None,
    val didYouMean: String? = null
)

/** The answer to one search on a filter. While the next one [isLoading], [items] still has the last. */
@Immutable
data class SearchList<out T>(
    val query: String = "",
    val items: List<T> = emptyList(),
    val isLoading: Boolean = false,
    val hasFailed: Boolean = false
)

@Immutable
data class ArtistItem(val id: String, val name: String, val artworkUrl: String = "")

/** How the filter All divides up the results. */
@Immutable
data class SearchSections(
    /** Songs of the movie at the top. While they load, there are [movieRows] and this is empty. */
    val movieSongs: List<Song>,
    val movieRows: Int,
    val songs: List<Song>,
    val hasMoreSongs: Boolean,
    val albums: List<AlbumItem>
)

private const val MOVIE_ROWS = 4
private const val SONGS_BELOW_A_CARD = 6
private const val SONGS_WITHOUT_A_CARD = 8

/**
 * Divides [songs] and [albums] between the parts of the page. The rows for the movie's songs are there
 * before the songs are, and no song below them moves once they arrive.
 */
fun SearchTop.sections(songs: List<Song>, albums: List<AlbumItem>): SearchSections {
    val track = (best as? BestResult.Track)?.song
    val album = (best as? BestResult.Movie)?.album
    val hasMovie = movie != null || isMovieLoading
    val movieSongs = if (track != null || album != null) movie?.songs.orEmpty().filter { it.id != track?.id && !isSameName(it, track) }.take(MOVIE_ROWS) else emptyList()
    val movieRows = when {
        !hasMovie -> 0
        movie != null -> movieSongs.size
        album != null -> album.songCount.coerceIn(1, MOVIE_ROWS)
        else -> MOVIE_ROWS
    }
    val movieName = if (hasMovie) album?.title ?: track?.album else null
    val others = songs.filter { it.id != track?.id && (movieName == null || !isFrom(it, movieName)) }
    val shown = if (best == null && lyrics == LyricLookup.None) SONGS_WITHOUT_A_CARD else SONGS_BELOW_A_CARD
    return SearchSections(
        movieSongs = movieSongs,
        movieRows = movieRows,
        songs = others.take(shown),
        hasMoreSongs = others.size > shown,
        albums = albums.filter { it.id != album?.id }.distinctBy { it.id }
    )
}

/** "Tamil" or "Telugu" when the list has [album]'s name in another language too, and "" when it does not. */
fun List<AlbumItem>.languageToShow(album: AlbumItem): String =
    if (any { it.title.equals(album.title, ignoreCase = true) && it.language != album.language }) album.language.replaceFirstChar(Char::uppercase) else ""

/** [album] with the year that the songs of the shown film gave, so that the page never says two years for one film. */
fun SearchTop.withKnownYear(album: AlbumItem): AlbumItem {
    val year = movie?.takeIf { it.id == album.id }?.year.orEmpty()
    return if (year.isBlank() || year == album.year) album else album.copy(year = year)
}

private val AFTER_NAME = Regex("""\s*[(\[].*$""")

/** Whether [song] is on the album [movie], on the same film's album in another language, or says that it is from there. */
private fun isFrom(song: Song, movie: String): Boolean {
    val name = movie.replace(AFTER_NAME, "")
    return song.album == movie || (name.isNotBlank() &&
        (song.album.replace(AFTER_NAME, "").equals(name, ignoreCase = true) || (song.title + song.album).contains("(From \"$name\")", ignoreCase = true)))
}

private fun isSameName(song: Song, other: Song?): Boolean = other != null && song.displayTitle.equals(other.displayTitle, ignoreCase = true)
