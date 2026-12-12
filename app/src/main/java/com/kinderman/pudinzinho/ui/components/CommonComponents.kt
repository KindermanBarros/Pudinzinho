package com.kinderman.pudinzinho.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import com.kinderman.pudinzinho.ui.theme.AlbumArtwork

@Composable
fun ActionCard(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Row(
            Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun MessageBanner(text: String, action: String, onAction: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
fun ConnectCard(login: () -> Unit) {
    ActionCard("Conectar Spotify", "Entre com sua conta para continuar.", Icons.Rounded.MusicNote, login)
}

@Composable
fun MiniPlayer(
    state: PlaybackState,
    toggle: () -> Unit,
    canControl: Boolean = state.connected,
    tint: Color = MaterialTheme.colorScheme.primaryContainer,
    next: () -> Unit = {},
    previous: () -> Unit = {},
    canSkipNext: Boolean = canControl,
    canSkipPrevious: Boolean = canControl,
    openQueue: () -> Unit = {},
    open: () -> Unit,
) {
    val sheen = MaterialTheme.colorScheme.onSurface
    val onNext by rememberUpdatedState(next)
    val onPrevious by rememberUpdatedState(previous)
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).memoryFrost(RoundedCornerShape(24.dp), tint),
        shape = RoundedCornerShape(24.dp),
        color = Color.Transparent,
        border = null,
        tonalElevation = 0.dp,
    ) {
        Row(
            Modifier
                .testTag("mini-player")
                .pointerInput(canSkipNext, canSkipPrevious) {
                    var distance = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { distance = 0f },
                        onDragCancel = { distance = 0f },
                        onDragEnd = {
                            if (distance < -56.dp.toPx() && canSkipNext) onNext()
                            else if (distance > 56.dp.toPx() && canSkipPrevious) onPrevious()
                        },
                    ) { change, amount -> change.consume(); distance += amount }
                }
                .background(Brush.linearGradient(listOf(sheen.copy(alpha = .07f), sheen.copy(alpha = .015f))))
                .clickable(onClick = open)
                .padding(start = 12.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlbumArtwork(state, size = 36.dp)
            Column(Modifier.weight(1f).padding(12.dp)) {
                Text(state.track?.title.orEmpty(), maxLines = 1, style = MaterialTheme.typography.titleSmall)
                Text(state.track?.artist.orEmpty(), maxLines = 1, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = toggle, enabled = canControl) {
                Icon(
                    if (state.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    if (state.paused) "Reproduzir" else "Pausar",
                )
            }
            IconButton(onClick = openQueue) {
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, androidx.compose.ui.res.stringResource(
                    com.kinderman.pudinzinho.R.string.queue_open))
            }
        }
    }
}
