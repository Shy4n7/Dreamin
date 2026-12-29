@file:OptIn(ExperimentalFoundationApi::class)

package com.shyan.dreamin.ui.screens

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.model.SongSource
import com.shyan.dreamin.data.rewind.Night
import com.shyan.dreamin.data.rewind.Play
import com.shyan.dreamin.data.rewind.currentDay
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.ui.theme.rememberDreaminHaptics
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

/** As high as [NightCard], which takes this place once the history has been read. */
internal val NIGHT_CARD_HEIGHT = 84.dp

/** What Rewind shows. [nights] has the newest first, and is null while they are still being read. */
class RewindState(val nights: List<Night>?)

/** One night in the look of the playlist on Home: the cover of the song heard most, and Play. */
@Composable
internal fun NightCard(night: Night, onOpen: () -> Unit, onPlay: () -> Unit) {
    val context = LocalContext.current
    val menu = LocalItemMenu.current
    val name = nightName(night.date)
    WideCard(
        title = name,
        lines = listOf(nightLine(context, night), nightSong(night)),
        onClick = onOpen,
        onLongClick = { menu.addToPlaylist(name, SongSource.Many(night.songs)) },
        onPlay = onPlay,
        cover = { size ->
            AsyncImage(
                model = ImageRequest.Builder(context).data(night.plays[night.favourite].song.displayArtworkUrl).size(300).crossfade(150).build(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(size).background(LocalDreaminColors.current.surfaceHighest)
            )
        }
    ) { Spacer(Modifier.width(14.dp)) }
}

/** The song that was heard more than once, or else the one the night began with. */
internal fun nightSong(night: Night): String {
    val favourite = night.plays[night.favourite].song
    return if (night.plays.count { it.song.id == favourite.id } > 1) "Mostly ${favourite.displayTitle}" else "Started with ${favourite.displayTitle}"
}

@Composable
internal fun NoNights() = Hint(Icons.Outlined.NightsStay, "No nights yet", "Music you play after 6 PM shows up here")

/** Every night with music, one card each. */
@Composable
internal fun RewindPage(
    rewind: RewindState,
    listState: LazyListState,
    litHeader: LitHeader,
    isShown: Boolean,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onOpenNight: (LocalDate) -> Unit,
    onPlayNight: (Night) -> Unit
) {
    LitHeaderPage(litHeader, isShown) { listState.headerFold() }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = PAGE_PADDING)
    ) {
        item(key = "header", contentType = "Header") { PageHeader("REWIND", "Every night you listened", onBack) }
        if (rewind.nights?.isEmpty() == true) item(key = "empty", contentType = "Hint") { NoNights() }
        items(rewind.nights.orEmpty(), key = { it.date.toEpochDay() }, contentType = { "Night" }) { night ->
            Box(Modifier.padding(bottom = 8.dp)) { NightCard(night, { onOpenNight(night.date) }, { onPlayNight(night) }) }
        }
        item(key = "bottom", contentType = "Spacer") { Spacer(Modifier.height(bottomPadding + 16.dp)) }
    }
}

/** One night, song by song. */
@Composable
internal fun NightPage(
    night: Night,
    currentSong: Song?,
    litHeader: LitHeader,
    isShown: Boolean,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onSongClick: (Song) -> Unit,
    onPlay: (isShuffled: Boolean) -> Unit
) {
    val colors = LocalDreaminColors.current
    val context = LocalContext.current
    val menu = LocalItemMenu.current
    val listState = rememberLazyListState()
    val name = nightName(night.date)
    LitHeaderPage(litHeader, isShown) { listState.headerFold() }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = PAGE_PADDING)
    ) {
        item(key = "header", contentType = "Header") {
            val time = DateFormat.getTimeFormat(context)
            val line = "${longDate(night.date)}, ${songCount(night.plays.size)}, ${time.format(Date(night.startedAt))} to ${time.format(Date(night.endedAt))}"
            PageHeader(name.uppercase(), line, onBack) {
                IconButton(onClick = { menu.addToPlaylist(name, SongSource.Many(night.songs)) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Add this night to a playlist", tint = colors.onSurface, modifier = Modifier.size(24.dp))
                }
            }
        }
        item(key = "play", contentType = "Play") {
            PlayAndShuffle(true, { onPlay(false) }, { onPlay(true) }, Modifier.padding(top = 12.dp, bottom = 10.dp))
        }
        itemsIndexed(night.plays, key = { i, play -> "${play.startedAt}_$i" }, contentType = { _, _ -> "Play" }) { i, play ->
            Column {
                night.breaks[i]?.let { quiet ->
                    Text(
                        quietLine(quiet), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 58.dp, top = 10.dp, bottom = 10.dp)
                    )
                }
                PlayRow(play, isPlaying = currentSong?.id == play.song.id) { onSongClick(play.song) }
            }
        }
        item(key = "bottom", contentType = "Spacer") { Spacer(Modifier.height(bottomPadding + 16.dp)) }
    }
}

@Composable
private fun PlayRow(play: Play, isPlaying: Boolean, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    val menu = LocalItemMenu.current
    val haptic = rememberDreaminHaptics()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(DreaminShapes.medium)
            .combinedClickable(onLongClickLabel = "More options", onLongClick = { haptic.longPress(); menu.openSong(play.song) }, onClick = onClick)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            clockTime(LocalContext.current, play.startedAt), color = colors.onSurfaceVariant, maxLines = 1, softWrap = false,
            style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"), modifier = Modifier.widthIn(min = 52.dp).padding(end = 6.dp)
        )
        AsyncImage(
            model = play.song.displayArtworkUrl, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(48.dp).clip(DreaminShapes.medium).background(colors.surfaceHighest)
        )
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(
                play.song.displayTitle, color = if (isPlaying) colors.primary else colors.onSurface, style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(play.song.artist, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MoreOptionsButton(onClick = { menu.openSong(play.song) })
    }
}

private fun nightName(date: LocalDate): String = nightName(date, currentDay(ZonedDateTime.now()), Locale.getDefault())

internal fun nightName(date: LocalDate, today: LocalDate, locale: Locale): String = when {
    date == today -> "Tonight"
    date == today.minusDays(1) -> "Last night"
    date.isAfter(today.minusDays(7)) -> date.dayOfWeek.getDisplayName(TextStyle.FULL, locale)
    date.year == today.year -> date.format(DateTimeFormatter.ofPattern("EEE d MMMM", locale))
    else -> date.format(DateTimeFormatter.ofPattern("d MMMM yyyy", locale))
}

private fun longDate(date: LocalDate): String = date.format(DateTimeFormatter.ofPattern("d MMMM", Locale.getDefault()))

private fun nightLine(context: Context, night: Night): String =
    "${songCount(night.plays.size)}, until ${DateFormat.getTimeFormat(context).format(Date(night.endedAt))}"

/** The time without AM and PM, which a list from one evening does not need. */
private fun clockTime(context: Context, ms: Long): String =
    DateFormat.format(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm", Date(ms)).toString()

internal fun quietLine(ms: Long): String {
    val minutes = ms / 60_000L
    val hours = minutes / 60
    return when {
        minutes < 60 -> "$minutes minutes without music"
        minutes % 60 == 0L || hours >= 3 -> "${counted(hours.toInt(), "hour")} without music"
        else -> "${counted(hours.toInt(), "hour")} ${minutes % 60} min without music"
    }
}
