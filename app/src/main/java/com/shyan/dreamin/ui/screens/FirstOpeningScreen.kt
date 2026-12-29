package com.shyan.dreamin.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.ContentPaste
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.shyan.dreamin.data.model.PlayerUiState
import com.shyan.dreamin.data.model.SpotifyImportState
import com.shyan.dreamin.ui.components.LightPlace
import com.shyan.dreamin.ui.components.rememberAppLight
import com.shyan.dreamin.ui.components.rememberBackupActions
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.ui.theme.rememberDreaminHaptics
import com.shyan.dreamin.viewmodel.MusicPlayerViewModel

private val SIDE = 24.dp
private val SLEEVE_MAX = 312.dp
private val SLEEVE_MIN = 220.dp
private const val SLEEVE_SHARE = 0.36f
private val SLEEVE_CORNER = 22.dp
private val BUTTON_HEIGHT = 56.dp
private const val MISSING_NAMED = 2

/** How many covers go side by side in a playlist of this many songs. */
internal fun coversAcross(songs: Int): Int = when {
    songs >= 16 -> 4
    songs >= 9 -> 3
    songs >= 4 -> 2
    else -> 1
}

/** How many covers are there once this much of the playlist has been looked through. */
internal fun coversAfter(done: Int, songs: Int): Int {
    val all = coversAcross(songs) * coversAcross(songs)
    return if (songs <= 0) 0 else (done.toLong() * all / songs).toInt().coerceIn(0, all)
}

/** The first page of a new install: bring a Spotify playlist or a backup file, or start without one. */
@Composable
fun FirstOpeningScreen(state: PlayerUiState, vm: MusicPlayerViewModel) {
    val context = LocalContext.current
    val backup = rememberBackupActions(
        hasSomethingToSave = { false },
        onSaveTo = {},
        onRestoreFrom = vm::bringBackup,
        onMessage = vm::showBackupProblem
    )
    val bringing = state.bringing
    val cover = (bringing as? SpotifyImportState.MatchingTracks)?.coverUrl ?: (bringing as? SpotifyImportState.Success)?.coverUrl
    val light = rememberAppLight(
        isEnabled = state.lightBackgroundEnabled,
        songId = cover,
        artworkUrl = cover,
        dominantColor = Color(state.dominantColor),
        secondaryColor = Color(state.secondaryColor),
        backgroundColor = LocalDreaminColors.current.background,
        isMoving = bringing is SpotifyImportState.FetchingMetadata || bringing is SpotifyImportState.MatchingTracks,
        place = LightPlace.Home,
        isGrown = false,
        isHomeInView = false
    )
    Box(Modifier.fillMaxSize().background(LocalDreaminColors.current.background)) {
        light?.takeIf { it.isAvailable }?.let { HeaderLight(it, Color(state.dominantColor), remember { LitHeader() }) }
        FirstOpeningPage(
            bringing = bringing,
            problem = state.bringProblem,
            backupProblem = state.backupProblem,
            onPaste = { vm.bringPlaylist(copiedText(context)) },
            onOpenBackup = backup.restore,
            onStart = vm::finishFirstOpening,
            onFindMissing = vm::findMissingAgain
        )
    }
}

private fun copiedText(context: android.content.Context): String = runCatching {
    val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    clipboard.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()
}.getOrNull().orEmpty()

@Composable
internal fun FirstOpeningPage(
    bringing: SpotifyImportState,
    problem: String?,
    backupProblem: String?,
    onPaste: () -> Unit,
    onOpenBackup: () -> Unit,
    onStart: () -> Unit,
    onFindMissing: (SpotifyImportState.Success) -> Unit = {}
) {
    val isBringing = bringing !is SpotifyImportState.Idle && bringing !is SpotifyImportState.Error
    BoxWithConstraints(Modifier.fillMaxSize().systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
        val sleeve = (maxHeight * SLEEVE_SHARE).coerceIn(SLEEVE_MIN, SLEEVE_MAX).coerceAtMost(maxWidth - SIDE * 2)
        AnimatedContent(
            targetState = isBringing,
            transitionSpec = { fadeIn(tween(DreaminMotion.DurationLong)) togetherWith fadeOut(tween(DreaminMotion.DurationShort)) },
            label = "first_opening",
            modifier = Modifier.widthIn(max = 520.dp).fillMaxSize()
        ) { hasLink ->
            if (hasLink) ComingIn(bringing, sleeve, onStart, onFindMissing) else AskForMusic(problem, backupProblem, sleeve, onPaste, onOpenBackup, onStart)
        }
    }
}

