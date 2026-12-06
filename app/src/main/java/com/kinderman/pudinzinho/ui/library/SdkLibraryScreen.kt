package com.kinderman.pudinzinho.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import coil.compose.AsyncImage
import com.kinderman.pudinzinho.core.ArtworkSource
import com.kinderman.pudinzinho.ui.components.memoryFrost
import com.kinderman.pudinzinho.ui.theme.rememberArtworkAccent
import com.kinderman.pudinzinho.ui.share.MusicSharing
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.MusicCollection
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.spotify.protocol.types.ListItem

@Composable
fun SdkLibraryScreen(
    state: AppUiState,
    connected: Boolean,
    play: (String) -> Unit,
    content: (ListItem?, Boolean) -> Unit,
    playContent: (ListItem) -> Unit,
    connect: () -> Unit,
    webLibrary: () -> Unit,
    addQueue: (MusicTrack) -> Unit = {},
    addSequence: (MusicTrack) -> Unit = {},
    backContent: () -> Unit = {},
    browseWeb: (MusicCollection) -> Unit = {},
    webContent: @Composable () -> Unit = {},
    artwork: suspend (ListItem) -> android.graphics.Bitmap? = { null },
) {
    val apiAvailable = state.partner != null && !state.needsMusicAuthorization
    var tab by rememberSaveable { mutableStateOf(2) }
    var query by rememberSaveable { mutableStateOf("") }
    BackHandler(enabled = tab == 2 && state.sdkContentCanGoBack, onBack = backContent)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(apiAvailable) {
        if ((!apiAvailable && tab == 3) || (apiAvailable && tab == 0)) tab = 2
    }
    LaunchedEffect(tab, connected) {
        if (tab == 2 && connected && state.sdkContent.isEmpty() && state.sdkContentParent == null &&
            !state.sdkContentError) content(null, false)
    }
    val header: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()
            .memoryFrost(RoundedCornerShape(28.dp), MaterialTheme.colorScheme.primary)
            .padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.sdk_music_lists), style = MaterialTheme.typography.headlineLarge)
            Text(stringResource(R.string.sdk_library_subtitle), style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(stringResource(R.string.library_insight_cache_counts,
                state.sdkListening.history.map { it.trackUri }.distinct().size,
                state.sdkListening.history.size),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary)
            if (tab == 2 && state.sdkContent.isNotEmpty()) Text(
                stringResource(R.string.library_insight_sdk_count, state.sdkContent.size),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val webChip: @Composable (MusicCollection) -> Unit = { source ->
                    FilterChip(selected = tab == 3 && state.collection == source, enabled = apiAvailable,
                        onClick = { browseWeb(source); tab = 3 },
                        label = { Text(source.label) })
                }
                webChip(MusicCollection.Search)
                FilterChip(tab == 2, { tab = 2 }, label = { Text(stringResource(R.string.sdk_spotify_content)) })
                webChip(MusicCollection.Saved)
                webChip(MusicCollection.Queue)
                webChip(MusicCollection.Recent)
                webChip(MusicCollection.Top)
                FilterChip(tab == 1, { tab = 1 }, label = { Text(stringResource(R.string.sdk_local_top)) })
                if (!apiAvailable) FilterChip(tab == 0, { tab = 0 },
                    label = { Text(stringResource(R.string.sdk_local_recent)) })
            }
            if (!apiAvailable) FilledTonalButton(onClick = webLibrary) {
                Text(stringResource(R.string.sdk_connect_library))
            }
        }
    }
    if (tab == 3 && apiAvailable) {
        Column(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) { header() }
            Box(Modifier.weight(1f)) { webContent() }
        }
        return
    }
    val history = state.sdkListening.history
    val local = history.groupBy { it.trackUri }.values.let { groups ->
        if (tab == 1) groups.sortedByDescending { it.size } else groups.sortedByDescending { it.maxOf { p -> p.playedAtMs } }
    }.map { group -> group.maxBy { it.playedAtMs } }.filter {
        query.isBlank() || "${it.title} ${it.artists.joinToString()} ${it.album}".contains(query, true)
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 24.dp).testTag("sdk-music-lists"),
        contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            header()
            if (tab != 2) OutlinedTextField(query, { query = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.sdk_filter_history)) }, singleLine = true,
                shape = RoundedCornerShape(20.dp), leadingIcon = { Icon(Icons.Rounded.Search, null) })
        }
        if (tab != 2) {
            if (local.isEmpty()) item {
                Column(Modifier.fillMaxWidth().memoryFrost(RoundedCornerShape(20.dp), MaterialTheme.colorScheme.primary)
                    .padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Rounded.MusicNote, null, Modifier.size(32.dp), tint = MaterialTheme.colorScheme.primary)
                    Text(stringResource(R.string.sdk_stats_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            items(local, key = { it.trackUri }) { item ->
                val count = history.count { it.trackUri == item.trackUri }
                val track = MusicTrack(item.trackUri, item.title, item.artists.joinToString(", "), item.album,
                    item.durationMs, state.sdkListening.artwork[item.trackUri])
                TrackCard(track, state.darkMode, onPlay = { play(track.uri) },
                    onAddQueue = { addQueue(track) }, onAddSequence = { addSequence(track) },
                    onShare = { MusicSharing.shareTrack(context, track, scope) },
                    subtitle = stringResource(R.string.sdk_track_plays, count))
            }
        } else {
            item {
                if (state.sdkContentTitle != null) Row(
                    Modifier.fillMaxWidth().memoryFrost(RoundedCornerShape(24.dp),
                        MaterialTheme.colorScheme.primary).padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (state.sdkContentCanGoBack) IconButton(onClick = backContent) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.sdk_back))
                    } else Spacer(Modifier.size(48.dp))
                    Text(state.sdkContentTitle, Modifier.weight(1f),
                        style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.size(48.dp))
                }
                if (!connected) FilledTonalButton(onClick = connect, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.sdk_connect))
                }
                if (state.sdkContentError) Text(stringResource(R.string.sdk_content_failed))
                if (state.sdkContentLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            items(state.sdkContent, key = { it.id }) { item ->
                SdkContentCard(item, state.darkMode, connected, artwork,
                    { content(item, false) }, { playContent(item) })
            }
            if (state.sdkContentMore) item {
                FilledTonalButton(onClick = { content(state.sdkContentParent, true) },
                    modifier = Modifier.fillMaxWidth(), enabled = !state.sdkContentLoading) {
                    Text(stringResource(R.string.sdk_more))
                }
            }
        }
    }
}

