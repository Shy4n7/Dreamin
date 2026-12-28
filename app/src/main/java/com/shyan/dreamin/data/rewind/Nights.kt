package com.shyan.dreamin.data.rewind

import androidx.compose.runtime.Immutable
import com.shyan.dreamin.data.model.Song
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

/** One time a song was heard. */
@Immutable
data class Play(val song: Song, val startedAt: Long, val endedAt: Long) {
    val heardMs: Long get() = endedAt - startedAt
}

/** A row of the history as it was saved. [heardMs] is null for plays from before the start was saved. */
data class SavedPlay(val song: Song, val savedAt: Long, val heardMs: Long?)

/** The music from one evening until the next morning. [date] is the day the evening belongs to. */
@Immutable
data class Night(val date: LocalDate, val plays: List<Play>) {
    val startedAt: Long get() = plays.first().startedAt
    val endedAt: Long get() = plays.maxOf { it.endedAt }

    /** The place in [plays] of the song that was heard most often that night. The earliest wins a tie. */
    val favourite: Int = plays.groupingBy { it.song.id }.eachCount().let { counts ->
        val most = counts.values.max()
        plays.indexOfFirst { counts[it.song.id] == most }
    }

    /** Every song once, in the order they were first heard. */
    val songs: List<Song> = plays.map { it.song }.distinctBy { it.id }

    /** How long it was quiet before each play, or null where the music just went on. */
    val breaks: List<Long?> = plays.mapIndexed { i, play ->
        if (i == 0) null else (play.startedAt - plays[i - 1].endedAt).takeIf { it >= BREAK_MS }
    }

    companion object {
        const val BREAK_MS = 15 * 60_000L
    }
}

private const val EVENING_FROM = 18
private const val MORNING_FROM = 5
private const val UNKNOWN_LENGTH_MS = 210_000L

/** The day whose night it is at this moment, or null in the daytime. */
internal fun nightOf(time: ZonedDateTime): LocalDate? = when {
    time.hour >= EVENING_FROM -> time.toLocalDate()
    time.hour < MORNING_FROM -> time.toLocalDate().minusDays(1)
    else -> null
}

/** The last day whose evening may have begun by now: until five in the morning, it is still yesterday. */
internal fun currentDay(time: ZonedDateTime): LocalDate =
    if (time.hour < MORNING_FROM) time.toLocalDate().minusDays(1) else time.toLocalDate()

/**
 * The nights in a history, the newest first.
 *
 * Older versions of the app saved a song when it ended and did not note how long it was heard. Its start is
 * worked out from its length then, and never lies before the end of the song before it.
 */
internal fun nightsIn(history: List<SavedPlay>, zone: ZoneId): List<Night> {
    val plays = ArrayList<Play>(history.size)
    var lastEnd = 0L
    for (row in history.sortedBy { it.savedAt }) {
        val play = if (row.heardMs != null) {
            Play(row.song, row.savedAt, row.savedAt + row.heardMs)
        } else {
            val length = row.song.duration.takeIf { it > 0 } ?: UNKNOWN_LENGTH_MS
            Play(row.song, maxOf(row.savedAt - length, lastEnd).coerceAtMost(row.savedAt), row.savedAt)
        }
        plays += play
        lastEnd = play.endedAt
    }
    val nights = LinkedHashMap<LocalDate, MutableList<Play>>()
    for (play in plays.sortedBy { it.startedAt }) {
        val date = nightOf(Instant.ofEpochMilli(play.startedAt).atZone(zone)) ?: continue
        nights.getOrPut(date) { mutableListOf() } += play
    }
    return nights.map { (date, songs) -> Night(date, songs) }.sortedByDescending { it.date }
}
