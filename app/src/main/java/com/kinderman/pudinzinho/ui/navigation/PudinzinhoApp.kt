package com.kinderman.pudinzinho.ui.navigation

import android.app.Activity
import android.content.Intent
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.res.stringResource
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.ui.library.QueueActions
import com.kinderman.pudinzinho.ui.library.QueueEditor
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import com.kinderman.pudinzinho.data.spotify.MusicCollection
import com.kinderman.pudinzinho.PudinzinhoApplication
import com.kinderman.pudinzinho.ui.components.LocalAlbumArtworkRepository
import com.kinderman.pudinzinho.ui.components.MessageBanner
import com.kinderman.pudinzinho.ui.components.MiniPlayer
import com.kinderman.pudinzinho.ui.games.GamesActions
import com.kinderman.pudinzinho.ui.games.GamesScreen
import com.kinderman.pudinzinho.ui.home.HomeScreen
import com.kinderman.pudinzinho.ui.library.CollectionDetailScreen
import com.kinderman.pudinzinho.ui.library.PlaylistTracksScreen
import com.kinderman.pudinzinho.ui.library.SearchScreen
import com.kinderman.pudinzinho.ui.library.TogetherScreen
import com.kinderman.pudinzinho.ui.memories.MemoriesScreen
import com.kinderman.pudinzinho.ui.player.PlayerScreen
import com.kinderman.pudinzinho.ui.player.LyricsContributionDialog
import com.kinderman.pudinzinho.ui.settings.SettingsScreen
import com.kinderman.pudinzinho.ui.state.PudinzinhoViewModel
import com.kinderman.pudinzinho.ui.theme.ArtworkFrostBackground
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import com.kinderman.pudinzinho.ui.theme.rememberAlbumVisuals
import kotlinx.serialization.Serializable

@Serializable
enum class Screen : NavKey { Home, Search, WebLibrary, Together, Games, Memories, Player, Settings, Playlist, Album, Artist }

private data class Tab(val screen: Screen, val label: String, val icon: ImageVector)

