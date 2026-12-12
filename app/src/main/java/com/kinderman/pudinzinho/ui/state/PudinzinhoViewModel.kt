package com.kinderman.pudinzinho.ui.state

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.credentials.CredentialManager
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import com.kinderman.pudinzinho.AppContainer
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.core.LyricsContribution
import com.kinderman.pudinzinho.core.WeeklyRecap
import com.kinderman.pudinzinho.core.MemoryCardEntry
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.spotify.MusicCollection
import com.kinderman.pudinzinho.data.spotify.MusicPlaylist
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.data.spotify.PlaybackCommandRouter
import com.kinderman.pudinzinho.data.spotify.SharedLikesStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID
import com.kinderman.pudinzinho.core.PlaybackSession
import com.kinderman.pudinzinho.core.QueueEntry
import com.kinderman.pudinzinho.data.spotify.SavedQueue
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class PudinzinhoViewModel(private val container: AppContainer) : ViewModel() {
    private val initialAuth = container.auth.syncState()
    private val mutableState = MutableStateFlow(
        AppUiState(
            partner = initialAuth.partner,
            googleEmail = container.googleAuth.session.value?.email,
            restoring = initialAuth.hasToken && initialAuth.partner == null,
            needsMusicAuthorization = initialAuth.hasToken && container.auth.needsMusicAuthorization(),
            darkMode = container.preferences.darkMode,
        )
    )
    val state = mutableState.asStateFlow()
    val playback = container.player.state
    val audioProfile = container.audioOutput.profile
    private val mutablePosition = MutableStateFlow(0L)
    val position = mutablePosition.asStateFlow()
    val configured get() = container.auth.configured

    private var foreground = false
    private var ticker: Job? = null
    private var playbackRefreshJob: Job? = null
    private var webPlaybackJob: Job? = null
    private var controlJob: Job? = null
    private var playbackControlFailure: String? = null
    private val commandRouter = PlaybackCommandRouter(
        sdkConnected = { container.player.isReady },
        connectSdk = { container.player.ensureConnected() },
    )
    private var lastWebRefreshMs = -15_000L
    private var webRetryAtMs = 0L
    private var searchJob: Job? = null
    private val collectionCache = android.util.LruCache<String,
        Pair<Long, com.kinderman.pudinzinho.data.spotify.TrackPage>>(32)
    private var playlistsJob: Job? = null
    private var detailJob: Job? = null
    private var gamePickerJob: Job? = null
    private var lyricsJob: Job? = null
    private var translateJob: Job? = null
    private var sessionJob: Job? = null
    private var loadedPlaylists = false
    private var cachedSavedTracks: Pair<String, List<MusicTrack>>? = null
    private var queueJob: Job? = null
    private var queueOwner = "local"
    private val queueInitialization = Mutex()
    private var queueObserved = false
    private var queueDebounceJob: Job? = null
    private var queueApplyJob: Job? = null
    private var queueAttached = false
    private var queueRemote: com.kinderman.pudinzinho.data.spotify.WebPlayback? = null
    private var lastQueueAnchor: com.kinderman.pudinzinho.core.PlaybackAnchor? = null
    private var lastObservedQueueTrackUri: String? = null
    private val queueWrites = Channel<Pair<String, SavedQueue>>(Channel.UNLIMITED)
    private var likesTransferJob: Job? = null
    private var contributionJob: Job? = null
    private var recapJob: Job? = null
    private var recapRefreshJob: Job? = null
    private var googleJob: Job? = null
    private var likesSyncJob: Job? = null
    private var sdkRefreshJob: Job? = null
    private var sdkSyncJob: Job? = null
    private var sdkContentJob: Job? = null
    private var sdkContentAt = 0L
    private data class SdkContentPage(
        val items: List<com.spotify.protocol.types.ListItem>,
        val parent: com.spotify.protocol.types.ListItem?,
        val offset: Int,
        val more: Boolean,
    )
    private val sdkContentBackStack = ArrayDeque<SdkContentPage>()

    init {
        viewModelScope.launch {
            for ((owner, value) in queueWrites) {
                try {
                    val saved = withContext(Dispatchers.IO) { container.queueSessions.save(owner, value) }
                    if (!saved && owner == queueOwner) reportError(
                        container.resources.getString(R.string.queue_save_failed))
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    if (owner == queueOwner) reportError(
                        container.resources.getString(R.string.queue_save_failed))
                }
            }
        }
        viewModelScope.launch {
            combine(container.auth.state, container.googleAuth.session) { auth, google ->
                auth.partner?.spotifyId ?: google?.partner?.spotifyId ?: "local"
            }.distinctUntilChanged().collectLatest { owner ->
                queueDebounceJob?.cancel()
                queueApplyJob?.cancel()
                queueAttached = false
                queueObserved = false
                queueOwner = owner
                mutableState.update { it.copy(queueReady = false,
                    queueSession = PlaybackSession(), queueTracks = emptyMap()) }
                try {
                    val saved = withContext(Dispatchers.IO) { container.queueSessions.read(owner) }
                    val session = saved?.session ?: PlaybackSession()
                    val tracks = saved?.tracks.orEmpty()
                    mutableState.update { it.copy(queueReady = true, queueSession = session,
                        queueTracks = tracks) }
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    reportError(container.resources.getString(R.string.queue_restore_failed))
                }
            }
        }
        viewModelScope.launch {
            val loadedGames = withContext(Dispatchers.IO) { container.gamesStore.read() }
            mutableState.update { it.copy(games = loadedGames) }
        }
        viewModelScope.launch {
            container.sdkListening.state.collect { stats -> mutableState.update { it.copy(sdkListening = stats) } }
        }
        viewModelScope.launch {
            container.player.observations.collect { container.sdkListening.observe(it) }
        }
        viewModelScope.launch {
            container.googleAuth.session.collect { session ->
                mutableState.update { it.copy(googleEmail = session?.email) }
                container.sdkListening.refresh()
                if (foreground) refreshSdkStatistics()
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.memories.load() }
        }
        viewModelScope.launch {
            playback.collect {
                if (container.player.isReady) clearPlaybackControlFailure()
                observeQueuePlayback(it)
            }
        }
        viewModelScope.launch {
            container.auth.state.collect { authState ->
                queueObserved = false
                if (!authState.hasToken) {
                    if (mutableState.value.partner != null) {
                        cancelAllWork()
                        loadedPlaylists = false
                        mutableState.update { current ->
                            AppUiState(
                                googleEmail = current.googleEmail,
                                googleBusy = current.googleBusy,
                                googleError = current.googleError,
                                restoring = false,
                                busy = current.busy,
                                error = current.error,
                                darkMode = current.darkMode,
                            ).retainSdk(current)
                        }
                        loadLyrics()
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
                        mutableState.update { it.copy(error = e.userMessage(container.resources) ?: "Não foi possível concluir. Tente novamente.") }
                    }
                } catch (e: Exception) {
                    mutableState.update { it.copy(error = e.userMessage(container.resources) ?: "Não foi possível concluir. Tente novamente.") }
                }
            }
            mutableState.update { it.copy(restoring = false) }
        }
        viewModelScope.launch {
            playback.distinctUntilChangedBy { it.track?.uri }.collectLatest { state ->
                lyricsJob?.cancel()
                translateJob?.cancel()
                val offset = state.track?.let { container.preferences.lyricOffsetMs(it.uri) } ?: 0
                mutableState.update {
                    it.copy(
                        lyrics = null,
                        lyricsTrackUri = null,
                        lyricsError = null,
                        translatedLyrics = null,
                        lyricsTranslating = false,
                        lyricsTranslationError = null,
                        lyricOffsetMs = offset,
                        lyricsLoading = false,
                    )
                }
                if (state.track != null) {
                    loadLyrics()
                }
            }
        }
    }

    private var lastRecapRefreshAtMs = 0L

    private fun cancelAllWork() {
        likesSyncJob?.cancel()
        recapJob?.cancel()
        recapRefreshJob?.cancel()
        contributionJob?.cancel()
        searchJob?.cancel()
        lyricsJob?.cancel()
        playlistsJob?.cancel()
        webPlaybackJob?.cancel()
        queueJob?.cancel()
        likesTransferJob?.cancel()
        controlJob?.cancel()
    }

    private var retryProfileVerification = false

    fun authorizationUri(): Uri? = try {
        val session = container.auth.syncState()
        if (session.hasToken && "user-read-private" in session.scopes &&
            (session.partner == null || retryProfileVerification) &&
            !container.auth.needsMusicAuthorization()
        ) {
            if (sessionJob?.isActive != true) completeSession(null)
            null
        } else container.auth.authorizationUri()
    } catch (e: Exception) {
        mutableState.update { it.copy(error = e.userMessage(container.resources)) }
        null
    }

    fun reportError(message: String) {
        mutableState.update { it.copy(error = message) }
    }

    fun onCallback(uri: Uri) = completeSession(uri)

    private fun completeSession(uri: Uri?) {
        sessionJob?.cancel()
        sessionJob = viewModelScope.launch {
            mutableState.update { it.copy(busy = true, error = null) }
            try {
                runAction {
                    if (uri != null) container.auth.complete(uri)
                    identify()
                }
            } finally {
                mutableState.update { it.copy(busy = false, restoring = false) }
            }
        }
    }

    private suspend fun identify() {
        val previous = state.value.partner
        val partner = try {
            container.spotify.currentPartner()
        } catch (error: HttpFailure) {
            if (error.status == 429) retryProfileVerification = true
            throw error
        }
        retryProfileVerification = false
        if (previous != null && previous != partner) {
            cancelAllWork()
            container.player.clear()
            loadedPlaylists = false
            mutableState.update { AppUiState(partner = partner, restoring = it.restoring,
                busy = it.busy, darkMode = it.darkMode, googleEmail = it.googleEmail,
                googleBusy = it.googleBusy, googleError = it.googleError).retainSdk(it) }
        }
        mutableState.update {
            it.copy(
                partner = partner,
                error = null,
                needsMusicAuthorization = container.auth.needsMusicAuthorization(),
            )
        }
        if (foreground) {
            container.player.acquire(this)
            refreshWebPlayback(force = true)
            startRecapRefresh()
        }
    }

    fun start() {
        foreground = true
        container.audioOutput.start()
        startRecapRefresh()
        sdkRefreshJob?.cancel()
        sdkRefreshJob = viewModelScope.launch {
            while (foreground) { refreshSdkStatistics(); delay(30_000) }
        }
        val synced = container.auth.syncState()
        if (synced.hasToken && state.value.partner != null) {
            refreshWebPlayback(force = true)
        }
        container.player.acquire(this)
        playbackRefreshJob?.cancel()
        playbackRefreshJob = viewModelScope.launch {
            while (true) {
                delay(5_000)
                container.player.refresh()
                refreshWebPlayback()
            }
        }
        ticker?.cancel()
        ticker = viewModelScope.launch {
            while (true) {
                mutablePosition.value = playback.value.anchor.positionAt(SystemClock.elapsedRealtime())
                delay(250)
            }
        }
    }

    fun stop() {
        checkpointQueue()
        queueDebounceJob?.cancel()
        sdkRefreshJob?.cancel()
        sdkSyncJob?.cancel()
        likesSyncJob?.cancel()
        container.audioOutput.stop()
        recapRefreshJob?.cancel()
        recapJob?.cancel()
        foreground = false
        ticker?.cancel()
        playbackRefreshJob?.cancel()
        webPlaybackJob?.cancel()
        controlJob?.cancel()
        queueJob?.cancel()
        container.player.release(this)
    }

    fun resume() {
        container.player.refresh(force = true)
        refreshWebPlayback(force = true)
        if (loadedPlaylists) loadPlaylists(force = true)
    }

    fun reconnect() {
        container.player.connect(showAuthView = true)
    }

    fun togglePlayback() {
        val pause = !playback.value.paused
        runPlaybackControl(
            sdk = { container.player.setPaused(pause) },
            web = { deviceId ->
                if (pause) container.spotify.pause(deviceId) else container.spotify.resume(deviceId)
            },
            fallback = {
                container.player.dispatchMediaKey(
                    if (pause) android.view.KeyEvent.KEYCODE_MEDIA_PAUSE else android.view.KeyEvent.KEYCODE_MEDIA_PLAY
                )
            },
        )
    }

    fun next() = runPlaybackControl(
        sdk = { container.player.next() },
        web = { container.spotify.next(it) },
        fallback = { container.player.dispatchMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_NEXT) },
    )

    fun previous() = runPlaybackControl(
        sdk = { container.player.previous() },
        web = { container.spotify.previous(it) },
        fallback = { container.player.dispatchMediaKey(android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS) },
    )

    fun seek(position: Long) = runPlaybackControl(
        sdk = { container.player.seek(position) },
        web = { deviceId ->
            container.spotify.seek(position, deviceId)
            container.player.previewWebSeek(position, playing = !playback.value.paused)
        },
        fallback = { container.player.seekViaAndroid(position) },
    )

    fun seekToLyric(position: Long) = runPlaybackControl(
        sdk = { container.player.seek(position, resumeIfPaused = true) },
        web = { deviceId ->
            val wasPaused = playback.value.paused
            container.spotify.seek(position, deviceId)
            if (wasPaused) container.spotify.resume(deviceId)
            container.player.previewWebSeek(position, playing = true)
        },
        fallback = { container.player.seekViaAndroid(position) },
    )

    fun play(uri: String) {
        queueDebounceJob?.cancel()
        queueAttached = false
        queueObserved = false
        lastObservedQueueTrackUri = null
        runPlaybackControl(
            sdk = { container.player.play(uri) },
            web = { container.spotify.play(uri, it) },
            fallback = { container.player.openUri(uri) },
        )
        scheduleQueueRefresh(delayMs = 800L)
    }

    fun playLibraryTrack(uri: String) {
        val snapshot = state.value
        val displayed = com.kinderman.pudinzinho.core.LibraryFilter.apply(
            snapshot.searchResults,
            snapshot.libraryFilter,
            snapshot.librarySort,
            { it.title },
            { it.artist },
            { it.album },
            { it.durationMs },
        )
        val index = displayed.indexOfFirst { it.uri == uri }
        if (index < 0) {
            play(uri)
            return
        }
        val source = if (snapshot.sharedLikes) "Nossas curtidas" else snapshot.collection.label
        playCollectionTracks(displayed, startIndex = index, source = source)
    }

    fun playPlaylistTrack(uri: String) {
        val snapshot = state.value
        val playlist = snapshot.selectedPlaylist ?: return
        val displayed = com.kinderman.pudinzinho.core.LibraryFilter.apply(
            snapshot.searchResults,
            snapshot.libraryFilter,
            snapshot.librarySort,
            { it.title },
            { it.artist },
            { it.album },
            { it.durationMs },
        )
        val index = displayed.indexOfFirst { it.uri == uri }
        if (index < 0) return
        val unmodified = snapshot.libraryFilter.isBlank() &&
            snapshot.librarySort == com.kinderman.pudinzinho.core.LibrarySort.ORIGINAL
        playCollectionTracks(
            displayed,
            startIndex = index,
            source = playlist.name,
            contextUri = if (unmodified) playlist.uri else null,
        )
    }

    fun playFromPosition(entry: MemoryCardEntry): Boolean {
        queueDebounceJob?.cancel()
        queueAttached = false
        queueObserved = false
        lastObservedQueueTrackUri = null
        runPlaybackControl(
            sdk = { container.player.playFromPosition(entry.trackUri, entry.startMs) },
            web = { deviceId ->
                container.spotify.playFromPosition(entry.trackUri, entry.startMs, deviceId)
                container.player.previewMemory(entry)
            },
            fallback = { container.player.openUri(entry.trackUri) },
        )
        scheduleQueueRefresh(delayMs = 800L)
        return true
    }

    private fun scheduleQueueRefresh(delayMs: Long) {
        queueJob?.cancel()
        queueJob = viewModelScope.launch {
            state.first { it.queueReady }
            delay(delayMs)
            observeInitialQueue(force = !state.value.queueSession.hasPendingChanges)
        }
    }

    private fun seedQueueFromList(
        tracks: List<MusicTrack>,
        currentIndex: Int,
        source: String,
        contextUri: String?,
    ) {
        if (!state.value.queueReady || tracks.isEmpty() || currentIndex !in tracks.indices) return
        queueDebounceJob?.cancel()
        val entries = tracks.take(PlaybackSession.MAX_ENTRIES).map {
            QueueEntry(UUID.randomUUID().toString(), it.uri, source)
        }
        val currentEntry = entries.getOrNull(currentIndex) ?: return
        queueAttached = true
        queueObserved = true
        lastObservedQueueTrackUri = currentEntry.uri
        mutableState.update { it.copy(queuePartiallyObserved = false) }
        updateQueue(
            PlaybackSession(
                entries = entries,
                currentId = currentEntry.id,
                confirmedRevision = 0,
                positionMs = 0,
                paused = false,
                source = source,
                contextUri = contextUri,
            ),
            tracks.associateBy { it.uri },
            schedule = false,
        )
    }

    private fun clearPlaybackControlFailure() {
        val previous = playbackControlFailure ?: return
        playbackControlFailure = null
        mutableState.update { if (it.error == previous) it.copy(error = null) else it }
    }

    private fun runPlaybackControl(
        preferWeb: Boolean = false,
        sdk: () -> Unit,
        web: suspend (String?) -> Unit,
        fallback: (() -> Boolean)? = null,
    ) {
        controlJob?.cancel()
        val deviceId = state.value.playbackDeviceId
        controlJob = viewModelScope.launch {
            try {
                val handled = commandRouter.execute(
                    canUseWeb = container.auth.hasScope("user-modify-playback-state"),
                    sdk = sdk,
                    web = { web(deviceId) },
                    preferWeb = preferWeb,
                    fallback = fallback,
                )
                if (!handled) {
                    error(
                        container.resources.getString(
                            if (container.auth.needsMusicAuthorization()) R.string.memory_authorize
                            else R.string.spotify_reconnect_playback
                        )
                    )
                }
                clearPlaybackControlFailure()
                delay(400)
                if (container.player.isConnected) container.player.refresh(force = true)
                if (!container.player.isReady) refreshWebPlayback(force = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                reportPlaybackControlFailure(error)
            }
        }
    }

    private fun reportPlaybackControlFailure(error: Exception) {
        val message = error.userMessage(container.resources) ?: container.resources.getString(R.string.spotify_control_failed)
        playbackControlFailure = message
        mutableState.update { it.copy(error = message) }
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
            (!container.auth.hasScope("user-read-playback-state") && !container.auth.hasScope("user-read-currently-playing"))
        ) return
        if (!force && webPlaybackJob?.isActive == true) return
        val now = SystemClock.elapsedRealtime()
        if (now < webRetryAtMs) return
        val interval = if (playback.value.connected) 15_000 else 5_000
        if (!force && now - lastWebRefreshMs < interval) return
        webPlaybackJob?.cancel()
        lastWebRefreshMs = now
        val revision = container.player.revision
        webPlaybackJob = viewModelScope.launch {
            try {
                val snapshot = container.spotify.playback(force = force)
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
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (e is HttpFailure && e.status == 429) {
                    webRetryAtMs = SystemClock.elapsedRealtime() +
                        (e.retryAfter?.toLongOrNull() ?: 30L).coerceIn(1L, 86_400L) * 1000L
                }
                mutableState.update { it.copy(playbackApiError = e.userMessage(container.resources)) }
            }
        }
    }

    fun showSharedLikes(shared: Boolean, forceRefresh: Boolean = false) {
        if (!shared) {
            mutableState.update { it.copy(sharedLikes = false) }
            loadCollection(MusicCollection.Saved)
            return
        }
        val partner = state.value.partner ?: return
        val cached = cachedSavedTracks?.takeIf { !forceRefresh && it.first == partner.spotifyId }?.second
        val localMine = container.sharedLikes.read(partner.spotifyId)
        if (cached != null && localMine != null) {
            val other = Couple.other(partner.spotifyId)?.let { container.sharedLikes.read(it.spotifyId) }
            mutableState.update {
                it.copy(
                    collection = MusicCollection.Saved,
                    sharedLikes = true,
                    searching = false,
                    searchResults = if (other == null) emptyList() else cached.filter { track -> track.uri in other },
                    nextCursor = null,
                    catalogError = if (other == null) container.resources.getString(R.string.likes_awaiting_cloud) else null,
                    selectedPlaylist = null,
                )
            }
            return
        }
        searchJob?.cancel()
        mutableState.update {
            it.copy(
                collection = MusicCollection.Saved,
                sharedLikes = true,
                searching = true,
                searchResults = emptyList(),
                nextCursor = null,
                catalogError = null,
                selectedPlaylist = null,
            )
        }
        searchJob = viewModelScope.launch {
            try {
                val mine = container.spotify.allSavedTracks()
                if (state.value.partner != partner) return@launch
                cachedSavedTracks = partner.spotifyId to mine
                container.sharedLikes.save(partner.spotifyId, mine.map { it.uri })
                val cloudError = try {
                    if (container.googleAuth.session.value?.partner == partner) {
                        container.sharedLikesCloud.sync(partner.spotifyId)
                    }
                    null
                } catch (error: CancellationException) { throw error }
                catch (_: Exception) { container.resources.getString(R.string.likes_cloud_failed) }
                val other = Couple.other(partner.spotifyId)?.let { container.sharedLikes.read(it.spotifyId) }
                mutableState.update {
                    it.copy(
                        searching = false,
                        searchResults = if (other == null) emptyList() else mine.filter { track -> track.uri in other },
                        catalogError = if (other == null) {
                            container.resources.getString(R.string.likes_awaiting_cloud)
                        } else {
                            cloudError
                        },
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update {
                    it.copy(searching = false, catalogError = e.userMessage(container.resources) ?: "Não foi possível atualizar as curtidas.")
                }
            }
        }
    }

    fun clearSharedLikes() {
        likesTransferJob?.cancel()
        container.sharedLikes.clear()
        if (state.value.sharedLikes) showSharedLikes(false)
    }

    fun exportSharedLikes(onReady: (String) -> Unit) {
        val partner = state.value.partner ?: return
        if (likesTransferJob?.isActive == true) return
        likesTransferJob = viewModelScope.launch {
            mutableState.update { it.copy(transferringLikes = true) }
            try {
                val tracks = container.spotify.allSavedTracks().map { it.uri }
                if (state.value.partner != partner) return@launch
                val payload = SharedLikesStore.encode(partner.spotifyId, tracks)
                container.sharedLikes.save(partner.spotifyId, tracks)
                onReady(payload)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportError(e.userMessage(container.resources) ?: "Não foi possível exportar as curtidas.")
            } finally {
                mutableState.update { it.copy(transferringLikes = false) }
            }
        }
    }

    fun importSharedLikes(payload: String) {
        val partner = state.value.partner ?: return
        val other = Couple.other(partner.spotifyId) ?: return
        if (likesTransferJob?.isActive == true) return
        likesTransferJob = viewModelScope.launch {
            mutableState.update { it.copy(transferringLikes = true) }
            try {
                val uris = withContext(Dispatchers.Default) {
                    SharedLikesStore.decode(payload, other.spotifyId)
                }
                if (state.value.partner != partner) return@launch
                container.sharedLikes.save(other.spotifyId, uris)
                if (state.value.sharedLikes) showSharedLikes(true)
                reportError("Curtidas da outra conta importadas. Abra Nossas para conferir.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportError(e.userMessage(container.resources) ?: "Arquivo de curtidas inválido.")
            } finally {
                mutableState.update { it.copy(transferringLikes = false) }
            }
        }
    }

    fun addToQueue(track: MusicTrack) {
        enqueueTrack(track, playNext = false)
    }

    fun playNextInQueue(track: MusicTrack) {
        enqueueTrack(track, playNext = true)
    }

    private fun enqueueTrack(track: MusicTrack, playNext: Boolean) {
        val owner = queueOwner
        viewModelScope.launch {
            state.first { it.queueReady }
            if (owner != queueOwner) return@launch
            observeInitialQueue()
            if (owner != queueOwner) return@launch
            val currentSession = state.value.queueSession
            val useFastAppend = !playNext && queueAttached && !currentSession.hasPendingChanges &&
                queueApplyJob?.isActive != true && container.auth.hasScope("user-modify-playback-state")
            if (useFastAppend) {
                fastAppendQueue(owner, track)
            } else {
                appendQueue(track, playNext)
            }
        }
    }

    private suspend fun fastAppendQueue(owner: String, track: MusicTrack) {
        val session = state.value.queueSession
        if (session.entries.size >= PlaybackSession.MAX_ENTRIES) {
            reportError(container.resources.getString(R.string.queue_limit, PlaybackSession.MAX_ENTRIES))
            return
        }
        val entry = QueueEntry(UUID.randomUUID().toString(), track.uri, state.value.collection.label)
        val appended = session.append(entry, playNext = false).beginApply()
        updateQueue(appended, state.value.queueTracks + (track.uri to track), schedule = false)
        try {
            commandRouter.serialized {
                container.spotify.addToQueue(track.uri, state.value.playbackDeviceId)
            }
            if (owner == queueOwner) {
                updateQueue(state.value.queueSession.acknowledge(appended.revision), schedule = false)
            }
        } catch (error: CancellationException) {
            if (owner == queueOwner) {
                updateQueue(
                    state.value.queueSession.failApply(
                        appended.revision,
                        container.resources.getString(R.string.queue_unconfirmed),
                    ),
                    schedule = false,
                )
            }
            throw error
        } catch (error: Exception) {
            if (owner == queueOwner) {
                updateQueue(
                    state.value.queueSession.failApply(
                        appended.revision,
                        error.userMessage(container.resources)
                            ?: error.message ?: container.resources.getString(R.string.queue_unconfirmed),
                    ),
                    schedule = false,
                )
            }
        }
    }

    fun openQueue() {
        mutableState.update { it.copy(queueVisible = true) }
        queueJob?.cancel()
        queueJob = viewModelScope.launch {
            state.first { it.queueReady }
            observeInitialQueue(force = !state.value.queueSession.hasPendingChanges)
        }
    }

    fun closeQueue() {
        mutableState.update { it.copy(queueVisible = false) }
    }

    /** ponytail: without Web access, retain the partial SDK observation in the same queue. */
    private suspend fun observeInitialQueue(force: Boolean = false) = queueInitialization.withLock {
        if ((!force && queueObserved) || !state.value.queueReady) return@withLock
        queueObserved = true
        val owner = queueOwner
        var observed: com.kinderman.pudinzinho.data.spotify.WebPlayback? = null
        var upcoming = emptyList<MusicTrack>()
        var contextTracks: List<MusicTrack>? = null
        var contextSource: String? = null
        try {
            if (container.auth.hasScope("user-read-playback-state")) {
                observed = container.spotify.playback(force = true)
                upcoming = container.spotify.tracks(MusicCollection.Queue).tracks
                val contextUri = observed?.contextUri
                if (contextUri != null && !observed.shuffle) {
                    val resolved = runCatching { container.spotify.contextTracks(contextUri) }.getOrNull()
                    if (resolved != null) {
                        contextSource = resolved.first
                            ?: state.value.playlists.firstOrNull { it.uri == contextUri }?.name
                        contextTracks = resolved.second
                    }
                }
            }
        } catch (error: CancellationException) {
            queueObserved = false
            throw error
        } catch (error: Exception) {
        }
        if (owner != queueOwner) return@withLock
        val current = observed?.track ?: playback.value.track
        val materialized = materializeObservedUpcoming(current, upcoming, contextTracks)
        val effectiveUpcoming = materialized.first
        val contextMaterialized = materialized.second
        val sourceLabel = contextSource
            ?: observed?.contextUri?.let { uri ->
                state.value.playlists.firstOrNull { it.uri == uri }?.name
            }
            ?: "Spotify"
        mutableState.update {
            it.copy(
                queuePartiallyObserved = observed == null ||
                    (!contextMaterialized && (observed.contextUri != null || upcoming.size >= 20)),
            )
        }
        val saved = state.value.queueSession
        if (saved.entries.isNotEmpty() && !(force && !saved.hasPendingChanges)) {
            queueRemote = observed
            if (saved.current?.uri == current?.uri && current != null) {
                queueAttached = true
                updateQueue(saved.checkpoint(observed?.progressMs
                    ?: playback.value.anchor.positionAt(SystemClock.elapsedRealtime()),
                    observed?.let { !it.playing } ?: playback.value.paused), schedule = false)
            } else if (saved.currentId != null && current != null) {
                if (saved.hasPendingChanges) {
                    queueAttached = false
                    updateQueue(saved.externalChange(), schedule = false)
                } else {
                    adoptObservedQueue(current, effectiveUpcoming, observed, sourceLabel)
                }
            } else if (saved.currentId == null && current != null) {
                if (saved.entries.size + effectiveUpcoming.size >= PlaybackSession.MAX_ENTRIES) return@withLock
                val playing = QueueEntry(UUID.randomUUID().toString(), current.uri, sourceLabel)
                val observedEntries = effectiveUpcoming.map { (track, priority) ->
                    QueueEntry(UUID.randomUUID().toString(), track.uri, sourceLabel, priority)
                }
                val base = PlaybackSession(
                    entries = listOf(playing) + observedEntries,
                    currentId = playing.id,
                    positionMs = observed?.progressMs
                        ?: playback.value.anchor.positionAt(SystemClock.elapsedRealtime()),
                    paused = observed?.let { !it.playing } ?: playback.value.paused,
                    source = sourceLabel,
                    contextUri = observed?.contextUri,
                )
                val merged = saved.entries.fold(base) { session, entry ->
                    session.append(entry, playNext = entry.priority)
                }
                queueAttached = true
                updateQueue(
                    merged,
                    effectiveUpcoming.associate { it.first.uri to it.first } + state.value.queueTracks +
                        (current.uri to current),
                    schedule = false,
                )
            }
            return@withLock
        }
        adoptObservedQueue(current, effectiveUpcoming, observed, sourceLabel)
        if (current == null && effectiveUpcoming.isEmpty()) queueObserved = false
    }

    private fun materializeObservedUpcoming(
        current: MusicTrack?,
        queueTracks: List<MusicTrack>,
        contextTracks: List<MusicTrack>?,
    ): Pair<List<Pair<MusicTrack, Boolean>>, Boolean> {
        if (current == null || contextTracks.isNullOrEmpty()) {
            return queueTracks.map { it to false } to false
        }
        val currentIdx = contextTracks.indexOfFirst { it.uri == current.uri }
        if (currentIdx < 0) return queueTracks.map { it to false } to false
        val remainingContext = contextTracks.drop(currentIdx + 1)
        val nextContextUri = remainingContext.firstOrNull()?.uri
        val priorityPrefix = if (nextContextUri != null) {
            val matchIndex = queueTracks.indexOfFirst { it.uri == nextContextUri }
            if (matchIndex > 0) queueTracks.take(matchIndex) else emptyList()
        } else {
            queueTracks
        }
        val combined = priorityPrefix.map { it to true } + remainingContext.map { it to false }
        return combined.take(PlaybackSession.MAX_ENTRIES - 1) to true
    }

    private fun adoptObservedQueue(
        current: MusicTrack?,
        upcoming: List<Pair<MusicTrack, Boolean>>,
        observed: com.kinderman.pudinzinho.data.spotify.WebPlayback?,
        sourceLabel: String,
    ) {
        val entries = buildList {
            if (current != null) add(QueueEntry(UUID.randomUUID().toString(), current.uri, sourceLabel))
            upcoming.forEach { (track, priority) ->
                add(QueueEntry(UUID.randomUUID().toString(), track.uri, sourceLabel, priority))
            }
        }
        val tracksMap = buildMap {
            if (current != null) put(current.uri, current)
            upcoming.forEach { (track, _) -> put(track.uri, track) }
        }
        queueAttached = current != null
        queueRemote = observed
        lastObservedQueueTrackUri = current?.uri
        updateQueue(
            PlaybackSession(
                entries = entries,
                currentId = if (current != null) entries.firstOrNull()?.id else null,
                confirmedRevision = 0,
                positionMs = observed?.progressMs
                    ?: playback.value.anchor.positionAt(SystemClock.elapsedRealtime()),
                paused = observed?.let { !it.playing } ?: playback.value.paused,
                source = sourceLabel,
                contextUri = observed?.contextUri,
            ),
            tracksMap,
            schedule = false,
        )
    }

    private fun appendQueue(track: MusicTrack, playNext: Boolean) {
        if (!state.value.queueReady) return
        val session = state.value.queueSession
        if (session.entries.size >= PlaybackSession.MAX_ENTRIES) {
            reportError(container.resources.getString(R.string.queue_limit, PlaybackSession.MAX_ENTRIES))
            return
        }
        val entry = QueueEntry(UUID.randomUUID().toString(), track.uri, state.value.collection.label)
        updateQueue(session.append(entry, playNext), state.value.queueTracks + (track.uri to track))
    }

    fun moveQueueEntry(id: String, delta: Int) = updateQueue(state.value.queueSession.move(id, delta))
    fun removeQueueEntries(ids: Set<String>) = updateQueue(state.value.queueSession.removeAll(ids))
    fun undoQueueEdit() = updateQueue(state.value.queueSession.undo())
    fun clearUpcomingQueue() = updateQueue(state.value.queueSession.clearUpcoming())
    fun shuffleUpcomingQueue() = updateQueue(state.value.queueSession.shuffle())
    fun restoreQueueOrder() = updateQueue(state.value.queueSession.restoreOriginalOrder())

    private fun updateQueue(
        session: PlaybackSession,
        tracks: Map<String, MusicTrack> = state.value.queueTracks,
        schedule: Boolean = true,
    ) {
        if (!state.value.queueReady) return
        val needed = (session.entries + session.undoEntries.orEmpty()).map { it.uri }.toSet()
        val retained = tracks.filterKeys { it in needed }
        mutableState.update { it.copy(queueSession = session, queueTracks = retained) }
        queueWrites.trySend(queueOwner to SavedQueue(session, retained))
        if (schedule && queueAttached && session.hasPendingChanges) scheduleQueueApply()
    }

    fun resumeQueue() {
        applyQueue(start = true)
    }

    private fun scheduleQueueApply() {
        queueDebounceJob?.cancel()
        queueDebounceJob = viewModelScope.launch {
            delay(700)
            applyQueue(start = false)
        }
    }

    fun retryQueueSync() = applyQueue(start = !queueAttached)

    private fun checkpointQueue() {
        if (!queueAttached) return
        val live = playback.value
        updateQueue(state.value.queueSession.checkpoint(
            live.anchor.positionAt(SystemClock.elapsedRealtime()), live.paused), schedule = false)
    }

    private fun observeQueuePlayback(live: com.kinderman.pudinzinho.data.spotify.PlaybackState) {
        val previous = lastQueueAnchor
        lastQueueAnchor = live.anchor
        val track = live.track ?: return
        if (!state.value.queueReady || queueApplyJob?.isActive == true) return
        val session = state.value.queueSession
        val positionMs = live.anchor.positionAt(SystemClock.elapsedRealtime())
        if (!queueObserved) {
            lastObservedQueueTrackUri = track.uri
            scheduleQueueRefresh(delayMs = 350L)
            return
        }
        if (track.uri != session.current?.uri) {
            val reconciled = if (queueAttached) session.reconcileObservedTrack(track.uri) else null
            if (reconciled != null) {
                lastObservedQueueTrackUri = track.uri
                updateQueue(reconciled.checkpoint(positionMs, live.paused), schedule = false)
            } else if (!session.hasPendingChanges) {
                if (lastObservedQueueTrackUri != track.uri || !queueAttached) {
                    lastObservedQueueTrackUri = track.uri
                    queueAttached = false
                    scheduleQueueRefresh(delayMs = 500L)
                }
            } else if (queueAttached) {
                queueAttached = false
                updateQueue(session.externalChange(), schedule = false)
            }
        } else if (queueAttached && (live.paused != session.paused || previous == null ||
            kotlin.math.abs(previous.positionAt(live.anchor.observedAtMs) - live.anchor.positionMs) > 2_000)
        ) {
            updateQueue(session.checkpoint(positionMs, live.paused), schedule = false)
        }
    }

    fun discardQueueEdits() {
        if (queueApplyJob?.isActive == true) return
        queueDebounceJob?.cancel()
        queueJob?.cancel()
        queueJob = viewModelScope.launch {
            observeInitialQueue(force = true)
        }
    }

    fun jumpToQueueEntry(id: String) {
        if (queueApplyJob?.isActive == true) return
        val next = state.value.queueSession.jumpTo(id)
        if (next == state.value.queueSession) return
        updateQueue(next, schedule = false)
        queueAttached = false
        applyQueue(start = true)
    }

    fun saveQueueAsPlaylist() {
        val entries = state.value.queueSession.entries
        if (entries.isEmpty() || queueApplyJob?.isActive == true) return
        queueApplyJob = viewModelScope.launch {
            try {
                check(container.auth.hasScope("playlist-modify-private")) {
                    container.resources.getString(R.string.queue_playlist_authorize)
                }
                val dateLabel = java.time.LocalDate.now().toString()
                val name = "Pudinzinho — $dateLabel"
                val created = container.spotify.createPrivatePlaylist(name, "Salva da Fila Inteligente")
                container.spotify.replacePlaylistTracks(created.id, entries.map { it.uri })
                reportError(container.resources.getString(R.string.queue_saved_playlist, created.name))
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                reportError(
                    error.userMessage(container.resources)
                        ?: error.message ?: container.resources.getString(R.string.queue_unconfirmed),
                )
            }
        }
    }

    private suspend fun applyManagedPlaylist(
        owner: String,
        uris: List<String>,
        deviceId: String?,
        position: Long,
    ): String {
        check(container.auth.hasScope("playlist-modify-private")) {
            container.resources.getString(R.string.queue_playlist_authorize)
        }
        var playlistId = withContext(Dispatchers.IO) { container.queueSessions.managedPlaylistId(owner) }
        if (playlistId == null) {
            val existing = runCatching { container.spotify.playlists() }.getOrDefault(emptyList())
                .firstOrNull { !it.collaborative && it.name == MANAGED_QUEUE_PLAYLIST_NAME }
            playlistId = existing?.id ?: container.spotify.createPrivatePlaylist(
                MANAGED_QUEUE_PLAYLIST_NAME,
                "Fila gerenciada automaticamente pelo Pudinzinho",
            ).id
            withContext(Dispatchers.IO) { container.queueSessions.saveManagedPlaylistId(owner, playlistId) }
        }
        try {
            container.spotify.replacePlaylistTracks(playlistId, uris)
        } catch (error: HttpFailure) {
            if (error.status != 404 && error.status != 403) throw error
            playlistId = container.spotify.createPrivatePlaylist(
                MANAGED_QUEUE_PLAYLIST_NAME,
                "Fila gerenciada automaticamente pelo Pudinzinho",
            ).id
            withContext(Dispatchers.IO) { container.queueSessions.saveManagedPlaylistId(owner, playlistId) }
            container.spotify.replacePlaylistTracks(playlistId, uris)
        }
        val contextUri = "spotify:playlist:$playlistId"
        container.spotify.playContext(contextUri, offsetPosition = 0, startMs = position, deviceId = deviceId)
        return contextUri
    }

    private fun applyQueue(start: Boolean) {
        if (!state.value.queueReady || queueApplyJob?.isActive == true) return
        val snapshot = state.value.queueSession
        val first = snapshot.current ?: snapshot.upcoming.firstOrNull() ?: return
        if (!start && (snapshot.conflict || !snapshot.hasPendingChanges)) return
        val owner = queueOwner
        val applying = snapshot.copy(conflict = false, confirmedRevision = if (start) null
            else snapshot.confirmedRevision).beginApply()
        updateQueue(applying, schedule = false)
        queueApplyJob = viewModelScope.launch {
            try {
                commandRouter.serialized {
                    check(container.auth.hasScope("user-modify-playback-state")) {
                        container.resources.getString(R.string.queue_authorize)
                    }
                    val live = playback.value
                    if (!start && live.track?.uri != first.uri) {
                        queueAttached = false
                        updateQueue(state.value.queueSession.externalChange(), schedule = false)
                        return@serialized
                    }
                    val position = if (queueAttached) live.anchor.positionAt(SystemClock.elapsedRealtime())
                        else applying.positionMs
                    val paused = if (queueAttached) live.paused else applying.current != null && applying.paused
                    val index = applying.entries.indexOfFirst { it.id == first.id }
                    val uris = applying.entries.drop(index).map { it.uri }
                    val before = container.spotify.playback(force = true)
                    if (!start && (before?.track?.uri != first.uri ||
                            queueRemote?.let { old -> old.deviceId != before.deviceId ||
                                old.contextUri != before.contextUri || old.shuffle != before.shuffle ||
                                old.repeatMode != before.repeatMode } == true)) {
                        queueAttached = false
                        updateQueue(state.value.queueSession.externalChange(), schedule = false)
                        return@serialized
                    }
                    val alreadyQueued = container.spotify.tracks(MusicCollection.Queue).tracks.map { it.uri }
                    val expectedPrefix = uris.drop(1).take(20)
                    val alreadyMatches = before?.track?.uri == first.uri && before.playing != paused &&
                        kotlin.math.abs(before.progressMs - position) < 3_000 &&
                        alreadyQueued.size >= expectedPrefix.size &&
                        alreadyQueued.take(expectedPrefix.size) == expectedPrefix
                    var appliedContextUri = applying.contextUri
                    if (!alreadyMatches || uris.size > 21) {
                        if (uris.size <= 100) {
                            container.spotify.playSequence(uris, state.value.playbackDeviceId, position)
                            appliedContextUri = null
                        } else {
                            appliedContextUri = applyManagedPlaylist(owner, uris, state.value.playbackDeviceId, position)
                        }
                        if (paused) container.spotify.pause(state.value.playbackDeviceId)
                        delay(450)
                    }
                    var confirmed = container.spotify.playback(force = true)
                    if (confirmed?.track?.uri != first.uri || confirmed.playing == paused) {
                        delay(350)
                        confirmed = container.spotify.playback(force = true)
                    }
                    check(confirmed?.track?.uri == first.uri && confirmed.playing != paused) {
                        container.resources.getString(R.string.queue_unconfirmed)
                    }
                    if (owner == queueOwner) {
                        queueAttached = true
                        queueRemote = confirmed
                        mutableState.update { it.copy(queuePartiallyObserved = false) }
                        val latest = state.value.queueSession
                        updateQueue(
                            latest.copy(currentId = first.id, contextUri = appliedContextUri ?: confirmed.contextUri)
                                .checkpoint(confirmed.progressMs, !confirmed.playing)
                                .acknowledge(applying.revision),
                            schedule = false,
                        )
                    }
                }
            } catch (error: CancellationException) {
                if (owner == queueOwner) updateQueue(state.value.queueSession.failApply(
                    applying.revision, container.resources.getString(R.string.queue_unconfirmed)),
                    schedule = false)
                throw error
            } catch (error: Exception) {
                if (owner == queueOwner) {
                    queueAttached = false
                    updateQueue(state.value.queueSession.failApply(applying.revision,
                        error.userMessage(container.resources)
                            ?: error.message ?: container.resources.getString(R.string.queue_unconfirmed)),
                        schedule = false)
                }
            } finally {
                if (owner == queueOwner && queueAttached &&
                    state.value.queueSession.hasPendingChanges && state.value.queueSession.error == null
                ) scheduleQueueApply()
            }
        }
    }

    fun setLibraryFilter(query: String) {
        mutableState.update { it.copy(libraryFilter = query) }
    }

    fun setLibrarySort(sort: com.kinderman.pudinzinho.core.LibrarySort) {
        mutableState.update { it.copy(librarySort = sort) }
    }

    fun search(query: String, debounceMs: Long = 0L) {
        val trimmed = query.trim()
        mutableState.update { it.copy(catalogQuery = query) }
        if (trimmed.isBlank()) {
            searchJob?.cancel()
            mutableState.update {
                it.copy(
                    searching = false,
                    searchResults = emptyList(),
                    searchAlbums = emptyList(),
                    searchArtists = emptyList(),
                    nextCursor = null,
                    catalogError = null,
                )
            }
            return
        }
        searchJob?.cancel()
        mutableState.update {
            it.copy(
                collection = MusicCollection.Search,
                sharedLikes = false,
                searching = true,
                catalogError = null,
            )
        }
        searchJob = viewModelScope.launch {
            if (debounceMs > 0L) delay(debounceMs)
            try {
                val result = container.spotify.searchCatalogue(trimmed)
                mutableState.update {
                    it.copy(
                        searchResults = result.tracks,
                        searchAlbums = result.albums,
                        searchArtists = result.artists,
                        nextCursor = result.nextTrackCursor,
                        searching = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update {
                    it.copy(
                        searching = false,
                        catalogError = e.userMessage(container.resources),
                    )
                }
            }
        }
    }

    fun openAlbum(album: com.kinderman.pudinzinho.data.spotify.MusicAlbum) {
        detailJob?.cancel()
        mutableState.update {
            it.copy(
                selectedAlbum = album,
                selectedArtist = null,
                detailTracks = emptyList(),
                detailLoading = true,
                detailError = null,
                libraryFilter = "",
                librarySort = com.kinderman.pudinzinho.core.LibrarySort.ORIGINAL,
            )
        }
        detailJob = viewModelScope.launch {
            try {
                val tracks = container.spotify.contextTracks(album.uri)?.second.orEmpty()
                mutableState.update { it.copy(detailTracks = tracks, detailLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update {
                    it.copy(detailLoading = false, detailError = e.userMessage(container.resources))
                }
            }
        }
    }

    fun openArtist(artist: com.kinderman.pudinzinho.data.spotify.MusicArtist) {
        detailJob?.cancel()
        mutableState.update {
            it.copy(
                selectedArtist = artist,
                selectedAlbum = null,
                detailTracks = emptyList(),
                detailLoading = true,
                detailError = null,
                libraryFilter = "",
                librarySort = com.kinderman.pudinzinho.core.LibrarySort.ORIGINAL,
            )
        }
        detailJob = viewModelScope.launch {
            try {
                val tracks = container.spotify.artistTopTracks(artist.id)
                mutableState.update { it.copy(detailTracks = tracks, detailLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update {
                    it.copy(detailLoading = false, detailError = e.userMessage(container.resources))
                }
            }
        }
    }

    fun playCollectionTracks(
        tracks: List<MusicTrack>,
        startIndex: Int = 0,
        source: String,
        contextUri: String? = null,
        shuffle: Boolean = false,
    ) {
        if (tracks.isEmpty()) return
        val ordered = if (shuffle) tracks.shuffled() else tracks
        val safeIndex = if (shuffle) 0 else startIndex.coerceIn(0, ordered.lastIndex)
        val remaining = ordered.drop(safeIndex).map { it.uri }
        seedQueueFromList(ordered, safeIndex, source, if (shuffle) null else contextUri)
        if (remaining.size > 100) {
            queueAttached = false
            applyQueue(start = true)
            return
        }
        runPlaybackControl(
            sdk = {
                if (!shuffle && contextUri != null && contextUri.startsWith("spotify:playlist:")) {
                    container.player.playPlaylistTrack(contextUri, safeIndex)
                } else {
                    container.player.playSequence(remaining)
                }
            },
            web = { deviceId ->
                if (!shuffle && contextUri != null) {
                    container.spotify.playContext(contextUri, offsetPosition = safeIndex, deviceId = deviceId)
                } else {
                    container.spotify.playSequence(remaining, deviceId)
                }
            },
            fallback = { container.player.openUri(ordered[safeIndex].uri) },
        )
    }

    fun enqueueCollectionTracks(tracks: List<MusicTrack>, source: String) {
        if (tracks.isEmpty()) return
        val owner = queueOwner
        viewModelScope.launch {
            state.first { it.queueReady }
            if (owner != queueOwner) return@launch
            observeInitialQueue()
            if (owner != queueOwner) return@launch
            var session = state.value.queueSession
            val updatedTracks = state.value.queueTracks.toMutableMap()
            tracks.take((PlaybackSession.MAX_ENTRIES - session.entries.size).coerceAtLeast(0)).forEach { track ->
                val entry = QueueEntry(UUID.randomUUID().toString(), track.uri, source)
                session = session.append(entry, playNext = false)
                updatedTracks[track.uri] = track
            }
            updateQueue(session, updatedTracks)
        }
    }

    fun playMemoriesDiscovery() {
        viewModelScope.launch {
            val memories = withContext(Dispatchers.IO) { container.memories.load() }
            val tracks = memories.distinctBy { it.trackUri }.map { entry ->
                MusicTrack(
                    uri = entry.trackUri,
                    title = entry.title,
                    artist = entry.artist,
                    album = entry.album,
                    durationMs = entry.durationMs,
                    imageUrl = entry.imageUrl,
                )
            }
            playCollectionTracks(tracks, startIndex = 0, source = "De volta à nossa história")
        }
    }

    fun browse(source: MusicCollection) {
        if (source == MusicCollection.Queue) {
            openQueue()
            return
        }
        mutableState.update {
            it.copy(
                sharedLikes = false,
                libraryFilter = "",
                librarySort = com.kinderman.pudinzinho.core.LibrarySort.ORIGINAL,
            )
        }
        if (source == MusicCollection.Search) {
            searchJob?.cancel()
            mutableState.update {
                it.copy(
                    collection = source,
                    selectedPlaylist = null,
                    catalogError = null,
                    searching = false,
                )
            }
        } else {
            loadCollection(source)
        }
    }

    fun openPlaylist(playlist: MusicPlaylist) {
        mutableState.update {
            it.copy(
                libraryFilter = "",
                librarySort = com.kinderman.pudinzinho.core.LibrarySort.ORIGINAL,
            )
        }
        loadCollection(MusicCollection.Playlist, playlist = playlist)
    }

    fun moreTracks() {
        val current = state.value
        if (current.searching || current.nextCursor == null) return
        loadCollection(current.collection, current.catalogQuery, current.selectedPlaylist, current.nextCursor)
    }

    fun retryTracks() {
        val current = state.value
        if (current.sharedLikes) showSharedLikes(true, forceRefresh = true)
        else loadCollection(current.collection, current.catalogQuery, current.selectedPlaylist)
    }

    private fun loadCollection(
        source: MusicCollection,
        query: String = "",
        playlist: MusicPlaylist? = null,
        cursor: String? = null,
    ) {
        val snapshot = state.value
        if (searchJob?.isActive == true && snapshot.collection == source &&
            snapshot.catalogQuery == query && snapshot.selectedPlaylist?.id == playlist?.id &&
            snapshot.nextCursor == cursor) return
        val key = "${snapshot.partner}:$source:${playlist?.id}:$query:$cursor"
        val ttl = if (source == MusicCollection.Queue) 30_000L else 300_000L
        val cached = collectionCache.get(key)?.takeIf {
            SystemClock.elapsedRealtime() - it.first < ttl
        }?.second
        searchJob?.cancel()
        mutableState.update {
            it.copy(
                collection = source,
                sharedLikes = false,
                catalogQuery = query,
                selectedPlaylist = playlist,
                searchResults = if (cursor == null) emptyList() else it.searchResults,
                nextCursor = cursor,
                searching = true,
                catalogError = null,
            )
        }
        searchJob = viewModelScope.launch {
            try {
                val page = cached ?: container.spotify.tracks(source, cursor, query, playlist?.id)
                    .also { collectionCache.put(key, SystemClock.elapsedRealtime() to it) }
                mutableState.update {
                    it.copy(
                        searchResults = if (cursor == null) page.tracks else it.searchResults + page.tracks,
                        nextCursor = page.nextCursor,
                        searching = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update {
                    it.copy(
                        searching = false,
                        catalogError = if (e is HttpFailure && e.status == 403) {
                            if (source == MusicCollection.Playlist) {
                                "O Spotify restringe playlists de terceiros em Development Mode. Peça um convite de colaborador ou abra a playlist no Spotify."
                            } else {
                                "Atualize o acesso ao Spotify nas configurações e tente novamente."
                            }
                        } else {
                            e.userMessage(container.resources)
                        },
                    )
                }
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

    fun signInGoogle(context: Context) {
        if (googleJob?.isActive == true) return
        mutableState.update { it.copy(googleBusy = true, googleError = null) }
        googleJob = viewModelScope.launch {
            try {
                container.googleAuth.signIn(context)
                recapJob?.cancelAndJoin()
                refreshSdkStatistics()
            } catch (error: CancellationException) { throw error }
            catch (_: GetCredentialCancellationException) { }
            catch (_: NoCredentialException) {
                mutableState.update { it.copy(googleError = container.resources.getString(R.string.google_no_account)) }
            } catch (_: IllegalArgumentException) {
                mutableState.update { it.copy(googleError = container.resources.getString(R.string.google_not_allowed)) }
            } catch (_: Exception) {
                mutableState.update { it.copy(googleError = container.resources.getString(R.string.google_sign_in_failed)) }
            } finally { mutableState.update { it.copy(googleBusy = false) } }
        }
    }

    fun signOutGoogle(context: Context) {
        likesSyncJob?.cancel()
        googleJob?.cancel()
        recapJob?.cancel()
        container.googleAuth.signOut()
        mutableState.update { it.copy(googleEmail = null, googleBusy = false, googleError = null,
            likesCloudSynced = false, likesSyncLoading = false, likesSyncError = null) }
        googleJob = viewModelScope.launch {
            try { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
            catch (error: CancellationException) { throw error }
            catch (_: Exception) {
                mutableState.update { it.copy(googleError = container.resources.getString(R.string.google_reset_failed)) }
            }
        }
    }

    private fun startRecapRefresh() {
        recapRefreshJob?.cancel()
        refreshSdkStatistics()
    }

    fun refreshSdkStatistics() {
        if (sdkSyncJob?.isActive == true) return
        sdkSyncJob = viewModelScope.launch {
            container.sdkListening.refresh()
            container.sdkListening.sync()
        }
    }

    fun loadSdkContent(parent: com.spotify.protocol.types.ListItem? = null, more: Boolean = false) {
        val now = SystemClock.elapsedRealtime()
        if (sdkContentJob?.isActive == true || now - sdkContentAt < 2000) return
        sdkContentAt = now
        val offset = if (more) state.value.sdkContentOffset else 0
        if (offset >= 500) return
        val previous = state.value.let { SdkContentPage(it.sdkContent, it.sdkContentParent,
            it.sdkContentOffset, it.sdkContentMore) }
        sdkContentJob = viewModelScope.launch {
            mutableState.update { it.copy(sdkContentLoading = true, sdkContentError = false) }
            try {
                val page = container.player.content(parent, offset)
                val before = if (more) state.value.sdkContent else emptyList()
                val fresh = page.items.toList()
                val combined = (before + fresh).distinctBy { it.id }.take(500)
                if (!more) {
                    if (parent == null) sdkContentBackStack.clear()
                    else if (parent.id != previous.parent?.id) {
                        if (sdkContentBackStack.size >= 20) sdkContentBackStack.removeFirst()
                        sdkContentBackStack.addLast(previous)
                    }
                }
                mutableState.update { it.copy(sdkContent = combined, sdkContentParent = parent,
                    sdkContentTitle = parent?.title, sdkContentOffset = offset + fresh.size,
                    sdkContentCanGoBack = sdkContentBackStack.isNotEmpty(),
                    sdkContentMore = parent != null && fresh.isNotEmpty() && combined.size > before.size &&
                        offset + fresh.size < page.total && offset + fresh.size < 500) }
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) { mutableState.update { it.copy(sdkContentError = true) } }
            finally { mutableState.update { it.copy(sdkContentLoading = false) } }
        }
    }

    fun playSdkContent(item: com.spotify.protocol.types.ListItem) {
        queueDebounceJob?.cancel()
        queueAttached = false
        queueObserved = false
        lastObservedQueueTrackUri = null
        container.player.playContent(item)
        scheduleQueueRefresh(delayMs = 800L)
    }

    suspend fun sdkContentArtwork(item: com.spotify.protocol.types.ListItem) = container.player.contentArtwork(item)

    fun backSdkContent() {
        if (sdkContentBackStack.isEmpty()) return
        sdkContentJob?.cancel()
        sdkContentAt = 0L
        val previous = sdkContentBackStack.removeLast()
        mutableState.update { it.copy(sdkContent = previous.items, sdkContentParent = previous.parent,
            sdkContentTitle = previous.parent?.title, sdkContentOffset = previous.offset,
            sdkContentMore = previous.more, sdkContentCanGoBack = sdkContentBackStack.isNotEmpty(),
            sdkContentLoading = false, sdkContentError = false) }
    }

    fun refreshWeeklyRecap(force: Boolean = true) {
        val partner = state.value.partner ?: return
        val nowElapsed = android.os.SystemClock.elapsedRealtime()
        if (!force && nowElapsed - lastRecapRefreshAtMs < 30_000L) return
        lastRecapRefreshAtMs = nowElapsed
        refreshSharedLikes()
        if (recapJob?.isActive == true) return
        recapJob = viewModelScope.launch {
            mutableState.update { it.copy(recapLoading = true, recapError = null) }
            try {
                val now = System.currentTimeMillis()
                val cached = withContext(Dispatchers.IO) {
                    Couple.members.associate { member -> member.spotifyId to
                        WeeklyRecap.from(container.listeningHistory.read(member.spotifyId, now), now) }
                }
                val syncTimes = Couple.members.associate {
                    it.spotifyId to container.listeningHistory.lastSync(it.spotifyId)
                }
                mutableState.update { it.copy(weeklyRecaps = cached.filterKeys {
                    it == partner.spotifyId || (syncTimes[it] ?: 0) > 0
                }, recapSyncTimes = syncTimes) }
                var spotifyFailure: Exception? = null
                val incoming = try {
                    container.spotify.recentListeningHistory(now - WeeklyRecap.WINDOW_MS)
                } catch (error: CancellationException) { throw error }
                catch (error: Exception) { spotifyFailure = error; emptyList() }
                val plays = withContext(Dispatchers.IO) {
                    if (spotifyFailure == null) container.listeningHistory.merge(partner.spotifyId, incoming, now)
                    else container.listeningHistory.read(partner.spotifyId, now)
                }
                if (state.value.partner == partner) mutableState.update { it.copy(
                    weeklyRecaps = it.weeklyRecaps + (partner.spotifyId to WeeklyRecap.from(plays, now)),
                    recapSyncTimes = it.recapSyncTimes +
                        (partner.spotifyId to container.listeningHistory.lastSync(partner.spotifyId)),
                ) }
                val google = container.googleAuth.session.value
                if (google != null) {
                    if (google.partner != partner) {
                        mutableState.update { it.copy(recapError = container.resources.getString(R.string.google_spotify_mismatch)) }
                    } else {
                        try {
                            withContext(Dispatchers.IO) { container.recapCloud.sync(partner.spotifyId, now) }
                            val lastPlayed = withContext(Dispatchers.IO) {
                                Couple.members.mapNotNull { member ->
                                    runCatching { container.recapCloud.fetchLastPlayed(member.spotifyId) }.getOrNull()
                                        ?.let { member.spotifyId to it }
                                }.toMap()
                            }
                            if (lastPlayed.isNotEmpty()) {
                                mutableState.update { it.copy(lastPlayedByPartner = it.lastPlayedByPartner + lastPlayed) }
                            }
                        } finally {
                        val recaps = withContext(Dispatchers.IO) { Couple.members.associate { member ->
                            member.spotifyId to WeeklyRecap.from(container.listeningHistory.read(member.spotifyId, now), now)
                        } }
                        val times = Couple.members.associate {
                            it.spotifyId to container.listeningHistory.lastSync(it.spotifyId)
                        }
                        if (state.value.partner == partner) mutableState.update { it.copy(
                            weeklyRecaps = recaps.filterKeys { (times[it] ?: 0) > 0 }, recapSyncTimes = times,
                        ) }
                        }
                    }
                }
                if (spotifyFailure != null) {
                    val details = if (spotifyFailure is HttpFailure && spotifyFailure.status == 429) {
                        spotifyFailure.userMessage(container.resources)
                    } else null
                    mutableState.update { it.copy(recapError = details
                        ?: container.resources.getString(R.string.recap_spotify_failed)) }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                mutableState.update { it.copy(recapError = container.resources.getString(R.string.recap_failed)) }
            } finally { mutableState.update { it.copy(recapLoading = false) } }
        }
    }

    private fun refreshSharedLikes() {
        val partner = state.value.partner ?: return
        if (container.googleAuth.session.value?.partner != partner || likesSyncJob?.isActive == true) return
        likesSyncJob = viewModelScope.launch {
            mutableState.update { it.copy(likesSyncLoading = true, likesSyncError = null) }
            var spotifyFailed = false
            var mine: List<MusicTrack>? = null
            try {
                try {
                    val tracks = container.spotify.allSavedTracks()
                    mine = tracks
                    if (state.value.partner != partner) return@launch
                    container.sharedLikes.save(partner.spotifyId, tracks.map { it.uri })
                } catch (error: CancellationException) { throw error }
                catch (_: Exception) { spotifyFailed = true }
                val synced = withContext(Dispatchers.IO) { container.sharedLikesCloud.sync(partner.spotifyId) }
                val peerUris = Couple.other(partner.spotifyId)?.let { container.sharedLikes.read(it.spotifyId) }
                if (state.value.partner == partner) mutableState.update { it.copy(
                    likesCloudSynced = synced,
                    likesSyncError = if (spotifyFailed) container.resources.getString(R.string.likes_cloud_failed) else null,
                    searchResults = if (it.sharedLikes && mine != null && peerUris != null) {
                        mine.orEmpty().filter { track -> track.uri in peerUris }
                    } else it.searchResults,
                ) }
            } catch (error: CancellationException) { throw error }
            catch (_: Exception) {
                mutableState.update { it.copy(likesSyncError = container.resources.getString(R.string.likes_cloud_failed)) }
            } finally { mutableState.update { it.copy(likesSyncLoading = false) } }
        }
    }

    fun beginLyricsContribution() {
        val track = playback.value.track ?: return
        if (mutableState.value.contribution?.submitting == true) return
        mutableState.update { it.copy(contribution = LyricsContributionState(
            track, container.preferences.lyricDraft(track.uri),
        )) }
    }

    fun editLyricsContribution(draft: LyricsContribution) {
        val current = mutableState.value.contribution ?: return
        if (current.submitting || current.published) return
        if (draft.plain.length > 50_000 || draft.synced.length > 50_000) return
        container.preferences.saveLyricDraft(current.track.uri, draft)
        mutableState.update { it.copy(contribution = current.copy(
            draft = draft, reviewing = false, error = null,
        )) }
    }

    fun reviewLyricsContribution() {
        val current = mutableState.value.contribution ?: return
        if (current.submitting || current.published) return
        val problem = current.draft.problem(current.track.durationMs)
        val message = when (problem) {
            LyricsContribution.Problem.Empty -> R.string.lyrics_contribution_empty
            LyricsContribution.Problem.TooLong -> R.string.lyrics_contribution_too_long
            LyricsContribution.Problem.InvalidTiming -> R.string.lyrics_contribution_invalid_timing
            null -> null
        }?.let(container.resources::getString)
        mutableState.update { it.copy(contribution = current.copy(
            reviewing = problem == null, error = message,
        )) }
    }

    fun closeLyricsContribution() {
        if (mutableState.value.contribution?.submitting == true) return
        mutableState.update { it.copy(contribution = null) }
    }

    fun submitLyricsContribution() {
        val current = mutableState.value.contribution ?: return
        if (!current.reviewing || current.submitting || current.published) return
        if (current.draft.problem(current.track.durationMs) != null) return
        mutableState.update { it.copy(contribution = current.copy(submitting = true, error = null)) }
        contributionJob = viewModelScope.launch {
            try {
                container.lyricsPublisher.publish(current.track, current.draft)
                container.preferences.saveLyricDraft(current.track.uri, LyricsContribution())
                mutableState.update { it.copy(contribution = current.copy(published = true)) }
                if (playback.value.track?.uri == current.track.uri) loadLyrics(true)
            } catch (e: TimeoutCancellationException) {
                mutableState.update { it.copy(contribution = current.copy(
                    error = container.resources.getString(R.string.lyrics_contribution_failed),
                )) }
            } catch (e: CancellationException) {
                mutableState.update { it.copy(contribution = it.contribution?.copy(submitting = false)) }
                throw e
            } catch (e: Exception) {
                mutableState.update { it.copy(contribution = current.copy(
                    error = container.resources.getString(R.string.lyrics_contribution_failed),
                )) }
            }
        }
    }

    fun loadLyrics(refresh: Boolean = false) {
        val track = playback.value.track ?: return
        if (!refresh && state.value.lyricsTrackUri == track.uri &&
            (lyricsJob?.isActive == true || state.value.lyrics != null)) return
        lyricsJob?.cancel()
        translateJob?.cancel()
        lyricsJob = viewModelScope.launch {
            mutableState.update {
                it.copy(
                    lyricsLoading = true,
                    lyricsError = null,
                    lyricsTrackUri = null,
                    translatedLyrics = null,
                    lyricsTranslating = false,
                    lyricsTranslationError = null,
                )
            }
            try {
                val lyrics = container.lyrics.find(track, refresh)
                if (playback.value.track?.uri == track.uri) {
                    mutableState.update { it.copy(lyrics = lyrics, lyricsTrackUri = track.uri, lyricsLoading = false) }
                    lyrics?.let { found ->
                        viewModelScope.launch(Dispatchers.IO) {
                            container.lyricsAutoPublisher.publishIfNeeded(track, found)
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update {
                    it.copy(lyricsLoading = false, lyricsError = e.userMessage(container.resources) ?: "Não foi possível buscar a letra.")
                }
            }
        }
    }

    fun translateLyrics(retry: Boolean = false) {
        val current = state.value
        val trackUri = current.lyricsTrackUri ?: return
        val document = current.lyrics ?: return
        if (document.instrumental) return
        if (!retry && (current.translatedLyrics != null || current.lyricsTranslating)) return
        translateJob?.cancel()
        translateJob = viewModelScope.launch {
            mutableState.update { it.copy(lyricsTranslating = true, lyricsTranslationError = null) }
            try {
                val translated = container.lyricsTranslator.translateToPortuguese(trackUri, document)
                if (state.value.lyricsTrackUri == trackUri && state.value.lyrics == document) {
                    mutableState.update {
                        it.copy(
                            translatedLyrics = translated,
                            lyricsTranslating = false,
                            lyricsTranslationError = null,
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (state.value.lyricsTrackUri == trackUri) {
                    mutableState.update {
                        it.copy(
                            lyricsTranslating = false,
                            lyricsTranslationError = e.message?.takeIf { it.isNotBlank() }
                                ?: container.resources.getString(R.string.lyrics_translation_failed),
                        )
                    }
                }
            }
        }
    }

    fun adjustOffset(delta: Long) {
        val track = playback.value.track ?: return
        val offset = (state.value.lyricOffsetMs + delta).coerceIn(-10_000, 10_000)
        container.preferences.setLyricOffsetMs(track.uri, offset)
        mutableState.update { it.copy(lyricOffsetMs = offset) }
    }

    fun setDarkMode(dark: Boolean) {
        container.preferences.darkMode = dark
        mutableState.update { it.copy(darkMode = dark) }
    }

    fun clearError() {
        mutableState.update { it.copy(error = null) }
    }

    fun logout() {
        sessionJob?.cancel()
        cancelAllWork()
        container.player.clear()
        container.auth.logout()
        loadedPlaylists = false
        mutableState.value = AppUiState(restoring = false, darkMode = state.value.darkMode,
            googleEmail = container.googleAuth.session.value?.email,
            googleBusy = state.value.googleBusy, googleError = state.value.googleError).retainSdk(state.value)
    }

    private fun currentGameAuthorId(): String =
        state.value.partner?.spotifyId
            ?: container.googleAuth.session.value?.partner?.spotifyId
            ?: Couple.kinderman.spotifyId

    private fun updateGames(transform: (com.kinderman.pudinzinho.data.games.GamesState) -> com.kinderman.pudinzinho.data.games.GamesState) {
        val next = transform(state.value.games)
        mutableState.update { it.copy(games = next) }
        viewModelScope.launch(Dispatchers.IO) { container.gamesStore.save(next) }
    }

    /** Metadata-only search for the in-game song picker; never triggers playback. */
    fun searchGamePicker(query: String) {
        val trimmed = query.trim()
        gamePickerJob?.cancel()
        if (trimmed.isBlank()) {
            mutableState.update { it.copy(gamePickerResults = emptyList(), gamePickerLoading = false) }
            return
        }
        mutableState.update { it.copy(gamePickerLoading = true) }
        gamePickerJob = viewModelScope.launch {
            delay(300L)
            try {
                val results = container.spotify.search(trimmed)
                mutableState.update { it.copy(gamePickerResults = results, gamePickerLoading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutableState.update { it.copy(gamePickerLoading = false) }
            }
        }
    }

    /** Standalone game actions: intentionally decoupled from Spotify playback/queue per TOS. */
    fun submitTwoSidesMoment(
        track: MusicTrack,
        startMs: Long,
        endMs: Long,
        note: String,
    ) {
        val author = currentGameAuthorId()
        val safeStart = startMs.coerceAtLeast(0L)
        val safeEnd = endMs.coerceAtLeast(safeStart)
        val selection = com.kinderman.pudinzinho.core.MomentSelection(author, safeStart, safeEnd, note.trim().take(500))
        updateGames { current ->
            val existingIndex = current.twoSidesRounds.indexOfFirst {
                it.trackUri == track.uri && it.status != com.kinderman.pudinzinho.core.TwoSidesStatus.ARCHIVED
            }
            val updated = if (existingIndex >= 0) {
                current.twoSidesRounds.toMutableList().apply {
                    this[existingIndex] = this[existingIndex].submit(selection)
                }
            } else {
                listOf(
                    com.kinderman.pudinzinho.core.TwoSidesRound(
                        id = UUID.randomUUID().toString(),
                        trackUri = track.uri,
                        trackTitle = track.title.ifBlank { track.uri },
                        trackArtist = track.artist,
                        imageUrl = track.imageUrl,
                        durationMs = track.durationMs,
                        createdAtMs = System.currentTimeMillis(),
                    ).submit(selection),
                ) + current.twoSidesRounds
            }
            current.copy(twoSidesRounds = updated)
        }
    }

    fun withdrawTwoSides(roundId: String) {
        val author = currentGameAuthorId()
        updateGames { current ->
            current.copy(twoSidesRounds = current.twoSidesRounds.map { round ->
                if (round.id == roundId) round.withdraw(author) else round
            })
        }
    }

    fun archiveTwoSides(roundId: String) {
        updateGames { current ->
            current.copy(twoSidesRounds = current.twoSidesRounds.map { round ->
                if (round.id == roundId) round.archive() else round
            })
        }
    }

    fun contributeSoundCapsule(
        monthKey: String,
        track: MusicTrack,
        note: String,
        openAtMs: Long,
    ) {
        val author = currentGameAuthorId()
        val now = System.currentTimeMillis()
        val contribution = com.kinderman.pudinzinho.core.CapsuleContribution(
            author, track.uri, track.title.ifBlank { track.uri }, track.artist, note.trim().take(1000), track.imageUrl,
        )
        updateGames { current ->
            val idx = current.capsules.indexOfFirst { it.monthKey == monthKey }
            val updated = if (idx >= 0) {
                current.capsules.toMutableList().apply {
                    this[idx] = this[idx].contribute(contribution, openAtMs, now)
                }
            } else {
                listOf(
                    com.kinderman.pudinzinho.core.SoundCapsule(monthKey)
                        .contribute(contribution, openAtMs, now),
                ) + current.capsules
            }
            current.copy(capsules = updated)
        }
    }

    fun agreeSoundCapsuleDate(monthKey: String, openAtMs: Long) {
        val author = currentGameAuthorId()
        val now = System.currentTimeMillis()
        updateGames { current ->
            current.copy(capsules = current.capsules.map { cap ->
                if (cap.monthKey == monthKey) cap.agreeDate(author, openAtMs, now) else cap
            })
        }
    }

    fun openSoundCapsule(monthKey: String) {
        val now = System.currentTimeMillis()
        updateGames { current ->
            current.copy(capsules = current.capsules.map { cap ->
                if (cap.monthKey == monthKey) cap.tryOpen(now) ?: cap else cap
            })
        }
    }

    fun createManualGuessQuestion(prompt: String, correct: MusicTrack, distractorA: MusicTrack, distractorB: MusicTrack) {
        val author = currentGameAuthorId()
        val weekId = java.time.LocalDate.now().let { d ->
            val wf = java.time.temporal.WeekFields.ISO
            "${d.get(wf.weekBasedYear())}-W${d.get(wf.weekOfWeekBasedYear()).toString().padStart(2, '0')}"
        }
        val answerUri = correct.uri
        val options = listOf(
            com.kinderman.pudinzinho.core.GuessTrack(answerUri, correct.title, correct.artist, correct.imageUrl),
            com.kinderman.pudinzinho.core.GuessTrack(distractorA.uri.takeIf { it != answerUri } ?: "opt-a:${UUID.randomUUID()}", distractorA.title, distractorA.artist, distractorA.imageUrl),
            com.kinderman.pudinzinho.core.GuessTrack(distractorB.uri.takeIf { it != answerUri && it != distractorA.uri } ?: "opt-b:${UUID.randomUUID()}", distractorB.title, distractorB.artist, distractorB.imageUrl),
        ).shuffled()
        val question = com.kinderman.pudinzinho.core.GuessQuestion(
            id = UUID.randomUUID().toString(),
            targetPartnerId = author,
            prompt = prompt.trim().ifBlank { "Qual música escolhi nesta semana?" },
            options = options,
            answerUri = answerUri,
        )
        updateGames { current ->
            val idx = current.guessWeeks.indexOfFirst { it.weekId == weekId }
            val updated = if (idx >= 0) {
                current.guessWeeks.toMutableList().apply {
                    this[idx] = this[idx].copy(questions = this[idx].questions + question)
                }
            } else {
                listOf(com.kinderman.pudinzinho.core.GuessPlayWeek(weekId, listOf(question))) + current.guessWeeks
            }
            current.copy(guessWeeks = updated)
        }
    }

    fun answerGuessQuestion(weekId: String, questionId: String, chosenUri: String) {
        val player = currentGameAuthorId()
        updateGames { current ->
            current.copy(guessWeeks = current.guessWeeks.map { week ->
                if (week.weekId == weekId) week.submitAnswer(player, questionId, chosenUri) else week
            })
        }
    }

    fun startShowMeSession() {
        updateGames { current ->
            val drawn = com.kinderman.pudinzinho.core.ShowMePromptBank.draw(
                count = 5,
                recentIds = current.recentPromptIds,
            )
            val session = com.kinderman.pudinzinho.core.ShowMeSession(
                id = UUID.randomUUID().toString(),
                promptIds = drawn.map { it.id },
            )
            current.copy(
                showMeSessions = listOf(session) + current.showMeSessions,
                recentPromptIds = (current.recentPromptIds + drawn.map { it.id }).take(20).toSet(),
            )
        }
    }

    fun answerShowMePrompt(sessionId: String, promptId: String, track: MusicTrack, note: String) {
        val author = currentGameAuthorId()
        val answer = com.kinderman.pudinzinho.core.PromptAnswer(
            authorId = author,
            trackUri = track.uri,
            trackTitle = track.title,
            trackArtist = track.artist,
            note = note.trim().take(500),
            imageUrl = track.imageUrl,
        )
        updateGames { current ->
            current.copy(showMeSessions = current.showMeSessions.map { session ->
                if (session.id == sessionId) session.answer(promptId, answer) else session
            })
        }
    }

    fun voteSkipShowMePrompt(sessionId: String, promptId: String) {
        val author = currentGameAuthorId()
        updateGames { current ->
            current.copy(showMeSessions = current.showMeSessions.map { session ->
                if (session.id == sessionId) session.voteSkip(promptId, author) else session
            })
        }
    }

    private fun AppUiState.retainSdk(previous: AppUiState) = copy(
        games = previous.games,
        gamePickerResults = previous.gamePickerResults,
        gamePickerLoading = previous.gamePickerLoading,
        queueSession = previous.queueSession, queueTracks = previous.queueTracks,
        queueReady = previous.queueReady, queueVisible = previous.queueVisible,
        queuePartiallyObserved = previous.queuePartiallyObserved,
        sdkListening = previous.sdkListening, sdkContent = previous.sdkContent,
        sdkContentLoading = previous.sdkContentLoading, sdkContentError = previous.sdkContentError,
        sdkContentTitle = previous.sdkContentTitle, sdkContentParent = previous.sdkContentParent,
        sdkContentOffset = previous.sdkContentOffset, sdkContentMore = previous.sdkContentMore,
        sdkContentCanGoBack = previous.sdkContentCanGoBack,
    )

    private suspend fun runAction(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mutableState.update { it.copy(error = e.userMessage(container.resources) ?: "Não foi possível concluir. Tente novamente.") }
        }
    }

    override fun onCleared() {
        container.audioOutput.stop()
        container.player.release(this)
    }

    private companion object {
        const val MANAGED_QUEUE_PLAYLIST_NAME = "Pudinzinho — Fila"
    }
}
