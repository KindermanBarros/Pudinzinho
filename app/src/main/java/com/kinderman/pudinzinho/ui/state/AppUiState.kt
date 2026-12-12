package com.kinderman.pudinzinho.ui.state

import com.kinderman.pudinzinho.core.LibrarySort
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.Partner
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.data.spotify.MusicAlbum
import com.kinderman.pudinzinho.data.spotify.MusicArtist
import com.kinderman.pudinzinho.data.spotify.MusicCollection
import com.kinderman.pudinzinho.data.spotify.MusicPlaylist
import com.kinderman.pudinzinho.data.spotify.MusicTrack

data class AppUiState(
    val partner: Partner? = null,
    val googleEmail: String? = null,
    val googleBusy: Boolean = false,
    val googleError: String? = null,
    val restoring: Boolean = true,
    val busy: Boolean = false,
    val error: String? = null,
    val searchResults: List<MusicTrack> = emptyList(),
    val searching: Boolean = false,
    val collection: MusicCollection = MusicCollection.Saved,
    val sharedLikes: Boolean = false,
    val transferringLikes: Boolean = false,
    val queueSession: com.kinderman.pudinzinho.core.PlaybackSession =
        com.kinderman.pudinzinho.core.PlaybackSession(),
    val queueTracks: Map<String, MusicTrack> = emptyMap(),
    val queueReady: Boolean = false,
    val queueVisible: Boolean = false,
    val queuePartiallyObserved: Boolean = false,
    val catalogQuery: String = "",
    val libraryFilter: String = "",
    val librarySort: LibrarySort = LibrarySort.ORIGINAL,
    val searchAlbums: List<MusicAlbum> = emptyList(),
    val searchArtists: List<MusicArtist> = emptyList(),
    val selectedAlbum: MusicAlbum? = null,
    val selectedArtist: MusicArtist? = null,
    val detailTracks: List<MusicTrack> = emptyList(),
    val detailLoading: Boolean = false,
    val detailError: String? = null,
    val nextCursor: String? = null,
    val catalogError: String? = null,
    val selectedPlaylist: MusicPlaylist? = null,
    val needsMusicAuthorization: Boolean = false,
    val playbackDevice: String? = null,
    val playbackDeviceId: String? = null,
    val canControlWebPlayback: Boolean = false,
    val canWebSeek: Boolean = false,
    val canWebSkipNext: Boolean = false,
    val canWebSkipPrevious: Boolean = false,
    val playbackApiError: String? = null,
    val playlists: List<MusicPlaylist> = emptyList(),
    val loadingPlaylists: Boolean = false,
    val lyrics: LyricsDocument? = null,
    val lyricsTrackUri: String? = null,
    val lyricsLoading: Boolean = false,
    val lyricsError: String? = null,
    val translatedLyrics: LyricsDocument? = null,
    val lyricsTranslating: Boolean = false,
    val lyricsTranslationError: String? = null,
    val lyricOffsetMs: Long = 0,
    val contribution: LyricsContributionState? = null,
    val weeklyRecaps: Map<String, WeeklyRecap> = emptyMap(),
    val recapSyncTimes: Map<String, Long> = emptyMap(),
    val lastPlayedByPartner: Map<String, com.kinderman.pudinzinho.core.LastPlayedTrack> = emptyMap(),
    val recapLoading: Boolean = false,
    val recapError: String? = null,
    val likesSyncLoading: Boolean = false,
    val likesSyncError: String? = null,
    val likesCloudSynced: Boolean = false,
    val darkMode: Boolean = true,
    val sdkListening: com.kinderman.pudinzinho.data.spotify.SdkListeningState =
        com.kinderman.pudinzinho.data.spotify.SdkListeningState(),
    val sdkContent: List<com.spotify.protocol.types.ListItem> = emptyList(),
    val sdkContentLoading: Boolean = false,
    val sdkContentError: Boolean = false,
    val sdkContentTitle: String? = null,
    val sdkContentParent: com.spotify.protocol.types.ListItem? = null,
    val sdkContentOffset: Int = 0,
    val sdkContentMore: Boolean = false,
    val sdkContentCanGoBack: Boolean = false,
    val insights: com.kinderman.pudinzinho.data.spotify.ListeningInsightsState =
        com.kinderman.pudinzinho.data.spotify.ListeningInsightsState(),
    val games: com.kinderman.pudinzinho.data.games.GamesState =
        com.kinderman.pudinzinho.data.games.GamesState(),
    val gamePickerResults: List<MusicTrack> = emptyList(),
    val gamePickerLoading: Boolean = false,
)
