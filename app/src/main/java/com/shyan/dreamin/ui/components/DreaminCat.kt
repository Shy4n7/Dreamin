package com.shyan.dreamin.ui.components

import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.shyan.dreamin.R

/**
 * Dreamin's cat, asleep, as in the logo. The app's pages get the cat only from here, so another drawing
 * of it replaces the two pictures and nothing else. [isSmall] is for a cat the size of an icon.
 */
@Composable
fun DreaminCat(modifier: Modifier = Modifier, isSmall: Boolean = false) = Image(
    painter = painterResource(if (isSmall) R.drawable.dreamin_cat_small else R.drawable.dreamin_cat_asleep),
    contentDescription = null,
    contentScale = ContentScale.Fit,
    modifier = modifier
)
