package com.kinderman.pudinzinho.ui.library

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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kinderman.pudinzinho.data.spotify.MusicCollection
import com.kinderman.pudinzinho.data.spotify.MusicPlaylist
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.ui.components.memoryFrost
import com.kinderman.pudinzinho.ui.components.ConnectCard
import com.kinderman.pudinzinho.ui.components.MessageBanner
import com.kinderman.pudinzinho.ui.share.MusicSharing
import com.kinderman.pudinzinho.ui.state.AppUiState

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
    addSequence: (MusicTrack) -> Unit = {},
    moveSequence: (Int, Int) -> Unit = { _, _ -> },
    removeSequence: (Int) -> Unit = {},
    copyQueue: () -> Unit = {},
    playSequence: () -> Unit = {},
) {
    var query by rememberSaveable { mutableStateOf("") }
    Column(
        Modifier.fillMaxSize().imePadding().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("A nossa trilha", style = MaterialTheme.typography.headlineLarge)
        Text("Encontre aquela que faz lembrar da gente.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.partner == null) {
            ConnectCard(login)
            return@Column
        }
        Row(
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
        if (state.collection == MusicCollection.Queue) {
            QueueDraftPanel(state, moveSequence, removeSequence, copyQueue, playSequence)
            Text("Fila atual do Spotify", style = MaterialTheme.typography.titleMedium)
        }
        if (state.collection == MusicCollection.Search) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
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
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (state.collection == MusicCollection.Top) "Seu top dos últimos seis meses" else state.collection.label,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.titleMedium,
                )
                TextButton(onClick = retry, enabled = !state.searching) { Text("Atualizar") }
            }
        }
        TrackResults(state, play, more, retry, Modifier.weight(1f), addQueue, addSequence)
    }
}

@Composable
fun PlaylistTracksScreen(
    state: AppUiState,
    play: (String) -> Unit,
    more: () -> Unit,
    retry: () -> Unit,
    addQueue: (MusicTrack) -> Unit = {},
    addSequence: (MusicTrack) -> Unit = {},
) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(state.selectedPlaylist?.name ?: "Playlist", style = MaterialTheme.typography.headlineMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = retry, enabled = !state.searching) { Text("Atualizar músicas") }
            val context = LocalContext.current
            state.selectedPlaylist?.let { playlist ->
                TextButton(onClick = { MusicSharing.openSpotify(context, playlist.uri) }) {
                    Text("Abrir no Spotify")
                }
            }
        }
        TrackResults(state, play, more, retry, Modifier.weight(1f), addQueue, addSequence)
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
    addSequence: (MusicTrack) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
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
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(
                items = state.searchResults,
                key = { index, track -> "$index:${track.uri}" },
                contentType = { _, _ -> "track_row" },
            ) { _, track ->
                OutlinedCard(onClick = { play(track.uri) }, shape = RoundedCornerShape(20.dp), modifier = Modifier.memoryFrost(RoundedCornerShape(20.dp)), border = androidx.compose.foundation.BorderStroke(0.dp, androidx.compose.ui.graphics.Color.Transparent), colors = libraryCardColors()) {
                    Row(
                        Modifier.fillMaxWidth().padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AsyncImage(
                            track.imageUrl,
                            "Capa de ${track.album}",
                            Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)),
                        )
                        Column(Modifier.weight(1f)) {
                            Text(track.title, style = MaterialTheme.typography.titleMedium)
                            Text(track.artist, style = MaterialTheme.typography.bodySmall)
                        }
                        Box {
                            var expanded by remember { mutableStateOf(false) }
                            IconButton(onClick = { expanded = true }) {
                                Icon(Icons.Rounded.MoreVert, "Opções de ${track.title}")
                            }
                            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                                DropdownMenuItem(
                                    text = { Text("Adicionar à fila do Spotify") },
                                    onClick = { expanded = false; addQueue(track) },
                                )
                                DropdownMenuItem(
                                    text = { Text("Adicionar à sequência editável") },
                                    onClick = { expanded = false; addSequence(track) },
                                )
                                DropdownMenuItem(
                                    text = { Text("Compartilhar música") },
                                    onClick = {
                                        expanded = false
                                        MusicSharing.shareTrack(context, track, scope)
                                    },
                                )
                            }
                        }
                    }
                }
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
                OutlinedCard(shape = RoundedCornerShape(24.dp), modifier = Modifier.memoryFrost(RoundedCornerShape(24.dp)), border = androidx.compose.foundation.BorderStroke(0.dp, androidx.compose.ui.graphics.Color.Transparent), colors = libraryCardColors()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AsyncImage(
                            playlist.imageUrl,
                            "Capa de ${playlist.name}",
                            Modifier.fillMaxWidth().aspectRatio(1f).clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Crop,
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
