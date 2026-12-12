package com.kinderman.pudinzinho.ui.games

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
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
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.CapsuleStatus
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.ShowMePromptBank
import com.kinderman.pudinzinho.core.TwoSidesStatus
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.ui.state.AppUiState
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
    val openCapsule: (String) -> Unit = {},
    val createGuessQuestion: (prompt: String, correct: MusicTrack, wrongA: MusicTrack, wrongB: MusicTrack) -> Unit = { _, _, _, _ -> },
    val answerGuess: (weekId: String, questionId: String, chosenUri: String) -> Unit = { _, _, _ -> },
    val startShowMe: () -> Unit = {},
    val answerShowMe: (sessionId: String, promptId: String, track: MusicTrack, note: String) -> Unit = { _, _, _, _ -> },
    val voteSkipShowMe: (sessionId: String, promptId: String) -> Unit = { _, _ -> },
)

private enum class ActiveGame { HUB, TWO_SIDES, CAPSULE, GUESS, SHOW_ME }

/** Standalone games UI with song picker and album-art cards; never triggers Spotify playback. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GamesScreen(
    state: AppUiState,
    nowPlaying: MusicTrack?,
    actions: GamesActions,
    modifier: Modifier = Modifier,
) {
    var active by rememberSaveable { mutableStateOf(ActiveGame.HUB) }
    var pickerCallback by remember { mutableStateOf<((MusicTrack) -> Unit)?>(null) }
    val viewerId = state.partner?.spotifyId ?: Couple.kinderman.spotifyId
    val nowMs = System.currentTimeMillis()
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f

    if (pickerCallback != null) {
        ModalBottomSheet(onDismissRequest = { pickerCallback = null; actions.searchTracks("") }) {
            TrackPickerSheet(
                state = state,
                nowPlaying = nowPlaying,
                onSearch = actions.searchTracks,
                onSelect = { track ->
                    pickerCallback?.invoke(track)
                    pickerCallback = null
                    actions.searchTracks("")
                },
            )
        }
    }

    Column(
        modifier.fillMaxSize().padding(horizontal = 20.dp).testTag("games-screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (active == ActiveGame.HUB) {
            Text(stringResource(R.string.games_title), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold)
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
    val capsuleBadge = when (currentCapsule?.status(nowMs)) {
        CapsuleStatus.SEALED -> "Selada"
        CapsuleStatus.ELIGIBLE_TO_OPEN -> "Pronta para abrir!"
        CapsuleStatus.OPENED -> "Aberta"
        CapsuleStatus.AWAITING_DATE -> "Combinar data"
        else -> "Mês aberto"
    }
    val totalGuessPoints = state.games.guessWeeks.sumOf { it.scoreFor(viewerId).points }
    val activeShowMe = state.games.showMeSessions.firstOrNull()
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
                coverUrl = state.games.twoSidesRounds.firstOrNull()?.imageUrl,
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
                coverUrl = currentCapsule?.visibleContributionsFor(viewerId, nowMs)?.values?.firstOrNull()?.imageUrl,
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
                coverUrl = state.games.guessWeeks.firstOrNull()?.questions?.firstOrNull()?.options?.firstOrNull()?.imageUrl,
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
                coverUrl = activeShowMe?.playableTracks()?.firstOrNull()?.imageUrl,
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
                    if (coverUrl != null) {
                        AsyncImage(
                            model = coverUrl,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Icon(icon, null, tint = accent, modifier = Modifier.size(28.dp))
                    }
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
    var note by rememberSaveable { mutableStateOf("") }

    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        item {
            Text(stringResource(R.string.game_two_sides_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            FrostedGameCard(imageUrl = picked?.imageUrl, dark = dark) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SelectedTrackRow(
                        track = picked,
                        placeholder = stringResource(R.string.game_pick_song),
                        onClick = { openPicker { picked = it; range = 0.15f..0.35f } },
                    )
                    picked?.let { track ->
                        val totalMs = track.durationMs.takeIf { it > 0L } ?: 210_000L
                        val startMs = (range.start * totalMs).toLong()
                        val endMs = (range.endInclusive * totalMs).toLong()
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
                                actions.submitTwoSides(track, startMs, endMs, note)
                                picked = null
                                note = ""
                            },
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
                        CoverThumb(round.imageUrl, 52.dp)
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
    var monthsAhead by rememberSaveable { mutableIntStateOf(1) }

    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        item {
            Text(stringResource(R.string.game_capsule_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1 to R.string.game_capsule_1m, 6 to R.string.game_capsule_6m, 12 to R.string.game_capsule_1y)
                            .forEach { (m, label) ->
                                FilterChip(selected = monthsAhead == m, onClick = { monthsAhead = m }, label = { Text(stringResource(label)) })
                            }
                    }
                    Button(
                        onClick = {
                            val track = picked ?: return@Button
                            val openAt = LocalDate.now().plusMonths(monthsAhead.toLong())
                                .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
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
                        PillBadge(status.name, MaterialTheme.colorScheme.primary)
                    }
                    capsule.agreedOpenAtMs?.let { openMs ->
                        val dateText = Instant.ofEpochMilli(openMs).atZone(ZoneId.systemDefault()).toLocalDate().toString()
                        Text(stringResource(R.string.game_capsule_sealed, dateText), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (status == CapsuleStatus.ELIGIBLE_TO_OPEN) {
                        Button(onClick = { actions.openCapsule(capsule.monthKey) }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.game_capsule_open))
                        }
                    }
                    visible.forEach { (author, item) ->
                        val who = Couple.identify(author)?.name ?: author
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            CoverThumb(item.imageUrl, 44.dp)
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
    var correct by remember { mutableStateOf<MusicTrack?>(null) }
    var wrongA by remember { mutableStateOf<MusicTrack?>(null) }
    var wrongB by remember { mutableStateOf<MusicTrack?>(null) }

    LazyColumn(
        Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 28.dp),
    ) {
        item {
            Text(stringResource(R.string.game_guess_desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item {
            FrostedGameCard(imageUrl = correct?.imageUrl, dark = dark) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SelectedTrackRow(correct, stringResource(R.string.game_guess_pick_correct)) { openPicker { correct = it } }
                    SelectedTrackRow(wrongA, stringResource(R.string.game_guess_pick_wrong_a)) { openPicker { wrongA = it } }
                    SelectedTrackRow(wrongB, stringResource(R.string.game_guess_pick_wrong_b)) { openPicker { wrongB = it } }
                    Button(
                        onClick = {
                            val c = correct ?: return@Button
                            val a = wrongA ?: return@Button
                            val b = wrongB ?: return@Button
                            actions.createGuessQuestion("", c, a, b)
                            correct = null; wrongA = null; wrongB = null
                        },
                        enabled = correct != null && wrongA != null && wrongB != null,
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.game_guess_add)) }
                }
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
                                    CoverThumb(opt.imageUrl, 40.dp)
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
                                        CoverThumb(ans.imageUrl, 44.dp)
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
    onSelect: (MusicTrack) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    val localSuggestions = remember(state.searchResults, state.queueTracks) {
        (state.searchResults + state.queueTracks.values).distinctBy { it.uri }.take(20)
    }
    Column(
        Modifier.fillMaxWidth().fillMaxHeight(0.82f).padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.game_picker_title), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = query,
            onValueChange = {
                query = it
                onSearch(it)
            },
            modifier = Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.game_picker_search)) },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
        )
        if (state.gamePickerLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        LazyColumn(
            Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            if (nowPlaying != null && query.isBlank()) {
                item {
                    Text(stringResource(R.string.game_picker_now_playing), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
                item {
                    PickerTrackRow(nowPlaying) { onSelect(nowPlaying) }
                }
            }
            val list = if (query.isNotBlank()) state.gamePickerResults else localSuggestions
            if (list.isNotEmpty()) {
                item {
                    Text(
                        stringResource(if (query.isNotBlank()) R.string.game_picker_results else R.string.game_picker_suggestions),
                        style = MaterialTheme.typography.labelMedium,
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
private fun PickerTrackRow(track: MusicTrack, onClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    ) {
        Row(
            Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CoverThumb(track.imageUrl, 48.dp)
            Column(Modifier.weight(1f)) {
                Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    listOfNotNull(track.artist.takeIf { it.isNotBlank() }, track.album.takeIf { it.isNotBlank() }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun SelectedTrackRow(
    track: MusicTrack?,
    placeholder: String,
    onClick: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = if (track != null) 0.45f else 0.2f)),
    ) {
        Row(
            Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CoverThumb(track?.imageUrl, 48.dp)
            Column(Modifier.weight(1f)) {
                Text(
                    track?.title ?: placeholder,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    track?.artist?.takeIf { it.isNotBlank() } ?: stringResource(R.string.game_picker_search),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Text(
                stringResource(if (track != null) R.string.game_change_song else R.string.game_pick_song),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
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
private fun CoverThumb(url: String?, size: Dp) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
        contentAlignment = Alignment.Center,
    ) {
        if (url != null) {
            AsyncImage(
                model = url,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
