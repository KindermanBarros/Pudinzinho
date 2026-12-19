package com.kinderman.pudinzinho.ui.games

import android.graphics.Bitmap
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.QuestionAnswer
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.ArtworkSource
import com.kinderman.pudinzinho.core.CapsuleStatus
import com.kinderman.pudinzinho.core.Couple
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import com.kinderman.pudinzinho.core.AnnualCapsulePlaylist
import com.kinderman.pudinzinho.core.ShowMePromptBank
import com.kinderman.pudinzinho.core.TwoSidesEngine
import com.kinderman.pudinzinho.core.SoundCapsule
import com.kinderman.pudinzinho.core.TwoSidesStatus
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.SPOTIFY_TRACK_URI_REGEX
import com.kinderman.pudinzinho.ui.components.memoryFrost
import com.kinderman.pudinzinho.ui.player.lyricLineStyle
import com.kinderman.pudinzinho.ui.player.rememberLyricAccent
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.Pixelify
import com.kinderman.pudinzinho.ui.theme.rememberArtworkAccent
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class GamesActions(
    val searchTracks: (String) -> Unit = {},
    val submitTwoSides: (track: MusicTrack, startMs: Long, endMs: Long, note: String) -> Unit = { _, _, _, _ -> },
    val withdrawTwoSides: (String) -> Unit = {},
    val archiveTwoSides: (String) -> Unit = {},
    val contributeCapsule: (monthKey: String, track: MusicTrack, note: String, openAtMs: Long) -> Unit = { _, _, _, _ -> },
    val agreeCapsuleDate: (monthKey: String, openAtMs: Long) -> Unit = { _, _ -> },
    val openCapsule: (String) -> Unit = {},
    val createGuessQuestion: (prompt: String, correct: MusicTrack, wrongA: MusicTrack, wrongB: MusicTrack) -> Unit = { _, _, _, _ -> },
    val answerGuess: (weekId: String, questionId: String, chosenUri: String) -> Unit = { _, _, _ -> },
    val startShowMe: () -> Unit = {},
    val answerShowMe: (sessionId: String, promptId: String, track: MusicTrack, note: String) -> Unit = { _, _, _, _ -> },
    val voteSkipShowMe: (sessionId: String, promptId: String) -> Unit = { _, _ -> },
    val syncGames: () -> Unit = {},
    val rollTwoSidesTrack: () -> Unit = {},
    val loadTwoSidesLyrics: (MusicTrack) -> Unit = {},
    val generateGuessWeek: () -> Unit = {},
    val playAnnualCapsule: (AnnualCapsulePlaylist) -> Unit = {},
    val loadArtwork: suspend (String, String?) -> Bitmap? = { _, _ -> null },
)

private val LocalGameArtwork =
    compositionLocalOf<suspend (String, String?) -> Bitmap?> { { _, _ -> null } }

private enum class ActiveGame { HUB, TWO_SIDES, CAPSULE, GUESS, SHOW_ME }

