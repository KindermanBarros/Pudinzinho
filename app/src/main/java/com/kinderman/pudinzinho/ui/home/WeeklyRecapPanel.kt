package com.kinderman.pudinzinho.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.unit.dp
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.ListeningRank
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.ui.state.AppUiState
import java.text.DateFormat
import java.util.Date

@Composable
internal fun WeeklyRecapPanel(state: AppUiState, refresh: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(Brush.linearGradient(listOf(
            MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.secondaryContainer,
        )), RoundedCornerShape(28.dp)).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.recap_title), style = MaterialTheme.typography.headlineMedium)
        Text(stringResource(R.string.recap_period), style = MaterialTheme.typography.titleMedium)
        if (state.recapLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Couple.members.forEach { partner ->
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(partner.name, style = MaterialTheme.typography.titleLarge)
                    val recap = state.weeklyRecaps[partner.spotifyId]
                    if (recap == null) Text(stringResource(R.string.recap_awaiting_sync))
                    else RecapStats(recap)
                    state.recapSyncTimes[partner.spotifyId]?.takeIf { it > 0 }?.let {
                        Text(stringResource(R.string.recap_updated,
                            DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(it))),
                            style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        Text(stringResource(R.string.recap_coverage), style = MaterialTheme.typography.bodySmall)
        state.recapError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        TextButton(onClick = refresh, enabled = !state.recapLoading) {
            Text(stringResource(R.string.recap_refresh))
        }
    }
}

@Composable
private fun RecapStats(recap: WeeklyRecap) {
    Text(pluralStringResource(R.plurals.recap_play_count, recap.playCount, recap.playCount),
        style = MaterialTheme.typography.titleMedium)
    Text(pluralStringResource(R.plurals.recap_unique_tracks, recap.uniqueTracks, recap.uniqueTracks))
    Text(stringResource(R.string.recap_minutes, recap.estimatedMinutes))
    if (recap.playCount == 0) Text(stringResource(R.string.recap_empty))
    else {
        RankList(stringResource(R.string.recap_tracks), recap.tracks)
        RankList(stringResource(R.string.recap_artists), recap.artists)
    }
}

@Composable
private fun RankList(title: String, rows: List<ListeningRank>) {
    Text(title, style = MaterialTheme.typography.titleSmall)
    rows.forEachIndexed { index, rank ->
        Text(stringResource(R.string.recap_rank, index + 1, rank.name, rank.plays),
            style = MaterialTheme.typography.bodySmall)
    }
}
