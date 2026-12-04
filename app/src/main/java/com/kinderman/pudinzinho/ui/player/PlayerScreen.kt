package com.kinderman.pudinzinho.ui.player

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.LyricsTimeline
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import com.kinderman.pudinzinho.ui.components.MessageBanner
import com.kinderman.pudinzinho.ui.share.PlayerShareActions
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.AlbumArtwork
import java.util.Locale

@Composable
fun PlayerScreen(
    state: AppUiState,
    playback: PlaybackState,
    positionMs: Long,
    toggle: () -> Unit,
    previous: () -> Unit,
    next: () -> Unit,
    seek: (Long) -> Unit,
    adjustOffset: (Long) -> Unit,
    retryLyrics: () -> Unit,
    reconnect: () -> Unit,
    onLyricClick: (Long) -> Unit = seek,
    openSettings: () -> Unit = {},
) {
    val track = playback.track
    if (track == null) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("A nossa música", style = MaterialTheme.typography.headlineLarge)
            Text("Escolha uma música em Descobrir ou abra sua playlist no Spotify.")
            playback.error?.let { Text(it) }
            state.playbackApiError?.let { Text(it) }
            if (state.partner != null) {
                Button(onClick = reconnect, enabled = !playback.connecting) {
                    Text(if (playback.connecting) "Conectando…" else "Conectar reprodução")
                }
            }
        }
        return
    }
    val canControl = playback.connected || state.canControlWebPlayback
    val canSeek = if (playback.connected) playback.canSeek else (state.canControlWebPlayback && state.canWebSeek)
    val canSkipNext = if (playback.connected) playback.canSkipNext else (state.canControlWebPlayback && state.canWebSkipNext)
    val canSkipPrevious = if (playback.connected) playback.canSkipPrevious else (state.canControlWebPlayback && state.canWebSkipPrevious)

    val listState = rememberSaveable(track.uri, saver = LazyListState.Saver) { LazyListState() }
    val plainScrollState = rememberSaveable(track.uri, saver = ScrollState.Saver) { ScrollState(0) }
    var following by rememberSaveable(track.uri) { mutableStateOf(true) }
    val document = state.lyrics
    val hasScrollableLyrics = document != null && !document.instrumental &&
        (document.lines.isNotEmpty() || document.plainText.isNotBlank())
    val isAtTop by remember(document, listState, plainScrollState) {
        derivedStateOf {
            when {
                document == null || document.instrumental -> true
                document.lines.isEmpty() -> plainScrollState.value <= 8
                else -> listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset <= 8
            }
        }
    }

    var collapsed by rememberSaveable(track.uri) { mutableStateOf(true) }
    var downwardDragPx by remember(track.uri) { mutableFloatStateOf(0f) }
    var scrollingUp by remember(track.uri) { mutableStateOf(false) }
    val collapseThresholdPx = with(LocalDensity.current) { 24.dp.toPx() }

    LaunchedEffect(isAtTop, scrollingUp) {
        if (collapsed && scrollingUp && isAtTop) {
            collapsed = false
            scrollingUp = false
            downwardDragPx = 0f
        }
    }

    val collapseScrollConnection = remember(track.uri, hasScrollableLyrics, collapseThresholdPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && hasScrollableLyrics) {
                    if (available.y < -1f) {
                        scrollingUp = false
                        downwardDragPx += -available.y
                        if (!collapsed && downwardDragPx >= collapseThresholdPx) {
                            collapsed = true
                            downwardDragPx = 0f
                        }
                    } else if (available.y > 1f) {
                        scrollingUp = true
                        downwardDragPx = 0f
                    }
                }
                return Offset.Zero
            }
        }
    }

    Column(Modifier.fillMaxSize()) {
        PlayerCardHeader(
            state = state,
            playback = playback,
            positionMs = positionMs,
            collapsed = collapsed,
            canControl = canControl,
            canPrevious = canSkipPrevious,
            canNext = canSkipNext,
            toggle = toggle,
            previous = previous,
            next = next,
            expand = { collapsed = !collapsed },
            openSettings = openSettings,
            canSeek = canSeek,
            seek = seek,
            following = following,
            follow = { following = true },
            expandedContent = {
                    AnimatedVisibility(
                        visible = !collapsed,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column(Modifier.fillMaxWidth()) {
                            state.playbackDevice?.let { Text("Tocando em $it", style = MaterialTheme.typography.labelMedium) }
                            if (!playback.connected) {
                                state.playbackApiError?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                            }
                            if (!playback.connected && !state.canControlWebPlayback) {
                                MessageBanner(playback.error ?: "Reprodução desconectada", "Conectar", reconnect)
                            } else {
                                playback.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                            }
                            TrackControls(
                                playback = playback,
                                positionMs = positionMs,
                                toggle = toggle,
                                previous = previous,
                                next = next,
                                seek = seek,
                                canControl = canControl,
                                canSeek = canSeek,
                                canSkipNext = canSkipNext,
                                canSkipPrevious = canSkipPrevious,
                                showMetadata = false,
                            )
                            OffsetControls(state.lyricOffsetMs, adjustOffset)
                        }
                    }
            },
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 24.dp)) {
            if (maxWidth >= 840.dp) {
                Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                    if (!collapsed) {
                        Column(Modifier.width(320.dp).fillMaxHeight().verticalScroll(rememberScrollState())) {
                            TrackControls(
                                playback = playback,
                                positionMs = positionMs,
                                toggle = toggle,
                                previous = previous,
                                next = next,
                                seek = seek,
                                canControl = canControl,
                                canSeek = canSeek,
                                canSkipNext = canSkipNext,
                                canSkipPrevious = canSkipPrevious,
                                largeCover = true,
                                showMetadata = false,
                            )
                            OffsetControls(state.lyricOffsetMs, adjustOffset)
                        }
                    }
                    LyricsPanel(
                        state, positionMs, track.uri, track.durationMs, canSeek, onLyricClick,
                        retryLyrics, listState, plainScrollState, following, { following = it }, Modifier.weight(1f),
                    )
                }
            } else {
                Column(Modifier.fillMaxSize().nestedScroll(collapseScrollConnection)) {
                    LyricsPanel(
                        state, positionMs, track.uri, track.durationMs, canSeek, onLyricClick,
                        retryLyrics, listState, plainScrollState, following, { following = it }, Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerCardHeader(
    state: AppUiState,
    playback: PlaybackState,
    positionMs: Long,
    collapsed: Boolean,
    canControl: Boolean,
    canPrevious: Boolean,
    canNext: Boolean,
    toggle: () -> Unit,
    previous: () -> Unit,
    next: () -> Unit,
    expand: () -> Unit,
    openSettings: () -> Unit,
    canSeek: Boolean,
    seek: (Long) -> Unit,
    following: Boolean,
    follow: () -> Unit,
    expandedContent: @Composable () -> Unit,
) {
    val track = playback.track ?: return
    val ink = MaterialTheme.colorScheme.onSurface
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("player-header"),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = .22f),
        border = BorderStroke(1.dp, ink.copy(alpha = .12f)),
        tonalElevation = 0.dp,
    ) {
        Column(
            Modifier.background(
                Brush.linearGradient(listOf(ink.copy(alpha = .055f), ink.copy(alpha = .01f)))
            )
        ) {
            Row(
                Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AlbumArtwork(playback)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp).clickable(onClick = expand)) {
                    Text(
                        track.title,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        fontWeight = FontWeight.SemiBold,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        track.artist,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        color = ink.copy(alpha = .85f),
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (collapsed) {
                    IconButton(onClick = previous, enabled = canPrevious) {
                        Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.media_previous))
                    }
                    IconButton(
                        onClick = toggle,
                        enabled = canControl,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(ink.copy(alpha = .10f)),
                    ) {
                        Icon(
                            if (playback.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            stringResource(if (playback.paused) R.string.media_play else R.string.media_pause),
                        )
                    }
                    IconButton(onClick = next, enabled = canNext) {
                        Icon(Icons.Rounded.SkipNext, stringResource(R.string.media_next))
                    }
                }
            }
            if (collapsed) {
                GlassSeekBar(track.uri, positionMs, track.durationMs, canSeek, seek, Modifier.padding(horizontal = 16.dp))
            }
            val actionSize = if (collapsed) 48.dp else 40.dp
            val glyphSize = if (collapsed) 24.dp else 18.dp
            androidx.compose.runtime.CompositionLocalProvider(
                androidx.compose.material3.LocalMinimumInteractiveComponentSize provides actionSize,
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = expand, modifier = Modifier.size(actionSize)) {
                        Icon(if (collapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                            stringResource(if (collapsed) R.string.media_expand else R.string.media_collapse),
                            Modifier.size(glyphSize))
                    }
                    if (collapsed) {
                        state.lyrics?.takeUnless { it.instrumental }?.let {
                            Text("Letra · ${it.source}", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    if (state.lyrics?.lines?.isNotEmpty() == true && !following) {
                        IconButton(onClick = follow, modifier = Modifier.size(actionSize)
                            .semantics { contentDescription = "Acompanhar música" }) {
                            Text("𝄞", fontSize = if (collapsed) 26.sp else 22.sp)
                        }
                    }
                    PlayerShareActions(state, playback, positionMs, compact = !collapsed)
                    IconButton(onClick = openSettings, modifier = Modifier.size(actionSize)) {
                        Icon(Icons.Rounded.Settings, stringResource(R.string.player_settings),
                            Modifier.size(glyphSize))
                    }
                }
            }
            Box(Modifier.padding(horizontal = 16.dp).testTag("player-expanded-content")) {
                expandedContent()
            }
        }
    }
}

@Composable
private fun TrackControls(
    playback: PlaybackState,
    positionMs: Long,
    toggle: () -> Unit,
    previous: () -> Unit,
    next: () -> Unit,
    seek: (Long) -> Unit,
    canControl: Boolean = playback.connected,
    canSeek: Boolean = playback.canSeek,
    canSkipNext: Boolean = playback.canSkipNext,
    canSkipPrevious: Boolean = playback.canSkipPrevious,
    largeCover: Boolean = false,
    showMetadata: Boolean = true,
) {
    val track = playback.track ?: return
    val context = LocalContext.current
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (largeCover) {
            AlbumArtwork(
                playback = playback,
                modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                size = null,
                cornerRadius = 24.dp,
            )
        }
        if (showMetadata) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!largeCover) {
                    AlbumArtwork(playback = playback, size = 64.dp, cornerRadius = 12.dp)
                }
                Column(Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.headlineMedium, maxLines = 2)
                    Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        TextButton(onClick = { runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, track.uri.toUri())) } }) {
            Text("Abrir no Spotify")
        }
        GlassSeekBar(track.uri, positionMs, track.durationMs, canSeek, seek)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = previous, enabled = canSkipPrevious) {
                Icon(Icons.Rounded.SkipPrevious, "Música anterior")
            }
            FilledIconButton(
                onClick = toggle,
                enabled = canControl,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .12f),
                    contentColor = MaterialTheme.colorScheme.onSurface,
                ),
                modifier = Modifier.padding(horizontal = 20.dp).size(56.dp),
            ) {
                Icon(
                    if (playback.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                    if (playback.paused) "Reproduzir" else "Pausar",
                )
            }
            IconButton(onClick = next, enabled = canSkipNext) {
                Icon(Icons.Rounded.SkipNext, "Próxima música")
            }
        }
    }
}

