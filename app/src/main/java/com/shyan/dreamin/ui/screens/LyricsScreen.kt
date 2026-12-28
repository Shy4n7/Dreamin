package com.shyan.dreamin.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.outlined.FormatQuote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shyan.dreamin.data.model.LyricLine
import com.shyan.dreamin.data.model.LyricsState
import com.shyan.dreamin.data.model.PlaybackProgress
import com.shyan.dreamin.data.model.PlaybackState
import com.shyan.dreamin.data.model.Song
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.SonicNocturneTypography
import com.shyan.dreamin.ui.theme.rememberDreaminHaptics
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

private const val BROWSE_REST_MS = 6_000L
private const val SEEK_SETTLED_MS = 500L
private const val SEEK_WAIT_MS = 2_000L
private val LIST_EDGE = 20.dp
private const val PAST_ALPHA = 0.66f
private const val NEXT_ALPHA = 0.84f
private const val LINES_BEFORE = 2
private const val LINES_AFTER = 6
/** Where the sung line starts, as a part of the height between the header and the controls. */
private const val SUNG_LINE_TOP = 0.26f
private const val SUNG_LINE_MAX_HEIGHT = 0.44f
private const val SUNG_LINE_MAX_LINES = 3
private const val SMALL_SCALE = 0.7f
private val SUNG_SIZES = listOf(60, 54, 48, 43, 38, 34, 30, 27)
private val CLOSE_DISTANCE = 56.dp
private val LINE_STEP = 48.dp
private val SIDE = 24.dp

/** What the page can show for the lyrics that were found. */
internal sealed interface LyricsPage {
    data object Loading : LyricsPage
    data object Missing : LyricsPage
    data class Timed(val lines: List<LyricLine>) : LyricsPage
    /** Words without times cannot follow the song, so they are only there to read. */
    data class Untimed(val lines: List<String>) : LyricsPage
}

internal fun LyricsState.toPage(): LyricsPage = when (this) {
    LyricsState.Idle, LyricsState.Loading -> LyricsPage.Loading
    LyricsState.NotFound -> LyricsPage.Missing
    is LyricsState.Plain -> untimed(text.lines())
    is LyricsState.Success -> when {
        !isSynced -> untimed(lines.map { it.text })
        lines.isEmpty() -> LyricsPage.Missing
        else -> LyricsPage.Timed(lines)
    }
}

private fun untimed(lines: List<String>): LyricsPage =
    lines.map(String::trim).filter(String::isNotEmpty).let { if (it.isEmpty()) LyricsPage.Missing else LyricsPage.Untimed(it) }

/** The line being sung at [positionMs], or -1 before the first one. */
internal fun List<LyricLine>.sungAt(positionMs: Long): Int = indexOfLast { it.timestampMs <= positionMs }

/** Tamil and the other Indian scripts have signs above and below their letters, which need taller lines. */
internal fun String.needsTallLines(): Boolean = any { it in '\u0900'..'\u0DFF' }

/** Remembers whether the lines are being scrolled, which the page behind has to know to quieten the light. */
@Stable
class LyricsBrowsing {
    var isActive by mutableStateOf(false)
        internal set
}

/**
 * The lyrics over the whole of Now Playing. The line being sung is as large as it fits, with the lines
 * around it small. Scrolling shows all lines with their times, and a tap on any line jumps there.
 */
@Composable
fun LyricsScreen(
    song: Song?,
    lyricsState: LyricsState,
    browsing: LyricsBrowsing,
    progressFlow: StateFlow<PlaybackProgress>,
    playbackState: PlaybackState,
    dominantColor: Color,
    secondaryColor: Color,
    onSeek: (Long) -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onRetry: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = remember(dominantColor) { dominantColor.readableOnDark() }
    val page = remember(lyricsState) { lyricsState.toPage() }
    val title = song?.displayTitle.orEmpty()
    // Another song starts at its own beginning, not in the middle of a scrolled list.
    LaunchedEffect(song?.id, page) { browsing.isActive = false }

    Column(modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Header(title, song?.artist.orEmpty(), accent, onClose)
        Box(Modifier.weight(1f).fillMaxWidth()) {
            when (page) {
                is LyricsPage.Timed -> TimedLyrics(page.lines, title, browsing, progressFlow, accent, onSeek)
                is LyricsPage.Untimed -> UntimedLyrics(page.lines)
                LyricsPage.Loading -> TitleCard(title, "Looking for the lyrics") {
                    CircularProgressIndicator(Modifier.size(28.dp), color = accent, strokeWidth = 2.5.dp)
                }
                LyricsPage.Missing -> TitleCard(title, "No lyrics found for this song") { SearchAgain(onRetry) }
            }
        }
        Controls(progressFlow, playbackState, song?.id, dominantColor, secondaryColor, onSeek, onPlayPause, onNext)
    }
}

