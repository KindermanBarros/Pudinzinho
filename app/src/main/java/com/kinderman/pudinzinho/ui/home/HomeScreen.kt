package com.kinderman.pudinzinho.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.GoogleAccountPolicy
import com.kinderman.pudinzinho.core.GuessPlayEngine
import com.kinderman.pudinzinho.core.ListeningRank
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import com.kinderman.pudinzinho.data.spotify.SdkListeningState
import com.kinderman.pudinzinho.ui.components.memoryFrost
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.Pixelify
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme

@Composable
fun HomeScreen(
    state: AppUiState,
    login: () -> Unit,
    memories: () -> Unit,
    search: () -> Unit,
    player: () -> Unit,
    refreshRecap: () -> Unit = {},
    googleLogin: () -> Unit = {},
    googleLogout: () -> Unit = {},
    spotifyLogout: () -> Unit = {},
    playback: PlaybackState = PlaybackState(),
    positionMs: Long = 0,
    connectSdk: () -> Unit = {},
    settings: () -> Unit = {},
    refreshStatistics: () -> Unit = refreshRecap,
    playTrack: (String) -> Unit = {},
) {
    LaunchedEffect(state.googleEmail) { refreshRecap() }
    val self = GoogleAccountPolicy.partner(state.googleEmail, true, "google.com")
    val peer = self?.let { person -> Couple.members.first { it != person } }
    val selfName = self?.name ?: stringResource(R.string.sdk_you)
    var showPeerDetail by remember(peer?.spotifyId) { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Image(
                painter = painterResource(R.drawable.amorzinho),
                contentDescription = "Ilustração do gatinho",
                modifier = Modifier.size(56.dp),
            )
            Text(
                text = if (state.partner == null) "Hey, pudinzinho ♡" else "Oi, ${state.partner.name} ♡",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.weight(1f),
            )
        }
        if (state.restoring || state.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }
        SdkNowPlaying(
            state = state,
            playback = playback,
            positionMs = positionMs,
            open = player,
            connect = connectSdk,
            googleLogin = googleLogin,
            onOpenPeer = if (peer != null) ({ showPeerDetail = true }) else null,
        )
        GuessLeaderboardCard(state)
        SdkListeningPanel(
            state = state,
            history = search,
            refresh = refreshRecap,
            onOpenPeer = if (peer != null) ({ showPeerDetail = true }) else null,
        )
        Spacer(Modifier.height(16.dp))
    }

    if (showPeerDetail && peer != null) {
        PeerRecapDialog(
            selfName = selfName,
            peer = peer,
            peerRecap = state.sdkListening.recaps[peer.spotifyId],
            selfRecap = state.sdkListening.localRecap,
            weeklyTrend = state.sdkListening.weeklyTrends[peer.spotifyId],
            monthlyTrend = state.sdkListening.monthlyTrends[peer.spotifyId],
            onDismiss = { showPeerDetail = false },
        )
    }
}

@Composable
private fun GuessLeaderboardCard(state: AppUiState) {
    val entries = remember(state.games.guessWeeks) {
        GuessPlayEngine.leaderboard(state.games.guessWeeks)
    }
    val hasScores = entries.any { it.answered > 0 }
    val bestScore = entries.maxOfOrNull { it.points } ?: 0
    val dark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val colors = MaterialTheme.colorScheme
    val accent = if (dark) Color(0xFFFFB5A7) else Color(0xFF8E2955)
    val foreground = colors.onSurface

    Column(
        Modifier.fillMaxWidth()
            .memoryFrost(RoundedCornerShape(26.dp), accent)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier.size(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Rounded.EmojiEvents, contentDescription = null, tint = accent)
            }
            Column(Modifier.weight(1f)) {
                Text(
                    stringResource(R.string.game_guess),
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                )
                Text(
                    stringResource(R.string.home_guess_leaderboard_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = foreground,
                )
            }
        }
        if (!hasScores) {
            Text(
                stringResource(R.string.home_guess_leaderboard_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = foreground,
            )
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                entries.forEach { entry ->
                    val leading = bestScore > 0 && entry.points == bestScore
                    val tileShape = RoundedCornerShape(16.dp)
                    val tileColor = if (leading) accent.copy(alpha = 0.19f)
                    else colors.surface.copy(alpha = if (dark) 0.38f else 0.68f)
                    Column(
                        modifier = Modifier.weight(1f)
                            .clip(tileShape)
                            .background(tileColor)
                            .border(1.dp, accent.copy(alpha = if (leading) 0.55f else 0.18f), tileShape)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            entry.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = foreground,
                        )
                        Text(
                            stringResource(R.string.home_guess_leaderboard_points, entry.points),
                            style = MaterialTheme.typography.headlineSmall.copy(
                                fontFamily = Pixelify,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = if (leading) accent else foreground,
                        )
                        Text(
                            stringResource(
                                R.string.home_guess_leaderboard_accuracy,
                                entry.correct,
                                entry.answered,
                                entry.accuracyPercent,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = foreground,
                        )
                    }
                }
            }
        }
    }
}

private fun sampleHomeState(): AppUiState {
    val selfRecap = WeeklyRecap(
        playCount = 42,
        uniqueTracks = 24,
        estimatedMinutes = 148,
        tracks = listOf(
            ListeningRank("Chihiro", 9),
            ListeningRank("Birds of a Feather", 7),
            ListeningRank("Lunch", 5),
        ),
        artists = listOf(
            ListeningRank("Billie Eilish", 21),
            ListeningRank("Lana Del Rey", 11),
            ListeningRank("Frank Ocean", 6),
        ),
        earliestPlayMs = null,
        uniqueArtists = 12,
        uniqueAlbums = 9,
        albums = listOf(
            ListeningRank("HIT ME HARD AND SOFT", 19),
            ListeningRank("NFR!", 8),
        ),
        observedListeningMs = 148 * 60_000L,
        dailyPlays = listOf(3, 5, 2, 8, 6, 7, 11),
        hourlyPlays = List(24) { if (it == 21) 14 else 1 },
    )
    val peerRecap = WeeklyRecap(
        playCount = 28,
        uniqueTracks = 19,
        estimatedMinutes = 102,
        tracks = listOf(ListeningRank("Pink + White", 6)),
        artists = listOf(ListeningRank("Frank Ocean", 12)),
        earliestPlayMs = null,
        uniqueArtists = 10,
        uniqueAlbums = 7,
        albums = listOf(ListeningRank("Blonde", 10)),
        observedListeningMs = 102 * 60_000L,
        dailyPlays = listOf(2, 4, 3, 5, 4, 4, 6),
        hourlyPlays = List(24) { if (it == 20) 9 else 1 },
    )
    return AppUiState(
        restoring = false,
        googleEmail = "member-a@example.invalid",
        partner = Couple.memberA,
        sdkListening = SdkListeningState(
            localRecap = selfRecap,
            recaps = mapOf(Couple.memberB.spotifyId to peerRecap),
        ),
    )
}

@Preview(name = "Phone Dark", widthDp = 390, heightDp = 844, showBackground = true)
@Preview(name = "Large text", widthDp = 390, heightDp = 844, fontScale = 1.5f, showBackground = true)
@Composable
fun HomePreview() {
    PudinzinhoTheme(dark = true) {
        HomeScreen(sampleHomeState(), {}, {}, {}, {})
    }
}

@Preview(name = "Phone Light", widthDp = 390, heightDp = 844, showBackground = true)
@Composable
fun HomeLightPreview() {
    PudinzinhoTheme(dark = false) {
        HomeScreen(sampleHomeState(), {}, {}, {}, {})
    }
}
