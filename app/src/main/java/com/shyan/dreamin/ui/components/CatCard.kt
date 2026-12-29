@file:OptIn(ExperimentalLayoutApi::class)

package com.shyan.dreamin.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.shyan.dreamin.ui.theme.DreaminShapes
import com.shyan.dreamin.ui.theme.LocalDreaminColors

class CatCardButton(
    val text: String,
    val icon: ImageVector? = null,
    val color: Color = Color.White,
    val textColor: Color = Color(0xFF07070A),
    val onClick: () -> Unit
)

/**
 * How the cat talks: a card with a few words and what to do about them, and the cat asleep on its edge.
 * One on a page at most, and never on Now Playing, Lyrics or search. Ten words are plenty. The card grows
 * with the words, and its buttons go below each other when they don't fit side by side.
 */
@Composable
fun CatCard(words: String, button: CatCardButton? = null, modifier: Modifier = Modifier, otherButton: CatCardButton? = null) {
    val colors = LocalDreaminColors.current
    Box(modifier.fillMaxWidth()) {
        Column(
            Modifier
                .padding(top = CAT_LIES_AT)
                .fillMaxWidth()
                .clip(DreaminShapes.large)
                .background(colors.surfaceHighest.copy(alpha = 0.78f))
                .border(1.dp, Color.White.copy(alpha = 0.09f), DreaminShapes.large)
                // The cat's paws and tail hang into the card, so the words start below them.
                .padding(start = 20.dp, end = 20.dp, top = 34.dp, bottom = 16.dp)
        ) {
            Text(words, style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, lineHeight = 24.sp), fontWeight = FontWeight.SemiBold, color = Color.White)
            if (button != null) FlowRow(
                Modifier.padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Button(
                    onClick = button.onClick,
                    colors = ButtonDefaults.buttonColors(containerColor = button.color, contentColor = button.textColor),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) { ButtonWords(button) }
                if (otherButton != null) {
                    TextButton(
                        onClick = otherButton.onClick,
                        colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) { ButtonWords(otherButton) }
                }
            }
        }
        DreaminCatOnCard(Modifier.align(Alignment.TopEnd).padding(end = 14.dp))
    }
}

@Composable
private fun ButtonWords(button: CatCardButton) {
    if (button.icon != null) {
        Icon(button.icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
    }
    Text(button.text, fontWeight = FontWeight.Bold)
}
