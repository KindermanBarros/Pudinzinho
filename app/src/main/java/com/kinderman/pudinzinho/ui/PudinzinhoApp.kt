package com.kinderman.pudinzinho.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import kotlinx.serialization.Serializable

@Serializable
enum class Screen : NavKey { Home, Search, Together, Memories, Books, Reader, Player, Settings, Playlist, TtsBenchmark }
private data class Tab(val screen: Screen, val label: String, val icon: ImageVector)
private val tabs = listOf(Tab(Screen.Home, "Início", Icons.Rounded.FavoriteBorder),
    Tab(Screen.Search, "Descobrir", Icons.Rounded.Search),
    Tab(Screen.Together, "Nós dois", Icons.Rounded.LibraryMusic),
    Tab(Screen.Memories, "Lembranças", Icons.Rounded.AutoAwesome),
    Tab(Screen.Books, "Leituras", Icons.Rounded.AutoStories))

@Composable
fun PudinzinhoApp(model: PudinzinhoViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    val playback by model.playback.collectAsStateWithLifecycle()
    val backStack = rememberNavBackStack(Screen.Home)
    val current = backStack.last() as Screen
    val context = LocalContext.current
    var pendingNotificationAction by remember { mutableStateOf<(() -> Unit)?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        pendingNotificationAction?.invoke()
        pendingNotificationAction = null
    }
    fun runWithNotificationPermission(action: () -> Unit) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            pendingNotificationAction = action
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            action()
        }
    }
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
        Surface(Modifier.fillMaxSize()) {
            BoxWithConstraints(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
                val wide = maxWidth >= 840.dp
                Row(Modifier.fillMaxSize()) {
                    if (wide) NavigationRail(containerColor = MaterialTheme.colorScheme.surface) {
                        Spacer(Modifier.height(20.dp))
                        Icon(Icons.Rounded.Favorite, null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(28.dp))
                        tabs.forEach { tab ->
                            NavigationRailItem(selected = current == tab.screen, onClick = {
                                backStack.clear(); backStack.add(tab.screen)
                            }, icon = { Icon(tab.icon, contentDescription = tab.label) }, label = { Text(tab.label) })
                        }
                    }
                    Scaffold(modifier = Modifier.weight(1f), containerColor = MaterialTheme.colorScheme.background,
                        topBar = {
                            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (current == Screen.Player || current == Screen.Settings || current == Screen.Playlist || current == Screen.TtsBenchmark || current == Screen.Reader) {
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
                                    MiniPlayer(playback, model::togglePlayback, playback.connected || state.canControlWebPlayback) { navigate(Screen.Player) }
                                }
                                if (!wide) NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                                    tabs.forEach { tab ->
                                        NavigationBarItem(selected = current == tab.screen, onClick = {
                                            backStack.clear(); backStack.add(tab.screen)
                                        }, icon = { Icon(tab.icon, contentDescription = tab.label) })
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
                                            Screen.Search -> SearchScreen(state, model::search, model::play, login, model::browse, model::moreTracks, model::retryTracks)
                                            Screen.Together -> TogetherScreen(state, { model.loadPlaylists(true) }, model::play, openLink, login) {
                                                model.openPlaylist(it); navigate(Screen.Playlist)
                                            }
                                            Screen.Playlist -> PlaylistTracksScreen(state, model::play, model::moreTracks, model::retryTracks)
                                            Screen.Memories -> MemoriesScreen { entry ->
                                                model.playFromPosition(entry)
                                            }
                                            Screen.Books -> {
                                                val preRender by model.ttsPreRender.collectAsStateWithLifecycle()
                                                val tts by model.ttsPlayback.collectAsStateWithLifecycle()
                                                LibraryBooksScreen(
                                                    books = state.books,
                                                    bookmarks = state.bookBookmarks,
                                                    preRenderState = preRender,
                                                    preRenderSummaries = state.bookPreRenderSummaries,
                                                    isBusyGenerating = tts.isSynthesizing || tts.isGenerating || preRender.isRunning || state.ttsBenchmarking,
                                                    loading = state.booksLoading,
                                                    error = state.booksError,
                                                    onImportUri = { uri -> model.importBookUri(uri) { navigate(Screen.Reader) } },
                                                    onOpenBook = { id -> model.openBook(id) { navigate(Screen.Reader) } },
                                                    onDeleteBook = model::deleteBook,
                                                    onPreRenderBook = { id -> runWithNotificationPermission { model.startBookPreRender(id) } },
                                                    onCancelPreRender = model::cancelBookPreRender,
                                                    onOpenTtsLab = {
                                                        model.refreshTtsPackages()
                                                        navigate(Screen.TtsBenchmark)
                                                    },
                                                )
                                            }
                                            Screen.Reader -> {
                                                val book = state.activeBook
                                                val tts by model.ttsPlayback.collectAsStateWithLifecycle()
                                                val preRender by model.ttsPreRender.collectAsStateWithLifecycle()
                                                if (book != null) {
                                                    val installed = model.ttsPackages.filter { it.id in state.ttsInstalledIds }
                                                    ReaderScreen(
                                                        book = book,
                                                        chapterIndex = state.readerChapterIndex,
                                                        style = state.readerStyle,
                                                        installedPackages = installed,
                                                        selectedPackageId = state.readerPackageId,
                                                        selectedVoiceId = state.readerVoiceId,
                                                        speed = state.readerSpeed,
                                                        isPlaying = tts.isPlaying && tts.activeBookId == book.summary.id,
                                                        isSynthesizing = tts.isSynthesizing && tts.activeBookId == book.summary.id,
                                                        isGenerating = tts.isGenerating && tts.activeBookId == book.summary.id,
                                                        synthesisProgress = if (tts.activeBookId == book.summary.id) tts.synthesisProgress else 0f,
                                                        generatedParagraphs = if (tts.activeBookId == book.summary.id) tts.generatedParagraphs else 0,
                                                        totalParagraphs = if (tts.activeBookId == book.summary.id) tts.totalParagraphs else 0,
                                                        synthesisEtaText = if (tts.activeBookId == book.summary.id) tts.synthesisEtaText else null,
                                                        activeSentenceGlobalIndex = if (tts.activeBookId == book.summary.id) tts.activeSentenceGlobalIndex else -1,
                                                        preRenderState = preRender,
                                                        preRenderSummary = state.bookPreRenderSummaries[book.summary.id],
                                                        onSelectChapter = model::selectBookChapter,
                                                        onUpdateStyle = model::updateReaderStyle,
                                                        onSelectPackage = model::setReaderTtsPackage,
                                                        onSelectVoice = model::setReaderTtsVoice,
                                                        onCycleSpeed = model::cycleReaderSpeed,
                                                        onTogglePlay = { runWithNotificationPermission { model.toggleBookNarration() } },
                                                        onPrevSentence = model::previousBookSentence,
                                                        onNextSentence = model::nextBookSentence,
                                                        onTapSentence = { sentIdx -> runWithNotificationPermission { model.narrateFromSentence(sentIdx) } },
                                                        onCancelGeneration = model::cancelBookGeneration,
                                                        onStartPreRender = { runWithNotificationPermission { model.startBookPreRender(book.summary.id) } },
                                                        onCancelPreRender = model::cancelBookPreRender,
                                                        onOpenTtsLab = {
                                                            model.refreshTtsPackages()
                                                            navigate(Screen.TtsBenchmark)
                                                        },
                                                    )
                                                }
                                            }
                                            Screen.Player -> {
                                                val position by model.position.collectAsStateWithLifecycle()
                                                PlayerScreen(state, playback, position, model::togglePlayback,
                                                    model::previous, model::next, model::seek, model::adjustOffset,
                                                    { model.loadLyrics(true) }, model::reconnect, model::seekToLyric)
                                            }
                                            Screen.Settings -> SettingsScreen(state, model.configured, login, model::logout, model::setDarkMode, openLink) {
                                                model.refreshTtsPackages()
                                                navigate(Screen.TtsBenchmark)
                                            }
                                            Screen.TtsBenchmark -> {
                                                val tts by model.ttsPlayback.collectAsStateWithLifecycle()
                                                val preRender by model.ttsPreRender.collectAsStateWithLifecycle()
                                                TtsBenchmarkScreen(
                                                    packages = model.ttsPackages,
                                                    installedIds = state.ttsInstalledIds,
                                                    downloadingId = state.ttsDownloadingId,
                                                    downloadProgress = state.ttsDownloadProgress,
                                                    downloadedBytes = state.ttsDownloadedBytes,
                                                    totalBytes = state.ttsTotalBytes,
                                                    downloadEta = state.ttsDownloadEta,
                                                    r2BaseUrl = state.ttsR2BaseUrl,
                                                    useGpu = state.ttsUseGpu,
                                                    benchmarking = state.ttsBenchmarking,
                                                    isGenerating = tts.isSynthesizing || tts.isGenerating || preRender.isRunning,
                                                    synthesisProgress = tts.synthesisProgress,
                                                    lastBenchmark = state.ttsLastBenchmark,
                                                    ttsError = state.ttsError,
                                                    onSaveR2Url = model::setTtsR2BaseUrl,
                                                    onToggleGpu = model::setTtsUseGpu,
                                                    onDownloadPackage = { id -> runWithNotificationPermission { model.downloadTtsPackage(id) } },
                                                    onCancelDownload = model::cancelTtsDownload,
                                                    onCancelGeneration = model::cancelBookGeneration,
                                                    onDeletePackage = model::deleteTtsPackage,
                                                    onSpeakSample = model::speakTtsSample,
                                                    onRunBenchmark = model::runTtsBenchmark,
                                                )
                                            }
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
        if (current == Screen.Books || current == Screen.Reader) {
            model.loadBooks()
            model.refreshTtsPackages()
        }
        if (current == Screen.Search && state.collection == com.kinderman.pudinzinho.data.MusicCollection.Playlist)
            model.browse(com.kinderman.pudinzinho.data.MusicCollection.Search)
    }
    LaunchedEffect(current, state.activeBook?.summary?.id, state.readerPackageId, state.ttsInstalledIds) {
        if (current == Screen.Reader) {
            model.warmUpReaderTts()
        }
    }
}
