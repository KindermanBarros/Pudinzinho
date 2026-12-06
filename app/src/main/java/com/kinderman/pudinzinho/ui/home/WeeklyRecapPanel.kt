package com.kinderman.pudinzinho.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.ListeningRank
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.ui.components.memoryFrost
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.Pixelify
import java.text.DateFormat
import java.util.Date

@Composable
internal fun WeeklyRecapPanel(state: AppUiState, refresh: () -> Unit) {
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().memoryFrost(RoundedCornerShape(28.dp),
                MaterialTheme.colorScheme.primary).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                Modifier.clip(RoundedCornerShape(50))
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = .14f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(stringResource(R.string.recap_period), style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.recap_title), style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.weight(1f))
                TextButton(onClick = refresh, enabled = !state.recapLoading) {
                    Text(stringResource(R.string.recap_refresh))
                }
            }
            if (state.recapLoading) {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(50)))
            }
            state.recapError?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Text(stringResource(R.string.recap_coverage), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Couple.members.forEach { partner ->
                PartnerRecapCard(
                    name = partner.name,
                    recap = state.weeklyRecaps[partner.spotifyId],
                    syncedAtMs = state.recapSyncTimes[partner.spotifyId] ?: 0,
                    lastPlayed = state.lastPlayedByPartner[partner.spotifyId],
                    loading = state.recapLoading,
                    dark = state.darkMode,
                    modifier = Modifier.fillMaxWidth().testTag("recap-${partner.spotifyId}"),
                )
            }
        }
    }
}

@Composable
private fun PartnerRecapCard(
    name: String,
    recap: WeeklyRecap?,
    syncedAtMs: Long,
    lastPlayed: com.kinderman.pudinzinho.core.LastPlayedTrack?,
    loading: Boolean,
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier.memoryFrost(RoundedCornerShape(28.dp), MaterialTheme.colorScheme.primary)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium.copy(fontFamily = Pixelify))
            if (syncedAtMs > 0L) {
                Text(
                    stringResource(R.string.recap_updated,
                        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(syncedAtMs))),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        when {
            recap == null -> MutedRecapState(
                icon = Icons.Rounded.Schedule,
                message = stringResource(R.string.recap_awaiting_sync),
                loading = loading,
                dark = dark,
            )
            recap.playCount == 0 -> {
                MetricTile(recap, dark)
                MutedRecapState(
                    icon = Icons.Rounded.MusicNote,
                    message = stringResource(R.string.recap_empty),
                    loading = false,
                    dark = dark,
                )
            }
            else -> {
                lastPlayed?.let { track ->
                    Text(
                        "${stringResource(R.string.recap_last_played)}: ${track.title}" +
                            if (track.artist.isNotBlank()) " — ${track.artist}" else "",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                MetricTile(recap, dark)
                RankList(stringResource(R.string.recap_tracks), recap.tracks.take(3))
                RankList(stringResource(R.string.recap_artists), recap.artists.take(3))
            }
        }
    }
}

@Composable
private fun MetricTile(recap: WeeklyRecap, dark: Boolean) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.primary.copy(alpha = if (dark) .16f else .12f))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            pluralStringResource(R.plurals.recap_play_count, recap.playCount, recap.playCount),
            style = MaterialTheme.typography.titleMedium.copy(fontFamily = Pixelify),
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            pluralStringResource(R.plurals.recap_unique_tracks, recap.uniqueTracks, recap.uniqueTracks),
            style = MaterialTheme.typography.labelSmall,
        )
        Text(
            stringResource(R.string.recap_minutes, recap.estimatedMinutes),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun MutedRecapState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    message: String,
    loading: Boolean,
    dark: Boolean,
) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (dark) .35f else .55f))
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            if (loading) "…" else message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RankList(title: String, rows: List<ListeningRank>) {
    if (rows.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        rows.forEachIndexed { index, rank ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(
                    Modifier.size(18.dp).clip(RoundedCornerShape(6.dp)).background(
                        if (index == 0) MaterialTheme.colorScheme.primaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "${index + 1}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = Pixelify),
                        color = if (index == 0) MaterialTheme.colorScheme.onPrimaryContainer
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(
                    rank.name,
                    Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    "${rank.plays}×",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