/** Material slider retains keyboard, TalkBack and drag behavior over a translucent glass track. */
@Composable
private fun GlassSeekBar(
    trackUri: String,
    positionMs: Long,
    durationMs: Long,
    enabled: Boolean,
    seek: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var dragging by remember(trackUri) { mutableStateOf(false) }
    var scrubber by remember(trackUri) { mutableFloatStateOf(0f) }
    val end = durationMs.coerceAtLeast(1).toFloat()
    val value = (if (dragging) scrubber else positionMs.toFloat()).coerceIn(0f, end)
    val ink = MaterialTheme.colorScheme.onSurface
    Column(modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(48.dp), contentAlignment = Alignment.Center) {
            Spacer(
                Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(6.dp).drawBehind {
                    val radius = CornerRadius(size.height / 2)
                    drawRoundRect(
                        Brush.verticalGradient(listOf(ink.copy(alpha = .28f), ink.copy(alpha = .10f))),
                        cornerRadius = radius,
                    )
                    drawRoundRect(
                        ink.copy(alpha = if (enabled) .65f else .25f),
                        size = Size(size.width * (value / end), size.height),
                        cornerRadius = radius,
                    )
                    drawLine(
                        ink.copy(alpha = .28f),
                        Offset(4.dp.toPx(), 1.dp.toPx()),
                        Offset(size.width - 4.dp.toPx(), 1.dp.toPx()),
                        strokeWidth = 1.dp.toPx(),
                    )
                    val knobRadius = 4.dp.toPx()
                    drawCircle(
                        ink.copy(alpha = if (enabled) .9f else .35f),
                        knobRadius,
                        Offset((size.width * value / end).coerceIn(knobRadius, size.width - knobRadius), size.height / 2),
                    )
                }
            )
            Slider(
                value = value,
                onValueChange = { dragging = true; scrubber = it },
                onValueChangeFinished = { if (dragging) seek(scrubber.toLong()); dragging = false },
                valueRange = 0f..end,
                enabled = enabled && durationMs > 0,
                modifier = Modifier.fillMaxWidth().testTag("player-seek")
                    .semantics { contentDescription = "Posição da música" },
                colors = SliderDefaults.colors(
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent,
                    disabledActiveTrackColor = Color.Transparent,
                    disabledInactiveTrackColor = Color.Transparent,
                    thumbColor = Color.Transparent,
                    disabledThumbColor = Color.Transparent,
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                ),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(formatTime(value.toLong()), style = MaterialTheme.typography.labelSmall, color = ink.copy(alpha = .7f))
            Text(
                "−" + formatTime((durationMs - value.toLong()).coerceAtLeast(0)),
                style = MaterialTheme.typography.labelSmall,
                color = ink.copy(alpha = .7f),
            )
        }
    }
}

