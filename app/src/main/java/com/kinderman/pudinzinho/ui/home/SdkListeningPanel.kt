package com.kinderman.pudinzinho.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.GoogleAccountPolicy
import com.kinderman.pudinzinho.core.ListeningRank
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.data.spotify.PlaybackState
import com.kinderman.pudinzinho.ui.components.memoryFrost
import com.kinderman.pudinzinho.ui.state.AppUiState
import kotlinx.coroutines.delay

@Composable
internal fun SdkNowPlaying(
    state: AppUiState,
    playback: PlaybackState,
    positionMs: Long,
    open: () -> Unit,
    connect: () -> Unit,
    googleLogin: () -> Unit,
) {
    val self = GoogleAccountPolicy.partner(state.googleEmail, true, "google.com")
    val peer = self?.let { person -> Couple.members.first { it != person } }
    val last = peer?.let { state.sdkListening.lastPlayed[it.spotifyId] }
    var now by remember(last?.updatedAtMs) { mutableLongStateOf(System.currentTimeMillis()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(last?.updatedAtMs, last?.playing, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (last?.playing == true && System.currentTimeMillis() - last.updatedAtMs in 0..90_000) {
                now = System.currentTimeMillis()
                delay(1000)
            }
        }
    }
    val live = last?.playing == true && now - last.updatedAtMs in 0..90_000
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.sdk_now_playing), style = MaterialTheme.typography.headlineSmall)
        StatsCard(self?.name ?: stringResource(R.string.sdk_you), Modifier.testTag("sdk-home-now-playing")) {
            val track = playback.track
            if (track != null) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    playback.cover?.takeUnless { it.isRecycled }?.let {
                        Image(it.asImageBitmap(), null, Modifier.size(64.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(track.title, style = MaterialTheme.typography.titleMedium)
                        Text(track.artist, style = MaterialTheme.typography.bodyMedium)
                        Text(track.album, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text(stringResource(if (playback.paused) R.string.sdk_paused else R.string.sdk_playing))
                if (track.durationMs > 0) LinearProgressIndicator(
                    progress = { (positionMs.toFloat() / track.durationMs).coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth())
                playback.savedInLibrary?.let {
                    Text(stringResource(if (it) R.string.sdk_saved else R.string.sdk_not_saved),
                        style = MaterialTheme.typography.labelSmall)
                }
                TextButton(onClick = open) { Text(stringResource(R.string.sdk_open_player)) }
            } else Text(stringResource(R.string.sdk_waiting_playback))
            if (!playback.connected) TextButton(onClick = connect, enabled = !playback.connecting) {
                Text(stringResource(R.string.sdk_connect))
            }
        }
        StatsCard(peer?.name ?: stringResource(R.string.sdk_other_person), Modifier.testTag("sdk-peer-now-playing")) {
            if (last != null) {
                Text(last.title, style = MaterialTheme.typography.titleMedium)
                Text(last.artist, style = MaterialTheme.typography.bodyMedium)
                Text(last.album, style = MaterialTheme.typography.bodySmall)
                Text(stringResource(if (live) R.string.sdk_playing else R.string.sdk_last_observation),
                    style = MaterialTheme.typography.labelSmall)
                if (last.durationMs > 0) {
                    val progress = (last.positionMs + if (live) (now - last.observedAtMs).coerceAtLeast(0) else 0)
                        .coerceIn(0, last.durationMs)
                    LinearProgressIndicator(progress = { progress.toFloat() / last.durationMs },
                        modifier = Modifier.fillMaxWidth())
                }
            } else if (self == null) {
                Text(stringResource(R.string.sdk_cloud_optional), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = googleLogin, enabled = !state.googleBusy) {
                    Text(stringResource(R.string.google_sign_in))
                }
            } else Text(stringResource(R.string.sdk_peer_empty))
        }
    }
}

@Composable
internal fun SdkListeningPanel(state: AppUiState, history: () -> Unit, refresh: () -> Unit) {
    val stats = state.sdkListening
    val recap = stats.localRecap
    val self = GoogleAccountPolicy.partner(state.googleEmail, true, "google.com")
    val name = self?.name ?: stringResource(R.string.sdk_you)
    Column(Modifier.fillMaxWidth().testTag("sdk-local-statistics"), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(stringResource(R.string.sdk_stats_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.sdk_stats_coverage), style = MaterialTheme.typography.bodySmall)
        SummaryCard(name, recap)
        if (recap != null && recap.playCount > 0) {
            StatsCard(stringResource(R.string.sdk_stats_activity)) {
                val max = (recap.dailyPlays.maxOrNull() ?: 0).coerceAtLeast(1)
                recap.dailyPlays.forEachIndexed { index, count ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val label = when (val days = 6 - index) {
                            0 -> stringResource(R.string.sdk_day_today, count)
                            1 -> stringResource(R.string.sdk_day_yesterday, count)
                            else -> stringResource(R.string.sdk_stats_day, days, count)
                        }
                        Text(label, style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
                        LinearProgressIndicator(progress = { count.toFloat() / max }, modifier = Modifier.weight(1f))
                    }
                }
            }
            RankingCard(R.string.sdk_top_tracks, name, recap.tracks)
            RankingCard(R.string.sdk_top_artists, name, recap.artists)
            RankingCard(R.string.sdk_top_albums, name, recap.albums)
        }
        if (self != null) {
            Couple.members.filter { it != self }.forEach { peer ->
                val theirs = stats.recaps[peer.spotifyId]
                SummaryCard(peer.name, theirs)
                if (theirs != null && theirs.playCount > 0) {
                    RankingCard(R.string.sdk_top_tracks, peer.name, theirs.tracks)
                    RankingCard(R.string.sdk_top_artists, peer.name, theirs.artists)
                    RankingCard(R.string.sdk_top_albums, peer.name, theirs.albums)
                }
            }
            Text(stringResource(R.string.sdk_google_attribution, self.name), style = MaterialTheme.typography.bodySmall)
        }
        Row {
            TextButton(onClick = history) { Text(stringResource(R.string.sdk_open_history)) }
            TextButton(onClick = refresh) { Text(stringResource(R.string.sdk_refresh)) }
        }
        if (stats.syncFailed) Text(stringResource(R.string.sdk_sync_failed), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
private fun SummaryCard(name: String, recap: WeeklyRecap?) {
    StatsCard(name) {
        if (recap == null || recap.playCount == 0) Text(stringResource(R.string.sdk_stats_empty))
        else {
            Text(stringResource(R.string.sdk_stats_counts, recap.playCount, recap.uniqueTracks),
                style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.sdk_stats_minutes, recap.observedListeningMs / 60_000))
            Text(stringResource(R.string.sdk_stats_artists_albums, recap.uniqueArtists, recap.uniqueAlbums))
            Text(stringResource(R.string.sdk_stats_days, recap.dailyPlays.count { it > 0 }))
            val hour = recap.hourlyPlays.indices.maxByOrNull { recap.hourlyPlays[it] } ?: 0
            Text(stringResource(R.string.sdk_stats_hour, hour))
        }
    }
}

@Composable
private fun RankingCard(title: Int, name: String, items: List<ListeningRank>) {
    if (items.isEmpty()) return
    StatsCard(stringResource(R.string.sdk_named_ranking, stringResource(title), name)) {
        items.forEachIndexed { index, item ->
            Text(stringResource(R.string.sdk_ranking, index + 1, item.name, item.plays),
                style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun StatsCard(title: String, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().memoryFrost(RoundedCornerShape(24.dp), MaterialTheme.colorScheme.primary)
        .padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge)
        content()
    }
}
