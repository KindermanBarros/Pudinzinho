package com.kinderman.pudinzinho.ui.player

import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import com.kinderman.pudinzinho.ui.theme.Pixelify
import kotlinx.coroutines.delay
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import android.os.SystemClock
import androidx.core.graphics.ColorUtils
import androidx.compose.ui.graphics.toArgb
import com.kinderman.pudinzinho.core.AudioPipelineProfile
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.LyricsTimeline
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import com.kinderman.pudinzinho.ui.components.MessageBanner
import com.kinderman.pudinzinho.ui.components.memoryFrost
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
    addLyrics: () -> Unit = {},
    audioProfile: AudioPipelineProfile = AudioPipelineProfile(),
    translateLyrics: (Boolean) -> Unit = {},
    openQueue: () -> Unit = {},
) {
    val track = playback.track
    if (track == null) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
            Text("A nossa música", style = MaterialTheme.typography.headlineLarge)
            Text("Escolha uma música em Descobrir ou abra sua playlist no Spotify.")
            Button(onClick = reconnect, enabled = !playback.connecting) {
                Text(if (playback.connecting) "Conectando…" else "Conectar reprodução")
            }
        }
        return
    }
    val canControl = playback.connected || state.canControlWebPlayback
    val canSeek = if (playback.connected) playback.canSeek else (state.canControlWebPlayback && state.canWebSeek) || state.partner != null || com.kinderman.pudinzinho.data.spotify.SpotifyNotificationListenerService.isEnabled(androidx.compose.ui.platform.LocalContext.current)
    val canSkipNext = if (playback.connected) playback.canSkipNext else (state.canControlWebPlayback && state.canWebSkipNext)
    val canSkipPrevious = if (playback.connected) playback.canSkipPrevious else (state.canControlWebPlayback && state.canWebSkipPrevious)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var lyricPosition by remember(track.uri) { mutableLongStateOf(positionMs) }
    LaunchedEffect(playback.anchor, playback.paused, playback.connected, audioProfile, positionMs, lifecycle) {
        val latency = if (playback.connected) audioProfile.acousticLatencyMs else 0L
        fun currentPosition() = if (playback.anchor.durationMs > 0) {
            playback.anchor.audiblePositionAt(SystemClock.elapsedRealtime(), latency)
        } else positionMs
        lyricPosition = currentPosition()
        if (!playback.paused && playback.anchor.speed > 0f) {
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                while (true) withFrameNanos { lyricPosition = currentPosition() }
            }
        }
    }

    val listState = rememberSaveable(track.uri, saver = LazyListState.Saver) { LazyListState() }
    val plainScrollState = rememberSaveable(track.uri, saver = ScrollState.Saver) { ScrollState(0) }
    val translatedListState = rememberSaveable(track.uri, "translated", saver = LazyListState.Saver) { LazyListState() }
    val translatedPlainScrollState = rememberSaveable(track.uri, "translated", saver = ScrollState.Saver) { ScrollState(0) }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
    val canSwipeTranslation = state.lyrics != null && !state.lyrics.instrumental
    LaunchedEffect(pagerState.currentPage, state.lyricsTrackUri, state.lyrics) {
        if (pagerState.currentPage == 1 && canSwipeTranslation) {
            translateLyrics(false)
        }
    }
    var following by rememberSaveable(track.uri) { mutableStateOf(true) }
    var controlsVisible by rememberSaveable(track.uri) { mutableStateOf(true) }
    var interaction by remember(track.uri) { mutableStateOf(0L) }
    var touching by remember(track.uri) { mutableStateOf(false) }
    LaunchedEffect(controlsVisible, interaction, touching) {
        if (controlsVisible && !touching) {
            delay(5000)
            controlsVisible = false
        }
    }
    val scrollConnection = remember(track.uri) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    if (available.y < -1f) controlsVisible = false
                    else if (available.y > 1f) controlsVisible = true
                }
                return Offset.Zero
            }
        }
    }
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxWidth().testTag("player-header").padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                AlbumArtwork(playback, size = 48.dp, cornerRadius = 12.dp)
                Column(
                    Modifier.weight(1f).padding(horizontal = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(track.artist, style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (track.album.isNotBlank()) {
                        Text(track.album, style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                PlayerShareActions(
                    if (pagerState.currentPage == 1) state.copy(lyrics = state.translatedLyrics) else state,
                    playback, positionMs, compact = true,
                )
                IconButton(onClick = openQueue, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.AutoMirrored.Rounded.QueueMusic, stringResource(R.string.queue_open))
                }
                IconButton(onClick = addLyrics, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.EditNote, stringResource(R.string.lyrics_contribution_add), Modifier.size(20.dp))
                }
                IconButton(onClick = openSettings, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Rounded.Settings, stringResource(R.string.player_settings), Modifier.size(20.dp))
                }
            }
            Text(
                track.title,
                modifier = Modifier.fillMaxWidth(),
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = Pixelify),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            Modifier.weight(1f).fillMaxWidth().nestedScroll(scrollConnection)
                .pointerInput(track.uri) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            touching = event.changes.any { it.pressed }
                            interaction++
                        }
                    }
                },
        ) {
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = canSwipeTranslation,
                modifier = Modifier.fillMaxSize().testTag("lyrics-pager"),
            ) { page ->
                if (page == 0) {
                    LyricsPanel(
                        document = state.lyrics,
                        loading = state.lyricsLoading,
                        loadingMessage = "Procurando as palavras dessa música…",
                        error = state.lyricsError,
                        darkMode = state.darkMode,
                        lyricOffsetMs = state.lyricOffsetMs,
                        positionMs = lyricPosition,
                        trackUri = track.uri,
                        trackDurationMs = track.durationMs,
                        canSeek = canSeek,
                        onLyricClick = onLyricClick,
                        retry = retryLyrics,
                        retryLabel = "Tentar novamente",
                        listState = listState,
                        plainScrollState = plainScrollState,
                        following = following,
                        setFollowing = { following = it },
                        pageLabel = if (canSwipeTranslation) stringResource(R.string.lyrics_page_original) else null,
                        listTestTag = "lyrics-list",
                        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    )
                } else {
                    LyricsPanel(
                        document = state.translatedLyrics,
                        loading = state.lyricsTranslating || state.lyricsLoading,
                        loadingMessage = stringResource(R.string.lyrics_translating),
                        error = state.lyricsTranslationError ?: state.lyricsError,
                        darkMode = state.darkMode,
                        lyricOffsetMs = state.lyricOffsetMs,
                        positionMs = lyricPosition,
                        trackUri = track.uri,
                        trackDurationMs = track.durationMs,
                        canSeek = canSeek,
                        onLyricClick = onLyricClick,
                        retry = { translateLyrics(true) },
                        retryLabel = stringResource(R.string.lyrics_translation_retry),
                        listState = translatedListState,
                        plainScrollState = translatedPlainScrollState,
                        following = following,
                        setFollowing = { following = it },
                        pageLabel = stringResource(R.string.lyrics_page_translated),
                        listTestTag = "lyrics-translated-list",
                        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
                    )
                }
            }
            if (!following) {
                Surface(
                    modifier = Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 20.dp)
                        .memoryFrost(RoundedCornerShape(50)),
                    color = Color.Transparent,
                    shape = RoundedCornerShape(50),
                    tonalElevation = 0.dp,
                ) {
                    TextButton(onClick = { following = true }) {
                        Text(stringResource(R.string.lyrics_follow))
                    }
                }
            }
            val controlsShape = RoundedCornerShape(28.dp)
            androidx.compose.animation.AnimatedVisibility(
                visible = controlsVisible,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = fadeIn(), exit = fadeOut(),
            ) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                        .background(MaterialTheme.colorScheme.surface.copy(
                            alpha = if (state.darkMode) .78f else .84f), controlsShape)
                        .memoryFrost(controlsShape, MaterialTheme.colorScheme.primary)
                        .testTag("player-controls"),
                    color = Color.Transparent,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    shape = controlsShape,
                    tonalElevation = 0.dp,
                ) {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
                        state.playbackDevice?.let {
                            Text(stringResource(R.string.player_device, it),
                                style = MaterialTheme.typography.labelSmall)
                        }
                        if (!canControl) {
                            MessageBanner(stringResource(R.string.player_disconnected),
                                stringResource(R.string.player_connect), reconnect)
                        }
                        TrackControls(playback, positionMs, toggle, previous, next, seek,
                            canControl, canSeek, canSkipNext, canSkipPrevious, showMetadata = false)
                        OffsetControls(state.lyricOffsetMs, adjustOffset)
                    }
                }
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
        GlassSeekBar(track.uri, positionMs, track.durationMs, canSeek, seek)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = previous, enabled = canSkipPrevious) {
                Icon(Icons.Rounded.SkipPrevious, stringResource(R.string.media_previous))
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
                    stringResource(if (playback.paused) R.string.media_play else R.string.media_pause),
                )
            }
            IconButton(onClick = next, enabled = canSkipNext) {
                Icon(Icons.Rounded.SkipNext, stringResource(R.string.media_next))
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
        IconButton(onClick = { adjust(-100) }) { Icon(Icons.Rounded.Remove, stringResource(R.string.lyrics_delay_100)) }
        Text("Ajuste da letra: ${String.format(LocalLocale.current.platformLocale, "%+.2f", offsetMs / 1000.0)} s", style = MaterialTheme.typography.labelMedium)
        IconButton(onClick = { adjust(100) }) { Icon(Icons.Rounded.Add, stringResource(R.string.lyrics_advance_100)) }
    }
}