private val tabs = listOf(
    Tab(Screen.Home, "Início", Icons.Rounded.FavoriteBorder),
    Tab(Screen.WebLibrary, "Nossa Trilha", Icons.Rounded.LibraryMusic),
    Tab(Screen.Search, "Busca", Icons.Rounded.Search),
    Tab(Screen.Games, "Nossos Jogos", Icons.Rounded.SportsEsports),
    Tab(Screen.Memories, "Lembranças", Icons.Rounded.AutoAwesome),
)

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun PudinzinhoApp(
    model: PudinzinhoViewModel,
    notificationAccessEnabled: Boolean = false,
    onNotificationAccessSettings: () -> Unit = {},
    dismissNotificationAccessPrompt: (() -> Unit)? = null,
) {
    val application = LocalContext.current.applicationContext as? PudinzinhoApplication
    CompositionLocalProvider(LocalAlbumArtworkRepository provides application?.container?.artwork) {
        PudinzinhoContent(
            model = model,
            notificationAccessEnabled = notificationAccessEnabled,
            onNotificationAccessSettings = onNotificationAccessSettings,
            dismissNotificationAccessPrompt = dismissNotificationAccessPrompt,
        )
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun PudinzinhoContent(
    model: PudinzinhoViewModel,
    notificationAccessEnabled: Boolean,
    onNotificationAccessSettings: () -> Unit,
    dismissNotificationAccessPrompt: (() -> Unit)?,
) {
    val state by model.state.collectAsStateWithLifecycle()
    val playback by model.playback.collectAsStateWithLifecycle()
    val backStack = rememberNavBackStack(Screen.Home)
    val current = backStack.last() as Screen
    val context = LocalContext.current

    LifecycleStartEffect(model) {
        model.start()
        onStopOrDispose { model.stop() }
    }
    LifecycleResumeEffect(model) {
        model.resume()
        onPauseOrDispose { }
    }

    val openLink: (String) -> Unit = { value ->
        val intent = Intent(Intent.ACTION_VIEW, value.toUri()).apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            model.reportError("Não foi possível abrir o navegador para continuar no Spotify.")
        }
    }
    val login = { model.authorizationUri()?.let { openLink(it.toString()) }; Unit }
    fun navigate(screen: Screen) {
        if (screen != current) backStack.add(screen)
    }
    fun selectTab(screen: Screen) {
        backStack.clear()
        if (screen != Screen.Home) backStack.add(Screen.Home)
        backStack.add(screen)
    }

    val libraryTracks: @Composable (Boolean) -> Unit = { globalSearch ->
        SearchScreen(
            state,
            model::search,
            { uri -> model.playLibraryTrack(uri); navigate(Screen.Player) },
            login,
            model::browse,
            model::moreTracks,
            model::retryTracks,
            model::showSharedLikes,
            model::addToQueue,
            model::playNextInQueue,
            embedded = true,
            globalSearch = globalSearch,
            searchDebounced = { q -> model.search(q, debounceMs = 350L) },
            filterChange = model::setLibraryFilter,
            sortChange = model::setLibrarySort,
            openAlbum = { album -> model.openAlbum(album); navigate(Screen.Album) },
            openArtist = { artist -> model.openArtist(artist); navigate(Screen.Artist) },
            shuffleCollection = { tracks, label ->
                model.playCollectionTracks(tracks, 0, label, shuffle = true)
                navigate(Screen.Player)
            },
            enqueueCollection = model::enqueueCollectionTracks,
            playMemoriesDiscovery = {
                model.playMemoriesDiscovery()
                navigate(Screen.Player)
            },
            clearRecentSearches = model::clearRecentSearches,
            openPlaylist = { pl -> model.openPlaylist(pl); navigate(Screen.Playlist) },
            onGoToAlbum = { track ->
                if (model.openAlbumForTrack(track)) navigate(Screen.Album)
            },
            onGoToArtist = { track ->
                if (model.openArtistForTrack(track)) navigate(Screen.Artist)
            },
            onOpenLyrics = { track ->
                model.playLibraryTrack(track.uri)
                navigate(Screen.Player)
            },
            onChooseMoment = { _ -> navigate(Screen.Games) },
        )
    }

    val visuals = rememberAlbumVisuals(playback, state.darkMode)
    PudinzinhoTheme(state.darkMode, palette = visuals.palette.takeIf { visuals.hasResolvedPalette }) {
        dismissNotificationAccessPrompt?.let { dismiss ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = dismiss,
                title = { Text(stringResource(R.string.notification_access_title)) },
                text = { Text(stringResource(R.string.notification_access_explanation)) },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        dismiss()
                        onNotificationAccessSettings()
                    }) { Text(stringResource(R.string.notification_access_open_settings)) }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = dismiss) {
                        Text(stringResource(R.string.notification_access_later))
                    }
                },
            )
        }
        if (state.queueVisible) ModalBottomSheet(onDismissRequest = model::closeQueue) {
            QueueEditor(state, playback.track, QueueActions(
                move = model::moveQueueEntry, remove = model::removeQueueEntries,
                undo = model::undoQueueEdit, clear = model::clearUpcomingQueue,
                shuffle = model::shuffleUpcomingQueue, restore = model::restoreQueueOrder,
                play = model::resumeQueue, retry = model::retryQueueSync,
                jump = model::jumpToQueueEntry,
                addCurrent = { playback.track?.let(model::addToQueue) },
                addNext = { playback.track?.let(model::playNextInQueue) },
                discard = model::discardQueueEdits,
                savePlaylist = model::saveQueueAsPlaylist,
            ), Modifier.fillMaxHeight(0.85f))
        }
        val albumCover = visuals.artwork.takeIf { visuals.artworkTrackUri == playback.track?.uri }
        val displayPlayback = playback.copy(cover = albumCover ?: playback.cover)
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onSurface) {
            key(state.darkMode) {
                if (current == Screen.Player) {
                    ArtworkFrostBackground(visuals.artwork, state.darkMode)
                }
            }
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                val wide = maxWidth >= 840.dp
                Row(Modifier.fillMaxSize()) {
                    if (wide) {
                        NavigationRail(containerColor = Color.Transparent) {
                            Spacer(Modifier.height(20.dp))
                            Icon(Icons.Rounded.Favorite, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.height(28.dp))
                            tabs.forEach { tab ->
                                NavigationRailItem(
                                    selected = current == tab.screen,
                                    onClick = { selectTab(tab.screen) },
                                    icon = { Icon(tab.icon, tab.label) },
                                    alwaysShowLabel = false,
                                    colors = NavigationRailItemDefaults.colors(
                                        indicatorColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .08f),
                                        selectedIconColor = MaterialTheme.colorScheme.primary,
                                        unselectedIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .78f),
                                    ),
                                )
                            }
                        }
                    }
                    Scaffold(
                        modifier = Modifier.weight(1f),
                        containerColor = Color.Transparent,
                        topBar = {
                            if (current != Screen.Player) {
                                Row(
                                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    if (current in setOf(Screen.Settings, Screen.Playlist, Screen.Album, Screen.Artist, Screen.Together)) {
                                        IconButton(onClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }) {
                                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar")
                                        }
                                    }
                                    Text(
                                        "pudinzinho",
                                        style = MaterialTheme.typography.headlineSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    IconButton(onClick = { navigate(Screen.Settings) }) {
                                        Icon(Icons.Rounded.Settings, "Configurações")
                                    }
                                }
                            }
                        },
                        bottomBar = {
                            Column {
                                if (playback.track != null && current != Screen.Player) {
                                    MiniPlayer(
                                        displayPlayback,
                                        model::togglePlayback,
                                        playback.connected || state.canControlWebPlayback,
                                        next = model::next,
                                        previous = model::previous,
                                        canSkipNext = if (playback.connected) playback.canSkipNext
                                            else state.canControlWebPlayback && state.canWebSkipNext,
                                        canSkipPrevious = if (playback.connected) playback.canSkipPrevious
                                            else state.canControlWebPlayback && state.canWebSkipPrevious,
                                        openQueue = model::openQueue,
                                    ) { navigate(Screen.Player) }
                                }
                                if (!wide) {
                                    NavigationBar(
                                        modifier = Modifier.height(56.dp).testTag("main-navigation"),
                                        containerColor = Color.Transparent,
                                        tonalElevation = 0.dp,
                                        windowInsets = WindowInsets(0, 0, 0, 0),
                                    ) {
                                        tabs.forEach { tab ->
                                            NavigationBarItem(
                                                selected = current == tab.screen,
                                                onClick = { selectTab(tab.screen) },
                                                icon = { Icon(tab.icon, tab.label) },
                                                alwaysShowLabel = false,
                                                colors = NavigationBarItemDefaults.colors(
                                                    indicatorColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .08f),
                                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                                    unselectedIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .78f),
                                                ),
                                            )
                                        }
                                    }
                                }
                            }
                        },
                    ) { padding ->
                        Column(Modifier.fillMaxSize().padding(padding)) {
                            if (state.busy) {
                                Text(
                                    "Concluindo conexão com o Spotify…",
                                    Modifier.padding(16.dp),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                            }
                            if (state.needsMusicAuthorization && state.partner != null) {
                                MessageBanner("Autorize o acesso às suas músicas e ao que está tocando.", "Autorizar", login)
                            }
                            state.error?.let { MessageBanner(it, "Fechar", model::clearError) }
                            NavDisplay(
                                backStack = backStack,
                                modifier = Modifier.weight(1f),
                                onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                                entryProvider = entryProvider {
                                    entry<Screen> { screen ->
                                        when (screen) {
                                            Screen.Home -> {
                                                val position by model.position.collectAsStateWithLifecycle()
                                                HomeScreen(
                                                state,
                                                login,
                                                { navigate(Screen.Memories) },
                                                { navigate(Screen.Search) },
                                                { navigate(Screen.Player) },
                                                refreshRecap = model::refreshSdkStatistics,
                                                refreshStatistics = model::requestStatisticsRefresh,
                                                playTrack = { uri -> model.play(uri); navigate(Screen.Player) },
                                                googleLogin = { model.signInGoogle(context) },
                                                googleLogout = { model.signOutGoogle(context) },
                                                spotifyLogout = model::logout,
                                                playback = displayPlayback,
                                                positionMs = position,
                                                connectSdk = model::reconnect,
                                                settings = { navigate(Screen.Settings) },
                                            )
                                            }
                                            Screen.Search -> libraryTracks(true)
                                            Screen.WebLibrary -> com.kinderman.pudinzinho.ui.library.SdkLibraryScreen(
                                                state, playback.connected,
                                                { uri -> model.play(uri); navigate(Screen.Player) },
                                                model::loadSdkContent, model::playSdkContent, model::reconnect,
                                                login,
                                                model::addToQueue, model::playNextInQueue,
                                                backContent = model::backSdkContent,
                                                browseWeb = model::browse,
                                                artwork = model::sdkContentArtwork,
                                                loadPlaylists = model::loadPlaylists,
                                                loadAlbums = model::loadSavedAlbums,
                                                loadArtists = model::loadFollowedArtists,
                                                openPlaylist = { pl -> model.openPlaylist(pl); navigate(Screen.Playlist) },
                                                openAlbum = { album -> model.openAlbum(album); navigate(Screen.Album) },
                                                openArtist = { artist -> model.openArtist(artist); navigate(Screen.Artist) },
                                                openLink = openLink,
                                                togglePin = model::togglePinned,
                                                toggleGridMode = model::setLibraryGridMode,
                                                playMemoriesDiscovery = {
                                                    model.playMemoriesDiscovery()
                                                    navigate(Screen.Player)
                                                },
                                                showSharedLikes = model::showSharedLikes,
                                                onDiscoveryFeedback = model::setDiscoveryFeedback,
                                                refreshStats = model::refreshSdkStatistics,
                                                webContent = { libraryTracks(false) },
                                            )
                                            Screen.Together -> TogetherScreen(
                                                state = state,
                                                refresh = { model.loadPlaylists(true) },
                                                play = model::play,
                                                openLink = openLink,
                                                login = login,
                                                browse = {
                                                    model.openPlaylist(it)
                                                    navigate(Screen.Playlist)
                                                },
                                                onTogglePin = model::togglePinned,
                                                onToggleGridMode = model::setLibraryGridMode,
                                            )
                                            Screen.Games -> GamesScreen(
                                                state = state,
                                                nowPlaying = displayPlayback.track,
                                                actions = GamesActions(
                                                    searchTracks = model::searchGamePicker,
                                                    submitTwoSides = model::submitTwoSidesMoment,
                                                    withdrawTwoSides = model::withdrawTwoSides,
                                                    archiveTwoSides = model::archiveTwoSides,
                                                    contributeCapsule = model::contributeSoundCapsule,
                                                    agreeCapsuleDate = model::agreeSoundCapsuleDate,
                                                    openCapsule = model::openSoundCapsule,
                                                    createGuessQuestion = model::createManualGuessQuestion,
                                                    answerGuess = model::answerGuessQuestion,
                                                    startShowMe = model::startShowMeSession,
                                                    answerShowMe = model::answerShowMePrompt,
                                                    voteSkipShowMe = model::voteSkipShowMePrompt,
                                                    syncGames = model::syncGames,
                                                    rollTwoSidesTrack = model::pickWeeklyTwoSidesTrack,
                                                    loadTwoSidesLyrics = model::loadTwoSidesLyrics,
                                                    generateGuessWeek = { model.generateWeeklyGuessChallenge(force = false) },
                                                    loadArtwork = model::gameTrackArtwork,
                                                    playAnnualCapsule = { annual ->
                                                        model.playAnnualCapsule(annual)
                                                        navigate(Screen.Player)
                                                    },
                                                ),
                                            )
                                            Screen.Playlist -> PlaylistTracksScreen(
                                                state,
                                                { uri -> model.playPlaylistTrack(uri); navigate(Screen.Player) },
                                                model::moreTracks,
                                                model::retryTracks,
                                                model::addToQueue,
                                                model::playNextInQueue,
                                                filterChange = model::setLibraryFilter,
                                                sortChange = model::setLibrarySort,
                                                playAll = { tracks, label, uri, shuffle ->
                                                    model.playCollectionTracks(tracks, 0, label, uri, shuffle)
                                                    navigate(Screen.Player)
                                                },
                                                enqueueAll = model::enqueueCollectionTracks,
                                                onTogglePin = state.selectedPlaylist?.id?.let { id -> { model.togglePinned(id) } },
                                                onGoToAlbum = { track -> if (model.openAlbumForTrack(track)) navigate(Screen.Album) },
                                                onGoToArtist = { track -> if (model.openArtistForTrack(track)) navigate(Screen.Artist) },
                                                onOpenLyrics = { track -> model.playPlaylistTrack(track.uri); navigate(Screen.Player) },
                                                onChooseMoment = { _ -> navigate(Screen.Games) },
                                            )
                                            Screen.Album -> {
                                                val album = state.selectedAlbum
                                                CollectionDetailScreen(
                                                    title = album?.name ?: stringResource(R.string.library_albums_section),
                                                    subtitle = album?.artist.orEmpty(),
                                                    imageUrl = album?.imageUrl,
                                                    contextUri = album?.uri,
                                                    tracks = state.detailTracks,
                                                    loading = state.detailLoading,
                                                    error = state.detailError,
                                                    filter = state.libraryFilter,
                                                    sort = state.librarySort,
                                                    onFilterChange = model::setLibraryFilter,
                                                    onSortChange = model::setLibrarySort,
                                                    onPlayTrack = { tracks, idx, label, uri, shuffle ->
                                                        model.playCollectionTracks(tracks, idx, label, uri, shuffle)
                                                        navigate(Screen.Player)
                                                    },
                                                    onEnqueueAll = model::enqueueCollectionTracks,
                                                    onAddQueue = model::addToQueue,
                                                    onPlayNext = model::playNextInQueue,
                                                    onRetry = { album?.let(model::openAlbum) },
                                                    pinned = album != null && album.id in state.pinnedIds,
                                                    onTogglePin = album?.id?.let { id -> { model.togglePinned(id) } },
                                                    onGoToArtist = { track -> if (model.openArtistForTrack(track)) navigate(Screen.Artist) },
                                                    onOpenLyrics = { track -> model.play(track.uri); navigate(Screen.Player) },
                                                    onChooseMoment = { _ -> navigate(Screen.Games) },
                                                )
                                            }
                                            Screen.Artist -> {
                                                val artist = state.selectedArtist
                                                CollectionDetailScreen(
                                                    title = artist?.name ?: stringResource(R.string.library_artists_section),
                                                    subtitle = stringResource(R.string.library_artist_top),
                                                    imageUrl = artist?.imageUrl,
                                                    contextUri = null,
                                                    tracks = state.detailTracks,
                                                    loading = state.detailLoading,
                                                    error = state.detailError,
                                                    filter = state.libraryFilter,
                                                    sort = state.librarySort,
                                                    onFilterChange = model::setLibraryFilter,
                                                    onSortChange = model::setLibrarySort,
                                                    onPlayTrack = { tracks, idx, label, uri, shuffle ->
                                                        model.playCollectionTracks(tracks, idx, label, uri, shuffle)
                                                        navigate(Screen.Player)
                                                    },
                                                    onEnqueueAll = model::enqueueCollectionTracks,
                                                    onAddQueue = model::addToQueue,
                                                    onPlayNext = model::playNextInQueue,
                                                    onRetry = { artist?.let(model::openArtist) },
                                                    onGoToAlbum = { track -> if (model.openAlbumForTrack(track)) navigate(Screen.Album) },
                                                    onOpenLyrics = { track -> model.play(track.uri); navigate(Screen.Player) },
                                                    onChooseMoment = { _ -> navigate(Screen.Games) },
                                                )
                                            }
                                            Screen.Memories -> MemoriesScreen { entry -> model.playFromPosition(entry) }
                                            Screen.Player -> {
                                                val position by model.position.collectAsStateWithLifecycle()
                                                val audioProfile by model.audioProfile.collectAsStateWithLifecycle()
                                                PlayerScreen(
                                                    state,
                                                    displayPlayback,
                                                    position,
                                                    model::togglePlayback,
                                                    model::previous,
                                                    model::next,
                                                    model::seek,
                                                    model::adjustOffset,
                                                    { model.loadLyrics(true) },
                                                    model::reconnect,
                                                    model::seekToLyric,
                                                    openSettings = { navigate(Screen.Settings) },
                                                    addLyrics = model::beginLyricsContribution,
                                                    audioProfile = audioProfile,
                                                    translateLyrics = model::translateLyrics,
                                                    openQueue = model::openQueue,
                                                )
                                                state.contribution?.let {
                                                    LyricsContributionDialog(it, model::editLyricsContribution,
                                                        model::reviewLyricsContribution, model::submitLyricsContribution,
                                                        model::closeLyricsContribution)
                                                }
                                            }
                                            Screen.Settings -> SettingsScreen(
                                                state,
                                                model.configured,
                                                login,
                                                model::logout,
                                                model::setDarkMode,
                                                openLink,
                                                model::clearSharedLikes,
                                                model::exportSharedLikes,
                                                model::importSharedLikes,
                                                googleLogin = { model.signInGoogle(context) },
                                                googleLogout = { model.signOutGoogle(context) },
                                                notificationAccessEnabled = notificationAccessEnabled,
                                                onNotificationAccessSettings = onNotificationAccessSettings,
                                            )
                                        }
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(current, state.partner) {
        if (current == Screen.Together) model.loadPlaylists()
        if (current == Screen.Games) model.syncGames()
        if (current == Screen.Search) model.openCatalogSearch()
    }
}
