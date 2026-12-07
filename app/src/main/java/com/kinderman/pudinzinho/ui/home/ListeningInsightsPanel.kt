package com.kinderman.pudinzinho.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.GoogleAccountPolicy
import com.kinderman.pudinzinho.core.ListeningInsights
import com.kinderman.pudinzinho.core.ListeningPlay
import com.kinderman.pudinzinho.core.ListeningRank
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.ui.components.AlbumCover
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.Pixelify
import java.text.DateFormat
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun ListeningInsightsPanel(
    state: AppUiState,
    history: () -> Unit,
    refresh: () -> Unit,
    play: (String) -> Unit,
) {
    val insights = state.insights
    val sdk = state.sdkListening
    val self = GoogleAccountPolicy.partner(state.googleEmail, true, "google.com") ?: state.partner
    val owner = if (insights.histories.isNotEmpty()) insights.ownerId else self?.spotifyId ?: sdk.ownerId
    val name = Couple.identify(owner)?.name ?: stringResource(R.string.sdk_you)
    val peer = self?.let { Couple.other(it.spotifyId) }
    val mine = insights.histories[owner] ?: sdk.history
    val recap = insights.recaps[owner] ?: sdk.localRecap
    val theirs = peer?.let { insights.histories[it.spotifyId] ?: sdk.histories[it.spotifyId] }.orEmpty()
    val peerRecap = peer?.let { insights.recaps[it.spotifyId] ?: sdk.recaps[it.spotifyId] }
    val art = sdk.artwork + insights.artwork
    val now = System.currentTimeMillis()
    val shared = remember(mine, theirs) { ListeningInsights.sharedTracks(mine, theirs, now) }
    val sharedArtists = remember(mine, theirs) { ListeningInsights.sharedArtists(mine, theirs, now) }
    val period = remember {
        val format = SimpleDateFormat("d MMM", Locale.getDefault())
        "${format.format(Date(now - 6 * 86_400_000L))} – ${format.format(Date(now))}"
    }
    Column(Modifier.fillMaxWidth().testTag("sdk-local-statistics"),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.insights_title), style = MaterialTheme.typography.headlineLarge)
                Text(period, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(stringResource(R.string.insights_seven_days), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary)
        }
        ListeningSummary(name, recap, mine.any { it.listenedMs != null },
            insights.localCounts[owner] ?: sdk.history.size, insights.spotifyCounts[owner] ?: 0,
            "insights-summary", "insights-minutes")

        if (owner != "device" && insights.histories["device"].orEmpty().isNotEmpty()) {
            val device = insights.histories.getValue("device")
            ListeningSummary(stringResource(R.string.insights_device), insights.recaps["device"],
                device.any { it.listenedMs != null }, device.size, 0,
                "insights-device-summary", "insights-device-minutes")
            Text(stringResource(R.string.insights_device_coverage), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (peer != null) {
            StatsCard(stringResource(R.string.insights_compare), Modifier.testTag("insights-comparison")) {
                if (peerRecap == null || peerRecap.playCount == 0) {
                    Text(stringResource(R.string.insights_peer_pending, peer.name),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else {
                    val maximum = maxOf(recap?.playCount ?: 0, peerRecap.playCount, 1)
                    ComparisonRow(name, recap?.playCount ?: 0, maximum, false)
                    ComparisonRow(peer.name, peerRecap.playCount, maximum, true)
                    Text(stringResource(R.string.insights_compare_coverage),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            StatsCard(stringResource(R.string.insights_shared_tracks), Modifier.testTag("insights-common")) {
                if (mine.isEmpty() || theirs.isEmpty()) {
                    Text(stringResource(R.string.insights_shared_pending), style = MaterialTheme.typography.bodyMedium)
                } else {
                    Text(NumberFormat.getIntegerInstance().format(shared.size),
                        style = MaterialTheme.typography.displaySmall, fontFamily = Pixelify,
                        color = MaterialTheme.colorScheme.primary)
                    if (shared.isEmpty()) Text(stringResource(R.string.insights_no_shared_tracks))
                    shared.take(3).forEach { common ->
                        val recording = mine.firstOrNull { it.trackUri == common.trackUri }
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                            .clickable(role = Role.Button) { common.trackUri?.let(play) }
                            .padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            InsightArtwork(recording?.let { MusicTrack(it.trackUri, it.title,
                                it.artists.joinToString(", "), it.album, it.durationMs,
                                art[it.trackUri] ?: it.imageUrl, it.artists) }, 48.dp)
                            Column(Modifier.weight(1f)) {
                                Text(common.name, style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                                recording?.artists?.joinToString(", ")?.let {
                                    Text(it, style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Text(stringResource(R.string.insights_shared_counts,
                                    name, common.mine, peer.name, common.theirs),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    if (sharedArtists.isNotEmpty()) {
                        Text(stringResource(R.string.insights_shared_artists),
                            style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                        sharedArtists.take(3).forEach {
                            Text(it.name, style = MaterialTheme.typography.bodyMedium)
                            Text(stringResource(R.string.insights_shared_counts, name, it.mine,
                                peer.name, it.theirs), style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        TopListeningTrack(name, mine, art, play)
        if (recap != null && recap.playCount > 0) {
            ActivityInsight(recap, now)
            ListeningRanking(stringResource(R.string.sdk_top_tracks), recap.tracks,
                Modifier.testTag("insights-song-ranking"), remember(mine, art, recap.tracks) { rankingArtwork(mine, art, recap.tracks, albums = false) })
            ListeningRanking(stringResource(R.string.sdk_top_artists), recap.artists)
            ListeningRanking(stringResource(R.string.sdk_top_albums), recap.albums,
                Modifier.testTag("insights-album-ranking"), remember(mine, art, recap.albums) { rankingArtwork(mine, art, recap.albums, albums = true) })
        }
        if (peer != null && peerRecap != null && peerRecap.playCount > 0) {
            ListeningSummary(peer.name, peerRecap, theirs.any { it.listenedMs != null } ||
                peerRecap.observedListeningMs > 0, insights.localCounts[peer.spotifyId] ?: 0,
                insights.spotifyCounts[peer.spotifyId] ?: 0, "insights-peer-summary", "insights-peer-minutes")
            TopListeningTrack(peer.name, theirs, art, play)
        }

        StatsCard(stringResource(R.string.insights_sync_title)) {
            Text(stringResource(R.string.insights_sync_schedule), style = MaterialTheme.typography.bodyMedium)
            if (insights.spotifySyncedAtMs > 0) {
                val updated = remember(insights.spotifySyncedAtMs) {
                    DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                        .format(Date(insights.spotifySyncedAtMs))
                }
                Text(stringResource(R.string.insights_updated, updated), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (insights.refreshing || insights.queued) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(R.string.insights_sync_running), style = MaterialTheme.typography.bodySmall)
            }
            if (insights.failed || sdk.syncFailed) Text(stringResource(R.string.insights_sync_failed),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            if (insights.rateLimited) {
                val next = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(insights.nextSpotifyAtMs))
                Text(stringResource(R.string.insights_sync_paused, next), style = MaterialTheme.typography.bodySmall)
            }
            Text(stringResource(R.string.insights_coverage), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            TextButton(onClick = refresh, enabled = !insights.refreshing && !insights.queued) {
                Text(stringResource(R.string.insights_refresh))
            }
            TextButton(onClick = history) { Text(stringResource(R.string.insights_open_library)) }
            self?.let {
                Text(stringResource(R.string.sdk_google_attribution, it.name),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun ListeningSummary(
    name: String,
    recap: WeeklyRecap?,
    measured: Boolean,
    localCount: Int,
    spotifyCount: Int,
    tag: String,
    minutesTag: String,
) {
    StatsCard(name, Modifier.testTag(tag)) {
        Text(stringResource(R.string.insights_minutes), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(if (measured) NumberFormat.getIntegerInstance().format((recap?.observedListeningMs ?: 0) / 60_000)
            else "—", modifier = Modifier.testTag(minutesTag),
            style = MaterialTheme.typography.displayLarge, fontFamily = Pixelify,
            color = MaterialTheme.colorScheme.primary)
        if (recap == null || recap.playCount == 0) {
            Text(stringResource(R.string.sdk_stats_empty), style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(stringResource(R.string.sdk_stats_counts, recap.playCount, recap.uniqueTracks),
                style = MaterialTheme.typography.titleMedium)
            val values = listOf(recap.uniqueArtists to R.string.insights_artists,
                recap.uniqueAlbums to R.string.insights_albums,
                recap.dailyPlays.count { it > 0 } to R.string.insights_active_days)
            val largeText = LocalDensity.current.fontScale > 1.3f
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                if (maxWidth < 280.dp || largeText) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        values.forEach { (value, label) ->
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(stringResource(label), style = MaterialTheme.typography.bodyMedium)
                                Text(value.toString(), style = MaterialTheme.typography.titleMedium)
                            }
                        }
                    }
                } else Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    values.forEach { (value, label) ->
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(value.toString(), style = MaterialTheme.typography.headlineSmall)
                            Text(stringResource(label), style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Text(stringResource(R.string.insights_sources, localCount, spotifyCount),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ComparisonRow(name: String, plays: Int, maximum: Int, peer: Boolean) {
    val color = if (peer) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Text(plays.toString(), style = MaterialTheme.typography.headlineSmall, color = color)
        }
        LinearProgressIndicator(progress = { plays.toFloat() / maximum }, color = color,
            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(20.dp)))
    }
}

@Composable
private fun InsightArtwork(track: MusicTrack?, size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(16.dp))
        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = .65f)),
        contentAlignment = Alignment.Center) {
        val placeholder: @Composable () -> Unit = {
            Icon(Icons.Rounded.MusicNote, null, Modifier.size(size / 2),
                tint = MaterialTheme.colorScheme.onPrimaryContainer)
        }
        if (track != null) AlbumCover(track, Modifier.size(size), placeholder = placeholder)
        else placeholder()
    }
}

@Composable
private fun TopListeningTrack(name: String, history: List<ListeningPlay>, artwork: Map<String, String>, play: (String) -> Unit) {
    val group = history.groupBy { it.trackUri }.values
        .sortedWith(compareByDescending<List<ListeningPlay>> { it.size }.thenBy { it.first().title })
        .firstOrNull() ?: return
    val top = group.last()
    StatsCard(stringResource(R.string.insights_top_track, name)) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            InsightArtwork(MusicTrack(top.trackUri, top.title, top.artists.joinToString(", "),
                top.album, top.durationMs, artwork[top.trackUri] ?: top.imageUrl, top.artists), 96.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(top.title, style = MaterialTheme.typography.titleLarge, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                Text(top.artists.joinToString(", "), style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (top.album.isNotBlank()) Text(top.album, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(stringResource(R.string.insights_plays, group.size), style = MaterialTheme.typography.labelMedium)
            }
        }
        FilledTonalButton(onClick = { play(top.trackUri) }) {
            Icon(Icons.Rounded.PlayArrow, null, Modifier.size(20.dp))
            Text(stringResource(R.string.insights_play))
        }
    }
}

@Composable
private fun ActivityInsight(recap: WeeklyRecap, now: Long) {
    StatsCard(stringResource(R.string.sdk_stats_activity)) {
        val maximum = (recap.dailyPlays.maxOrNull() ?: 0).coerceAtLeast(1)
        val format = remember { SimpleDateFormat("EE", Locale.getDefault()) }
        Row(Modifier.fillMaxWidth().height(112.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Bottom) {
            recap.dailyPlays.forEachIndexed { index, count ->
                val day = format.format(Date(now - (6L - index) * 86_400_000))
                val description = stringResource(R.string.insights_day_plays, day, count)
                Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = description },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(count.toString(), style = MaterialTheme.typography.labelSmall)
                    Box(Modifier.fillMaxWidth().height(maxOf(3f, count.toFloat() / maximum * 64).dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = if (count == 0) .18f else .8f)))
                    Text(day, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
        val hour = recap.hourlyPlays.indices.maxByOrNull { recap.hourlyPlays[it] } ?: 0
        Text(stringResource(R.string.sdk_stats_hour, hour), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ListeningRanking(
    title: String,
    ranks: List<ListeningRank>,
    modifier: Modifier = Modifier,
    covers: Map<Pair<String, Int>, MusicTrack?>? = null,
) {
    if (ranks.isEmpty()) return
    StatsCard(title, modifier) {
        ranks.forEachIndexed { index, rank ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text((index + 1).toString(), style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.primary)
                if (covers != null) InsightArtwork(covers[rank.name to rank.plays], 40.dp)
                Text(rank.name, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(rank.plays.toString(), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** Aggregate labels without a unique recording/artist retain a placeholder rather than a guessed cover. */
private fun rankingArtwork(
    history: List<ListeningPlay>,
    artwork: Map<String, String>,
    ranks: List<ListeningRank>,
    albums: Boolean,
): Map<Pair<String, Int>, MusicTrack?> = history
    .groupBy { if (albums) it.album else it.trackUri }.values
    .filter { plays -> ranks.any { it.name == (if (albums) plays.first().album else plays.first().title) &&
        it.plays == plays.size } }
    .groupBy { (if (albums) it.first().album else it.first().title) to it.size }
    .mapValues { (_, choices) ->
        choices.singleOrNull()?.takeIf { plays ->
            !albums || plays.map { it.artists.firstOrNull()?.lowercase(Locale.ROOT) }.distinct().size == 1
        }?.lastOrNull()?.let { play ->
            MusicTrack(play.trackUri, play.title, play.artists.joinToString(", "), play.album,
                play.durationMs, artwork[play.trackUri] ?: play.imageUrl, play.artists)
        }
    }
