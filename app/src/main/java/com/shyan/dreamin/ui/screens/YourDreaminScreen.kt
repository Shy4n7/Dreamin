@file:OptIn(ExperimentalMaterial3Api::class)

package com.shyan.dreamin.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.WbIridescent
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SheetState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.shyan.dreamin.BuildConfig
import com.shyan.dreamin.data.model.HomeLayout
import com.shyan.dreamin.data.model.Need
import com.shyan.dreamin.data.model.WhatsNew
import com.shyan.dreamin.service.AudioFxManager
import com.shyan.dreamin.service.EqualizerUiState
import com.shyan.dreamin.service.PreBufferManager
import com.shyan.dreamin.ui.components.CatCard
import com.shyan.dreamin.ui.components.CatCardButton
import com.shyan.dreamin.ui.components.DreaminCat
import com.shyan.dreamin.ui.components.LocalBackupActions
import com.shyan.dreamin.ui.components.SoundSettingsSheet
import com.shyan.dreamin.ui.components.openBackgroundPlaybackSettings
import com.shyan.dreamin.ui.components.rememberOpenReleasePage
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val ROW_HEIGHT = 52.dp
private val CAT_WIDTH = 168.dp
/** On a colour paler than this, a white switch can not be seen. */
private const val PALE = 0.6f

/** What the rows of [YourDreaminScreen] say. */
data class YourDreaminState(
    val name: String,
    val needs: List<Need>,
    /** Null on a phone that can't draw the light. */
    val isLightOn: Boolean?,
    val homeLayout: HomeLayout,
    val downloads: Int,
    val downloadedBytes: Long,
    val lastBackupAt: Long?
)

/**
 * The page behind Home's cat: what needs the person first, then every setting of the app in one place.
 * Like Library's pages it has no background, so the light behind the header stays still while it opens.
 */
@Composable
fun YourDreaminScreen(
    state: YourDreaminState,
    accent: Color,
    litHeader: LitHeader,
    isShown: Boolean,
    bottomPadding: Dp,
    onBack: () -> Unit,
    onSaveName: (String) -> Unit,
    onToggleLight: () -> Unit,
    onEditHome: () -> Unit,
    onOpenDownloads: () -> Unit
) {
    val context = LocalContext.current
    val scroll = rememberScrollState()
    LitHeaderPage(litHeader, isShown, isScrolling = { scroll.isScrollInProgress }) { (scroll.value / HEADER_FOLD_PX).coerceIn(0f, 1f) }

    LaunchedEffect(Unit) {
        AudioFxManager.init(context.applicationContext)
        PreBufferManager.loadSettings(context)
    }
    val sound by AudioFxManager.uiState.collectAsStateWithLifecycle()
    val preloadsOnMobileData by PreBufferManager.preBufferOnMetered.collectAsStateWithLifecycle()
    val openReleasePage = rememberOpenReleasePage()

    var isNameOpen by rememberSaveable { mutableStateOf(false) }
    var isSoundOpen by rememberSaveable { mutableStateOf(false) }
    var isBackupOpen by rememberSaveable { mutableStateOf(false) }
    var isNewsOpen by rememberSaveable { mutableStateOf(false) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val pageHeight = maxHeight
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .heightIn(min = pageHeight)
                .statusBarsPadding()
                .padding(horizontal = PAGE_PADDING)
                .padding(bottom = bottomPadding),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                PageHeader("YOUR DREAMIN", onBack = onBack) { NameLine(state.name) { isNameOpen = true } }
                Spacer(Modifier.height(4.dp))
                state.needs.forEachIndexed { i, need ->
                    when (need) {
                        is Need.Update -> CatCard("Dreamin ${need.version} is out. You have ${BuildConfig.VERSION_NAME}.", CatCardButton("Get it", onClick = openReleasePage), Modifier.padding(bottom = 8.dp))
                        Need.RunInBackground -> NeedCard("Your phone may stop the music", "When the screen is off", "Allow", isFirst = i == 0) { openBackgroundPlaybackSettings(context) }
                    }
                }
                if (state.needs.isNotEmpty()) Spacer(Modifier.height(6.dp))
                state.isLightOn?.let { SwitchRow(Icons.Outlined.WbIridescent, "Moving light", it, accent, onToggleLight) }
                LinkRow(Icons.Outlined.GraphicEq, "Sound", soundName(sound)) { isSoundOpen = true }
                LinkRow(Icons.Outlined.Home, "Your Home", sectionsShown(state.homeLayout), onEditHome)
                LinkRow(Icons.Outlined.Download, "Downloads", roomTaken(state.downloads, state.downloadedBytes), onOpenDownloads)
                SwitchRow(Icons.Outlined.Bolt, "Preload on mobile data", preloadsOnMobileData, accent) {
                    PreBufferManager.setPreBufferOnMetered(context, !preloadsOnMobileData)
                }
                LinkRow(Icons.Outlined.Save, "Backup", backupDay(state.lastBackupAt)) { isBackupOpen = true }
            }
            // One cat is enough, so it leaves this place while it lies on the card.
            AboutDreamin(hasCat = state.needs.none { it is Need.Update }) { isNewsOpen = true }
        }
    }

    if (isNameOpen) {
        EditNameDialog(currentName = state.name, onDismiss = { isNameOpen = false }, onSave = { onSaveName(it); isNameOpen = false })
    }
    if (isSoundOpen) SoundSettingsSheet(onDismiss = { isSoundOpen = false })
    if (isBackupOpen) BackupSheet { isBackupOpen = false }
    if (isNewsOpen) WhatsNewSheet { isNewsOpen = false }
}

