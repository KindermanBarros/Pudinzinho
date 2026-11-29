package com.kinderman.pudinzinho.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.itemsIndexed
import com.kinderman.pudinzinho.data.MusicCollection
import com.kinderman.pudinzinho.data.MusicPlaylist
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage

@Composable
fun SearchScreen(state: AppUiState, search: (String) -> Unit, play: (String) -> Unit, login: () -> Unit,
    browse: (MusicCollection) -> Unit, more: () -> Unit, retry: () -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("A nossa trilha", style = MaterialTheme.typography.headlineLarge)
        Text("Encontre aquela que faz lembrar da gente.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.partner == null) { ConnectCard(login); return@Column }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MusicCollection.entries.filter { it != MusicCollection.Playlist }.forEach { source ->
                FilterChip(selected = state.collection == source, onClick = { browse(source) }, label = { Text(source.label) })
            }
        }
        if (state.collection == MusicCollection.Search) {
            OutlinedTextField(value = query, onValueChange = { query = it }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Música ou artista") }, singleLine = true,
                trailingIcon = { IconButton(onClick = { search(query) }) { Icon(Icons.Rounded.Search, "Buscar") } }, shape = RoundedCornerShape(20.dp))
            Button(onClick = { search(query) }, enabled = query.isNotBlank() && !state.searching) { Text("Buscar músicas") }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(if (state.collection == MusicCollection.Top) "Seu top dos últimos seis meses" else state.collection.label,
                    modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                TextButton(onClick = retry, enabled = !state.searching) { Text("Atualizar") }
            }
        }
        TrackResults(state, play, more, retry, Modifier.weight(1f))
    }
}

@Composable
fun PlaylistTracksScreen(state: AppUiState, play: (String) -> Unit, more: () -> Unit, retry: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(state.selectedPlaylist?.name ?: "Playlist", style = MaterialTheme.typography.headlineMedium)
        TextButton(onClick = retry, enabled = !state.searching) { Text("Atualizar músicas") }
        TrackResults(state, play, more, retry, Modifier.weight(1f))
    }
}

@Composable
private fun TrackResults(state: AppUiState, play: (String) -> Unit, more: () -> Unit, retry: () -> Unit, modifier: Modifier) {
    Column(modifier) {
        if (state.searching) LinearProgressIndicator(Modifier.fillMaxWidth())
        state.catalogError?.let { MessageBanner(it, "Tentar novamente", retry) }
        if (!state.searching && state.catalogError == null && state.searchResults.isEmpty()) {
            Text(if (state.collection == MusicCollection.Search && state.catalogQuery.isBlank())
                "Busque uma música ou explore suas coleções." else "Nenhuma música encontrada nesta consulta.", Modifier.padding(vertical = 12.dp))
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            itemsIndexed(state.searchResults, key = { index, track -> "$index:${track.uri}" }) { _, track ->
                OutlinedCard(onClick = { play(track.uri) }, shape = RoundedCornerShape(20.dp)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AsyncImage(track.imageUrl, "Capa de ${track.album}", Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)))
                        Column(Modifier.weight(1f)) {
                            Text(track.title, style = MaterialTheme.typography.titleMedium)
                            Text(track.artist, style = MaterialTheme.typography.bodySmall)
                        }
                        Icon(Icons.Rounded.PlayArrow, "Ouvir ${track.title}", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            if (state.nextCursor != null) item {
                OutlinedButton(onClick = more, enabled = !state.searching, modifier = Modifier.fillMaxWidth()) { Text("Carregar mais músicas") }
            }
        }
    }
}

@Composable
fun TogetherScreen(state: AppUiState, refresh: () -> Unit, play: (String) -> Unit, openLink: (String) -> Unit, login: () -> Unit, browse: (MusicPlaylist) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text("Nós dois ♡", style = MaterialTheme.typography.headlineLarge)
        Text("Um lugar para as nossas playlists.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.partner == null) { ConnectCard(login); return@Column }
        OutlinedButton(onClick = refresh, enabled = !state.loadingPlaylists) { Text("Atualizar playlists") }
        if (state.loadingPlaylists) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (!state.loadingPlaylists && state.playlists.isEmpty()) Text("Suas playlists aparecerão aqui depois da atualização.")
        LazyVerticalGrid(columns = GridCells.Adaptive(240.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
            items(state.playlists, key = { it.id }) { playlist ->
                OutlinedCard(shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        AsyncImage(playlist.imageUrl, "Capa de ${playlist.name}", Modifier.fillMaxWidth().aspectRatio(1f)
                            .clip(RoundedCornerShape(16.dp)), contentScale = ContentScale.Crop)
                        Text(playlist.name, style = MaterialTheme.typography.titleMedium)
                        Text(if (playlist.collaborative) "Compartilhada · ${playlist.owner}" else playlist.owner,
                            style = MaterialTheme.typography.bodySmall)
                        TextButton(onClick = { browse(playlist) }) { Text("Ver músicas") }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(onClick = { play(playlist.uri) }) { Text("Ouvir") }
                            TextButton(onClick = { openLink("https://open.spotify.com/playlist/${playlist.id}") }) { Text("Spotify") }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ConnectCard(login: () -> Unit) {
    ActionCard("Conectar Spotify", "Entre com sua conta para continuar.", Icons.Rounded.MusicNote, login)
}

@Composable
fun MemoriesScreen() {
    val context = LocalContext.current
    val preferences = remember { context.getSharedPreferences("memories", 0) }
    var order by rememberSaveable { mutableStateOf((1..60).shuffled().toIntArray()) }
    var index by rememberSaveable { mutableIntStateOf(0) }
    val current = order[index]
    val aspect = remember(current) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.assets.open("memories/musga_$current.jpeg").use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth > 0 && bounds.outHeight > 0) bounds.outWidth.toFloat() / bounds.outHeight else 1f
    }
    var artworkReady by remember(current) { mutableStateOf(false) }
    var favorite by rememberSaveable(current) { mutableStateOf(preferences.getBoolean("favorite:$current", false)) }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("In case you miss me…", style = MaterialTheme.typography.headlineMedium)
        Text("Lembranças que a Pessoa B trouxe no segundo Pudinzinho.", style = MaterialTheme.typography.bodyMedium)
        BoxWithConstraints(Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth(),
            contentAlignment = Alignment.Center) {
            val artworkWidth = minOf(maxWidth, maxHeight * aspect)
            AsyncImage("file:///android_asset/memories/musga_$current.jpeg", "Lembrança $current de 60",
                Modifier.width(artworkWidth).aspectRatio(aspect).clip(RoundedCornerShape(percent = 8))
                    .semantics { stateDescription = if (artworkReady) "Lembrança carregada" else "Carregando lembrança" },
                contentScale = ContentScale.Fit, onSuccess = { artworkReady = true })
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            IconButton(onClick = {
                favorite = !favorite
                preferences.edit().putBoolean("favorite:$current", favorite).apply()
            }) { Icon(if (favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                if (favorite) "Remover dos favoritos" else "Guardar nos favoritos", tint = MaterialTheme.colorScheme.primary) }
            Button(onClick = {
                if (index < order.lastIndex) index++ else {
                    val next = (1..60).shuffled().toMutableList()
                    if (next[0] == current) java.util.Collections.swap(next, 0, 1)
                    order = next.toIntArray(); index = 0
                }
            }) { Icon(Icons.Rounded.Shuffle, null); Spacer(Modifier.width(8.dp)); Text("Outra lembrança") }
        }
    }
}
