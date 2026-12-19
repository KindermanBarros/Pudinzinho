package com.kinderman.pudinzinho.data.spotify

import android.graphics.Bitmap
import com.kinderman.pudinzinho.core.PlaybackAnchor

val SPOTIFY_TRACK_URI_REGEX = Regex("spotify:track:[A-Za-z0-9]{22}")

data class MusicTrack(
    val uri: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val imageUrl: String? = null,
    val artists: List<String> = emptyList(),
    val albumId: String? = null,
    val artistId: String? = null,
)

data class MusicPlaylist(
    val id: String,
    val uri: String,
    val name: String,
    val imageUrl: String?,
    val collaborative: Boolean,
    val owner: String,
)

data class MusicAlbum(
    val id: String,
    val uri: String,
    val name: String,
    val artist: String,
    val imageUrl: String? = null,
    val totalTracks: Int = 0,
)

data class MusicArtist(
    val id: String,
    val uri: String,
    val name: String,
    val imageUrl: String? = null,
)

data class CatalogueSearchResult(
    val tracks: List<MusicTrack> = emptyList(),
    val albums: List<MusicAlbum> = emptyList(),
    val artists: List<MusicArtist> = emptyList(),
    val nextTrackCursor: String? = null,
)

enum class MusicCollection(val label: String) {
    Search("Buscar"),
    Saved("Curtidas"),
    Top("Seu top"),
    Recent("Recentes"),
    Queue("Fila"),
    Playlist("Playlist"),
}

data class TrackPage(val tracks: List<MusicTrack>, val nextCursor: String? = null)

data class WebPlayback(
    val track: MusicTrack?,
    val playing: Boolean,
    val progressMs: Long,
    val deviceName: String?,
    val observedAtMs: Long,
    val canSeek: Boolean = true,
    val canSkipNext: Boolean = true,
    val canSkipPrevious: Boolean = true,
    val deviceId: String? = null,
    val contextUri: String? = null,
    val shuffle: Boolean = false,
    val repeatMode: String = "off",
)

data class PlaybackState(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val track: MusicTrack? = null,
    val cover: Bitmap? = null,
    val paused: Boolean = true,
    val canSeek: Boolean = false,
    val canSkipNext: Boolean = false,
    val canSkipPrevious: Boolean = false,
    val anchor: PlaybackAnchor = PlaybackAnchor(),
    val error: String? = null,
    val sdkObservedAtMs: Long? = null,
    val savedInLibrary: Boolean? = null,
    val contextUri: String? = null,
    val contextTitle: String? = null,
)