@Composable
private fun NameLine(name: String, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(DreaminShapes.small)
            .clickable(role = Role.Button, onClickLabel = if (name.isBlank()) "Add your name" else "Change your name", onClick = onClick)
            .heightIn(min = 36.dp)
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            name.trim().ifEmpty { "Add your name" },
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
        )
        Icon(Icons.Outlined.Edit, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
    }
}

@Composable
private fun NeedCard(title: String, text: String, button: String, isFirst: Boolean, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(DreaminShapes.large)
            .background(colors.surfaceHighest.copy(alpha = 0.78f))
            .heightIn(min = 78.dp)
            .padding(start = 18.dp, end = 14.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = Color.White)
            Text(text, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Button(
            onClick = onClick,
            colors = if (isFirst) ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = colors.background)
            else ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.12f), contentColor = Color.White)
        ) {
            Text(button, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, modifier: Modifier, end: @Composable () -> Unit) {
    val colors = LocalDreaminColors.current
    Row(modifier.fillMaxWidth().heightIn(min = ROW_HEIGHT), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, contentDescription = null, tint = Color.White.copy(alpha = 0.8f), modifier = Modifier.size(23.dp))
        Spacer(Modifier.width(16.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.onSurface, modifier = Modifier.weight(1f).padding(vertical = 4.dp))
        Spacer(Modifier.width(12.dp))
        end()
    }
}

@Composable
private fun SwitchRow(icon: ImageVector, title: String, isOn: Boolean, accent: Color, onToggle: () -> Unit) {
    val colors = LocalDreaminColors.current
    SettingRow(icon, title, Modifier.toggleable(value = isOn, role = Role.Switch) { onToggle() }) {
        Switch(
            checked = isOn,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                checkedThumbColor = if (accent.luminance() > PALE) colors.background else Color.White,
                checkedTrackColor = accent,
                uncheckedThumbColor = colors.onSurfaceVariant,
                uncheckedTrackColor = colors.surfaceHighest
            )
        )
    }
}

@Composable
private fun LinkRow(icon: ImageVector, title: String, value: String, onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    SettingRow(icon, title, Modifier.clickable(role = Role.Button, onClick = onClick)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.End,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 190.dp)
            )
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = Color.White.copy(alpha = 0.4f), modifier = Modifier.padding(start = 4.dp).size(22.dp))
        }
    }
}

/** The cat sleeps under everything else, with the app's version. */
@Composable
private fun AboutDreamin(hasCat: Boolean, onOpenNews: () -> Unit) {
    val colors = LocalDreaminColors.current
    Column(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (hasCat) DreaminCat(Modifier.width(CAT_WIDTH))
        Text(
            "Dreamin ${BuildConfig.VERSION_NAME}, made by Shyan",
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant,
            modifier = Modifier.padding(top = 14.dp)
        )
        Box(
            Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onOpenNews).heightIn(min = 44.dp).padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("What's new", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold, color = Color.White)
        }
    }
}

@Composable
private fun BackupSheet(onClosed: () -> Unit) {
    val backup = LocalBackupActions.current
    val sheet = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    fun closeThen(action: () -> Unit) {
        scope.launch { sheet.hide() }.invokeOnCompletion { onClosed(); action() }
    }
    PageSheet("Backup", onClosed, sheet) {
        Text(
            "Your playlists and favourites in a file, for a new phone or a reinstall. Downloads aren't in it.",
            style = MaterialTheme.typography.bodyMedium,
            color = LocalDreaminColors.current.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        SettingRow(Icons.Outlined.Save, "Save to a file", Modifier.clickable(role = Role.Button) { closeThen(backup.save) }) {}
        SettingRow(Icons.Outlined.FolderOpen, "Restore from a file", Modifier.clickable(role = Role.Button) { closeThen(backup.restore) }) {}
    }
}

@Composable
private fun WhatsNewSheet(onClosed: () -> Unit) {
    PageSheet("New in ${WhatsNew.VERSION}", onClosed) {
        WhatsNew.things.forEach { thing ->
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                Text(thing.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Bold, color = Color.White)
                Text(thing.text, style = MaterialTheme.typography.bodyMedium, color = LocalDreaminColors.current.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun PageSheet(
    title: String,
    onClosed: () -> Unit,
    sheet: SheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    content: @Composable () -> Unit
) {
    val colors = LocalDreaminColors.current
    ModalBottomSheet(onDismissRequest = onClosed, sheetState = sheet, containerColor = colors.surfaceHigh, contentColor = colors.onSurface, shape = DreaminShapes.sheet) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 16.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.padding(bottom = 10.dp))
            content()
        }
    }
}

internal fun soundName(sound: EqualizerUiState): String = when {
    !sound.isEnabled -> "Original"
    else -> sound.activeAutoEqProfile?.displayName ?: sound.selectedPresetName
}

internal fun sectionsShown(layout: HomeLayout): String =
    if (layout.hidden.isEmpty()) "All ${layout.order.size} sections" else "${layout.shown.size} of ${layout.order.size} sections"

internal fun roomTaken(songs: Int, bytes: Long): String {
    val mb = bytes / 1_000_000.0
    return when {
        songs == 0 -> "None yet"
        bytes <= 0L -> songCount(songs)
        mb >= 1000 -> String.format(Locale.getDefault(), "%.1f GB", mb / 1000)
        else -> String.format(Locale.getDefault(), "%.0f MB", mb.coerceAtLeast(1.0))
    }
}

internal fun backupDay(at: Long?, today: LocalDate = LocalDate.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    if (at == null) return "Not yet"
    val day = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()
    return when {
        day == today -> "Today"
        day == today.minusDays(1) -> "Yesterday"
        day.year == today.year -> day.format(DateTimeFormatter.ofPattern("MMM d", Locale.getDefault()))
        else -> day.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.getDefault()))
    }
}
