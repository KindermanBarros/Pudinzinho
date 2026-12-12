package com.kinderman.pudinzinho.ui.library

import android.graphics.drawable.Drawable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.MusicNote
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
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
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
) {
    var query by rememberSaveable { mutableStateOf(state.catalogQuery) }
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
        Modifier.fillMaxSize().imePadding().nestedScroll(scrollConnection).padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.partner == null) {
            Text("A nossa trilha", style = MaterialTheme.typography.titleLarge)
            Text("Encontre aquela que faz lembrar da gente.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            OutlinedTextField(
                value = query,
                onValueChange = {
                    query = it
                    searchDebounced(it)
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Música ou artista") },
                singleLine = true,
                trailingIcon = {
                    IconButton(onClick = { search(query) }) { Icon(Icons.Rounded.Search, "Buscar") }
                },
                shape = RoundedCornerShape(20.dp),
            )
            Button(onClick = { search(query) }, enabled = query.isNotBlank() && !state.searching) {
                Text("Buscar músicas")
            }
            if (state.searchAlbums.isNotEmpty()) {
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
            if (state.searchArtists.isNotEmpty()) {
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
        TrackResults(state, play, more, retry, Modifier.weight(1f), addQueue, playNext, listState)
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
) {
    val playlist = state.selectedPlaylist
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            playlist?.imageUrl?.let { cover ->
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop,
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
        TrackResults(state, play, more, retry, Modifier.weight(1f), addQueue, playNext)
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
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val dark = MaterialTheme.colorScheme.background.luminance() < .5f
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
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            imageUrl?.let { cover ->
                AsyncImage(
                    model = cover,
                    contentDescription = null,
                    modifier = Modifier.size(64.dp).clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Nós duas ♡", style = MaterialTheme.typography.headlineLarge)
        Text("Um lugar para as nossas playlists.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.partner == null) {
            ConnectCard(login)
            return@Column
        }
        OutlinedButton(onClick = refresh, enabled = !state.loadingPlaylists) { Text("Atualizar playlists") }
        if (state.loadingPlaylists) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!state.loadingPlaylists && state.playlists.isEmpty()) {
            Text("Suas playlists aparecerão aqui depois da atualização.")
        }
        LazyVerticalGrid(
            columns = GridCells.Adaptive(240.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(bottom = 24.dp),
        ) {
            items(
                items = state.playlists,
                key = { it.id },
                contentType = { "playlist_card" },
            ) { playlist ->
                val dark = MaterialTheme.colorScheme.background.luminance() < .5f
                var coverDrawable by remember(playlist.imageUrl) { mutableStateOf<Drawable?>(null) }
                val accent = rememberArtworkAccent(playlist.imageUrl, coverDrawable, dark)
                OutlinedCard(shape = RoundedCornerShape(24.dp), modifier = Modifier.memoryFrost(RoundedCornerShape(24.dp), accent = accent), border = androidx.compose.foundation.BorderStroke(0.dp, androidx.compose.ui.graphics.Color.Transparent), colors = libraryCardColors()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AsyncImage(
                            model = playlist.imageUrl,
                            contentDescription = "Capa de ${playlist.name}",
                            modifier = Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Crop,
                            onSuccess = { coverDrawable = it.result.drawable },
                        )
                        Text(playlist.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (playlist.collaborative) "Compartilhada · ${playlist.owner}" else playlist.owner,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        TextButton(onClick = { browse(playlist) }) { Text("Ver músicas") }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { play(playlist.uri) }) { Text("Ouvir") }
                            TextButton(onClick = { openLink("https://open.spotify.com/playlist/${playlist.id}") }) {
                                Text("Spotify")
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
                }
            }
        }
    }
}