@Composable
private fun SdkContentCard(item: ListItem, dark: Boolean, connected: Boolean,
    artwork: suspend (ListItem) -> android.graphics.Bitmap?, browse: () -> Unit, play: () -> Unit) {
    val image = ArtworkSource.url(item.imageUri?.raw)
    var drawable by remember(image) { mutableStateOf<android.graphics.drawable.Drawable?>(null) }
    var imageFailed by remember(image) { mutableStateOf(false) }
    val context = LocalContext.current
    val sdkImage by produceState<android.graphics.Bitmap?>(null, item.imageUri?.raw, imageFailed, connected) {
        if (connected && (image == null || imageFailed)) {
            val bitmap = artwork(item)?.takeUnless { it.isRecycled }
            value = bitmap
            if (bitmap != null) drawable = android.graphics.drawable.BitmapDrawable(context.resources, bitmap)
        }
    }
    val accent = rememberArtworkAccent(image, drawable, dark)
    OutlinedCard(onClick = { if (item.hasChildren) browse() else if (item.playable) play() },
        shape = RoundedCornerShape(20.dp), colors = libraryCardColors(),
        border = androidx.compose.foundation.BorderStroke(0.dp, androidx.compose.ui.graphics.Color.Transparent),
        modifier = Modifier.fillMaxWidth().memoryFrost(RoundedCornerShape(20.dp), accent)) {
        val bitmap = sdkImage?.takeUnless { it.isRecycled }
        val hasImage = bitmap != null || (image != null && !imageFailed)
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (bitmap != null) Image(bitmap.asImageBitmap(), null,
                Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
            else if (image != null && !imageFailed) AsyncImage(image, null,
                Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)),
                contentScale = ContentScale.Crop, onSuccess = { drawable = it.result.drawable },
                onError = { imageFailed = true })
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val alignment = if (hasImage) TextAlign.Start else TextAlign.Center
                Text(item.title, Modifier.fillMaxWidth(), textAlign = alignment,
                    style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                if (!item.subtitle.isNullOrBlank()) {
                    Text(item.subtitle, Modifier.fillMaxWidth(), textAlign = alignment,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            if (item.playable && item.hasChildren) FilledTonalIconButton(onClick = play) {
                Icon(Icons.Rounded.PlayArrow, stringResource(R.string.sdk_play))
            }
        }
    }
}