@Composable
private fun Header(title: String, artist: String, accent: Color, onClose: () -> Unit) {
    val currentOnClose by rememberUpdatedState(onClose)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                var pulled = 0f
                detectVerticalDragGestures(
                    onDragStart = { pulled = 0f },
                    onDragEnd = { if (pulled > CLOSE_DISTANCE.toPx()) currentOnClose() }
                ) { change, amount -> change.consume(); pulled += amount }
            }
            .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Filled.KeyboardArrowDown, "Back to the cover", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(28.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
            Text(title, color = Color.White, style = SonicNocturneTypography.bodyLarge.copy(fontSize = 15.sp, lineHeight = 20.sp), fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(artist, color = Color.White.copy(alpha = 0.78f), style = SonicNocturneTypography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        IconButton(onClick = onClose, modifier = Modifier.size(44.dp)) {
            Icon(Icons.Outlined.FormatQuote, "Close lyrics", tint = accent, modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun TimedLyrics(
    lines: List<LyricLine>,
    title: String,
    browsing: LyricsBrowsing,
    progressFlow: StateFlow<PlaybackProgress>,
    accent: Color,
    onSeek: (Long) -> Unit
) {
    val haptic = rememberDreaminHaptics()
    val progress = progressFlow.collectAsStateWithLifecycle()
    val sung by remember(lines) { derivedStateOf { lines.sungAt(progress.value.currentPositionMs) } }
    val listState = rememberLazyListState()
    val drags = remember { MutableInteractionSource() }
    var isTouched by remember { mutableStateOf(false) }
    val isBrowsing = browsing.isActive
    val list = animateFloatAsState(if (isBrowsing) 1f else 0f, tween(DreaminMotion.DurationMedium), label = "lyrics_list")
    val isListOpen by remember { derivedStateOf { list.value >= 1f } }

    LaunchedEffect(drags) {
        drags.interactions.collect { interaction ->
            if (interaction is DragInteraction) isTouched = interaction is DragInteraction.Start
            if (interaction is DragInteraction.Start) browsing.isActive = true
        }
    }
    LaunchedEffect(isBrowsing, isTouched, listState.isScrollInProgress) {
        if (isBrowsing && !isTouched && !listState.isScrollInProgress) {
            delay(BROWSE_REST_MS)
            browsing.isActive = false
        }
    }
    // The hidden list keeps up with the song, so a finger that starts to scroll finds the sung line there.
    LaunchedEffect(sung, isBrowsing) {
        if (!isBrowsing) listState.scrollToItem(sung.coerceAtLeast(0), -(listState.layoutInfo.viewportSize.height * SUNG_LINE_TOP).roundToInt())
    }
    val jump: (Int) -> Unit = { index ->
        haptic.tap()
        onSeek(lines[index].timestampMs)
        browsing.isActive = false
    }

    Box(Modifier.fillMaxSize().scrollable(listState, Orientation.Vertical, reverseDirection = true, interactionSource = drags)) {
        AllLines(
            lines, sung, listState, accent, isBrowsing, jump,
            Modifier
                .zIndex(if (isBrowsing) 1f else 0f)
                .graphicsLayer { alpha = list.value }
                .then(if (isBrowsing) Modifier else Modifier.clearAndSetSemantics { })
        )
        if (!isListOpen) {
            SungLine(lines, sung, title, jump, Modifier.graphicsLayer { alpha = 1f - list.value })
        }
        AnimatedVisibility(
            visible = isBrowsing,
            enter = fadeIn(tween(DreaminMotion.DurationMedium)) + scaleIn(initialScale = 0.9f),
            exit = fadeOut(tween(DreaminMotion.DurationShort)) + scaleOut(targetScale = 0.9f),
            modifier = Modifier.align(Alignment.BottomCenter).zIndex(2f).padding(bottom = 14.dp)
        ) {
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable { browsing.isActive = false }
                    .heightIn(min = 44.dp)
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) { Text("Back to the song", color = Color(0xFF07070A), style = SonicNocturneTypography.labelLarge, fontWeight = FontWeight.Bold) }
        }
    }
}

/** The line being sung, or the song's title before the first one, with the lines before and after it. */
@Composable
private fun SungLine(lines: List<LyricLine>, sung: Int, title: String, onLineClick: (Int) -> Unit, modifier: Modifier) {
    val step = with(LocalDensity.current) { LINE_STEP.roundToPx() }
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds()) {
        val height = maxHeight
        AnimatedContent(
            targetState = sung,
            transitionSpec = {
                val direction = if (targetState >= initialState) 1 else -1
                (slideInVertically(DreaminMotion.standard()) { step * direction } + fadeIn(tween(DreaminMotion.DurationLong)))
                    .togetherWith(slideOutVertically(DreaminMotion.standard()) { -step * direction } + fadeOut(tween(DreaminMotion.DurationShort)))
                    .using(SizeTransform(clip = false))
            },
            label = "sung_line"
        ) { index ->
            val grown by transition.animateFloat({ DreaminMotion.standard() }, label = "sung_line_size") { if (it == EnterExitState.Visible) 1f else SMALL_SCALE }
            Column(Modifier.fillMaxSize()) {
                WholeChildren(Modifier.height(height * SUNG_LINE_TOP), isFromBottom = true) {
                    for (i in (index - LINES_BEFORE).coerceAtLeast(0) until index) SmallLine(lines[i].text, PAST_ALPHA) { onLineClick(i) }
                }
                Box(
                    Modifier
                        .graphicsLayer { scaleX = grown; scaleY = grown; transformOrigin = TransformOrigin(0f, 0f) }
                        .clickable(remember { MutableInteractionSource() }, indication = null, enabled = index >= 0) { onLineClick(index) }
                        .padding(start = SIDE - 2.dp, end = SIDE - 6.dp, top = 18.dp, bottom = 22.dp)
                ) { LargeText(if (index >= 0) lines[index].text else title, height * SUNG_LINE_MAX_HEIGHT) }
                WholeChildren(Modifier.weight(1f)) {
                    for (i in index + 1..(index + LINES_AFTER).coerceAtMost(lines.lastIndex)) SmallLine(lines[i].text, NEXT_ALPHA) { onLineClick(i) }
                }
            }
        }
    }
}

@Composable
private fun SmallLine(text: String, alpha: Float, onClick: () -> Unit) {
    Text(
        text,
        color = Color.White.copy(alpha = alpha),
        style = readingStyle(text, 21),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClick)
            .padding(start = SIDE, end = SIDE - 4.dp, top = 8.dp, bottom = 8.dp)
    )
}

private fun readingStyle(text: String, size: Int) = SonicNocturneTypography.titleLarge.copy(
    fontSize = size.sp, lineHeight = if (text.needsTallLines()) 1.55.em else 1.34.em, fontWeight = FontWeight.Bold
)

/** [text] in the largest size that shows it in a few lines without breaking a word. */
@Composable
private fun LargeText(text: String, maxHeight: Dp, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val width = constraints.maxWidth
        val height = with(LocalDensity.current) { maxHeight.roundToPx() }
        val style = remember(text, width, height, measurer) { largestStyle(text, width, height, measurer) }
        Text(text, color = Color.White, style = style, overflow = TextOverflow.Ellipsis, maxLines = 6)
    }
}

private fun largestStyle(text: String, width: Int, height: Int, measurer: TextMeasurer): TextStyle {
    val isTall = text.needsTallLines()
    val styles = SUNG_SIZES.map { size ->
        SonicNocturneTypography.displayLarge.copy(
            fontSize = size.sp,
            lineHeight = if (isTall) 1.42.em else 1.1.em,
            letterSpacing = if (isTall) 0.em else (-0.03).em,
            // Even lines, instead of one word left alone on the last.
            lineBreak = LineBreak.Heading
        )
    }
    return styles.firstOrNull { style ->
        val result = measurer.measure(text, style, constraints = Constraints(maxWidth = width))
        result.lineCount <= SUNG_LINE_MAX_LINES && result.size.height <= height && result.multiParagraph.minIntrinsicWidth <= width
    } ?: styles.last()
}

/** A column that leaves out what does not fit any more, instead of cutting a line in half. */
@Composable
private fun WholeChildren(modifier: Modifier, isFromBottom: Boolean = false, content: @Composable () -> Unit) = Layout(content, modifier) { children, constraints ->
    val placeables = children.map { it.measure(Constraints(maxWidth = constraints.maxWidth)) }
    layout(constraints.maxWidth, constraints.maxHeight) {
        var used = 0
        for (placeable in if (isFromBottom) placeables.asReversed() else placeables) {
            if (used + placeable.height > constraints.maxHeight) break
            placeable.place(0, if (isFromBottom) constraints.maxHeight - used - placeable.height else used)
            used += placeable.height
        }
    }
}

@Composable
private fun AllLines(
    lines: List<LyricLine>, sung: Int, listState: LazyListState, accent: Color, isEnabled: Boolean, onLineClick: (Int) -> Unit, modifier: Modifier
) {
    LazyColumn(
        state = listState,
        // The page around it takes the drags, because it also has to notice them while the list is hidden.
        userScrollEnabled = false,
        contentPadding = PaddingValues(top = 12.dp, bottom = 84.dp),
        modifier = modifier
            .fillMaxSize()
            // Lines fade out at the edges, where the light goes on behind them.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val edge = LIST_EDGE.toPx() / size.height
                drawRect(Brush.verticalGradient(0f to Color.Transparent, edge to Color.Black, 1f - edge to Color.Black, 1f to Color.Transparent), blendMode = BlendMode.DstIn)
            }
    ) {
        itemsIndexed(lines, key = { index, _ -> index }, contentType = { _, _ -> "line" }) { index, line ->
            val color = if (index == sung) accent else Color.White
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
                    .clip(DreaminShapes.medium)
                    .clickable(remember { MutableInteractionSource() }, ripple(color = accent), enabled = isEnabled) { onLineClick(index) }
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(line.text, color = color, style = readingStyle(line.text, 19), modifier = Modifier.weight(1f))
                Spacer(Modifier.width(10.dp))
                Text(formatDuration(line.timestampMs), color = color.copy(alpha = 0.8f), style = SonicNocturneTypography.bodySmall.copy(fontSize = 13.sp), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun UntimedLyrics(lines: List<String>) {
    LazyColumn(contentPadding = PaddingValues(start = SIDE, end = SIDE, top = 16.dp, bottom = 40.dp), modifier = Modifier.fillMaxSize()) {
        item(contentType = "note") {
            Text(
                "These lyrics have no times, so they can't follow the song",
                color = Color.White.copy(alpha = 0.78f), style = SonicNocturneTypography.bodyMedium, fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 14.dp)
            )
        }
        itemsIndexed(lines, key = { index, _ -> index }, contentType = { _, _ -> "line" }) { _, line ->
            Text(line, color = Color.White, style = readingStyle(line, 21), modifier = Modifier.padding(vertical = 7.dp))
        }
    }
}

/** For a song without words on screen: its name, large, and the light behind it at full strength. */
@Composable
private fun TitleCard(title: String, message: String, action: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val height = maxHeight
        Column(Modifier.fillMaxSize().padding(start = SIDE, end = SIDE, bottom = 40.dp), verticalArrangement = Arrangement.Bottom) {
            LargeText(title, height * SUNG_LINE_MAX_HEIGHT)
            Text(
                message, color = Color.White.copy(alpha = 0.88f), style = SonicNocturneTypography.titleMedium.copy(fontSize = 17.sp),
                fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 14.dp, bottom = 18.dp)
            )
            Box(Modifier.heightIn(min = 44.dp), contentAlignment = Alignment.CenterStart) { action() }
        }
    }
}

@Composable
private fun SearchAgain(onRetry: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(Color(0xCC0F0F16))
            .clickable(onClick = onRetry)
            .heightIn(min = 44.dp)
            .padding(start = 14.dp, end = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(Icons.Filled.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
        Text("Search again", color = Color.White, style = SonicNocturneTypography.labelLarge)
    }
}

@Composable
private fun Controls(
    progressFlow: StateFlow<PlaybackProgress>, playbackState: PlaybackState, songId: String?, dominantColor: Color, secondaryColor: Color,
    onSeek: (Long) -> Unit, onPlayPause: () -> Unit, onNext: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().padding(start = SIDE, end = 12.dp, top = 8.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val isWaiting = playbackState == PlaybackState.Loading
        val showsPause = isWaiting || playbackState is PlaybackState.Playing
        val onButton = if (dominantColor.luminance() > 0.55f) Color(0xFF07070A) else Color.White
        Box(
            Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(Brush.linearGradient(listOf(dominantColor, secondaryColor)))
                .clickable(onClick = onPlayPause),
            contentAlignment = Alignment.Center
        ) {
            if (isWaiting) CircularProgressIndicator(Modifier.size(48.dp), color = onButton.copy(alpha = 0.85f), strokeWidth = 2.dp)
            val (icon, label) = when {
                playbackState is PlaybackState.Error -> Icons.Filled.Refresh to "Retry playback"
                showsPause -> Icons.Filled.Pause to "Pause"
                else -> Icons.Filled.PlayArrow to "Play"
            }
            Icon(icon, label, tint = onButton, modifier = Modifier.size(30.dp))
        }
        SeekBar(progressFlow, songId, onSeek, Modifier.weight(1f).padding(start = 14.dp, end = 4.dp))
        IconButton(onClick = onNext, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Filled.SkipNext, "Next", tint = Color.White, modifier = Modifier.size(30.dp))
        }
    }
}

@Composable
private fun SeekBar(progressFlow: StateFlow<PlaybackProgress>, songId: String?, onSeek: (Long) -> Unit, modifier: Modifier) {
    val haptic = rememberDreaminHaptics()
    val progress by progressFlow.collectAsStateWithLifecycle()
    val duration = progress.durationMs
    val currentOnSeek by rememberUpdatedState(onSeek)
    // Under the finger while it drags, and afterwards until the player has arrived there.
    var dragged by remember(songId) { mutableFloatStateOf(-1f) }
    var target by remember(songId) { mutableStateOf<Long?>(null) }
    var jumps by remember { mutableIntStateOf(0) }
    LaunchedEffect(jumps) { delay(SEEK_WAIT_MS); target = null }
    LaunchedEffect(progress.currentPositionMs, target) { target?.let { if (abs(progress.currentPositionMs - it) <= SEEK_SETTLED_MS) target = null } }
    val shownMs = if (dragged >= 0f) (dragged * duration).toLong() else target ?: progress.currentPositionMs
    fun jump(share: Float) {
        val ms = (share * duration).toLong()
        target = ms; dragged = -1f; jumps++
        haptic.tick()
        currentOnSeek(ms)
    }
    Column(modifier) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(28.dp)
                .pointerInput(duration, songId) { detectTapGestures { jump((it.x / size.width).coerceIn(0f, 1f)) } }
                .pointerInput(duration, songId) {
                    detectHorizontalDragGestures(
                        onDragStart = { dragged = (it.x / size.width).coerceIn(0f, 1f); haptic.tick() },
                        onDragEnd = { jump(dragged.coerceIn(0f, 1f)) },
                        onDragCancel = { dragged = -1f }
                    ) { change, _ -> change.consume(); dragged = (change.position.x / size.width).coerceIn(0f, 1f) }
                }
        ) {
            val thickness = (if (dragged >= 0f) 6.dp else 4.dp).toPx()
            val top = (size.height - thickness) / 2f
            val played = if (duration > 0) (shownMs.toFloat() / duration).coerceIn(0f, 1f) else 0f
            drawRoundRect(Color.White.copy(alpha = 0.26f), Offset(0f, top), Size(size.width, thickness), CornerRadius(thickness))
            drawRoundRect(Color.White, Offset(0f, top), Size(size.width * played, thickness), CornerRadius(thickness))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            RollingTimeText(shownMs.coerceAtLeast(0L) / 1000L * 1000L, Color.White.copy(alpha = 0.8f), animate = dragged < 0f)
            RollingTimeText(duration, Color.White.copy(alpha = 0.8f))
        }
    }
}
