package com.kinderman.pudinzinho.ui.library

import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.kinderman.pudinzinho.R
import coil.compose.AsyncImage
import com.kinderman.pudinzinho.core.LibraryFilter
import com.kinderman.pudinzinho.core.LibrarySort
import com.kinderman.pudinzinho.data.spotify.MusicAlbum
import com.kinderman.pudinzinho.data.spotify.MusicArtist
import com.kinderman.pudinzinho.data.spotify.MusicCollection
import com.kinderman.pudinzinho.data.spotify.MusicPlaylist
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.ui.components.memoryFrost
import com.kinderman.pudinzinho.ui.components.AlbumCover
import com.kinderman.pudinzinho.ui.components.ConnectCard
import com.kinderman.pudinzinho.ui.components.MessageBanner
import com.kinderman.pudinzinho.ui.share.MusicSharing
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.rememberArtworkAccent
import java.util.Locale

@Composable
fun SearchScreen(
    state: AppUiState,
    search: (String) -> Unit,
    play: (String) -> Unit,
    login: () -> Unit,
    browse: (MusicCollection) -> Unit,
    more: () -> Unit,
    retry: () -> Unit,
    shared: (Boolean) -> Unit = {},
    addQueue: (MusicTrack) -> Unit = {},
    playNext: (MusicTrack) -> Unit = {},
    embedded: Boolean = false,
    searchDebounced: (String) -> Unit = {},
    filterChange: (String) -> Unit = {},
    sortChange: (LibrarySort) -> Unit = {},
    openAlbum: (MusicAlbum) -> Unit = {},
    openArtist: (MusicArtist) -> Unit = {},
    shuffleCollection: (List<MusicTrack>, String) -> Unit = { _, _ -> },
    enqueueCollection: (List<MusicTrack>, String) -> Unit = { _, _ -> },
    playMemoriesDiscovery: () -> Unit = {},
    clearRecentSearches: () -> Unit = {},
    openPlaylist: (MusicPlaylist) -> Unit = {},
    onGoToAlbum: ((MusicTrack) -> Unit)? = null,
    onGoToArtist: ((MusicTrack) -> Unit)? = null,
    onOpenLyrics: ((MusicTrack) -> Unit)? = null,
    onChooseMoment: ((MusicTrack) -> Unit)? = null,
    globalSearch: Boolean = false,
) {
    var query by rememberSaveable { mutableStateOf(state.catalogQuery) }
    var searchCategory by rememberSaveable { mutableStateOf(0) }
    LaunchedEffect(state.catalogQuery) {
        if (state.catalogQuery.isNotBlank() && query.isBlank()) query = state.catalogQuery
    }
    val listState = rememberSaveable(state.collection, state.sharedLikes, saver = LazyListState.Saver) { LazyListState() }
    var headerVisible by rememberSaveable { mutableStateOf(true) }
    LaunchedEffect(state.collection, state.sharedLikes) { headerVisible = true }
    val showHeader = headerVisible || (state.collection == MusicCollection.Search && state.searchResults.isEmpty())
    val density = LocalDensity.current
    val scrollConnection = remember(listState, density) {
        var delta = 0f
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput) {
                    val y = available.y
                    if ((y < 0f && delta > 0f) || (y > 0f && delta < 0f)) delta = 0f
                    delta += y
                    val hideThreshold = with(density) { 20.dp.toPx() }
                    val showThreshold = with(density) { 12.dp.toPx() }
                    if (delta < -hideThreshold && (listState.canScrollForward || listState.firstVisibleItemIndex > 0)) {
                        headerVisible = false
                    } else if (delta > showThreshold) {
                        headerVisible = true
                    }
                }
                return Offset.Zero
            }
        }
    }
    Column(
        Modifier.fillMaxSize().imePadding().nestedScroll(scrollConnection).padding(horizontal = 20.dp)
            .then(if (globalSearch) Modifier.testTag("global-search") else Modifier),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (globalSearch) Text(
            stringResource(R.string.library_search_destination),
            modifier = Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.headlineLarge,
        )
        if (state.partner == null || (globalSearch && state.needsMusicAuthorization)) {
            if (!globalSearch) Text("A nossa trilha", style = MaterialTheme.typography.titleLarge)
            ConnectCard(login)
            return@Column
        }
        AnimatedVisibility(
            visible = showHeader,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut(),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (!embedded) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("A nossa trilha", style = MaterialTheme.typography.titleLarge)
                        Text(
                            if (state.collection == MusicCollection.Top) "Seu top dos últimos seis meses"
                            else "Encontre aquela que faz lembrar da gente.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (state.collection != MusicCollection.Search) {
                        TextButton(onClick = retry, enabled = !state.searching) { Text("Atualizar") }
                    }
                }
                if (!embedded) Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    (listOf(MusicCollection.Saved) + MusicCollection.entries.filter {
                        it != MusicCollection.Playlist && it != MusicCollection.Saved
                    }).forEach { source ->
                        FilterChip(
                            selected = state.collection == source,
                            onClick = { browse(source) },
                            label = { Text(source.label) },
                        )
                    }
                }
                if (state.collection == MusicCollection.Saved) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !state.sharedLikes, onClick = { shared(false) }, label = { Text("Minhas") })
                        FilterChip(selected = state.sharedLikes, onClick = { shared(true) }, label = { Text("Nossas") })
                    }
                    if (state.sharedLikes) {
                        Text(
                            "Curtidas em comum com a outra conta. Atualize o arquivo compartilhado em Configurações quando necessário.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
                if (state.collection != MusicCollection.Search && state.searchResults.isNotEmpty()) {
                    LibraryFilterSortBar(
                        filter = state.libraryFilter,
                        sort = state.librarySort,
                        onFilterChange = filterChange,
                        onSortChange = sortChange,
                        onShuffle = {
                            val label = if (state.sharedLikes) "Nossas curtidas" else state.collection.label
                            shuffleCollection(
                                LibraryFilter.apply(
                                    state.searchResults, state.libraryFilter, state.librarySort,
                                    { it.title }, { it.artist }, { it.album }, { it.durationMs },
                                ),
                                label,
                            )
                        },
                        onEnqueueAll = {
                            val label = if (state.sharedLikes) "Nossas curtidas" else state.collection.label
                            enqueueCollection(
                                LibraryFilter.apply(
                                    state.searchResults, state.libraryFilter, state.librarySort,
                                    { it.title }, { it.artist }, { it.album }, { it.durationMs },
                                ),
                                label,
                            )
                        },
                    )
                }
            }
        }
        if (state.collection == MusicCollection.Search) {
            val searchShape = RoundedCornerShape(20.dp)
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    searchDebounced(it)
                },
                modifier = Modifier.fillMaxWidth().memoryFrost(searchShape),
                placeholder = { Text(stringResource(R.string.library_search_hint)) },
                singleLine = true,
                leadingIcon = {
                    IconButton(onClick = { search(query) }, enabled = query.isNotBlank()) {
                        Icon(Icons.Rounded.Search, stringResource(R.string.library_search_submit))
                    }
                },
                trailingIcon = {
                    if (query.isNotEmpty()) IconButton(onClick = { query = ""; search("") }) {
                        Icon(Icons.Rounded.Close, stringResource(R.string.library_search_reset))
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search(query) }),
                shape = searchShape,
                colors = OutlinedTextFieldDefaults.colors(unfocusedBorderColor = Color.Transparent),
            )
            if (query.isBlank() && state.recentSearches.isNotEmpty()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        stringResource(R.string.library_recent_searches),
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = clearRecentSearches) { Text(stringResource(R.string.library_clear)) }
                }
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    state.recentSearches.forEach { recent ->
                        FilterChip(
                            selected = false,
                            onClick = { query = recent; search(recent) },
                            label = { Text(recent, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
            if (query.isNotBlank()) {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(
                        0 to R.string.library_search_all,
                        1 to R.string.library_search_tracks,
                        2 to R.string.library_albums_section,
                        3 to R.string.library_artists_section,
                        4 to R.string.library_tab_playlists,
                    ).forEach { (id, labelRes) ->
                        FilterChip(
                            selected = searchCategory == id,
                            onClick = { searchCategory = id },
                            label = { Text(stringResource(labelRes)) },
                        )
                    }
                }
                val localPlaylists = remember(state.playlists, query) {
                    state.playlists.filter {
                        !LibraryFilter.isTechnicalPlaylist(it.name) &&
                            (it.name.contains(query.trim(), ignoreCase = true) ||
                                it.owner.contains(query.trim(), ignoreCase = true))
                    }
                }
                if ((searchCategory == 0 || searchCategory == 4) && localPlaylists.isNotEmpty()) {
                    Text(stringResource(R.string.library_search_local), style = MaterialTheme.typography.titleSmall)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        localPlaylists.forEach { pl ->
                            OutlinedButton(onClick = { openPlaylist(pl) }) {
                                Text(pl.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
            if ((searchCategory == 0 || searchCategory == 2) && state.searchAlbums.isNotEmpty()) {
                Text(stringResource(R.string.library_albums_section), style = MaterialTheme.typography.titleSmall)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.searchAlbums.forEach { album ->
                        OutlinedButton(onClick = { openAlbum(album) }) {
                            Text(album.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if ((searchCategory == 0 || searchCategory == 3) && state.searchArtists.isNotEmpty()) {
                Text(stringResource(R.string.library_artists_section), style = MaterialTheme.typography.titleSmall)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    state.searchArtists.forEach { artist ->
                        OutlinedButton(onClick = { openArtist(artist) }) {
                            Text(artist.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            if (query.isBlank() && state.searchResults.isEmpty()) {
                OutlinedButton(onClick = playMemoriesDiscovery, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Text(stringResource(R.string.library_discovery_memories_title), style = MaterialTheme.typography.titleSmall)
                        Text(
                            stringResource(R.string.library_discovery_memories_reason),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        if (state.collection != MusicCollection.Search || searchCategory == 0 || searchCategory == 1) {
            TrackResults(
                state = state,
                play = play,
                more = more,
                retry = retry,
                modifier = Modifier.weight(1f),
                addQueue = addQueue,
                playNext = playNext,
                listState = listState,
                onGoToAlbum = onGoToAlbum,
                onGoToArtist = onGoToArtist,
                onOpenLyrics = onOpenLyrics,
                onChooseMoment = onChooseMoment,
            )
        }
    }
}

@Composable
fun PlaylistTracksScreen(
    state: AppUiState,
    play: (String) -> Unit,
    more: () -> Unit,
    retry: () -> Unit,
    addQueue: (MusicTrack) -> Unit = {},
    playNext: (MusicTrack) -> Unit = {},
    filterChange: (String) -> Unit = {},
    sortChange: (LibrarySort) -> Unit = {},
    playAll: (List<MusicTrack>, String, String?, Boolean) -> Unit = { _, _, _, _ -> },
    enqueueAll: (List<MusicTrack>, String) -> Unit = { _, _ -> },
    onTogglePin: (() -> Unit)? = null,
    onGoToAlbum: ((MusicTrack) -> Unit)? = null,
    onGoToArtist: ((MusicTrack) -> Unit)? = null,
    onOpenLyrics: ((MusicTrack) -> Unit)? = null,
    onChooseMoment: ((MusicTrack) -> Unit)? = null,
) {
    val playlist = state.selectedPlaylist
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    var coverDrawable by remember(playlist?.imageUrl) { mutableStateOf<Drawable?>(null) }
    val headerAccent = rememberArtworkAccent(playlist?.imageUrl, coverDrawable, dark)
    val pinned = playlist != null && playlist.id in state.pinnedIds
    val displayed = remember(state.searchResults, state.libraryFilter, state.librarySort) {
        LibraryFilter.apply(
            state.searchResults, state.libraryFilter, state.librarySort,
            { it.title }, { it.artist }, { it.album }, { it.durationMs },
        )
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().memoryFrost(RoundedCornerShape(20.dp), accent = headerAccent).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            playlist?.imageUrl?.let { cover ->
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop,
                    onSuccess = { coverDrawable = it.result.drawable },
                )
            }
            Column(Modifier.weight(1f)) {
                Text(playlist?.name ?: "Playlist", style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val subtitle = listOfNotNull(
                    playlist?.owner?.takeIf { it.isNotBlank() },
                    if (state.searchResults.isNotEmpty()) stringResource(R.string.library_track_count, state.searchResults.size) else null,
                ).joinToString(" · ")
                if (subtitle.isNotBlank()) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            onTogglePin?.let { toggle ->
                TextButton(onClick = toggle) {
                    Text(stringResource(if (pinned) R.string.library_unpin else R.string.library_pin))
                }
            }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (displayed.isNotEmpty()) {
                Button(onClick = { playAll(displayed, playlist?.name ?: "Playlist", playlist?.uri, false) }) {
                    Text(stringResource(R.string.library_play_all))
                }
                OutlinedButton(onClick = { playAll(displayed, playlist?.name ?: "Playlist", null, true) }) {
                    Text(stringResource(R.string.library_shuffle_all))
                }
                TextButton(onClick = { enqueueAll(displayed, playlist?.name ?: "Playlist") }) {
                    Text(stringResource(R.string.library_enqueue_all))
                }
            }
            TextButton(onClick = retry, enabled = !state.searching) { Text("Atualizar músicas") }
            val context = LocalContext.current
            playlist?.let {
                TextButton(onClick = { MusicSharing.openSpotify(context, it.uri) }) {
                    Text("Abrir no Spotify")
                }
            }
        }
        if (state.searchResults.isNotEmpty()) {
            LibraryFilterSortBar(
                filter = state.libraryFilter,
                sort = state.librarySort,
                onFilterChange = filterChange,
                onSortChange = sortChange,
            )
        }
        TrackResults(
            state = state,
            play = play,
            more = more,
            retry = retry,
            modifier = Modifier.weight(1f),
            addQueue = addQueue,
            playNext = playNext,
            onGoToAlbum = onGoToAlbum,
            onGoToArtist = onGoToArtist,
            onOpenLyrics = onOpenLyrics,
            onChooseMoment = onChooseMoment,
        )
    }
}

@Composable
fun CollectionDetailScreen(
    title: String,
    subtitle: String,
    imageUrl: String?,
    contextUri: String?,
    tracks: List<MusicTrack>,
    loading: Boolean,
    error: String?,
    filter: String,
    sort: LibrarySort,
    onFilterChange: (String) -> Unit,
    onSortChange: (LibrarySort) -> Unit,
    onPlayTrack: (List<MusicTrack>, Int, String, String?, Boolean) -> Unit,
    onEnqueueAll: (List<MusicTrack>, String) -> Unit,
    onAddQueue: (MusicTrack) -> Unit,
    onPlayNext: (MusicTrack) -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    pinned: Boolean = false,
    onTogglePin: (() -> Unit)? = null,
    onGoToAlbum: ((MusicTrack) -> Unit)? = null,
    onGoToArtist: ((MusicTrack) -> Unit)? = null,
    onOpenLyrics: ((MusicTrack) -> Unit)? = null,
    onChooseMoment: ((MusicTrack) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    var coverDrawable by remember(imageUrl) { mutableStateOf<Drawable?>(null) }
    val headerAccent = rememberArtworkAccent(imageUrl, coverDrawable, dark)
    val displayed = remember(tracks, filter, sort) {
        LibraryFilter.apply(
            tracks, filter, sort,
            { it.title }, { it.artist }, { it.album }, { it.durationMs },
        )
    }
    Column(
        modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().memoryFrost(RoundedCornerShape(20.dp), accent = headerAccent).padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            imageUrl?.let { cover ->
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop,
                    onSuccess = { coverDrawable = it.result.drawable },
                )
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            onTogglePin?.let { toggle ->
                TextButton(onClick = toggle) {
                    Text(stringResource(if (pinned) R.string.library_unpin else R.string.library_pin))
                }
            }
        }
        if (displayed.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { onPlayTrack(displayed, 0, title, contextUri, false) }) {
                    Text(stringResource(R.string.library_play_all))
                }
                OutlinedButton(onClick = { onPlayTrack(displayed, 0, title, null, true) }) {
                    Text(stringResource(R.string.library_shuffle_all))
                }
                TextButton(onClick = { onEnqueueAll(displayed, title) }) {
                    Text(stringResource(R.string.library_enqueue_all))
                }
            }
            LibraryFilterSortBar(filter, sort, onFilterChange, onSortChange)
        }
        if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
        error?.let { MessageBanner(it, "Tentar novamente", onRetry) }
        LazyColumn(
            modifier = Modifier.weight(1f).testTag("collection-detail-list"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            itemsIndexed(
                items = displayed,
                key = { index, track -> "$index:${track.uri}" },
            ) { index, track ->
                val unmodified = filter.isBlank() && sort == LibrarySort.ORIGINAL
                TrackCard(
                    track = track,
                    dark = dark,
                    onPlay = { onPlayTrack(displayed, index, title, if (unmodified) contextUri else null, false) },
                    onAddQueue = { onAddQueue(track) },
                    onPlayNext = { onPlayNext(track) },
                    onShare = { MusicSharing.shareTrack(context, track, scope) },
                    onGoToAlbum = onGoToAlbum?.takeIf { track.albumId != null }?.let { cb -> { cb(track) } },
                    onGoToArtist = onGoToArtist?.takeIf { track.artistId != null }?.let { cb -> { cb(track) } },
                    onOpenLyrics = onOpenLyrics?.let { cb -> { cb(track) } },
                    onChooseMoment = onChooseMoment?.let { cb -> { cb(track) } },
                    onOpenSpotify = { MusicSharing.openSpotify(context, track.uri) },
                )
            }
        }
    }
}

@Composable
private fun LibraryFilterSortBar(
    filter: String,
    sort: LibrarySort,
    onFilterChange: (String) -> Unit,
    onSortChange: (LibrarySort) -> Unit,
    onShuffle: (() -> Unit)? = null,
    onEnqueueAll: (() -> Unit)? = null,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        OutlinedTextField(
            value = filter,
            onValueChange = onFilterChange,
            modifier = Modifier.fillMaxWidth().testTag("library-filter-input"),
            label = { Text(stringResource(R.string.library_filter_hint)) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
        )
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf(
                LibrarySort.ORIGINAL to R.string.library_sort_original,
                LibrarySort.TITLE to R.string.library_sort_title,
                LibrarySort.ARTIST to R.string.library_sort_artist,
                LibrarySort.DURATION to R.string.library_sort_duration,
            ).forEach { (option, labelRes) ->
                FilterChip(
                    selected = sort == option,
                    onClick = { onSortChange(option) },
                    label = { Text(stringResource(labelRes)) },
                )
            }
            onShuffle?.let { action ->
                TextButton(onClick = action) { Text(stringResource(R.string.library_shuffle_all)) }
            }
            onEnqueueAll?.let { action ->
                TextButton(onClick = action) { Text(stringResource(R.string.library_enqueue_all)) }
            }
        }
    }
}

@Composable
private fun TrackResults(
    state: AppUiState,
    play: (String) -> Unit,
    more: () -> Unit,
    retry: () -> Unit,
    modifier: Modifier,
    addQueue: (MusicTrack) -> Unit,
    playNext: (MusicTrack) -> Unit,
    listState: LazyListState = rememberSaveable(saver = LazyListState.Saver) { LazyListState() },
    onGoToAlbum: ((MusicTrack) -> Unit)? = null,
    onGoToArtist: ((MusicTrack) -> Unit)? = null,
    onOpenLyrics: ((MusicTrack) -> Unit)? = null,
    onChooseMoment: ((MusicTrack) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    Column(modifier) {
        if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.catalogError?.let { MessageBanner(it, "Tentar novamente", retry) }
        if (!state.searching && state.catalogError == null && state.searchResults.isEmpty()) {
            Text(
                if (state.collection == MusicCollection.Search && state.catalogQuery.isBlank()) {
                    "Busque uma música ou explore suas coleções."
                } else {
                    "Nenhuma música encontrada nesta consulta."
                },
                Modifier.padding(vertical = 12.dp),
            )
        }
        val displayed = remember(state.searchResults, state.libraryFilter, state.librarySort) {
            LibraryFilter.apply(
                state.searchResults, state.libraryFilter, state.librarySort,
                { it.title }, { it.artist }, { it.album }, { it.durationMs },
            )
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.testTag("track-results-list"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            itemsIndexed(
                items = displayed,
                key = { index, track -> "$index:${track.uri}" },
                contentType = { _, _ -> "track_row" },
            ) { index, track ->
                TrackCard(
                    track = track,
                    dark = dark,
                    onPlay = { play(track.uri) },
                    onAddQueue = { addQueue(track) },
                    onPlayNext = { playNext(track) },
                    onShare = { MusicSharing.shareTrack(context, track, scope) },
                    modifier = Modifier.testTag("track-card-$index"),
                    onGoToAlbum = onGoToAlbum?.takeIf { track.albumId != null }?.let { cb -> { cb(track) } },
                    onGoToArtist = onGoToArtist?.takeIf { track.artistId != null }?.let { cb -> { cb(track) } },
                    onOpenLyrics = onOpenLyrics?.let { cb -> { cb(track) } },
                    onChooseMoment = onChooseMoment?.let { cb -> { cb(track) } },
                    onOpenSpotify = { MusicSharing.openSpotify(context, track.uri) },
                )
            }
            if (state.nextCursor != null) {
                item(key = "load_more", contentType = "load_more") {
                    OutlinedButton(onClick = more, enabled = !state.searching, modifier = Modifier.fillMaxWidth()) {
                        Text("Carregar mais músicas")
                    }
                }
            }
        }
    }
}

@Composable
fun TogetherScreen(
    state: AppUiState,
    refresh: () -> Unit,
    play: (String) -> Unit,
    openLink: (String) -> Unit,
    login: () -> Unit,
    browse: (MusicPlaylist) -> Unit,
    embedded: Boolean = false,
    onTogglePin: (String) -> Unit = {},
    onToggleGridMode: (Boolean) -> Unit = {},
) {
    val (technical, regular) = remember(state.playlists) {
        state.playlists.partition { LibraryFilter.isTechnicalPlaylist(it.name) }
    }
    val ordered = remember(regular, state.pinnedIds) {
        LibraryFilter.sortWithPinned(regular, state.pinnedIds) { it.id }
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!embedded) {
            Text("Nós duas ♡", style = MaterialTheme.typography.headlineLarge)
            Text("Um lugar para as nossas playlists.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state.partner == null) {
            ConnectCard(login)
            return@Column
        }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = refresh, enabled = !state.loadingPlaylists) { Text("Atualizar playlists") }
            FilterChip(
                selected = state.libraryGridMode,
                onClick = { onToggleGridMode(true) },
                label = { Text(stringResource(R.string.library_view_grid)) },
            )
            FilterChip(
                selected = !state.libraryGridMode,
                onClick = { onToggleGridMode(false) },
                label = { Text(stringResource(R.string.library_view_list)) },
            )
        }
        if (state.loadingPlaylists) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!state.loadingPlaylists && state.playlists.isEmpty()) {
            Text("Suas playlists aparecerão aqui depois da atualização.")
        }
        val columns = if (state.libraryGridMode) GridCells.Adaptive(200.dp) else GridCells.Fixed(1)
        LazyVerticalGrid(
            columns = columns,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(
                items = ordered,
                key = { it.id },
                contentType = { "playlist_card" },
            ) { playlist ->
                PlaylistCard(
                    playlist = playlist,
                    pinned = playlist.id in state.pinnedIds,
                    gridMode = state.libraryGridMode,
                    onBrowse = { browse(playlist) },
                    onPlay = { play(playlist.uri) },
                    onOpenLink = { openLink("https://open.spotify.com/playlist/${playlist.id}") },
                    onTogglePin = { onTogglePin(playlist.id) },
                )
            }
            if (technical.isNotEmpty()) {
                item(key = "technical_header") {
                    Text(
                        stringResource(R.string.library_technical_playlists),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
                items(
                    items = technical,
                    key = { "tech_${it.id}" },
                    contentType = { "playlist_card" },
                ) { playlist ->
                    PlaylistCard(
                        playlist = playlist,
                        pinned = false,
                        gridMode = false,
                        onBrowse = { browse(playlist) },
                        onPlay = { play(playlist.uri) },
                        onOpenLink = { openLink("https://open.spotify.com/playlist/${playlist.id}") },
                        onTogglePin = null,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlaylistCard(
    playlist: MusicPlaylist,
    pinned: Boolean,
    gridMode: Boolean,
    onBrowse: () -> Unit,
    onPlay: () -> Unit,
    onOpenLink: () -> Unit,
    onTogglePin: (() -> Unit)?,
) {
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
    var coverDrawable by remember(playlist.imageUrl) { mutableStateOf<Drawable?>(null) }
    val accent = rememberArtworkAccent(playlist.imageUrl, coverDrawable, dark)
    OutlinedCard(
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier.memoryFrost(RoundedCornerShape(24.dp), accent = accent),
        border = androidx.compose.foundation.BorderStroke(0.dp, androidx.compose.ui.graphics.Color.Transparent),
        colors = libraryCardColors(),
    ) {
        if (gridMode) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AsyncImage(
                    model = playlist.imageUrl,
                    contentDescription = "Capa de ${playlist.name}",
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)),
                    contentScale = ContentScale.Crop,
                    onSuccess = { coverDrawable = it.result.drawable },
                )
                Text(playlist.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    if (playlist.collaborative) "Compartilhada · ${playlist.owner}" else playlist.owner,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = onBrowse) { Text("Ver músicas") }
                    onTogglePin?.let { pin ->
                        TextButton(onClick = pin) {
                            Text(stringResource(if (pinned) R.string.library_unpin else R.string.library_pin))
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onPlay) { Text("Ouvir") }
                    TextButton(onClick = onOpenLink) { Text("Spotify") }
                }
            }
        } else {
            Row(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                AsyncImage(
                    model = playlist.imageUrl,
                    contentDescription = "Capa de ${playlist.name}",
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop,
                    onSuccess = { coverDrawable = it.result.drawable },
                )
                Column(Modifier.weight(1f)) {
                    Text(playlist.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (playlist.collaborative) "Compartilhada · ${playlist.owner}" else playlist.owner,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                TextButton(onClick = onBrowse) { Text("Ver músicas") }
            }
        }
    }
}

@Composable
internal fun SavedAlbumsTab(
    state: AppUiState,
    refresh: () -> Unit,
    openAlbum: (MusicAlbum) -> Unit,
    onTogglePin: (String) -> Unit,
) {
    val ordered = remember(state.savedAlbums, state.pinnedIds) {
        LibraryFilter.sortWithPinned(state.savedAlbums, state.pinnedIds) { it.id }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = refresh, enabled = !state.loadingAlbums) {
            Text(stringResource(R.string.library_refresh_albums))
        }
        if (state.loadingAlbums) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!state.loadingAlbums && ordered.isEmpty()) {
            Text(stringResource(R.string.library_albums_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(160.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.weight(1f),
        ) {
            items(ordered, key = { it.id }) { album ->
                val dark = MaterialTheme.colorScheme.background.luminance() < .5f
                var coverDrawable by remember(album.imageUrl) { mutableStateOf<Drawable?>(null) }
                val accent = rememberArtworkAccent(album.imageUrl, coverDrawable, dark)
                val pinned = album.id in state.pinnedIds
                OutlinedCard(
                    onClick = { openAlbum(album) },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.memoryFrost(RoundedCornerShape(20.dp), accent = accent),
                    border = androidx.compose.foundation.BorderStroke(0.dp, androidx.compose.ui.graphics.Color.Transparent),
                    colors = libraryCardColors(),
                ) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        AsyncImage(
                            model = album.imageUrl,
                            contentDescription = "Capa de ${album.name}",
                            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(14.dp)),
                            contentScale = ContentScale.Crop,
                            onSuccess = { coverDrawable = it.result.drawable },
                        )
                        Text(album.name, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(album.artist, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = { onTogglePin(album.id) }) {
                            Text(stringResource(if (pinned) R.string.library_unpin else R.string.library_pin))
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun FollowedArtistsTab(
    state: AppUiState,
    refresh: () -> Unit,
    openArtist: (MusicArtist) -> Unit,
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedButton(onClick = refresh, enabled = !state.loadingArtists) {
            Text(stringResource(R.string.library_refresh_artists))
        }
        if (state.loadingArtists) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!state.loadingArtists && state.followedArtists.isEmpty()) {
            Text(stringResource(R.string.library_artists_empty), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.weight(1f),
        ) {
            itemsIndexed(state.followedArtists, key = { _, artist -> artist.id }) { _, artist ->
                val dark = MaterialTheme.colorScheme.background.luminance() < .5f
                var coverDrawable by remember(artist.imageUrl) { mutableStateOf<Drawable?>(null) }
                val accent = rememberArtworkAccent(artist.imageUrl, coverDrawable, dark)
                OutlinedCard(
                    onClick = { openArtist(artist) },
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().memoryFrost(RoundedCornerShape(20.dp), accent = accent),
                    border = androidx.compose.foundation.BorderStroke(0.dp, androidx.compose.ui.graphics.Color.Transparent),
                    colors = libraryCardColors(),
                ) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AsyncImage(
                            model = artist.imageUrl,
                            contentDescription = artist.name,
                            modifier = Modifier.size(56.dp).clip(RoundedCornerShape(28.dp)),
                            contentScale = ContentScale.Crop,
                            onSuccess = { coverDrawable = it.result.drawable },
                        )
                        Text(artist.name, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

@Composable
internal fun DiscoverTab(
    state: AppUiState,
    playMemoriesDiscovery: () -> Unit,
    openSharedLikes: () -> Unit,
    openLocalTop: () -> Unit,
    onFeedback: (String, String) -> Unit,
) {
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        contentPadding = PaddingValues(bottom = 24.dp),
    ) {
        val shelves = listOf(
            Triple("memories", R.string.library_discovery_memories_title, R.string.library_discovery_memories_reason) to playMemoriesDiscovery,
            Triple("shared_likes", R.string.library_discover_shared_title, R.string.library_discover_shared_reason) to openSharedLikes,
            Triple("local_top", R.string.library_discover_local_title, R.string.library_discover_local_reason) to openLocalTop,
        )
        itemsIndexed(shelves, key = { _, item -> item.first.first }) { _, (meta, action) ->
            val (key, titleRes, reasonRes) = meta
            val feedback = state.discoveryFeedback[key]
            if (feedback != "hide") {
                OutlinedCard(
                    onClick = action,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth().memoryFrost(RoundedCornerShape(20.dp), MaterialTheme.colorScheme.primary),
                    border = androidx.compose.foundation.BorderStroke(0.dp, androidx.compose.ui.graphics.Color.Transparent),
                    colors = libraryCardColors(),
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(titleRes), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(reasonRes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            FilterChip(
                                selected = feedback == "interested",
                                onClick = { onFeedback(key, "interested") },
                                label = { Text(stringResource(R.string.library_feedback_interested)) },
                            )
                            FilterChip(
                                selected = feedback == "known",
                                onClick = { onFeedback(key, "known") },
                                label = { Text(stringResource(R.string.library_feedback_known)) },
                            )
                            TextButton(onClick = { onFeedback(key, "hide") }) {
                                Text(stringResource(R.string.library_feedback_hide))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun TrackCard(
    track: MusicTrack,
    dark: Boolean,
    onPlay: () -> Unit,
    onAddQueue: () -> Unit,
    onPlayNext: () -> Unit,
    onShare: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onGoToAlbum: (() -> Unit)? = null,
    onGoToArtist: (() -> Unit)? = null,
    onOpenLyrics: (() -> Unit)? = null,
    onChooseMoment: (() -> Unit)? = null,
    onOpenSpotify: (() -> Unit)? = null,
) {
    var coverDrawable by remember(track.uri, track.imageUrl) { mutableStateOf<Drawable?>(null) }
    val accent = rememberArtworkAccent(track.imageUrl ?: track.uri, coverDrawable, dark)
    OutlinedCard(
        onClick = onPlay,
        shape = RoundedCornerShape(20.dp),
        modifier = modifier.memoryFrost(RoundedCornerShape(20.dp), accent = accent),
        border = androidx.compose.foundation.BorderStroke(0.dp, androidx.compose.ui.graphics.Color.Transparent),
        colors = libraryCardColors(),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AlbumCover(track, Modifier.size(72.dp).clip(RoundedCornerShape(16.dp)),
                onSuccess = { coverDrawable = it }) {
                Icon(Icons.Rounded.MusicNote, null, Modifier.size(30.dp), tint = accent)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(
                    track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (track.album.isNotBlank()) Text(
                    track.album,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (track.durationMs > 0) Text(
                    String.format(Locale.ROOT, "%d:%02d", track.durationMs / 60_000,
                        track.durationMs / 1000 % 60),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                subtitle?.let { Text(it, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1) }
            }
            Box {
                var expanded by remember { mutableStateOf(false) }
                IconButton(onClick = { expanded = true }) {
                    Icon(Icons.Rounded.MoreVert, "Opções de ${track.title}")
                }
                DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.queue_play_now)) },
                        onClick = { expanded = false; onPlay() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.queue_add_next)) },
                        onClick = { expanded = false; onPlayNext() },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.queue_add)) },
                        onClick = { expanded = false; onAddQueue() },
                    )
                    DropdownMenuItem(
                        text = { Text("Compartilhar música") },
                        onClick = { expanded = false; onShare() },
                    )
                    onGoToAlbum?.let { action ->
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.library_menu_go_album)) },
                            onClick = { expanded = false; action() },
                        )
                    }
                    onGoToArtist?.let { action ->
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.library_menu_go_artist)) },
                            onClick = { expanded = false; action() },
                        )
                    }
                    onOpenLyrics?.let { action ->
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.library_menu_lyrics)) },
                            onClick = { expanded = false; action() },
                        )
                    }
                    onChooseMoment?.let { action ->
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.library_menu_two_sides)) },
                            onClick = { expanded = false; action() },
                        )
                    }
                    onOpenSpotify?.let { action ->
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.library_menu_open_spotify)) },
                            onClick = { expanded = false; action() },
                        )
                    }
                }
            }
        }
    }
}
