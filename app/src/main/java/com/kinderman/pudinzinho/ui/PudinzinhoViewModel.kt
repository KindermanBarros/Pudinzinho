package com.kinderman.pudinzinho.ui

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kinderman.pudinzinho.AppContainer
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.Partner
import com.kinderman.pudinzinho.core.MemoryCardEntry
import com.kinderman.pudinzinho.data.HttpFailure
import com.kinderman.pudinzinho.data.MusicCollection
import com.kinderman.pudinzinho.data.MusicPlaylist
import com.kinderman.pudinzinho.data.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.IOException

data class AppUiState(
    val partner: Partner? = null,
    val restoring: Boolean = true,
    val busy: Boolean = false,
    val error: String? = null,
    val searchResults: List<MusicTrack> = emptyList(),
    val searching: Boolean = false,
    val collection: MusicCollection = MusicCollection.Search,
    val catalogQuery: String = "",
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
    val lyricsLoading: Boolean = false,
    val lyricsError: String? = null,
    val lyricOffsetMs: Long = 0,
    val darkMode: Boolean = true,
    val ttsInstalledIds: Set<String> = emptySet(),
    val ttsDownloadingId: String? = null,
    val ttsDownloadProgress: Float = 0f,
    val ttsDownloadedBytes: Long = 0L,
    val ttsTotalBytes: Long = 0L,
    val ttsDownloadEta: String? = null,
    val ttsR2BaseUrl: String = "",
    val ttsUseGpu: Boolean = false,
    val ttsBenchmarking: Boolean = false,
    val ttsLastBenchmark: com.kinderman.pudinzinho.data.tts.TtsBenchmarkResult? = null,
    val ttsError: String? = null,
    val books: List<com.kinderman.pudinzinho.data.BookSummary> = emptyList(),
    val bookBookmarks: Map<String, com.kinderman.pudinzinho.data.BookBookmark> = emptyMap(),
    val bookPreRenderSummaries: Map<String, com.kinderman.pudinzinho.data.tts.BookPreRenderSummary> = emptyMap(),
    val booksLoading: Boolean = false,
    val booksError: String? = null,
    val activeBook: com.kinderman.pudinzinho.data.StoredBook? = null,
    val readerChapterIndex: Int = 0,
    val readerStyle: ReaderStyleState = ReaderStyleState(),
    val readerPackageId: String = "kokoro-q8",
    val readerVoiceId: String = "pf_dora",
    val readerSpeed: Float = 1.0f,
)

class PudinzinhoViewModel(private val container: AppContainer) : ViewModel() {
    private val initialAuth = container.auth.syncState()
    private val mutableState = MutableStateFlow(
        AppUiState(
            partner = initialAuth.partner,
            restoring = initialAuth.hasToken && initialAuth.partner == null,
            needsMusicAuthorization = initialAuth.hasToken && container.auth.needsMusicAuthorization(),
            darkMode = container.preferences.getBoolean("dark", true),
        )
    )
    val state = mutableState.asStateFlow()
    val playback = container.player.state
    private val mutablePosition = MutableStateFlow(0L)
    val position = mutablePosition.asStateFlow()
    val configured get() = container.auth.configured
    private var foreground = false
    private var ticker: Job? = null
    private var playbackRefreshJob: Job? = null
    private var webPlaybackJob: Job? = null
    private var controlJob: Job? = null
    private var lastWebRefreshMs = -15_000L
    private var searchJob: Job? = null
    private var playlistsJob: Job? = null
    private var lyricsJob: Job? = null
    private var sessionJob: Job? = null
    private var loadedPlaylists = false

