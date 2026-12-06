package com.kinderman.pudinzinho.ui.library

import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance

/** Matches the translucent white surface used by the memory cards. */
@Composable
internal fun libraryCardColors() = CardDefaults.outlinedCardColors(
    containerColor = Color.Transparent,
    contentColor = MaterialTheme.colorScheme.onSurface,
)
