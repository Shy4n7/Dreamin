package com.shyan.dreamin.data.model

/** Something new in a release, and where to find it. */
class NewThing(val title: String, val text: String)

/** What the page behind Home's cat tells about the newest release. Written anew for each one. */
object WhatsNew {
    const val VERSION = "1.6"
    val things = listOf(
        NewThing("Search opens the film", "Type a film, an artist or a line you remember"),
        NewThing("A new playlist page", "More songs in view, with search, sort and shuffle"),
        NewThing("More for Favourites and Downloads", "Pick songs, download a playlist, see what it takes"),
        NewThing("Shuffle plays your own songs", "The button on Home. Hold it for a trending one"),
        NewThing("Lyrics light up line by line", "Tap the quote marks while a song plays"),
        NewThing("Sleep and Rewind", "The clock on Now Playing, and your nights in Library"),
        NewThing("Your own Home", "Move its sections, or hide some"),
        NewThing("Start with your music", "A new phone opens your Spotify playlist or your backup")
    )
}
