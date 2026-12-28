package com.shyan.dreamin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors

/** One way to sort a list. [direction] says which way round, for a sort that a second tap turns around. */
internal class SortChoice(val label: String, val icon: ImageVector, val isChosen: Boolean, val direction: String? = null, val onChoose: () -> Unit)

/** The sort button inside the search field, with its menu. It is lit once the first of the [choices] is not the chosen one. */
@Composable
internal fun SortButton(choices: List<SortChoice>, accent: Color) {
    val colors = LocalDreaminColors.current
    var isOpen by remember { mutableStateOf(false) }
    val chosen = choices.firstOrNull { it.isChosen }
    Box {
        IconButton(onClick = { isOpen = true }, modifier = Modifier.size(44.dp)) {
            Icon(
                Icons.AutoMirrored.Filled.Sort,
                contentDescription = "Sort, now by ${chosen?.label.orEmpty()}",
                tint = if (choices.firstOrNull()?.isChosen == true) colors.onSurfaceVariant else accent,
                modifier = Modifier.size(21.dp)
            )
        }
        DropdownMenu(
            expanded = isOpen,
            onDismissRequest = { isOpen = false },
            modifier = Modifier
                .background(colors.surfaceHighest, DreaminShapes.medium)
                .border(1.dp, colors.outlineVariant, DreaminShapes.medium)
                .width(190.dp)
        ) {
            choices.forEach { choice ->
                val tint = if (choice.isChosen) accent else colors.onSurface
                DropdownMenuItem(
                    text = { Text(choice.label, color = tint, fontWeight = if (choice.isChosen) FontWeight.Bold else FontWeight.Normal, style = MaterialTheme.typography.bodyMedium) },
                    leadingIcon = { Icon(choice.icon, contentDescription = null, tint = if (choice.isChosen) accent else colors.onSurfaceVariant, modifier = Modifier.size(18.dp)) },
                    trailingIcon = { if (choice.isChosen && choice.direction != null) Text(choice.direction, style = MaterialTheme.typography.labelSmall, color = accent) },
                    onClick = {
                        choice.onChoose()
                        isOpen = false
                    }
                )
            }
        }
    }
}
