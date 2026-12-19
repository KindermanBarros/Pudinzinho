package com.kinderman.pudinzinho.ui.library

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.ui.components.memoryFrost
import com.kinderman.pudinzinho.ui.state.AppUiState

internal enum class LibrarySection(@StringRes val title: Int, val icon: ImageVector) {
    Likes(R.string.library_hub_likes, Icons.Rounded.FavoriteBorder),
    Playlists(R.string.library_tab_playlists, Icons.AutoMirrored.Rounded.QueueMusic),
    Albums(R.string.library_tab_albums, Icons.Rounded.Album),
    Artists(R.string.library_tab_artists, Icons.Rounded.Person),
    Recent(R.string.library_tab_history, Icons.Rounded.History),
    Top(R.string.sdk_local_top, Icons.Rounded.GraphicEq),
    Discover(R.string.library_tab_discover, Icons.Rounded.AutoAwesome),
    Statistics(R.string.library_tab_stats, Icons.Rounded.BarChart),
    Spotify(R.string.sdk_spotify_content, Icons.Rounded.MusicNote),
}

@Composable
internal fun LibraryHub(
    state: AppUiState,
    apiAvailable: Boolean,
    open: (LibrarySection) -> Unit,
    connect: () -> Unit,
    openQueue: () -> Unit,
) {
    val recentCover = state.sdkListening.history.firstNotNullOfOrNull {
        state.sdkListening.artwork[it.trackUri]
    }
    val playlistCover = state.playlists.firstOrNull()?.imageUrl
    val albumCover = state.savedAlbums.firstOrNull()?.imageUrl
    val artistCover = state.followedArtists.firstOrNull()?.imageUrl
    LazyColumn(
        Modifier.fillMaxWidth().testTag("library-hub"),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Text(
                stringResource(R.string.library_destination),
                style = MaterialTheme.typography.headlineLarge,
            )
        }
        item {
            LibraryTile(
                LibrarySection.Recent,
                recentCover,
                Modifier.fillMaxWidth(),
                onClick = { open(LibrarySection.Recent) },
            )
        }
        item {
            Box(Modifier.memoryFrost(RoundedCornerShape(22.dp))) {
                LibraryHubRow(R.string.queue_title, Icons.AutoMirrored.Rounded.QueueMusic, openQueue)
            }
        }
        item {
            Text(stringResource(R.string.library_hub_collections), style = MaterialTheme.typography.titleLarge)
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LibraryTile(LibrarySection.Likes, recentCover, Modifier.weight(1f)) {
                    if (apiAvailable) open(LibrarySection.Likes) else connect()
                }
                LibraryTile(LibrarySection.Playlists, playlistCover, Modifier.weight(1f)) {
                    if (apiAvailable) open(LibrarySection.Playlists) else open(LibrarySection.Spotify)
                }
            }
        }
        if (apiAvailable) item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                LibraryTile(LibrarySection.Albums, albumCover, Modifier.weight(1f)) {
                    open(LibrarySection.Albums)
                }
                LibraryTile(LibrarySection.Artists, artistCover, Modifier.weight(1f)) {
                    open(LibrarySection.Artists)
                }
            }
        }
        item {
            Text(stringResource(R.string.library_hub_listening), style = MaterialTheme.typography.titleLarge)
        }
        item {
            Column(Modifier.memoryFrost(RoundedCornerShape(22.dp))) {
                listOf(
                    LibrarySection.Discover, LibrarySection.Top,
                    LibrarySection.Statistics, LibrarySection.Spotify,
                ).forEach { section ->
                    LibraryHubRow(section.title, section.icon) { open(section) }
                }
            }
        }
    }
}

@Composable
private fun LibraryHubRow(@StringRes title: Int, icon: ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
        Text(stringResource(title), Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null)
    }
}

@Composable
private fun LibraryTile(section: LibrarySection, image: String?, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.memoryFrost(RoundedCornerShape(22.dp)).clickable(role = Role.Button, onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.size(50.dp).clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.primary.copy(alpha = .14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(section.icon, null, tint = MaterialTheme.colorScheme.primary)
            image?.let { AsyncImage(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop) }
        }
        Text(
            stringResource(section.title),
            style = MaterialTheme.typography.titleLarge,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun LibrarySectionHeader(section: LibrarySection, back: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = back) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.library_back_hub))
        }
        Text(stringResource(section.title), style = MaterialTheme.typography.headlineMedium)
    }
}
