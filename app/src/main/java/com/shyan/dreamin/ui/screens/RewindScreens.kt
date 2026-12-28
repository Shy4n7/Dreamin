@file:OptIn(ExperimentalFoundationApi::class)

package com.shyan.dreamin.ui.screens

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.data.model.SongSource
import com.shyan.dreamin.data.rewind.Night
import com.shyan.dreamin.data.rewind.Play
import com.shyan.dreamin.data.rewind.currentDay
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.ui.theme.rememberDreaminHaptics
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale

private val STRIP_HEIGHT = 64.dp
private val LARGE_STRIP_HEIGHT = 104.dp
/** About as high as [LastNight] with its line of text. */
internal val LAST_NIGHT_HEIGHT = 104.dp
/** The room for one song in the list of nights, so that a long night looks longer than a short one. */
private val ROOM_PER_SONG = 17.dp
private val STRIP_SHAPE = RoundedCornerShape(16.dp)
private val UnknownColor = Color(0xFF34343E)

/** What Rewind shows, and what it needs from the rest of the app. */
class RewindState(
    /** The newest first. Null while they are still being read. */
    val nights: List<Night>?,
    val coverColors: Map<String, Int>,
    val onFindColors: (List<String>) -> Unit
) {
    internal fun colorOf(song: Song): Color = coverColors[song.artworkUrl]?.let { Color(it) } ?: UnknownColor
}

/** Last night on the Library page. */
@Composable
internal fun LastNight(night: Night, rewind: RewindState, onOpen: () -> Unit) {
    val colors = LocalDreaminColors.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(STRIP_SHAPE)
            .clickable(onClickLabel = "Open this night", onClick = onOpen)
            .padding(vertical = 6.dp)
    ) {
        NightStrip(night, rewind, STRIP_HEIGHT, isFullWidth = true)
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(nightName(night.date), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
            Text(nightLine(LocalContext.current, night), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
    }
}

@Composable
internal fun NoNights() = Hint(Icons.Outlined.NightsStay, "No nights yet", "Music you play after 6 PM shows up here")

/** Every night with music, one strip each. */
@Composable
internal fun RewindPage(
    rewind: RewindState,
    listState: LazyListState,
    litHeader: LitHeader,
    isShown: Boolean,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onOpenNight: (LocalDate) -> Unit
) {
    val colors = LocalDreaminColors.current
    val context = LocalContext.current
    LitHeaderPage(litHeader, isShown, isScrolling = { listState.isScrollInProgress }) { listState.headerFold() }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = PAGE_PADDING)
    ) {
        item(key = "header", contentType = "Header") { PageHeader("REWIND", "Every night you listened", onBack) }
        if (rewind.nights?.isEmpty() == true) item(key = "empty", contentType = "Hint") { NoNights() }
        items(rewind.nights.orEmpty(), key = { it.date.toEpochDay() }, contentType = { "Night" }) { night ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .clip(STRIP_SHAPE)
                    .clickable(onClickLabel = "Open this night") { onOpenNight(night.date) }
                    .padding(bottom = 10.dp)
            ) {
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        nightName(night.date), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.onSurface,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(end = 12.dp)
                    )
                    Text(nightLine(context, night), style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
                }
                NightStrip(night, rewind, STRIP_HEIGHT, isFullWidth = false)
            }
        }
        item(key = "bottom", contentType = "Spacer") { Spacer(Modifier.height(bottomPadding + 16.dp)) }
    }
}

/** One night, song by song. */
@Composable
internal fun NightPage(
    night: Night,
    rewind: RewindState,
    currentSong: Song?,
    playColor: Color,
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
    LitHeaderPage(litHeader, isShown, isScrolling = { listState.isScrollInProgress }) { listState.headerFold() }
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = PAGE_PADDING)
    ) {
        item(key = "header", contentType = "Header") {
            val time = DateFormat.getTimeFormat(context)
            val line = "${longDate(night.date)}, ${time.format(Date(night.startedAt))} to ${time.format(Date(night.endedAt))}"
            PageHeader(name.uppercase(), line, onBack) {
                IconButton(onClick = { menu.addToPlaylist(name, SongSource.Many(night.songs)) }, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Add this night to a playlist", tint = colors.onSurface, modifier = Modifier.size(24.dp))
                }
            }
        }
        item(key = "strip", contentType = "Strip") {
            Box(Modifier.padding(top = 12.dp)) { NightStrip(night, rewind, LARGE_STRIP_HEIGHT, isFullWidth = true) }
        }
        item(key = "play", contentType = "Play") {
            val color by animateColorAsState(playColor, DreaminMotion.ambient(), label = "night_play")
            Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(songCount(night.plays.size), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.onSurface, modifier = Modifier.weight(1f))
                Row(
                    Modifier.clip(CircleShape).background(color).clickable { onPlay(false) }.heightIn(min = 48.dp).padding(start = 18.dp, end = 22.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = readableOn(color), modifier = Modifier.size(24.dp))
                    Text("Play", color = readableOn(color), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(10.dp))
                Box(Modifier.size(48.dp).clip(CircleShape).background(colors.surfaceHigh).clickable { onPlay(true) }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Shuffle, contentDescription = "Shuffle this night", tint = colors.onSurface, modifier = Modifier.size(22.dp))
                }
            }
        }
        itemsIndexed(night.plays, key = { i, play -> "${play.startedAt}_$i" }, contentType = { _, _ -> "Play" }) { i, play ->
            Column {
                night.breaks[i]?.let { quiet ->
                    Text(
                        quietLine(quiet), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 56.dp, top = 10.dp, bottom = 10.dp)
                    )
                }
                PlayRow(play, rewind.colorOf(play.song), isPlaying = currentSong?.id == play.song.id) { onSongClick(play.song) }
            }
        }
        item(key = "bottom", contentType = "Spacer") { Spacer(Modifier.height(bottomPadding + 16.dp)) }
    }
}