/** Standalone games UI with song picker and album-art cards; never triggers Spotify playback. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamesScreen(
    state: AppUiState,
    nowPlaying: MusicTrack?,
    actions: GamesActions,
    modifier: Modifier = Modifier,
) = CompositionLocalProvider(LocalGameArtwork provides actions.loadArtwork) {
    var active by rememberSaveable { mutableStateOf(ActiveGame.HUB) }
    var pickerCallback by remember { mutableStateOf<((MusicTrack) -> Unit)?>(null) }
    BackHandler(enabled = active != ActiveGame.HUB) { active = ActiveGame.HUB }
    val viewerId = state.partner?.spotifyId ?: Couple.kinderman.spotifyId
    val nowMs = System.currentTimeMillis()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    if (pickerCallback != null) {
        val closePicker = {
            pickerCallback = null
            actions.searchTracks("")
        }
        ModalBottomSheet(
            onDismissRequest = closePicker,
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
            containerColor = MaterialTheme.colorScheme.surface,
            tonalElevation = 0.dp,
        ) {
            TrackPickerSheet(
                state = state,
                nowPlaying = nowPlaying,
                onSearch = actions.searchTracks,
                onClose = closePicker,
                onSelect = { track ->
                    pickerCallback?.invoke(track)
                    closePicker()
                },
            )
        }
    }

    Column(
        modifier.fillMaxSize().padding(horizontal = 20.dp).testTag("games-screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (active == ActiveGame.HUB) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.games_title),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = actions.syncGames) {
                    Text(stringResource(R.string.game_sync))
                }
            }
            Text(
                stringResource(R.string.games_subtitle),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            GamesHub(state, viewerId, nowMs, dark) { active = it }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                IconButton(onClick = { active = ActiveGame.HUB }) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.game_back_hub))
                }
                Text(
                    stringResource(
                        when (active) {
                            ActiveGame.TWO_SIDES -> R.string.game_two_sides
                            ActiveGame.CAPSULE -> R.string.game_capsule
                            ActiveGame.GUESS -> R.string.game_guess
                            ActiveGame.SHOW_ME -> R.string.game_show_me
                            ActiveGame.HUB -> R.string.games_title
                        },
                    ),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            when (active) {
                ActiveGame.TWO_SIDES -> TwoSidesView(state, viewerId, dark, actions) { cb -> pickerCallback = cb }
                ActiveGame.CAPSULE -> CapsuleView(state, viewerId, nowMs, dark, actions) { cb -> pickerCallback = cb }
                ActiveGame.GUESS -> GuessPlayView(state, viewerId, dark, actions) { cb -> pickerCallback = cb }
                ActiveGame.SHOW_ME -> ShowMeView(state, viewerId, dark, actions) { cb -> pickerCallback = cb }
                ActiveGame.HUB -> Unit
            }
        }
    }
}

@Composable
private fun GamesHub(
    state: AppUiState,
    viewerId: String,
    nowMs: Long,
    dark: Boolean,
    onOpen: (ActiveGame) -> Unit,
) {
    val waitingSides = state.games.twoSidesRounds.count { it.status == TwoSidesStatus.WAITING_PARTNER }
    val revealedSides = state.games.twoSidesRounds.count { it.status == TwoSidesStatus.REVEALED }
    val currentMonth = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM", Locale.ROOT))
    val currentCapsule = state.games.capsules.firstOrNull { it.monthKey == currentMonth }
    val capsuleSong = currentCapsule?.visibleContributionsFor(viewerId, nowMs)?.values?.firstOrNull()
    val twoSides = state.games.twoSidesRounds.firstOrNull()
    val suggestion = state.twoSidesSuggestedTrack
    val guessSong = state.games.guessWeeks.firstOrNull()?.questions?.firstOrNull()?.options?.firstOrNull()
    val capsuleBadge = when (currentCapsule?.status(nowMs)) {
        CapsuleStatus.SEALED -> "Selada"
        CapsuleStatus.ELIGIBLE_TO_OPEN -> "Pronta para abrir!"
        CapsuleStatus.OPENED -> "Aberta"
        CapsuleStatus.AWAITING_DATE -> "Combinar data"
        else -> "Mês aberto"
    }
    val totalGuessPoints = state.games.guessWeeks.sumOf { it.scoreFor(viewerId).points }
    val activeShowMe = state.games.showMeSessions.firstOrNull()
    val showMeSong = activeShowMe?.playableTracks()?.firstOrNull()
    val showMeBadge = if (activeShowMe != null) {
        val done = activeShowMe.promptIds.count { activeShowMe.isRevealed(it) || activeShowMe.isSkipped(it) }
        "$done / ${activeShowMe.promptIds.size} reveladas"
    } else "5 perguntas"

    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        item {
            GameHubCard(
                title = stringResource(R.string.game_two_sides),
                subtitle = "Rodadas assíncronas · escolham um trecho em segredo",
                badge = when {
                    waitingSides > 0 -> "$waitingSides aguardando"
                    revealedSides > 0 -> "$revealedSides reveladas"
                    else -> "Novo trecho"
                },
                icon = Icons.Rounded.GraphicEq,
                accent = Color(0xFFE07A9A),
                coverUri = twoSides?.trackUri ?: suggestion?.uri,
                coverUrl = if (twoSides != null) twoSides.imageUrl else suggestion?.imageUrl,
                dark = dark,
                onClick = { onOpen(ActiveGame.TWO_SIDES) },
            )
        }
        item {
            GameHubCard(
                title = stringResource(R.string.game_capsule),
                subtitle = "Atividade mensal · duas músicas seladas pro futuro",
                badge = capsuleBadge,
                icon = Icons.Rounded.HourglassTop,
                accent = Color(0xFF8B9FE8),
                coverUri = capsuleSong?.trackUri,
                coverUrl = capsuleSong?.imageUrl,
                dark = dark,
                onClick = { onOpen(ActiveGame.CAPSULE) },
            )
        }
        item {
            GameHubCard(
                title = stringResource(R.string.game_guess),
                subtitle = "Competição semanal · 3 opções e placar",
                badge = "$totalGuessPoints pts",
                icon = Icons.Rounded.Psychology,
                accent = Color(0xFF6BC5A8),
                coverUri = guessSong?.uri,
                coverUrl = guessSong?.imageUrl,
                dark = dark,
                onClick = { onOpen(ActiveGame.GUESS) },
            )
        }
        item {
            GameHubCard(
                title = stringResource(R.string.game_show_me),
                subtitle = "Cinco perguntas, até dez músicas juntas",
                badge = showMeBadge,
                icon = Icons.Rounded.QuestionAnswer,
                accent = Color(0xFFE6A86B),
                coverUri = showMeSong?.trackUri,
                coverUrl = showMeSong?.imageUrl,
                dark = dark,
                onClick = { onOpen(ActiveGame.SHOW_ME) },
            )
        }
    }
}

@Composable
private fun GameHubCard(
    title: String,
    subtitle: String,
    badge: String,
    icon: ImageVector,
    accent: Color,
    coverUri: String?,
    coverUrl: String?,
    dark: Boolean,
    onClick: () -> Unit,
) {
    val surfaceColor = if (dark) Color.White.copy(alpha = 0.06f) else Color.Black.copy(alpha = 0.04f)
    Surface(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(22.dp),
        color = surfaceColor,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Box(
            Modifier.background(
                Brush.horizontalGradient(listOf(accent.copy(alpha = if (dark) 0.22f else 0.14f), Color.Transparent)),
            ),
        ) {
            Row(
                Modifier.fillMaxWidth().padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Box(
                    Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(accent.copy(alpha = 0.24f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(icon, null, tint = accent, modifier = Modifier.size(28.dp))
                    GameCoverImage(coverUri, coverUrl)
                }
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        PillBadge(badge, accent)
                    }
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
            }
        }
    }
}

@Composable
private fun TwoSidesView(
    state: AppUiState,
    viewerId: String,
    dark: Boolean,
    actions: GamesActions,
    openPicker: ((MusicTrack) -> Unit) -> Unit,
) {
    var picked by remember { mutableStateOf<MusicTrack?>(null) }
    var range by remember { mutableStateOf(0.15f..0.35f) }
    var selectedVerses by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var verseError by remember { mutableStateOf(false) }
    var note by rememberSaveable { mutableStateOf("") }
    val activeTrack = picked ?: state.twoSidesSuggestedTrack
    val lyricAccent = rememberLyricAccent(dark)

    androidx.compose.runtime.LaunchedEffect(activeTrack?.uri) {
        selectedVerses = emptySet()
        verseError = false
        activeTrack?.let { actions.loadTwoSidesLyrics(it) }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        item {
            Text(stringResource(R.string.game_two_sides_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            FrostedGameCard(imageUrl = activeTrack?.imageUrl, dark = dark) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (picked == null && state.twoSidesSuggestedTrack != null) {
                        PillBadge(
                            text = stringResource(
                                if (state.twoSidesSuggestedShared) R.string.game_two_sides_weekly_shared
                                else R.string.game_two_sides_weekly_one,
                            ),
                            accent = MaterialTheme.colorScheme.primary,
                        )
                    }
                    SelectedTrackRow(
                        track = activeTrack,
                        placeholder = stringResource(R.string.game_pick_song),
                        onClick = { openPicker { picked = it; range = 0.15f..0.35f } },
                    )
                    OutlinedButton(
                        onClick = { picked = null; range = 0.15f..0.35f; actions.rollTwoSidesTrack() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.game_two_sides_roll)) }
                    activeTrack?.let { track ->
                        val totalMs = track.durationMs.takeIf { it > 0L } ?: 210_000L
                        val doc = state.twoSidesLyrics.takeIf { state.twoSidesLyricsTrackUri == track.uri }
                        val timedLines = remember(doc) { doc?.lines?.filter { it.text.isNotBlank() }.orEmpty() }
                        val plainLines = remember(doc) {
                            if (timedLines.isNotEmpty()) emptyList()
                            else doc?.plainText?.lines()?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
                        }
                        val hasLyrics = timedLines.isNotEmpty() || plainLines.isNotEmpty()
                        val verseTexts = remember(timedLines, plainLines) {
                            if (timedLines.isNotEmpty()) timedLines.map { it.text } else plainLines
                        }
                        val (startMs, endMs) = remember(selectedVerses, timedLines, plainLines, range, totalMs) {
                            if (hasLyrics && selectedVerses.isNotEmpty()) {
                                val minIdx = selectedVerses.min()
                                val maxIdx = selectedVerses.max()
                                if (timedLines.isNotEmpty()) {
                                    val s = timedLines[minIdx].startMs.coerceAtLeast(0L)
                                    val nextStart = timedLines.getOrNull(maxIdx + 1)?.startMs
                                    val e = (timedLines[maxIdx].endMs ?: nextStart ?: (s + 8_000L)).coerceAtLeast(s + 1_000L)
                                    s to e
                                } else {
                                    val count = plainLines.size.coerceAtLeast(1)
                                    val s = (totalMs * minIdx) / count
                                    val e = ((totalMs * (maxIdx + 1)) / count).coerceAtLeast(s + 1_000L)
                                    s to e
                                }
                            } else {
                                (range.start * totalMs).toLong() to (range.endInclusive * totalMs).toLong()
                            }
                        }

                        if (state.twoSidesLyricsLoading && state.twoSidesLyricsTrackUri == track.uri) {
                            Text(
                                stringResource(R.string.game_two_sides_lyrics_loading),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            LinearProgressIndicator(Modifier.fillMaxWidth())
                        } else if (hasLyrics) {
                            Text(
                                if (selectedVerses.isEmpty()) stringResource(R.string.game_two_sides_lyrics_hint)
                                else stringResource(
                                    R.string.game_two_sides_verses_selected,
                                    selectedVerses.size,
                                    formatSec(startMs),
                                    formatSec(endMs),
                                ),
                                style = MaterialTheme.typography.labelLarge,
                                color = lyricAccent,
                            )
                            if (verseError) {
                                Text(
                                    stringResource(R.string.game_two_sides_contiguous_error),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                            Column(
                                Modifier.fillMaxWidth().heightIn(max = 280.dp)
                                    .memoryFrost(RoundedCornerShape(20.dp), lyricAccent)
                                    .verticalScroll(rememberScrollState()).padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                verseTexts.forEachIndexed { idx, line ->
                                    val isSelected = idx in selectedVerses
                                    Text(
                                        text = line,
                                        style = lyricLineStyle(),
                                        color = if (isSelected) lyricAccent
                                            else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(
                                                if (isSelected) lyricAccent.copy(alpha = 0.16f)
                                                else Color.Transparent,
                                            )
                                            .selectable(selected = isSelected) {
                                                val (next, valid) = TwoSidesEngine.toggleContiguousVerse(selectedVerses, idx)
                                                selectedVerses = next
                                                verseError = !valid
                                            }
                                            .heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        } else {
                            Text(
                                stringResource(R.string.game_moment_range, formatSec(startMs), formatSec(endMs)),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            RangeSlider(
                                value = range,
                                onValueChange = { range = it },
                                valueRange = 0f..1f,
                            )
                        }
                        OutlinedTextField(
                            value = note,
                            onValueChange = { note = it },
                            label = { Text(stringResource(R.string.game_note_hint)) },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(
                            onClick = {
                                val excerptNote = if (hasLyrics && selectedVerses.isNotEmpty() && note.isBlank()) {
                                    selectedVerses.sorted().joinToString(" / ") { verseTexts[it] }.take(500)
                                } else note
                                actions.submitTwoSides(track, startMs, endMs, excerptNote)
                                picked = null
                                selectedVerses = emptySet()
                                verseError = false
                                note = ""
                            },
                            enabled = !hasLyrics || selectedVerses.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.game_submit)) }
                    }
                }
            }
        }
        items(state.games.twoSidesRounds, key = { it.id }) { round ->
            val visible = round.visibleSelectionsFor(viewerId)
            FrostedGameCard(imageUrl = round.imageUrl, dark = dark) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        CoverThumb(round.trackUri, round.imageUrl, 52.dp)
                        Column(Modifier.weight(1f)) {
                            Text(round.trackTitle, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (round.trackArtist.isNotBlank()) {
                                Text(round.trackArtist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                            }
                        }
                        when {
                            round.inSync -> PillBadge(stringResource(R.string.game_in_sync), Color(0xFFE07A9A))
                            round.status == TwoSidesStatus.REVEALED -> PillBadge(stringResource(R.string.game_revealed), MaterialTheme.colorScheme.primary)
                            round.status == TwoSidesStatus.WAITING_PARTNER -> PillBadge("Aguardando", Color(0xFFE6A86B))
                            else -> Unit
                        }
                    }
                    if (round.status == TwoSidesStatus.WAITING_PARTNER) {
                        Text(stringResource(R.string.game_waiting_partner), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (visible.isNotEmpty()) {
                        val totalMs = maxOf(round.durationMs, visible.values.maxOf { it.endMs }, 1_000L)
                        Box(
                            Modifier.fillMaxWidth().height(10.dp).clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
                        ) {
                            visible.entries.forEachIndexed { idx, (_, sel) ->
                                val barColor = if (idx == 0) Color(0xFFE07A9A) else Color(0xFF8B9FE8)
                                val startFrac = (sel.startMs.toFloat() / totalMs).coerceIn(0f, 0.95f)
                                val widthFrac = ((sel.endMs - sel.startMs).toFloat() / totalMs).coerceIn(0.05f, 1f - startFrac)
                                Row(Modifier.fillMaxSize()) {
                                    if (startFrac > 0f) Spacer(Modifier.weight(startFrac))
                                    Box(Modifier.weight(widthFrac).fillMaxHeight().clip(CircleShape).background(barColor.copy(alpha = 0.85f)))
                                    val tail = (1f - startFrac - widthFrac).coerceAtLeast(0f)
                                    if (tail > 0f) Spacer(Modifier.weight(tail))
                                }
                            }
                        }
                    }
                    visible.forEach { (author, sel) ->
                        val who = Couple.identify(author)?.name ?: author
                        Text(
                            "$who · ${formatSec(sel.startMs)} – ${formatSec(sel.endMs)}${sel.note.takeIf { it.isNotBlank() }?.let { " · \"$it\"" }.orEmpty()}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (round.status == TwoSidesStatus.WAITING_PARTNER && viewerId in round.selections) {
                            TextButton(onClick = { actions.withdrawTwoSides(round.id) }) { Text(stringResource(R.string.game_withdraw)) }
                        }
                        if (round.status == TwoSidesStatus.REVEALED) {
                            TextButton(onClick = { actions.archiveTwoSides(round.id) }) { Text(stringResource(R.string.game_archive)) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CapsuleView(
    state: AppUiState,
    viewerId: String,
    nowMs: Long,
    dark: Boolean,
    actions: GamesActions,
    openPicker: ((MusicTrack) -> Unit) -> Unit,
) {
    val monthKey = LocalDate.now().format(DateTimeFormatter.ofPattern("yyyy-MM", Locale.ROOT))
    var picked by remember { mutableStateOf<MusicTrack?>(null) }
    var note by rememberSaveable { mutableStateOf("") }
    val annualPlaylists = remember(state.games.capsules, nowMs) {
        SoundCapsule.buildAnnualPlaylists(state.games.capsules, nowMs)
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        item {
            Text(stringResource(R.string.game_capsule_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        items(annualPlaylists, key = { "annual-${it.year}" }) { annual ->
            val unlockDate = Instant.ofEpochMilli(annual.unlockAtMs).atZone(ZoneId.systemDefault()).toLocalDate().toString()
            FrostedGameCard(imageUrl = annual.tracks.firstOrNull()?.imageUrl, dark = dark) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            if (annual.unlocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            stringResource(R.string.game_capsule_annual_title, annual.year),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        PillBadge("${annual.trackCount}/24", MaterialTheme.colorScheme.primary)
                    }
                    Text(
                        stringResource(R.string.game_capsule_annual_progress, annual.trackCount, unlockDate),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (annual.unlocked && annual.tracks.isNotEmpty()) {
                        Button(
                            onClick = { actions.playAnnualCapsule(annual) },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.game_capsule_annual_play)) }
                        annual.tracks.forEach { item ->
                            val who = Couple.identify(item.authorId)?.name ?: item.authorId
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                CoverThumb(item.trackUri, item.imageUrl, 44.dp)
                                Text(
                                    "$who · ${item.trackTitle} — ${item.trackArtist}",
                                    style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            FrostedGameCard(imageUrl = picked?.imageUrl, dark = dark) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Rounded.HourglassTop, null, tint = MaterialTheme.colorScheme.primary)
                        Text("Cápsula $monthKey", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    }
                    SelectedTrackRow(
                        track = picked,
                        placeholder = stringResource(R.string.game_pick_song),
                        onClick = { openPicker { picked = it } },
                    )
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it },
                        label = { Text(stringResource(R.string.game_note_hint)) },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        stringResource(R.string.game_capsule_monthly_rule),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Button(
                        onClick = {
                            val track = picked ?: return@Button
                            val openAt = SoundCapsule.monthlyUnlockAtMs(monthKey)
                            actions.contributeCapsule(monthKey, track, note, openAt)
                            picked = null
                            note = ""
                        },
                        enabled = picked != null,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.game_submit)) }
                }
            }
        }
        items(state.games.capsules, key = { it.monthKey }) { capsule ->
            val status = capsule.status(nowMs)
            val visible = capsule.visibleContributionsFor(viewerId, nowMs)
            val coverUrl = visible.values.firstOrNull()?.imageUrl
            FrostedGameCard(imageUrl = coverUrl, dark = dark) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(
                            if (status == CapsuleStatus.OPENED) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text("Cápsula ${capsule.monthKey}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        val statusLabel = when (status) {
                            CapsuleStatus.COLLECTING -> stringResource(R.string.game_capsule_status_collecting)
                            CapsuleStatus.AWAITING_DATE -> stringResource(R.string.game_capsule_status_awaiting)
                            CapsuleStatus.SEALED -> stringResource(R.string.game_capsule_status_sealed)
                            CapsuleStatus.ELIGIBLE_TO_OPEN -> stringResource(R.string.game_capsule_status_ready)
                            CapsuleStatus.OPENED -> stringResource(R.string.game_capsule_status_opened)
                            CapsuleStatus.ARCHIVED -> stringResource(R.string.game_capsule_status_archived)
                        }
                        PillBadge(statusLabel, MaterialTheme.colorScheme.primary)
                    }
                    capsule.agreedOpenAtMs?.let { openMs ->
                        val dateText = Instant.ofEpochMilli(openMs).atZone(ZoneId.systemDefault()).toLocalDate().toString()
                        val daysLeft = ((openMs - nowMs) / 86_400_000L).coerceAtLeast(0L)
                        val info = if (status == CapsuleStatus.SEALED && daysLeft > 0L) {
                            "${stringResource(R.string.game_capsule_sealed, dateText)} · ${stringResource(R.string.game_capsule_days_left, daysLeft)}"
                        } else {
                            stringResource(R.string.game_capsule_sealed, dateText)
                        }
                        Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (status == CapsuleStatus.AWAITING_DATE) {
                        val otherProposal = capsule.proposedOpenAtMs.entries.firstOrNull { it.key != viewerId }?.value
                        if (otherProposal != null) {
                            val dateText = Instant.ofEpochMilli(otherProposal).atZone(ZoneId.systemDefault()).toLocalDate().toString()
                            Button(
                                onClick = { actions.agreeCapsuleDate(capsule.monthKey, otherProposal) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(stringResource(R.string.game_capsule_agree_date, dateText))
                            }
                        }
                    }
                    if (status == CapsuleStatus.ELIGIBLE_TO_OPEN) {
                        Button(onClick = { actions.openCapsule(capsule.monthKey) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.game_capsule_open))
                        }
                    }
                    visible.forEach { (author, item) ->
                        val who = Couple.identify(author)?.name ?: author
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CoverThumb(item.trackUri, item.imageUrl, 44.dp)
                            Column(Modifier.weight(1f)) {
                                Text("$who · ${item.trackTitle}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    listOfNotNull(item.trackArtist.takeIf { it.isNotBlank() }, item.note.takeIf { it.isNotBlank() }).joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GuessPlayView(
    state: AppUiState,
    viewerId: String,
    dark: Boolean,
    actions: GamesActions,
    openPicker: ((MusicTrack) -> Unit) -> Unit,
) {
    androidx.compose.runtime.LaunchedEffect(Unit) {
        actions.generateGuessWeek()
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        item {
            Text(stringResource(R.string.game_guess_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state.games.guessWeeks.isEmpty()) {
            item {
                FrostedGameCard(imageUrl = null, dark = dark) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            stringResource(R.string.game_guess_waiting_firebase),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = actions.generateGuessWeek,
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text(stringResource(R.string.game_guess_generate)) }
                    }
                }
            }
        } else {
            item {
                OutlinedButton(
                    onClick = actions.generateGuessWeek,
                    modifier = Modifier.fillMaxWidth(),
                ) { Text(stringResource(R.string.game_guess_generate)) }
            }
        }
        items(state.games.guessWeeks, key = { it.weekId }) { week ->
            val score = week.scoreFor(viewerId)
            FrostedGameCard(imageUrl = week.questions.firstOrNull()?.options?.firstOrNull()?.imageUrl, dark = dark) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(week.weekId, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                        PillBadge("${score.points} pts · ${score.accuracyPercent}%", Color(0xFF6BC5A8))
                    }
                    week.questions.forEach { q ->
                        val chosen = week.answers[viewerId]?.get(q.id)
                        Text(q.prompt, style = MaterialTheme.typography.titleSmall)
                        q.options.forEach { opt ->
                            val isCorrect = chosen != null && opt.uri == q.answerUri
                            val isWrongChoice = chosen != null && opt.uri == chosen && opt.uri != q.answerUri
                            val borderColor = when {
                                isCorrect -> Color(0xFF6BC5A8)
                                isWrongChoice -> MaterialTheme.colorScheme.error
                                else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
                            }
                            Surface(
                                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                                    .clickable(enabled = chosen == null) { actions.answerGuess(week.weekId, q.id, opt.uri) },
                                shape = RoundedCornerShape(14.dp),
                                color = if (isCorrect) Color(0xFF6BC5A8).copy(alpha = 0.16f) else Color.Transparent,
                                border = BorderStroke(1.dp, borderColor),
                            ) {
                                Row(
                                    Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CoverThumb(opt.uri, opt.imageUrl, 40.dp)
                                    Column(Modifier.weight(1f)) {
                                        Text(opt.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        if (opt.artist.isNotBlank()) {
                                            Text(opt.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                        }
                                    }
                                    if (isCorrect) Icon(Icons.Rounded.CheckCircle, null, tint = Color(0xFF6BC5A8))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ShowMeView(
    state: AppUiState,
    viewerId: String,
    dark: Boolean,
    actions: GamesActions,
    openPicker: ((MusicTrack) -> Unit) -> Unit,
) {
    var draftNote by rememberSaveable { mutableStateOf("") }
    var draftTrack by remember { mutableStateOf<MusicTrack?>(null) }
    var activeKey by rememberSaveable { mutableStateOf<String?>(null) }

    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(stringResource(R.string.game_show_me_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Button(onClick = actions.startShowMe) { Text(stringResource(R.string.game_show_me_start)) }
            }
        }
        items(state.games.showMeSessions, key = { it.id }) { session ->
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                session.promptIds.forEachIndexed { index, pid ->
                    val prompt = ShowMePromptBank.find(pid)
                    val skipped = session.isSkipped(pid)
                    val visible = session.visibleAnswersFor(pid, viewerId)
                    val cardKey = "${session.id}:$pid"
                    FrostedGameCard(imageUrl = visible.values.firstOrNull()?.imageUrl, dark = dark) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PillBadge("${index + 1}/${session.promptIds.size}", Color(0xFFE6A86B))
                                prompt?.category?.let { PillBadge(it.uppercase(Locale.ROOT), MaterialTheme.colorScheme.primary) }
                            }
                            Text(prompt?.text ?: pid, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                            if (skipped) {
                                Text(stringResource(R.string.game_show_me_skipped), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            } else {
                                visible.forEach { (author, ans) ->
                                    val who = Couple.identify(author)?.name ?: author
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        CoverThumb(ans.trackUri, ans.imageUrl, 44.dp)
                                        Column(Modifier.weight(1f)) {
                                            Text("$who · ${ans.trackTitle}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                listOfNotNull(ans.trackArtist.takeIf { it.isNotBlank() }, ans.note.takeIf { it.isNotBlank() }).joinToString(" · "),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                if (!session.isRevealed(pid) && viewerId !in session.answers[pid].orEmpty()) {
                                    if (activeKey == cardKey) {
                                        SelectedTrackRow(draftTrack, stringResource(R.string.game_pick_song)) { openPicker { draftTrack = it } }
                                        OutlinedTextField(
                                            value = draftNote,
                                            onValueChange = { draftNote = it },
                                            label = { Text(stringResource(R.string.game_note_hint)) },
                                            singleLine = true,
                                            shape = RoundedCornerShape(16.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(
                                                onClick = {
                                                    val track = draftTrack ?: return@Button
                                                    actions.answerShowMe(session.id, pid, track, draftNote)
                                                    draftTrack = null; draftNote = ""; activeKey = null
                                                },
                                                enabled = draftTrack != null,
                                            ) { Text(stringResource(R.string.game_submit)) }
                                            TextButton(onClick = { activeKey = null; draftTrack = null }) { Text(stringResource(R.string.queue_cancel)) }
                                        }
                                    } else {
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            OutlinedButton(onClick = { activeKey = cardKey; draftTrack = null }) {
                                                Text(stringResource(R.string.game_pick_song))
                                            }
                                            TextButton(onClick = { actions.voteSkipShowMe(session.id, pid) }) {
                                                Text(stringResource(R.string.game_show_me_skip))
                                            }
                                        }
                                    }
                                } else if (!session.isRevealed(pid)) {
                                    Text(stringResource(R.string.game_waiting_partner), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TrackPickerSheet(
    state: AppUiState,
    nowPlaying: MusicTrack?,
    onSearch: (String) -> Unit,
    onClose: () -> Unit,
    onSelect: (MusicTrack) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val localSuggestions = remember(state.searchResults, state.queueTracks) {
        (state.searchResults + state.queueTracks.values).distinctBy { it.uri }.take(20)
    }
    val colors = MaterialTheme.colorScheme
    val accent = rememberLyricAccent(colors.background.luminance() < 0.5f)
    val searchShape = RoundedCornerShape(18.dp)
    Column(
        Modifier.fillMaxWidth().fillMaxHeight(0.82f)
            .background(Brush.verticalGradient(listOf(colors.primary.copy(alpha = 0.08f), Color.Transparent)))
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(R.string.game_picker_title),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.headlineMedium,
            )
            IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, stringResource(R.string.game_picker_close))
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                onSearch(it)
            },
            modifier = Modifier.fillMaxWidth().memoryFrost(searchShape),
            label = { Text(stringResource(R.string.game_picker_search)) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            singleLine = true,
            shape = searchShape,
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = accent,
                unfocusedBorderColor = Color.Transparent,
                focusedLeadingIconColor = accent,
            ),
        )
        if (state.gamePickerLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            if (nowPlaying != null && query.isBlank()) {
                item {
                    Text(
                        stringResource(R.string.game_picker_now_playing),
                        style = MaterialTheme.typography.labelLarge,
                        color = accent,
                    )
                }
                item {
                    PickerTrackRow(nowPlaying, featured = true) { onSelect(nowPlaying) }
                }
            }
            val list = if (query.isNotBlank()) state.gamePickerResults else localSuggestions
            if (list.isNotEmpty()) {
                item {
                    Text(
                        stringResource(if (query.isNotBlank()) R.string.game_picker_results else R.string.game_picker_suggestions),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                items(list, key = { it.uri }) { track ->
                    PickerTrackRow(track) { onSelect(track) }
                }
            } else if (!state.gamePickerLoading) {
                item {
                    Text(stringResource(R.string.game_picker_empty), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable
private fun PickerTrackRow(track: MusicTrack, featured: Boolean = false, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    val colors = MaterialTheme.colorScheme
    val background = if (featured) Modifier.memoryFrost(shape)
        else Modifier.clip(shape).background(colors.onSurface.copy(alpha = 0.05f))
    Row(
        Modifier.fillMaxWidth().then(background)
            .clickable(role = Role.Button, onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverThumb(track.uri, track.imageUrl, if (featured) 60.dp else 48.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                track.title,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = Pixelify),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = colors.primary)
    }
}

@Composable
private fun SelectedTrackRow(
    track: MusicTrack?,
    placeholder: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().memoryFrost(RoundedCornerShape(18.dp))
            .clickable(
                onClickLabel = if (track != null) stringResource(R.string.game_change_song) else null,
                role = Role.Button,
                onClick = onClick,
            ).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CoverThumb(track?.uri, track?.imageUrl, 48.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                track?.title ?: placeholder,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = Pixelify),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (track != null) {
                Text(
                    listOf(track.artist, track.album).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun FrostedGameCard(
    imageUrl: String?,
    dark: Boolean,
    content: @Composable () -> Unit,
) {
    val accent = rememberArtworkAccent(imageUrl, null, dark)
    val baseSurface = if (dark) Color.White.copy(alpha = 0.05f) else Color.Black.copy(alpha = 0.03f)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = baseSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Box(
            Modifier.background(
                Brush.verticalGradient(listOf(accent.copy(alpha = if (dark) 0.22f else 0.12f), Color.Transparent)),
            ),
        ) {
            content()
        }
    }
}

@Composable
private fun CoverThumb(uri: String?, url: String?, size: Dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        GameCoverImage(uri, url)
    }
}

@Composable
private fun GameCoverImage(uri: String?, url: String?) {
    val source = ArtworkSource.url(url)
    val imageModifier = Modifier.fillMaxSize().testTag("game-track-artwork")
    if (uri == null || !SPOTIFY_TRACK_URI_REGEX.matches(uri)) {
        if (source != null) AsyncImage(source, null, imageModifier, contentScale = ContentScale.Crop)
        return
    }

    var artwork by remember(uri) { mutableStateOf<Bitmap?>(null) }
    val load = LocalGameArtwork.current
    LaunchedEffect(uri, source) {
        if (artwork == null) artwork = load(uri, source)
    }
    artwork?.let { bitmap ->
        Image(bitmap.asImageBitmap(), null, imageModifier, contentScale = ContentScale.Crop)
    }
}

@Composable
private fun PillBadge(text: String, accent: Color) {
    Surface(
        shape = CircleShape,
        color = accent.copy(alpha = 0.20f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelSmall,
            color = accent,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

private fun formatSec(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    return String.format(Locale.ROOT, "%d:%02d", total / 60L, total % 60L)
}