@Composable
private fun LyricsPanel(
    document: LyricsDocument?,
    loading: Boolean,
    loadingMessage: String,
    error: String?,
    darkMode: Boolean,
    lyricOffsetMs: Long,
    positionMs: Long,
    trackUri: String,
    trackDurationMs: Long,
    canSeek: Boolean,
    onLyricClick: (Long) -> Unit,
    retry: () -> Unit,
    retryLabel: String,
    listState: LazyListState,
    plainScrollState: ScrollState,
    following: Boolean,
    setFollowing: (Boolean) -> Unit,
    pageLabel: String? = null,
    listTestTag: String = "lyrics-list",
    modifier: Modifier = Modifier,
) {
    val accent = rememberLyricAccent(darkMode)
    val dragged by listState.interactionSource.collectIsDraggedAsState()

    val active = remember(document, positionMs, lyricOffsetMs) {
        LyricsTimeline.activeLine(document?.lines.orEmpty(), positionMs, lyricOffsetMs)
    }
    LaunchedEffect(dragged) { if (dragged) setFollowing(false) }
    LaunchedEffect(active, following, trackUri) {
        if (following && active >= 0) {
            val viewport = listState.layoutInfo.viewportEndOffset - listState.layoutInfo.viewportStartOffset
            listState.animateScrollToItem(active, -(viewport / 3))
        }
    }
    val emptyPanel = document == null || document.instrumental || error != null
    Column(modifier.fillMaxHeight().then(
        if (emptyPanel) Modifier.verticalScroll(plainScrollState) else Modifier,
    )) {
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        when {
            loading && document == null -> Text(loadingMessage, Modifier.padding(vertical = 24.dp))
            error != null -> {
                Text(error, Modifier.padding(vertical = 16.dp))
                OutlinedButton(onClick = retry) { Text(retryLabel) }
            }
            document == null -> {
                Text("Ainda não encontramos a letra desta gravação.", Modifier.padding(vertical = 24.dp))
                TextButton(onClick = retry) { Text("Buscar novamente") }
            }
            document.instrumental -> Text("Uma música sem palavras também diz muito. ♡", Modifier.padding(vertical = 24.dp))
            document.lines.isEmpty() -> {
                pageLabel?.let { label ->
                    Text(
                        label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    document.plainText,
                    Modifier.weight(1f).verticalScroll(plainScrollState).padding(vertical = 24.dp),
                    style = MaterialTheme.typography.titleLarge,
                )
            }
            else -> {
                val timingLabel = stringResource(
                    if (document.lines.any { it.hasWordTiming }) R.string.lyrics_word_timing
                    else R.string.lyrics_line_timing,
                )
                Text(
                    text = if (pageLabel != null) "$pageLabel · $timingLabel" else timingLabel,
                    modifier = Modifier.testTag("lyrics-timing-mode"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(
                    state = listState,
                    modifier = Modifier.weight(1f).testTag(listTestTag),
                    contentPadding = PaddingValues(top = 40.dp, bottom = 180.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    itemsIndexed(
                        items = document.lines,
                        key = { index, line -> "$index:${line.startMs}" },
                        contentType = { _, _ -> "lyric_line" },
                    ) { index, line ->
                        val progress = LyricsTimeline.charProgress(
                            document.lines, index, positionMs, trackDurationMs, lyricOffsetMs,
                        )
                        FillingLyricText(
                            text = line.text.ifBlank { "..." },
                            charProgress = progress,
                            accent = accent,
                            isPastLine = line.endMs?.let { positionMs + lyricOffsetMs >= it }
                                ?: (index < active),
                            modifier = Modifier.fillMaxWidth()
                                .clickable(enabled = canSeek) {
                                    val targetMs = (line.startMs - lyricOffsetMs)
                                        .coerceIn(0L, trackDurationMs.coerceAtLeast(0L))
                                    setFollowing(true)
                                    onLyricClick(targetMs)
                                }.padding(vertical = 4.dp),
                        )
                    }
                    document.credit?.let { credit ->
                        item(key = "lyrics-credit") { LyricsCredits(credit) }
                    }
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String = String.format(Locale.ROOT, "%d:%02d", ms / 60_000, (ms / 1000) % 60)

/** Derives readable active-lyric color from the album theme without forcing pink on neutral art. */
@Composable
internal fun rememberLyricAccent(dark: Boolean): Color {
    val primary = MaterialTheme.colorScheme.primary
    return remember(primary, dark) {
        val hsl = FloatArray(3)
        ColorUtils.colorToHSL(primary.toArgb(), hsl)
        if (hsl[1] < .04f) {
            hsl[1] = 0f
            hsl[2] = if (dark) .96f else .10f
        } else {
            hsl[1] = (hsl[1] * 1.45f).coerceIn(.65f, .95f)
            hsl[2] = if (dark) .72f else .34f
        }
        Color(ColorUtils.HSLToColor(hsl))
    }
}
