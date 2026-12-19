package com.kinderman.pudinzinho.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Icon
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
import com.kinderman.pudinzinho.data.spotify.MusicAlbum
import com.kinderman.pudinzinho.data.spotify.MusicArtist
import com.kinderman.pudinzinho.data.spotify.MusicPlaylist
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.MusicCollection
import com.kinderman.pudinzinho.ui.home.SdkListeningPanel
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
    playNext: (MusicTrack) -> Unit = {},
    backContent: () -> Unit = {},
    browseWeb: (MusicCollection) -> Unit = {},
    webContent: @Composable () -> Unit = {},
    artwork: suspend (ListItem) -> android.graphics.Bitmap? = { null },
    loadPlaylists: (Boolean) -> Unit = {},
    loadAlbums: (Boolean) -> Unit = {},
    loadArtists: (Boolean) -> Unit = {},
    openPlaylist: (MusicPlaylist) -> Unit = {},
    openAlbum: (MusicAlbum) -> Unit = {},
    openArtist: (MusicArtist) -> Unit = {},
    openLink: (String) -> Unit = {},
    togglePin: (String) -> Unit = {},
    toggleGridMode: (Boolean) -> Unit = {},
    playMemoriesDiscovery: () -> Unit = {},
    showSharedLikes: (Boolean) -> Unit = {},
    onDiscoveryFeedback: (String, String) -> Unit = { _, _ -> },
    refreshStats: () -> Unit = {},
) {
    val apiAvailable = state.partner != null && !state.needsMusicAuthorization
    var section by rememberSaveable { mutableStateOf<LibrarySection?>(null) }
    var query by rememberSaveable(section) { mutableStateOf("") }
    val closeSection = {
        if (section == LibrarySection.Spotify && state.sdkContentCanGoBack) backContent()
        else section = null
    }
    BackHandler(enabled = section != null, onBack = closeSection)
    LaunchedEffect(section, connected, apiAvailable) {
        when (section) {
            LibrarySection.Likes -> {
                if (!apiAvailable) section = null
                else if (state.collection != MusicCollection.Saved ||
                    (state.searchResults.isEmpty() && !state.searching && !state.sharedLikes)) {
                    browseWeb(MusicCollection.Saved)
                }
            }
            LibrarySection.Spotify -> if (connected && state.sdkContent.isEmpty() &&
                state.sdkContentParent == null && !state.sdkContentError) content(null, false)
            LibrarySection.Playlists -> if (apiAvailable && state.playlists.isEmpty()) loadPlaylists(false)
            LibrarySection.Albums -> if (apiAvailable && state.savedAlbums.isEmpty()) loadAlbums(false)
            LibrarySection.Artists -> if (apiAvailable && state.followedArtists.isEmpty()) loadArtists(false)
            else -> Unit
        }
    }
    val current = section
    if (current == null) {
        LibraryHub(state, apiAvailable, { section = it }, webLibrary) {
            browseWeb(MusicCollection.Queue)
        }
        return
    }
    Column(Modifier.fillMaxSize()) {
        LibrarySectionHeader(current, closeSection)
        when (current) {
            LibrarySection.Likes -> if (apiAvailable && state.collection == MusicCollection.Saved) webContent()
            LibrarySection.Playlists -> TogetherScreen(
                state = state,
                refresh = { loadPlaylists(true) },
                play = play,
                openLink = openLink,
                login = webLibrary,
                browse = openPlaylist,
                embedded = true,
                onTogglePin = togglePin,
                onToggleGridMode = toggleGridMode,
            )
            LibrarySection.Albums -> SavedAlbumsTab(state, { loadAlbums(true) }, openAlbum, togglePin)
            LibrarySection.Artists -> FollowedArtistsTab(state, { loadArtists(true) }, openArtist)
            LibrarySection.Discover -> DiscoverTab(
                state = state,
                playMemoriesDiscovery = playMemoriesDiscovery,
                openSharedLikes = {
                    if (apiAvailable) {
                        showSharedLikes(true)
                        section = LibrarySection.Likes
                    } else webLibrary()
                },
                openLocalTop = { section = LibrarySection.Top },
                onFeedback = onDiscoveryFeedback,
            )
            LibrarySection.Statistics -> LibraryStatsTab(
                state, { section = LibrarySection.Recent }, refreshStats,
            )
            LibrarySection.Recent, LibrarySection.Top, LibrarySection.Spotify -> {
                LibraryListeningContent(
                    state, current, query, { query = it }, connected, connect,
                    content, playContent, play, addQueue, playNext, artwork,
                )
            }
        }
    }
}

@Composable
private fun LibraryListeningContent(
    state: AppUiState,
    section: LibrarySection,
    query: String,
    setQuery: (String) -> Unit,
    connected: Boolean,
    connect: () -> Unit,
    content: (ListItem?, Boolean) -> Unit,
    playContent: (ListItem) -> Unit,
    play: (String) -> Unit,
    addQueue: (MusicTrack) -> Unit,
    playNext: (MusicTrack) -> Unit,
    artwork: suspend (ListItem) -> android.graphics.Bitmap?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isSpotify = section == LibrarySection.Spotify
    val history = state.sdkListening.history
    val local = history.groupBy { it.trackUri }.values.let { groups ->
        if (section == LibrarySection.Top) groups.sortedByDescending { it.size } else groups.sortedByDescending { it.maxOf { p -> p.playedAtMs } }
    }.map { group -> group.maxBy { it.playedAtMs } }.filter {
        query.isBlank() || "${it.title} ${it.artists.joinToString()} ${it.album}".contains(query, true)
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 24.dp).testTag("sdk-music-lists"),
        contentPadding = PaddingValues(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            if (!isSpotify) OutlinedTextField(query, setQuery, modifier = Modifier.fillMaxWidth(),
                label = { Text(stringResource(R.string.sdk_filter_history)) }, singleLine = true,
                shape = RoundedCornerShape(20.dp), leadingIcon = { Icon(Icons.Rounded.Search, null) })
        }
        if (!isSpotify) {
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
                    onAddQueue = { addQueue(track) }, onPlayNext = { playNext(track) },
                    onShare = { MusicSharing.shareTrack(context, track, scope) },
                    subtitle = stringResource(R.string.sdk_track_plays, count))
            }
        } else {
            item {
                state.sdkContentTitle?.let {
                    Text(it, style = MaterialTheme.typography.titleLarge,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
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

@Composable
private fun LibraryStatsTab(state: AppUiState, openHistory: () -> Unit, refreshStats: () -> Unit) {
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(top = 8.dp, bottom = 24.dp),
    ) {
        item {
            SdkListeningPanel(state, openHistory, refreshStats)
        }
    }
}
