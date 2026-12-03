package com.kinderman.pudinzinho.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable

@Serializable
enum class Screen : NavKey { Home, Search, Together, Memories, Player, Settings, Playlist }
private data class Tab(val screen: Screen, val label: String, val icon: ImageVector)
private val tabs = listOf(Tab(Screen.Home, "Início", Icons.Rounded.FavoriteBorder),
    Tab(Screen.Search, "Descobrir", Icons.Rounded.Search),
    Tab(Screen.Together, "Nós duas", Icons.Rounded.LibraryMusic),
    Tab(Screen.Memories, "Lembranças", Icons.Rounded.AutoAwesome))

@Composable
fun PudinzinhoApp(model: PudinzinhoViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val playback by model.playback.collectAsStateWithLifecycle()
    val backStack = rememberNavBackStack(Screen.Home)
    val current = backStack.last() as Screen
    val context = LocalContext.current
    val openLink: (String) -> Unit = { value ->
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(value)).apply {
            if (context !is android.app.Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }.onFailure {
            model.reportError("Não foi possível abrir o navegador para continuar no Spotify.")
        }
    }
    val login = { model.authorizationUri()?.let { openLink(it.toString()) }; Unit }
    fun navigate(screen: Screen) { if (screen != current) backStack.add(screen) }
    PudinzinhoTheme(state.darkMode) {
        val visuals = rememberAlbumVisuals(playback, state.darkMode)
        val displayPlayback = playback.copy(cover = visuals.artwork ?: playback.cover)
        Surface(Modifier.fillMaxSize(), color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onSurface) {
            key(state.darkMode) { AlbumAmbientBackground(visuals.palette) }
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                val wide = maxWidth >= 840.dp
                Row(Modifier.fillMaxSize()) {
                    if (wide) NavigationRail(containerColor = Color.Transparent) {
                        Spacer(Modifier.height(20.dp))
                        Icon(Icons.Rounded.Favorite, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(28.dp))
                        tabs.forEach { tab ->
                            NavigationRailItem(selected = current == tab.screen, onClick = {
                                backStack.clear(); backStack.add(tab.screen)
                            }, icon = { Icon(tab.icon, tab.label) }, alwaysShowLabel = false,
                                colors = NavigationRailItemDefaults.colors(
                                    indicatorColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .08f),
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .78f)))
                        }
                    }
                    Scaffold(modifier = Modifier.weight(1f), containerColor = Color.Transparent,
                        topBar = {
                            if (current != Screen.Player) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (current == Screen.Player || current == Screen.Settings || current == Screen.Playlist) {
                                    IconButton(onClick = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) }) {
                                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Voltar")
                                    }
                                }
                                Text("pudinzinho", style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                                IconButton(onClick = { navigate(Screen.Settings) }) { Icon(Icons.Rounded.Settings, "Configurações") }
                            }
                        },
                        bottomBar = {
                            Column {
                                if (playback.track != null && current != Screen.Player) {
                                    MiniPlayer(displayPlayback, model::togglePlayback, playback.connected || state.canControlWebPlayback,
                                        tint = Color(visuals.palette.glow)) { navigate(Screen.Player) }
                                }
                                if (!wide) NavigationBar(modifier = Modifier.height(56.dp).testTag("main-navigation"), containerColor = Color.Transparent,
                                    tonalElevation = 0.dp, windowInsets = WindowInsets(0, 0, 0, 0)) {
                                    tabs.forEach { tab ->
                                        NavigationBarItem(selected = current == tab.screen, onClick = {
                                            backStack.clear(); backStack.add(tab.screen)
                                        }, icon = { Icon(tab.icon, tab.label) }, alwaysShowLabel = false,
                                            colors = NavigationBarItemDefaults.colors(
                                                indicatorColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .08f),
                                                selectedIconColor = MaterialTheme.colorScheme.primary,
                                                unselectedIconColor = MaterialTheme.colorScheme.onSurface.copy(alpha = .78f)))
                                    }
                                }
                            }
                        }
                    ) { padding ->
                        Column(Modifier.fillMaxSize().padding(padding)) {
                            if (state.busy) Text("Concluindo conexão com o Spotify…", Modifier.padding(16.dp),
                                style = MaterialTheme.typography.bodyMedium)
                            if (state.needsMusicAuthorization && state.partner != null)
                                MessageBanner("Autorize o acesso às suas músicas e ao que está tocando.", "Autorizar", login)
                            state.error?.let { MessageBanner(it, "Fechar", model::clearError) }
                            NavDisplay(backStack = backStack, modifier = Modifier.weight(1f),
                                onBack = { if (backStack.size > 1) backStack.removeAt(backStack.lastIndex) },
                                entryProvider = entryProvider {
                                    entry<Screen> { screen ->
                                        when (screen) {
                                            Screen.Home -> HomeScreen(state, login, { navigate(Screen.Memories) }, { navigate(Screen.Search) }, { navigate(Screen.Player) })
                                            Screen.Search -> SearchScreen(state, model::search, { uri -> model.play(uri); navigate(Screen.Player) }, login,
                                                model::browse, model::moreTracks, model::retryTracks, model::showSharedLikes,
                                                model::addToQueue, model::addToSequence, model::moveSequence, model::removeSequence,
                                                model::copyNativeQueue, model::playSequence)
                                            Screen.Together -> TogetherScreen(state, { model.loadPlaylists(true) }, model::play, openLink, login) {
                                                model.openPlaylist(it); navigate(Screen.Playlist)
                                            }
                                            Screen.Playlist -> PlaylistTracksScreen(state, { uri -> model.play(uri); navigate(Screen.Player) }, model::moreTracks, model::retryTracks, model::addToQueue, model::addToSequence)
                                            Screen.Memories -> MemoriesScreen { entry ->
                                                model.playFromPosition(entry)
                                            }
                                            Screen.Player -> {
                                                val position by model.position.collectAsStateWithLifecycle()
                                                PlayerScreen(state, displayPlayback, position, model::togglePlayback,
                                                    model::previous, model::next, model::seek, model::adjustOffset,
                                                    { model.loadLyrics(true) }, model::reconnect, model::seekToLyric,
                                                    openSettings = { navigate(Screen.Settings) })
                                            }
                                            Screen.Settings -> SettingsScreen(state, model.configured, login, model::logout, model::setDarkMode, openLink, model::clearSharedLikes, model::exportSharedLikes, model::importSharedLikes)
                                        }
                                    }
                                })
                        }
                    }
                }
            }
        }
    }
    LaunchedEffect(current, state.partner) {
        if (current == Screen.Together) model.loadPlaylists()
        if (current == Screen.Search && state.partner != null && (state.collection == com.kinderman.pudinzinho.data.MusicCollection.Playlist || (state.collection == com.kinderman.pudinzinho.data.MusicCollection.Saved && state.searchResults.isEmpty() && !state.searching && !state.sharedLikes)))
            model.browse(com.kinderman.pudinzinho.data.MusicCollection.Saved)
    }
}
