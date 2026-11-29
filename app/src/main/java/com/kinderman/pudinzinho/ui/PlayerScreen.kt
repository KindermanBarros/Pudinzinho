package com.kinderman.pudinzinho.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kinderman.pudinzinho.core.LyricsTimeline
import com.kinderman.pudinzinho.data.PlaybackState
import java.util.Locale

@Composable
fun PlayerScreen(state: AppUiState, playback: PlaybackState, positionMs: Long,
    toggle: () -> Unit, previous: () -> Unit, next: () -> Unit, seek: (Long) -> Unit,
    adjustOffset: (Long) -> Unit, retryLyrics: () -> Unit, reconnect: () -> Unit) {
    val track = playback.track
    if (track == null) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("A nossa música", style = MaterialTheme.typography.headlineLarge)
            Text("Escolha uma música em Descobrir ou abra sua playlist no Spotify.")
            playback.error?.let { Text(it) }
            state.playbackApiError?.let { Text(it) }
            if (state.partner != null) Button(onClick = reconnect, enabled = !playback.connecting) {
                Text(if (playback.connecting) "Conectando…" else "Conectar reprodução")
            }
        }
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
        state.playbackDevice?.let { Text("Tocando em $it", style = MaterialTheme.typography.labelMedium) }
        state.playbackApiError?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        if (!playback.connected) MessageBanner(playback.error ?: "Reprodução desconectada", "Conectar", reconnect)
        else playback.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        BoxWithConstraints(Modifier.weight(1f)) {
            if (maxWidth >= 840.dp) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
                    Column(Modifier.width(320.dp).fillMaxHeight().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        TrackControls(playback, positionMs, toggle, previous, next, seek, largeCover = true)
                        OffsetControls(state.lyricOffsetMs, adjustOffset)
                    }
                    LyricsPanel(state, positionMs, track.uri, retryLyrics, Modifier.weight(1f))
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    TrackControls(playback, positionMs, toggle, previous, next, seek)
                    OffsetControls(state.lyricOffsetMs, adjustOffset)
                    LyricsPanel(state, positionMs, track.uri, retryLyrics, Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun TrackControls(playback: PlaybackState, positionMs: Long, toggle: () -> Unit,
    previous: () -> Unit, next: () -> Unit, seek: (Long) -> Unit, largeCover: Boolean = false) {
    val track = playback.track ?: return
    val context = LocalContext.current
    var dragging by rememberSaveable(track.uri) { mutableStateOf(false) }
    var scrubber by rememberSaveable(track.uri) { mutableFloatStateOf(0f) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (largeCover) playback.cover?.let { cover ->
            Image(cover.asImageBitmap(), "Capa de ${track.album}", Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)))
        }
        if (largeCover && playback.cover == null && track.imageUrl != null)
            AsyncImage(track.imageUrl, "Capa de ${track.album}", Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(24.dp)))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!largeCover && playback.cover == null && track.imageUrl != null)
                AsyncImage(track.imageUrl, "Capa de ${track.album}", Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
            if (!largeCover) playback.cover?.let { cover ->
                Image(cover.asImageBitmap(), "Capa de ${track.album}", Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)))
            }
            Column(Modifier.weight(1f)) {
                Text(track.title, style = MaterialTheme.typography.headlineMedium, maxLines = 2)
                Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(track.uri))) } }) {
            Text("Abrir no Spotify")
        }
        Slider(value = if (dragging) scrubber else positionMs.toFloat().coerceAtMost(track.durationMs.toFloat()),
            onValueChange = { dragging = true; scrubber = it },
            onValueChangeFinished = { seek(scrubber.toLong()); dragging = false },
            valueRange = 0f..track.durationMs.toFloat().coerceAtLeast(1f), enabled = playback.connected && playback.canSeek)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(positionMs), style = MaterialTheme.typography.labelSmall)
            Text(formatTime(track.durationMs), style = MaterialTheme.typography.labelSmall)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = previous, enabled = playback.connected && playback.canSkipPrevious) { Icon(Icons.Rounded.SkipPrevious, "Música anterior") }
            FilledIconButton(onClick = toggle, enabled = playback.connected, modifier = Modifier.padding(horizontal = 20.dp).size(56.dp)) {
                Icon(if (playback.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (playback.paused) "Reproduzir" else "Pausar")
            }
            IconButton(onClick = next, enabled = playback.connected && playback.canSkipNext) { Icon(Icons.Rounded.SkipNext, "Próxima música") }
        }
    }
}

@Composable
private fun OffsetControls(offsetMs: Long, adjust: (Long) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        IconButton(onClick = { adjust(-250) }) { Icon(Icons.Rounded.Remove, "Atrasar letra em 250 milissegundos") }
        Text("Ajuste da letra: ${String.format(Locale.getDefault(), "%+.2f", offsetMs / 1000.0)} s", style = MaterialTheme.typography.labelMedium)
        IconButton(onClick = { adjust(250) }) { Icon(Icons.Rounded.Add, "Adiantar letra em 250 milissegundos") }
    }
}

@Composable
private fun LyricsPanel(state: AppUiState, positionMs: Long, trackUri: String, retry: () -> Unit, modifier: Modifier = Modifier) {
    val document = state.lyrics
    val listState = rememberLazyListState()
    val dragged by listState.interactionSource.collectIsDraggedAsState()
    var following by rememberSaveable(trackUri) { mutableStateOf(true) }
    val active = remember(document, positionMs, state.lyricOffsetMs) {
        LyricsTimeline.activeLine(document?.lines.orEmpty(), positionMs, state.lyricOffsetMs)
    }
    LaunchedEffect(dragged) { if (dragged) following = false }
    LaunchedEffect(active, following, trackUri) {
        if (following && active >= 0) {
            val viewport = listState.layoutInfo.viewportEndOffset - listState.layoutInfo.viewportStartOffset
            listState.animateScrollToItem(active, -(viewport / 3))
        }
    }
    Column(modifier.fillMaxHeight()) {
        if (state.lyricsLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        when {
            state.lyricsLoading && document == null -> Text("Procurando as palavras dessa música…", Modifier.padding(vertical = 24.dp))
            state.lyricsError != null -> {
                Text(state.lyricsError, Modifier.padding(vertical = 16.dp))
                OutlinedButton(onClick = retry) { Text("Tentar novamente") }
            }
            document == null -> {
                Text("Ainda não encontramos a letra desta gravação.", Modifier.padding(vertical = 24.dp))
                TextButton(onClick = retry) { Text("Buscar novamente") }
            }
            document.instrumental -> Text("Uma música sem palavras também diz muito. ♡", Modifier.padding(vertical = 24.dp))
            document.lines.isEmpty() -> {
                Text("Letra · ${document.source}", style = MaterialTheme.typography.labelSmall)
                Text(document.plainText, Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(vertical = 24.dp),
                    style = MaterialTheme.typography.titleLarge)
            }
            else -> {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("Letra · ${document.source}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                    if (!following) TextButton(onClick = { following = true }) { Text("Acompanhar música") }
                }
                LazyColumn(state = listState, modifier = Modifier.weight(1f), contentPadding = PaddingValues(top = 40.dp, bottom = 180.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)) {
                    itemsIndexed(document.lines) { index, line ->
                        val color by animateColorAsState(if (index == active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            label = "Destaque da letra")
                        Text(line.text.ifBlank { "♪" }, color = color, style = MaterialTheme.typography.headlineSmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif),
                            fontWeight = if (index == active) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String = "%d:%02d".format(ms / 60_000, (ms / 1000) % 60)
