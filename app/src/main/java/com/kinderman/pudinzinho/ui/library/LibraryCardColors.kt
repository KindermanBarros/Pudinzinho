package com.kinderman.pudinzinho.ui.library

import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Keeps memoryFrost's translucent veil, artwork glow and lit border visible. */
@Composable
internal fun libraryCardColors() = CardDefaults.outlinedCardColors(
    containerColor = Color.Transparent,
    contentColor = MaterialTheme.colorScheme.onSurface,
)
