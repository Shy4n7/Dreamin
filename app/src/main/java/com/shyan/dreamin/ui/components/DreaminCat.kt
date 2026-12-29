package com.shyan.dreamin.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.shyan.dreamin.R

/**
 * Dreamin's cat, asleep, as in the logo. The app's pages get the cat only from here, so another drawing
 * of it replaces the pictures and nothing else. [isSmall] is for a cat the size of an icon.
 */
@Composable
fun DreaminCat(modifier: Modifier = Modifier, isSmall: Boolean = false) = Image(
    painter = painterResource(if (isSmall) R.drawable.dreamin_cat_small else R.drawable.dreamin_cat_asleep),
    contentDescription = null,
    contentScale = ContentScale.Fit,
    modifier = modifier
)

private val ON_CARD_WIDTH = 132.dp
private val ON_CARD_HEIGHT = 101.dp
/** How far below the top of [DreaminCatOnCard] the edge that it lies on is. Its paws and tail hang lower. */
internal val CAT_LIES_AT = 69.dp

/** The same cat, asleep on the upper edge of a card. */
@Composable
internal fun DreaminCatOnCard(modifier: Modifier = Modifier) = Image(
    painter = painterResource(R.drawable.dreamin_cat_on_card),
    contentDescription = null,
    contentScale = ContentScale.Fit,
    modifier = modifier.width(ON_CARD_WIDTH).height(ON_CARD_HEIGHT)
)
