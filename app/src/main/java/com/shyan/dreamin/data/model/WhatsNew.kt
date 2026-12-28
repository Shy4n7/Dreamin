package com.shyan.dreamin.data.model

/** Something new in a release, and where to find it. */
class NewThing(val title: String, val text: String)

/** What the page behind Home's cat tells about the newest release. Written anew for each one. */
object WhatsNew {
    const val VERSION = "1.6"
    val things = listOf(
        NewThing("Lyrics fill the whole page", "Tap the quote marks while a song plays"),
        NewThing("Sleep has its own page", "The clock on Now Playing opens it, for the bedside"),
        NewThing("Rewind keeps your nights", "What you played, night by night, in Library"),
        NewThing("Your own Home", "Move its sections, or hide some")
    )
}
