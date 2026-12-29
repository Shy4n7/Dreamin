@file:OptIn(ExperimentalMaterial3Api::class)

package com.shyan.dreamin.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.shyan.dreamin.data.model.HomeLayout
import com.shyan.dreamin.data.model.HomeSection
import com.shyan.dreamin.ui.components.ReorderHandle
import com.shyan.dreamin.ui.theme.DreaminMotion
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors
import com.shyan.dreamin.ui.theme.rememberDreaminHaptics
import kotlin.math.roundToInt

private val ROW_HEIGHT = 60.dp
private val COVER_SIZE = 36.dp
private val COVER_STEP = 14.dp
private const val MAX_COVERS = 3
private const val HIDDEN_ALPHA = 0.38f

/** What the sheet shows for one part of Home: its name there, and the first covers in it. */
class HomeSectionLook(val title: String, val covers: List<String?>)

/** Opens [HomeLayoutSheet] from the end of Home. */
@Composable
fun EditHomeButton(onClick: () -> Unit) {
    val colors = LocalDreaminColors.current
    Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
        OutlinedButton(
            onClick = onClick,
            shape = DreaminShapes.large,
            border = BorderStroke(1.dp, colors.outlineVariant),
            colors = ButtonDefaults.outlinedButtonColors(containerColor = colors.surfaceHigh.copy(alpha = 0.6f), contentColor = colors.onSurface),
            modifier = Modifier.heightIn(min = 48.dp)
        ) {
            Icon(Icons.Outlined.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("Edit Home", fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Moves, hides and brings back the parts of Home. Home changes behind it as soon as something is let go. */
@Composable
fun HomeLayoutSheet(
    layout: HomeLayout,
    looks: Map<HomeSection, HomeSectionLook>,
    onChange: (HomeLayout) -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalDreaminColors.current
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.surfaceHigh,
        contentColor = colors.onSurface,
        shape = DreaminShapes.sheet
    ) {
        HomeLayoutEditor(layout, looks, onChange, Modifier.navigationBarsPadding().padding(bottom = 12.dp))
    }
}

@Composable
internal fun HomeLayoutEditor(
    layout: HomeLayout,
    looks: Map<HomeSection, HomeSectionLook>,
    onChange: (HomeLayout) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalDreaminColors.current
    val haptic = rememberDreaminHaptics()
    val density = LocalDensity.current
    // Rows of one height, which grows with the text size, so a dragged row knows whose place it is over.
    val rowHeight = ROW_HEIGHT * density.fontScale.coerceAtLeast(1f)
    val rowPx = with(density) { rowHeight.toPx() }
    val latest by rememberUpdatedState(layout)
    var rows by remember { mutableStateOf(layout.order) }
    var dragged by remember { mutableStateOf<HomeSection?>(null) }
    var pulled by remember { mutableFloatStateOf(0f) }
    var triedToHideLast by remember { mutableStateOf(false) }
    LaunchedEffect(layout) {
        if (dragged == null) rows = layout.order
        if (layout.shown.size > 1) triedToHideLast = false
    }

    fun place(section: HomeSection, to: Int) {
        rows = rows.toMutableList().apply { remove(section); add(to.coerceIn(0, size), section) }
    }

    Column(modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Your Home", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = colors.onSurface, modifier = Modifier.weight(1f))
            if (layout != HomeLayout()) {
                TextButton(onClick = { haptic.confirm(); onChange(HomeLayout()) }) {
                    Text("Reset", color = colors.primary, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        Text(
            if (triedToHideLast) "Home keeps at least one part" else "Drag to move, tap the eye to hide",
            style = MaterialTheme.typography.bodySmall,
            color = if (triedToHideLast) colors.onSurface else colors.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 24.dp).padding(bottom = 8.dp)
        )
        Box(Modifier.fillMaxWidth().height(rowHeight * rows.size)) {
            HomeSection.entries.forEach { section ->
                key(section) {
                    val index = rows.indexOf(section)
                    val isDragged = dragged == section
                    val y by animateFloatAsState(
                        targetValue = index * rowPx + if (isDragged) pulled else 0f,
                        animationSpec = if (isDragged) snap() else DreaminMotion.standard(),
                        label = "home_section_place"
                    )
                    HomeSectionRow(
                        section = section,
                        look = looks[section],
                        isShown = section !in layout.hidden,
                        isNextToPlaylists = section == HomeSection.TopSongs && layout.hasTopSongsNextToPlaylists,
                        isDragged = isDragged,
                        onShownChange = { show ->
                            when {
                                show -> { haptic.tick(); onChange(latest.show(section)) }
                                latest.canHide(section) -> { haptic.tick(); onChange(latest.hide(section)) }
                                else -> { haptic.reject(); triedToHideLast = true }
                            }
                        },
                        onDragStart = { haptic.tick(); dragged = section; pulled = 0f },
                        onDrag = { by ->
                            val at = rows.indexOf(section)
                            // The top row can't go higher and the bottom one can't go lower.
                            pulled = (pulled + by).coerceIn(-at * rowPx, (rows.lastIndex - at) * rowPx)
                            val steps = (pulled / rowPx).roundToInt()
                            if (steps != 0) {
                                place(section, at + steps)
                                pulled -= steps * rowPx
                                haptic.tick()
                            }
                        },
                        onDragEnd = {
                            dragged = null
                            pulled = 0f
                            if (rows != latest.order) onChange(latest.copy(order = rows))
                        },
                        onMove = { by ->
                            place(section, index + by)
                            onChange(latest.copy(order = rows))
                        },
                        canMoveUp = index > 0,
                        canMoveDown = index < rows.lastIndex,
                        modifier = Modifier
                            .zIndex(if (isDragged) 1f else 0f)
                            .offset { IntOffset(0, y.roundToInt()) }
                            .height(rowHeight)
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeSectionRow(
    section: HomeSection,
    look: HomeSectionLook?,
    isShown: Boolean,
    isNextToPlaylists: Boolean,
    isDragged: Boolean,
    onShownChange: (Boolean) -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
    onMove: (Int) -> Unit,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    modifier: Modifier
) {
    val colors = LocalDreaminColors.current
    val title = look?.title.orEmpty()
    val isEmpty = look == null || look.covers.isEmpty()
    Row(
        modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .background(if (isDragged) colors.surfaceBright else colors.surfaceHigh, DreaminShapes.medium)
            .semantics {
                customActions = listOfNotNull(
                    CustomAccessibilityAction("Move up") { onMove(-1); true }.takeIf { canMoveUp },
                    CustomAccessibilityAction("Move down") { onMove(1); true }.takeIf { canMoveDown }
                )
            }
            .padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.weight(1f).alpha(if (isShown) 1f else HIDDEN_ALPHA), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(COVER_SIZE + COVER_STEP * (MAX_COVERS - 1))) {
                val covers = look?.covers.orEmpty().take(MAX_COVERS)
                covers.forEachIndexed { index, cover ->
                    Box(Modifier.offset(x = COVER_STEP * index).zIndex(-index.toFloat())) { SheetArtwork(cover, COVER_SIZE) }
                }
                if (covers.isEmpty()) SheetArtwork(null, COVER_SIZE)
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp), verticalArrangement = Arrangement.Center) {
                Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, color = colors.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val note = when {
                    isEmpty -> "Nothing in it yet"
                    isNextToPlaylists -> "Covers next to your playlist"
                    else -> null
                }
                if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconToggleButton(checked = isShown, onCheckedChange = onShownChange) {
            Icon(
                if (isShown) Icons.Outlined.Visibility else Icons.Outlined.VisibilityOff,
                contentDescription = "Show $title on Home",
                tint = if (isShown) colors.onSurface else colors.onSurfaceVariant,
                modifier = Modifier.size(22.dp)
            )
        }
        ReorderHandle(section.key, isDragged, onDragStart, onDrag, onDragEnd)
    }
}