    init {
        viewModelScope.launch {
            container.auth.state.collect { authState ->
                if (!authState.hasToken) {
                    if (mutableState.value.partner != null) {
                        searchJob?.cancel(); lyricsJob?.cancel(); playlistsJob?.cancel(); webPlaybackJob?.cancel()
                        container.player.clear()
                        loadedPlaylists = false
                        mutableState.update { current ->
                            AppUiState(
                                restoring = false,
                                busy = current.busy,
                                error = current.error,
                                darkMode = current.darkMode,
                            )
                        }
                    }
                } else {
                    mutableState.update { current ->
                        current.copy(
                            partner = authState.partner ?: current.partner,
                            needsMusicAuthorization = container.auth.needsMusicAuthorization(),
                            canControlWebPlayback = authState.canControlPlayback && current.playbackDevice != null,
                        )
                    }
                }
            }
        }
        sessionJob = viewModelScope.launch {
            if (initialAuth.hasToken) {
                try {
                    identify()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: IOException) {
                    // Preserve cached partner session when opening the app offline; only surface error if unknown.
                    if (e is HttpFailure || mutableState.value.partner == null) {
                        mutableState.update { it.copy(error = e.message ?: "Não foi possível concluir. Tente novamente.") }
                    }
                } catch (e: Exception) {
                    mutableState.update { it.copy(error = e.message ?: "Não foi possível concluir. Tente novamente.") }
                }
            }
            mutableState.update { it.copy(restoring = false) }
        }
        viewModelScope.launch {
            playback.distinctUntilChangedBy { it.track?.uri }.collectLatest { state ->
                lyricsJob?.cancel()
                val offset = state.track?.let { container.preferences.getLong("offset:${it.uri}", 0) } ?: 0
                mutableState.update { it.copy(lyrics = null, lyricsError = null, lyricOffsetMs = offset, lyricsLoading = false) }
                if (state.track != null) loadLyrics()
            }
        }
    }

    fun authorizationUri(): Uri? = try { container.auth.authorizationUri() } catch (e: Exception) {
        mutableState.update { it.copy(error = e.message) }; null
    }

    fun reportError(message: String) {
        mutableState.update { it.copy(error = message) }
    }

    fun onCallback(uri: Uri) {
        sessionJob?.cancel()
        sessionJob = viewModelScope.launch {
            mutableState.update { it.copy(busy = true, error = null) }
            try {
                runAction { container.auth.complete(uri); identify() }
            } finally {
                mutableState.update { it.copy(busy = false, restoring = false) }
            }
        }
    }

    private suspend fun identify() {
        val partner = container.spotify.currentPartner()
        mutableState.update { it.copy(partner = partner, error = null,
            needsMusicAuthorization = container.auth.needsMusicAuthorization()) }
        if (foreground) {
            container.player.connect(showAuthView = false)
            refreshWebPlayback(force = true)
        }
    }

    fun start() {
        foreground = true
        val synced = container.auth.syncState()
        if (!synced.hasToken && state.value.partner != null) {
            logout()
        } else if (state.value.partner != null) {
            container.player.connect(showAuthView = false)
            refreshWebPlayback(force = true)
        }
        playbackRefreshJob?.cancel()
        playbackRefreshJob = viewModelScope.launch {
            while (true) {
                delay(5_000)
                if (state.value.partner != null) {
                    container.player.refresh()
                    refreshWebPlayback()
                }
            }
        }
        ticker?.cancel()
        ticker = viewModelScope.launch {
            while (true) {
                mutablePosition.value = playback.value.anchor.positionAt(SystemClock.elapsedRealtime())
                delay(100)
            }
        }
    }

    fun stop() {
        foreground = false
        ticker?.cancel()
        playbackRefreshJob?.cancel()
        webPlaybackJob?.cancel()
        container.player.disconnect()
    }
    fun resume() {
        if (state.value.partner != null) container.player.refresh(force = true)
        refreshWebPlayback(force = true)
        if (loadedPlaylists) loadPlaylists(force = true)
    }
    fun reconnect() { if (state.value.partner != null) container.player.connect(showAuthView = true) }

    fun togglePlayback() {
        if (playback.value.connected) {
            container.player.toggle()
        } else if (state.value.partner != null && container.auth.hasScope("user-modify-playback-state")) {
            val paused = playback.value.paused
            val deviceId = state.value.playbackDeviceId
            runWebControl {
                if (paused) container.spotify.resume(deviceId) else container.spotify.pause(deviceId)
            }
        }
    }

    fun next() {
        if (playback.value.connected) container.player.next()
        else if (state.value.canControlWebPlayback && state.value.canWebSkipNext) {
            val deviceId = state.value.playbackDeviceId
            runWebControl { container.spotify.next(deviceId) }
        }
    }