/** The page scrolls when the phone is small or the text large. The button at the bottom always stays. */
@Composable
private fun PageFrame(title: String, line: String, bottom: @Composable () -> Unit, content: @Composable () -> Unit) {
    val colors = LocalDreaminColors.current
    Column(Modifier.fillMaxSize().padding(horizontal = SIDE)) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(Modifier.fillMaxWidth().padding(top = 40.dp, bottom = 32.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.headlineLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
                Spacer(Modifier.height(6.dp))
                Text(line, style = MaterialTheme.typography.bodyLarge, color = colors.onSurface.copy(alpha = 0.78f))
            }
            content()
            Spacer(Modifier.height(24.dp))
        }
        Box(Modifier.padding(top = 8.dp, bottom = 16.dp)) { bottom() }
    }
}

@Composable
private fun AskForMusic(problem: String?, backupProblem: String?, sleeve: Dp, onPaste: () -> Unit, onOpenBackup: () -> Unit, onStart: () -> Unit) {
    val colors = LocalDreaminColors.current
    val haptic = rememberDreaminHaptics()
    LaunchedEffect(problem, backupProblem) { if (problem != null || backupProblem != null) haptic.reject() }
    PageFrame(
        title = "Bring your music",
        line = "Playlists you already made work here.",
        bottom = { QuietButton("Start without one") { haptic.confirm(); onStart() } }
    ) {
        // An empty sleeve: the place where the playlist's covers come in.
        val edge = colors.onSurface.copy(alpha = 0.42f)
        Column(
            Modifier
                .width(sleeve)
                .heightIn(min = sleeve)
                .clip(RoundedCornerShape(SLEEVE_CORNER))
                .background(colors.surfaceHigh.copy(alpha = 0.5f))
                .drawBehind {
                    val line = 2.dp.toPx()
                    drawRoundRect(
                        color = edge,
                        topLeft = Offset(line / 2, line / 2),
                        size = Size(size.width - line, size.height - line),
                        cornerRadius = CornerRadius(SLEEVE_CORNER.toPx() - line / 2),
                        style = Stroke(line, pathEffect = PathEffect.dashPathEffect(floatArrayOf(9.dp.toPx(), 8.dp.toPx())))
                    )
                }
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
        ) {
            Icon(Icons.Outlined.Link, contentDescription = null, tint = colors.onSurface, modifier = Modifier.size(40.dp))
            Text(
                problem ?: "Copy a Spotify playlist's link, then",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                textAlign = TextAlign.Center,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
            )
            BrightButton("Paste it", Icons.Outlined.ContentPaste) { haptic.tick(); onPaste() }
        }
        Spacer(Modifier.height(24.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(DreaminShapes.large)
                .background(colors.surfaceHighest.copy(alpha = 0.7f))
                .clickable(role = Role.Button, onClick = onOpenBackup)
                .heightIn(min = 72.dp)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Icon(Icons.Outlined.FolderOpen, contentDescription = null, tint = colors.onSurface, modifier = Modifier.size(24.dp))
            Column(Modifier.weight(1f)) {
                Text("Open a backup file", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.onSurface)
                Text(
                    backupProblem ?: "From Dreamin on your old phone",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (backupProblem != null) colors.onSurface else colors.onSurfaceVariant,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = colors.onSurfaceVariant)
        }
    }
}

/** The covers come into the sleeve while the songs are being found. */
@Composable
private fun ComingIn(bringing: SpotifyImportState, sleeve: Dp, onStart: () -> Unit, onFindMissing: (SpotifyImportState.Success) -> Unit) {
    val colors = LocalDreaminColors.current
    val haptic = rememberDreaminHaptics()
    val progress = bringing as? SpotifyImportState.MatchingTracks
    val found = bringing as? SpotifyImportState.Success
    val total = found?.totalTracks ?: progress?.totalTracks ?: 0
    var covers by rememberSaveable { mutableStateOf(listOf<String>()) }
    LaunchedEffect(bringing) {
        if (found != null) {
            val all = coversAcross(total) * coversAcross(total)
            covers = (covers + found.matchedSongs.map { it.displayArtworkUrl }.filter { it.isNotBlank() && it !in covers }.distinct()).take(all)
            haptic.confirm()
        } else if (progress != null && progress.currentArtworkUrl.isNotBlank()) {
            val room = coversAfter(progress.currentTrackIndex, total)
            if (covers.size < room && progress.currentArtworkUrl !in covers) covers = covers + progress.currentArtworkUrl
        }
    }
    PageFrame(
        title = found?.playlistTitle ?: progress?.playlistTitle ?: "Opening your playlist",
        line = when {
            found != null -> "${found.matchedCount} of $total songs found"
            progress != null -> "${progress.matchedCount} of $total songs found"
            else -> "Reading the songs in it"
        },
        bottom = {
            if (found != null) BrightButton("Go to Home", modifier = Modifier.fillMaxWidth().heightIn(min = BUTTON_HEIGHT)) { haptic.confirm(); onStart() }
            else QuietButton("Go to Home while it works") { haptic.tick(); onStart() }
        }
    ) {
        Column(Modifier.width(sleeve)) {
            Sleeve(covers, coversAcross(if (total == 0) Int.MAX_VALUE else total), sleeve)
            Spacer(Modifier.height(24.dp))
            val done by animateFloatAsState(
                if (found != null) 1f else if (total > 0) progress!!.currentTrackIndex / total.toFloat() else 0f,
                DreaminMotion.smooth(), label = "songs_looked_through"
            )
            val track = colors.onSurface.copy(alpha = 0.16f)
            val fill = colors.onSurface
            Box(
                Modifier.fillMaxWidth().height(4.dp).drawBehind {
                    drawRoundRect(track, cornerRadius = CornerRadius(size.height / 2))
                    if (done > 0f) drawRoundRect(fill, size = Size(size.width * done, size.height), cornerRadius = CornerRadius(size.height / 2))
                }
            )
            Spacer(Modifier.height(16.dp))
            Text(
                when {
                    found != null -> howItWent(found)
                    progress != null -> "Looking for ${progress.currentTrackName}, ${progress.currentTrackArtist}"
                    else -> ""
                },
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                minLines = 2,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { if (found != null) liveRegion = LiveRegionMode.Polite }
            )
            if (found != null && found.unmatchedTracks.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                QuietButton("Try them again", isEnabled = !found.isLookingAgain) { haptic.tick(); onFindMissing(found) }
            }
        }
    }
}

/** Names the first few songs that are missing, so it is clear which ones. */
internal fun howItWent(imported: SpotifyImportState.Success): String {
    val missing = imported.unmatchedTracks.map { it.title }
    return when {
        missing.isEmpty() -> "It's in your Library now."
        imported.isLookingAgain -> "Looking again for ${if (missing.size == 1) missing.single() else "${missing.size} songs"}"
        imported.secondLook != null -> imported.secondLook
        missing.size <= MISSING_NAMED -> "Not found: ${missing.joinToString(", ")}"
        else -> "Not found: ${missing.take(MISSING_NAMED).joinToString(", ")} and ${missing.size - MISSING_NAMED} more"
    }
}

@Composable
private fun Sleeve(covers: List<String>, across: Int, size: Dp) {
    val colors = LocalDreaminColors.current
    Column(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(SLEEVE_CORNER))
            .background(colors.surfaceContainer)
            .clearAndSetSemantics { }
    ) {
        repeat(across) { row ->
            Row(Modifier.weight(1f).fillMaxWidth()) {
                repeat(across) { column ->
                    Box(Modifier.weight(1f).fillMaxHeight().border(0.5.dp, colors.outlineVariant)) {
                        covers.getOrNull(row * across + column)?.let { cover ->
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current).data(cover).size(300).crossfade(DreaminMotion.DurationLong).build(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BrightButton(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    Button(
        onClick = onClick,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(containerColor = colors.onSurface, contentColor = colors.background),
        modifier = modifier.heightIn(min = 48.dp)
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
    }
}

/** As wide as the page, so starting without a playlist is as easy to see as pasting one. */
@Composable
private fun QuietButton(text: String, isEnabled: Boolean = true, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    Button(
        onClick = onClick,
        enabled = isEnabled,
        shape = CircleShape,
        colors = ButtonDefaults.buttonColors(
            containerColor = colors.surfaceBright,
            contentColor = colors.onSurface,
            disabledContainerColor = colors.surfaceBright.copy(alpha = 0.5f),
            disabledContentColor = colors.onSurface.copy(alpha = 0.5f)
        ),
        border = BorderStroke(1.dp, colors.onSurface.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth().heightIn(min = BUTTON_HEIGHT)
    ) {
        Text(text, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold)
    }
}