@Composable
private fun PlayRow(play: Play, color: Color, isPlaying: Boolean, onClick: () -> Unit) {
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
        Box(Modifier.size(width = 4.dp, height = 44.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(12.dp))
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

/**
 * A night as a strip: a bar for every song in the colour of its cover, as wide as it was heard long, and
 * the cover itself for the song that was heard most. A dark gap is a time without music.
 */
@Composable
private fun NightStrip(night: Night, rewind: RewindState, height: Dp, isFullWidth: Boolean) {
    LaunchedEffect(night) { rewind.onFindColors(night.songs.map { it.artworkUrl }) }
    BoxWithConstraints(Modifier.fillMaxWidth().height(height).clearAndSetSemantics { }) {
        val density = LocalDensity.current
        val bars = remember(night, maxWidth, height, isFullWidth) {
            with(density) {
                stripBars(night, constraints.maxWidth.toFloat(), height.toPx(), if (isFullWidth) null else ROOM_PER_SONG.toPx(), 2.dp.toPx(), 10.dp.toPx())
            }
        }
        val width = with(density) { bars.last().end.toDp() }
        Box(Modifier.width(width).height(height).clip(STRIP_SHAPE)) {
            Canvas(Modifier.fillMaxSize()) {
                bars.forEachIndexed { i, bar ->
                    if (i != night.favourite) drawRect(rewind.colorOf(night.plays[i].song), Offset(bar.start, 0f), Size(bar.end - bar.start, size.height))
                }
            }
            val cover = bars[night.favourite]
            AsyncImage(
                model = night.plays[night.favourite].song.displayArtworkUrl, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier
                    .offset(x = with(density) { cover.start.toDp() })
                    .size(width = with(density) { (cover.end - cover.start).toDp() }, height = height)
                    .background(rewind.colorOf(night.plays[night.favourite].song))
            )
        }
    }
}

internal class StripBar(val start: Float, val end: Float)

/**
 * Where the bars of a night go in a strip of at most [width]. With [roomPerSong] a short night stays
 * short. Otherwise the strip is always full.
 */
internal fun stripBars(night: Night, width: Float, height: Float, roomPerSong: Float?, gap: Float, breakGap: Float): List<StripBar> {
    val count = night.plays.size
    if (count == 1) return listOf(StripBar(0f, if (roomPerSong == null) width else minOf(height, width)))
    val cover = minOf(height, width * 0.4f)
    val others = count - 1
    // With very many songs the gaps make way first, so that no bar disappears.
    val breaks = night.breaks.count { it != null }
    val between = minOf(gap, (width - cover) * 0.2f / others)
    val pause = if (breaks == 0) 0f else minOf(breakGap, (width - cover) * 0.25f / breaks)
    val spaces = between * others + pause * breaks
    val room = (width - cover - spaces).let { if (roomPerSong == null) it else minOf(it, (roomPerSong - between).coerceAtLeast(1f) * others) }
    val weights = night.plays.map { it.heardMs.coerceIn(SHORTEST_BAR_MS, LONGEST_BAR_MS).toFloat() }
    val total = weights.sum() - weights[night.favourite]
    var x = 0f
    return night.plays.mapIndexed { i, _ ->
        if (i > 0) x += between
        if (night.breaks[i] != null) x += pause
        val size = if (i == night.favourite) cover else room * weights[i] / total
        StripBar(x, x + size).also { x += size }
    }
}

private const val SHORTEST_BAR_MS = 90_000L
private const val LONGEST_BAR_MS = 420_000L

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