@Composable
private fun OffsetControls(offsetMs: Long, adjust: (Long) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        IconButton(onClick = { adjust(-250) }) { Icon(Icons.Rounded.Remove, "Atrasar letra em 250 milissegundos") }
        Text("Ajuste da letra: ${String.format(LocalLocale.current.platformLocale, "%+.2f", offsetMs / 1000.0)} s", style = MaterialTheme.typography.labelMedium)
        IconButton(onClick = { adjust(250) }) { Icon(Icons.Rounded.Add, "Adiantar letra em 250 milissegundos") }
    }
}

@Composable
private fun LyricsPanel(
    state: AppUiState,
    positionMs: Long,
    trackUri: String,
    trackDurationMs: Long,
    canSeek: Boolean,
    onLyricClick: (Long) -> Unit,
    retry: () -> Unit,
    listState: LazyListState,
    plainScrollState: ScrollState,
    following: Boolean,
    setFollowing: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val document = state.lyrics
    val dragged by listState.interactionSource.collectIsDraggedAsState()

    val active = remember(document, positionMs, state.lyricOffsetMs) {
        LyricsTimeline.activeLine(document?.lines.orEmpty(), positionMs, state.lyricOffsetMs)
    }
    LaunchedEffect(dragged) { if (dragged) setFollowing(false) }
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

                Text(
                    document.plainText,
                    Modifier.weight(1f).verticalScroll(plainScrollState).padding(vertical = 24.dp),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            else -> {

                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).testTag("lyrics-list"),
                    contentPadding = PaddingValues(top = 40.dp, bottom = 180.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(
                        items = document.lines,
                        key = { index, line -> "$index:${line.startMs}" },
                        contentType = { _, _ -> "lyric_line" },
                    ) { index, line ->
                        val color by animateColorAsState(
                            if (index == active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            label = "Destaque da letra",
                        )
                        Text(
                            text = line.text.ifBlank { "♪" },
                            color = color,
                            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.SansSerif),
                            fontWeight = if (index == active) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable(enabled = canSeek) {
                                    val targetMs = (line.startMs - state.lyricOffsetMs)
                                        .coerceIn(0L, trackDurationMs.coerceAtLeast(0L))
                                    setFollowing(true)
                                    onLyricClick(targetMs)
                                }
                                .padding(vertical = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String = String.format(Locale.ROOT, "%d:%02d", ms / 60_000, (ms / 1000) % 60)