    fun previous() {
        if (playback.value.connected) container.player.previous()
        else if (state.value.canControlWebPlayback && state.value.canWebSkipPrevious) {
            val deviceId = state.value.playbackDeviceId
            runWebControl { container.spotify.previous(deviceId) }
        }
    }

    fun seek(position: Long) {
        if (playback.value.connected) container.player.seek(position)
        else if (state.value.canControlWebPlayback && state.value.canWebSeek) {
            val deviceId = state.value.playbackDeviceId
            container.player.previewWebSeek(position, playing = !playback.value.paused)
            runWebControl { container.spotify.seek(position, deviceId) }
        }
    }

    fun seekToLyric(position: Long) {
        if (playback.value.connected) {
            container.player.seek(position, resumeIfPaused = true)
        } else if (state.value.canControlWebPlayback && state.value.canWebSeek) {
            val wasPaused = playback.value.paused
            val deviceId = state.value.playbackDeviceId
            container.player.previewWebSeek(position, playing = true)
            runWebControl {
                container.spotify.seek(position, deviceId)
                if (wasPaused) container.spotify.resume(deviceId)
            }
        }
    }

    fun play(uri: String) {
        if (playback.value.connected) {
            container.player.play(uri)
        } else if (state.value.partner != null && container.auth.hasScope("user-modify-playback-state")) {
            val deviceId = state.value.playbackDeviceId
            controlJob?.cancel()
            controlJob = viewModelScope.launch {
                try {
                    container.spotify.play(uri, deviceId)
                    delay(450)
                    refreshWebPlayback(force = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    reconnect()
                    mutableState.update { it.copy(error = e.message ?: "Conecte a reprodução e toque novamente na música.") }
                }
            }
        } else {
            reconnect()
            mutableState.update {
                it.copy(
                    error = if (container.auth.needsMusicAuthorization())
                        "Autorize o acesso às suas músicas para iniciar a reprodução."
                    else "Conecte a reprodução e toque novamente na música."
                )
            }
        }
    }

    fun playFromPosition(entry: MemoryCardEntry): Boolean {
        if (state.value.partner == null) {
            reportError(container.resources.getString(R.string.memory_connect))
            return false
        }
        controlJob?.cancel()
        if (playback.value.connected) {
            container.player.playFromPosition(entry.trackUri, entry.startMs)
        } else if (container.auth.hasScope("user-modify-playback-state")) {
            container.player.previewMemory(entry)
            controlJob = viewModelScope.launch {
                runAction {
                    container.spotify.playFromPosition(entry.trackUri, entry.startMs,
                        state.value.playbackDeviceId)
                    delay(450)
                    refreshWebPlayback(force = true)
                }
            }
        } else {
            reportError(container.resources.getString(R.string.memory_authorize))
            return false
        }
        return true
    }

    private fun runWebControl(action: suspend () -> Unit) {
        controlJob?.cancel()
        controlJob = viewModelScope.launch {
            runAction {
                action()
                delay(400)
                refreshWebPlayback(force = true)
            }
        }
    }

    private fun refreshWebPlayback(force: Boolean = false) {
        if (!foreground || state.value.partner == null ||
            (!container.auth.hasScope("user-read-playback-state") && !container.auth.hasScope("user-read-currently-playing"))) return
        if (!force && webPlaybackJob?.isActive == true) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastWebRefreshMs < 15_000) return
        webPlaybackJob?.cancel()
        lastWebRefreshMs = now
        val revision = container.player.revision
        webPlaybackJob = viewModelScope.launch {
            try {
                val snapshot = container.spotify.playback()
                container.player.applyWebPlayback(snapshot, revision)
                val canModify = container.auth.hasScope("user-modify-playback-state")
                mutableState.update {
                    it.copy(
                        playbackDevice = snapshot?.deviceName,
                        playbackDeviceId = snapshot?.deviceId,
                        canControlWebPlayback = canModify && (snapshot?.deviceName != null || snapshot?.track != null),
                        canWebSeek = snapshot?.canSeek == true,
                        canWebSkipNext = snapshot?.canSkipNext == true,
                        canWebSkipPrevious = snapshot?.canSkipPrevious == true,
                        playbackApiError = null,
                    )
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                mutableState.update { it.copy(playbackApiError = e.message) }
            }
        }
    }

    fun search(query: String) {
        if (query.isBlank()) return
        loadCollection(MusicCollection.Search, query = query.trim())
    }

    fun browse(source: MusicCollection) {
        if (source == MusicCollection.Search) {
            searchJob?.cancel()
            mutableState.update { it.copy(collection = source, selectedPlaylist = null,
                searchResults = emptyList(), nextCursor = null, catalogError = null, searching = false) }
        } else loadCollection(source)
    }

    fun openPlaylist(playlist: MusicPlaylist) = loadCollection(MusicCollection.Playlist, playlist = playlist)
    fun moreTracks() {
        val current = state.value
        if (current.searching || current.nextCursor == null) return
        loadCollection(current.collection, current.catalogQuery, current.selectedPlaylist, current.nextCursor)
    }
    fun retryTracks() {
        val current = state.value
        loadCollection(current.collection, current.catalogQuery, current.selectedPlaylist)
    }

    private fun loadCollection(source: MusicCollection, query: String = "",
        playlist: MusicPlaylist? = null, cursor: String? = null) {
        searchJob?.cancel()
        mutableState.update { it.copy(collection = source, catalogQuery = query, selectedPlaylist = playlist,
            searchResults = if (cursor == null) emptyList() else it.searchResults,
            nextCursor = if (cursor == null) null else cursor, searching = true, catalogError = null) }
        searchJob = viewModelScope.launch {
            try {
                val page = container.spotify.tracks(source, cursor, query, playlist?.id)
                mutableState.update { it.copy(searchResults = if (cursor == null) page.tracks else it.searchResults + page.tracks,
                    nextCursor = page.nextCursor, searching = false) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                mutableState.update { it.copy(searching = false, catalogError = if (e is HttpFailure && e.status == 403)
                    "Não foi possível acessar estas músicas. Atualize o acesso ao Spotify nas configurações ou abra a playlist no Spotify."
                    else e.message) }
            }
        }
    }

    fun loadPlaylists(force: Boolean = false) {
        if (state.value.partner == null || state.value.loadingPlaylists || (loadedPlaylists && !force)) return
        playlistsJob = viewModelScope.launch {
            mutableState.update { it.copy(loadingPlaylists = true) }
            runAction {
                val playlists = container.spotify.playlists()
                mutableState.update { it.copy(playlists = playlists) }
                loadedPlaylists = true
            }
            mutableState.update { it.copy(loadingPlaylists = false) }
        }
    }

    fun loadLyrics(refresh: Boolean = false) {
        val track = playback.value.track ?: return
        lyricsJob?.cancel()
        lyricsJob = viewModelScope.launch {
            mutableState.update { it.copy(lyricsLoading = true, lyricsError = null) }
            try {
                val lyrics = container.lyrics.find(track, refresh)
                mutableState.update { it.copy(lyrics = lyrics, lyricsLoading = false) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                mutableState.update { it.copy(lyricsLoading = false, lyricsError = e.message ?: "Não foi possível buscar a letra.") }
            }
        }
    }

    fun adjustOffset(delta: Long) {
        val track = playback.value.track ?: return
        val offset = (state.value.lyricOffsetMs + delta).coerceIn(-10_000, 10_000)
        container.preferences.edit().putLong("offset:${track.uri}", offset).apply()
        mutableState.update { it.copy(lyricOffsetMs = offset) }
    }

    fun setDarkMode(dark: Boolean) {
        container.preferences.edit().putBoolean("dark", dark).apply()
        mutableState.update { it.copy(darkMode = dark) }
    }

    fun clearError() { mutableState.update { it.copy(error = null) } }
    fun logout() {
        sessionJob?.cancel(); searchJob?.cancel(); lyricsJob?.cancel(); playlistsJob?.cancel(); webPlaybackJob?.cancel(); controlJob?.cancel()
        container.player.clear()
        container.auth.logout()
        loadedPlaylists = false
        mutableState.value = AppUiState(restoring = false, darkMode = state.value.darkMode)
    }

    val ttsPackages get() = container.ttsModels.listPackages()
    val ttsPlayback = container.ttsController.state
    val ttsPreRender = container.ttsController.preRenderState

    fun loadBooks() {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            mutableState.update { it.copy(booksLoading = true, booksError = null) }
            val list = container.books.listBooks()
            val marks = list.mapNotNull { b -> container.books.getBookmark(b.id)?.let { b.id to it } }.toMap()
            val st = state.value
            val pkgId = if (st.readerPackageId in st.ttsInstalledIds) st.readerPackageId
            else st.ttsInstalledIds.firstOrNull()
            val summaries = if (pkgId != null) {
                list.mapNotNull { b ->
                    container.books.loadBook(b.id)?.let { loaded ->
                        b.id to container.ttsController.inspectBookPreRender(loaded, pkgId, st.readerVoiceId, st.readerSpeed)
                    }
                }.toMap()
            } else emptyMap()
            mutableState.update {
                it.copy(
                    books = list,
                    bookBookmarks = marks,
                    bookPreRenderSummaries = summaries,
                    booksLoading = false,
                )
            }
        }
    }

    fun startBookPreRender(bookId: String? = null) {
        val st = state.value
        val pkgId = if (st.readerPackageId in st.ttsInstalledIds) st.readerPackageId
        else st.ttsInstalledIds.firstOrNull() ?: return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val targetBook = when {
                bookId != null && st.activeBook?.summary?.id == bookId -> st.activeBook
                bookId != null -> container.books.loadBook(bookId)
                else -> st.activeBook
            } ?: return@launch
            container.ttsController.preRenderBook(
                scope = viewModelScope,
                book = targetBook,
                packageId = pkgId,
                voiceId = st.readerVoiceId,
                speed = st.readerSpeed,
                useGpu = st.ttsUseGpu,
            ) { summary ->
                mutableState.update {
                    it.copy(bookPreRenderSummaries = it.bookPreRenderSummaries + (summary.bookId to summary))
                }
            }
        }
    }

    fun cancelBookPreRender() {
        container.ttsController.cancelPreRender()
    }

    fun importBookUri(uri: Uri, onImported: () -> Unit = {}) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            mutableState.update { it.copy(booksLoading = true, booksError = null) }
            runCatching {
                val summary = container.books.importUri(container.applicationContext, uri)
                val loaded = container.books.loadBook(summary.id)
                val list = container.books.listBooks()
                val marks = list.mapNotNull { b -> container.books.getBookmark(b.id)?.let { b.id to it } }.toMap()
                Triple(loaded, list, marks)
            }.onSuccess { (loaded, list, marks) ->
                mutableState.update {
                    val autoVoice = if (loaded != null && it.readerPackageId.startsWith("kokoro")) {
                        if (loaded.summary.language.startsWith("en")) "af_heart" else "pf_dora"
                    } else it.readerVoiceId
                    it.copy(
                        books = list,
                        bookBookmarks = marks,
                        activeBook = loaded,
                        readerChapterIndex = 0,
                        readerVoiceId = autoVoice,
                        booksLoading = false,
                        booksError = null,
                    )
                }
                if (loaded != null) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onImported() }
                }
            }.onFailure { e ->
                mutableState.update {
                    it.copy(booksLoading = false, booksError = e.message ?: "Não foi possível importar o livro.")
                }
            }
        }
    }

    fun openBook(bookId: String, onOpened: () -> Unit) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val loaded = container.books.loadBook(bookId) ?: return@launch
            val mark = container.books.getBookmark(bookId)
            val chapterIdx = (mark?.chapterIndex ?: 0).coerceIn(0, (loaded.chapters.size - 1).coerceAtLeast(0))
            mutableState.update {
                val autoVoice = if (it.readerPackageId.startsWith("kokoro")) {
                    if (loaded.summary.language.startsWith("en")) "af_heart" else "pf_dora"
                } else it.readerVoiceId
                it.copy(
                    activeBook = loaded,
                    readerChapterIndex = chapterIdx,
                    readerVoiceId = autoVoice,
                    booksError = null,
                )
            }
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) { onOpened() }
        }
    }

    fun deleteBook(bookId: String) {
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            container.books.deleteBook(bookId)
            if (state.value.activeBook?.summary?.id == bookId) {
                mutableState.update { it.copy(activeBook = null) }
            }
            loadBooks()
        }
    }

    fun selectBookChapter(chapterIndex: Int) {
        if (container.ttsController.isBusyGenerating() || state.value.ttsBenchmarking) return
        val book = state.value.activeBook ?: return
        val clamped = chapterIndex.coerceIn(0, (book.chapters.size - 1).coerceAtLeast(0))
        val mark = com.kinderman.pudinzinho.data.BookBookmark(book.summary.id, chapterIndex = clamped)
        mutableState.update {
            it.copy(
                readerChapterIndex = clamped,
                bookBookmarks = it.bookBookmarks + (book.summary.id to mark),
            )
        }
        container.books.saveBookmark(mark)
    }

    fun updateReaderStyle(style: ReaderStyleState) {
        mutableState.update { it.copy(readerStyle = style) }
    }

    fun setReaderTtsPackage(packageId: String) {
        if (container.ttsController.isBusyGenerating() || state.value.ttsBenchmarking) return
        val defaultVoice = if (packageId.startsWith("orpheus")) "kinderman" else "pf_dora"
        mutableState.update { it.copy(readerPackageId = packageId, readerVoiceId = defaultVoice) }
    }

    fun setReaderTtsVoice(voiceId: String) {
        if (container.ttsController.isBusyGenerating() || state.value.ttsBenchmarking) return
        mutableState.update { it.copy(readerVoiceId = voiceId) }
    }

    fun cycleReaderSpeed() {
        if (container.ttsController.isBusyGenerating() || state.value.ttsBenchmarking) return
        val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f)
        val cur = state.value.readerSpeed
        val idx = speeds.indexOfFirst { kotlin.math.abs(it - cur) < 0.05f }
        val next = speeds[(idx + 1) % speeds.size]
        mutableState.update { it.copy(readerSpeed = next) }
    }

    fun narrateFromSentence(sentenceGlobalIndex: Int? = null) {
        if (container.ttsController.isBusyGenerating() || state.value.ttsBenchmarking) return
        val st = state.value
        val book = st.activeBook ?: return
        val pkgId = if (st.readerPackageId in st.ttsInstalledIds) st.readerPackageId
        else st.ttsInstalledIds.firstOrNull() ?: return
        container.ttsController.narrateBook(
            scope = viewModelScope,
            book = book,
            chapterIndex = st.readerChapterIndex,
            startGlobalSentenceIndex = sentenceGlobalIndex,
            packageId = pkgId,
            voiceId = st.readerVoiceId,
            speed = st.readerSpeed,
            useGpu = st.ttsUseGpu,
        ) { bookId, chIdx, sentIdx ->
            val mark = com.kinderman.pudinzinho.data.BookBookmark(
                bookId = bookId,
                chapterIndex = chIdx,
                sentenceIndex = sentIdx,
            )
            container.books.saveBookmark(mark)
            mutableState.update {
                it.copy(
                    readerChapterIndex = chIdx,
                    bookBookmarks = it.bookBookmarks + (bookId to mark),
                )
            }
        }
    }

    fun warmUpReaderTts() {
        val st = state.value
        val book = st.activeBook ?: return
        val pkgId = if (st.readerPackageId in st.ttsInstalledIds) st.readerPackageId
        else st.ttsInstalledIds.firstOrNull() ?: return
        container.ttsController.warmUp(
            scope = viewModelScope,
            packageId = pkgId,
            voiceId = st.readerVoiceId,
            language = book.summary.language.ifBlank { "pt-br" },
            useGpu = st.ttsUseGpu,
        )
    }

    fun toggleBookNarration() {
        val tts = ttsPlayback.value
        val st = state.value
        val book = st.activeBook ?: return
        if (tts.activeBookId == book.summary.id && (tts.isPlaying || tts.isSynthesizing)) {
            container.ttsController.togglePlayPause()
        } else {
            val mark = st.bookBookmarks[book.summary.id]
            val startSentence = mark?.takeIf { it.chapterIndex == st.readerChapterIndex }?.sentenceIndex
            narrateFromSentence(startSentence)
        }
    }

    fun nextBookSentence() {
        if (container.ttsController.isBusyGenerating()) return
        container.ttsController.nextSentence()
    }

    fun previousBookSentence() {
        if (container.ttsController.isBusyGenerating()) return
        container.ttsController.previousSentence()
    }

    fun cancelBookGeneration() = container.ttsController.cancelGeneration()

    fun refreshTtsPackages() {
        val installed = container.ttsModels.listPackages()
            .filter { container.ttsModels.isInstalled(it.id) }
            .map { it.id }
            .toSet()
        mutableState.update {
            it.copy(
                ttsInstalledIds = installed,
                ttsR2BaseUrl = container.ttsModels.r2BaseUrl,
            )
        }
    }

    fun setTtsR2BaseUrl(url: String) {
        val clean = url.trim()
        container.preferences.edit().putString("tts_r2_base_url", clean).apply()
        container.ttsModels.r2BaseUrl = clean
        mutableState.update { it.copy(ttsR2BaseUrl = clean) }
    }

    fun setTtsUseGpu(enabled: Boolean) {
        if (container.ttsController.isBusyGenerating() || state.value.ttsBenchmarking) return
        mutableState.update { it.copy(ttsUseGpu = enabled) }
    }

    private var ttsDownloadJob: Job? = null

    fun downloadTtsPackage(packageId: String) {
        if (state.value.ttsDownloadingId != null) return
        val pkg = ttsPackages.firstOrNull { it.id == packageId }
        val pkgTotal = pkg?.totalSizeBytes ?: 0L
        val pkgTitle = pkg?.title ?: packageId
        val appCtx = container.applicationContext
        ttsDownloadJob = viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val etaTracker = com.kinderman.pudinzinho.core.EtaTracker().apply {
                reset(0L, SystemClock.elapsedRealtime())
            }
            container.ttsModels.updateDownloadState(
                com.kinderman.pudinzinho.data.tts.TtsModelManager.DownloadUiState(
                    packageId = packageId,
                    title = pkgTitle,
                    progress = 0f,
                    downloadedBytes = 0L,
                    totalBytes = pkgTotal,
                    etaText = null,
                ),
            )
            com.kinderman.pudinzinho.data.tts.TtsBackgroundTaskService.startDownload(appCtx, pkgTitle)
            mutableState.update {
                it.copy(
                    ttsDownloadingId = packageId,
                    ttsDownloadProgress = 0f,
                    ttsDownloadedBytes = 0L,
                    ttsTotalBytes = pkgTotal,
                    ttsDownloadEta = null,
                    ttsError = null,
                )
            }
            var lastEmitMs = 0L
            try {
                val result = container.ttsModels.installBlocking(
                    packageId = packageId,
                    isCancelled = { coroutineContext[Job]?.isActive != true },
                ) { done, total ->
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastEmitMs >= 120L || done >= total) {
                        lastEmitMs = now
                        val eta = etaTracker.update(done, total, now)
                        container.ttsModels.updateDownloadState(
                            com.kinderman.pudinzinho.data.tts.TtsModelManager.DownloadUiState(
                                packageId = packageId,
                                title = pkgTitle,
                                progress = eta.fraction,
                                downloadedBytes = done,
                                totalBytes = total,
                                etaText = eta.formattedEta,
                            ),
                        )
                        mutableState.update {
                            it.copy(
                                ttsDownloadProgress = eta.fraction,
                                ttsDownloadedBytes = done,
                                ttsTotalBytes = total,
                                ttsDownloadEta = eta.formattedEta,
                            )
                        }
                        com.kinderman.pudinzinho.data.tts.ProgressNotificationHelper.notifyModelDownload(
                            context = appCtx,
                            title = pkgTitle,
                            downloadedBytes = done,
                            totalBytes = total,
                            etaText = eta.formattedEta,
                        )
                    }
                }
                val err = result.exceptionOrNull()?.message
                container.ttsModels.updateDownloadState(com.kinderman.pudinzinho.data.tts.TtsModelManager.DownloadUiState())
                mutableState.update {
                    it.copy(
                        ttsDownloadingId = null,
                        ttsDownloadProgress = 0f,
                        ttsDownloadedBytes = 0L,
                        ttsTotalBytes = 0L,
                        ttsDownloadEta = null,
                        ttsError = err,
                    )
                }
                com.kinderman.pudinzinho.data.tts.ProgressNotificationHelper.notifyModelDownloadFinished(
                    context = appCtx,
                    title = pkgTitle,
                    success = result.isSuccess,
                    error = err,
                )
                com.kinderman.pudinzinho.data.tts.TtsBackgroundTaskService.stop(appCtx)
                refreshTtsPackages()
            } catch (c: CancellationException) {
                container.ttsModels.updateDownloadState(com.kinderman.pudinzinho.data.tts.TtsModelManager.DownloadUiState())
                mutableState.update {
                    it.copy(
                        ttsDownloadingId = null,
                        ttsDownloadProgress = 0f,
                        ttsDownloadedBytes = 0L,
                        ttsTotalBytes = 0L,
                        ttsDownloadEta = null,
                    )
                }
                com.kinderman.pudinzinho.data.tts.ProgressNotificationHelper.cancelNotification(
                    appCtx,
                    com.kinderman.pudinzinho.data.tts.ProgressNotificationHelper.NOTIFICATION_ID_MODEL_DOWNLOAD,
                )
                com.kinderman.pudinzinho.data.tts.TtsBackgroundTaskService.stop(appCtx)
                throw c
            }
        }
    }

    fun cancelTtsDownload() {
        container.ttsModels.requestCancelActiveDownload()
        ttsDownloadJob?.cancel()
        ttsDownloadJob = null
        mutableState.update {
            it.copy(
                ttsDownloadingId = null,
                ttsDownloadProgress = 0f,
                ttsDownloadedBytes = 0L,
                ttsTotalBytes = 0L,
                ttsDownloadEta = null,
            )
        }
        com.kinderman.pudinzinho.data.tts.ProgressNotificationHelper.cancelNotification(
            container.applicationContext,
            com.kinderman.pudinzinho.data.tts.ProgressNotificationHelper.NOTIFICATION_ID_MODEL_DOWNLOAD,
        )
        com.kinderman.pudinzinho.data.tts.TtsBackgroundTaskService.stop(container.applicationContext)
    }

    fun deleteTtsPackage(packageId: String) {
        if (container.ttsController.isBusyGenerating() || state.value.ttsBenchmarking) return
        container.ttsModels.deletePackage(packageId)
        refreshTtsPackages()
    }

    fun speakTtsSample(packageId: String, voiceId: String, language: String) {
        if (container.ttsController.isBusyGenerating() || state.value.ttsBenchmarking) return
        val sample = if (language.startsWith("pt")) {
            "Não há distância que apague o que sentimos em cada lembrança nossa."
        } else {
            "There is no distance that can fade what we feel in every memory."
        }
        container.ttsController.speakSample(
            scope = viewModelScope,
            text = sample,
            packageId = packageId,
            voiceId = voiceId,
            language = language,
            speed = 1.0f,
            useGpu = state.value.ttsUseGpu,
        )
    }

    fun runTtsBenchmark(packageId: String, voiceId: String, language: String) {
        if (state.value.ttsBenchmarking || container.ttsController.isBusyGenerating()) return
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.Default) {
            mutableState.update { it.copy(ttsBenchmarking = true, ttsError = null) }
            val res = container.ttsBenchmark.runBenchmark(packageId, voiceId, language, state.value.ttsUseGpu)
            mutableState.update {
                it.copy(
                    ttsBenchmarking = false,
                    ttsLastBenchmark = res.getOrNull() ?: it.ttsLastBenchmark,
                    ttsError = res.exceptionOrNull()?.message,
                )
            }
        }
    }

    private suspend fun runAction(block: suspend () -> Unit) {
        try { block() } catch (e: CancellationException) { throw e }
        catch (e: Exception) { mutableState.update { it.copy(error = e.message ?: "Não foi possível concluir. Tente novamente.") } }
    }

    override fun onCleared() { container.player.disconnect() }
}
