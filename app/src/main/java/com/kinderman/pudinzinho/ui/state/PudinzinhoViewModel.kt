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
import com.kinderman.pudinzinho.data.spotify.MAX_PLAYBACK_SEQUENCE
import com.kinderman.pudinzinho.data.spotify.ManagedQueue
import com.kinderman.pudinzinho.data.spotify.QueueSnapshot
import com.kinderman.pudinzinho.data.spotify.PlaybackState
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
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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
    private var albumsJob: Job? = null
    private var artistsJob: Job? = null
    private var detailJob: Job? = null
    private var gamePickerJob: Job? = null
    private var twoSidesLyricsJob: Job? = null
    private var lyricsJob: Job? = null
    private var translateJob: Job? = null
    private var sessionJob: Job? = null
    private var loadedPlaylists = false
    private var loadedAlbums = false
    private var loadedArtists = false
    private var cachedSavedTracks: Pair<String, List<MusicTrack>>? = null
    private var queueJob: Job? = null
    private val managedQueue = ManagedQueue(container.spotify, container.auth, container.queueSessions)
    private var queueOwner: String? = null
    private var queueBase: QueueSnapshot? = null
    private var confirmedQueue = PlaybackSession(confirmedRevision = 0)
    private var queueDebounceJob: Job? = null
    private var queueApplyJob: Job? = null
    private val queueReads = Mutex()
    private var queueQuotaExceeded = false
    private var lastPlaybackKey: Triple<String?, String?, Boolean>? = null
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
            container.auth.state.map { if (it.hasToken) it.partner?.spotifyId else null }
                .distinctUntilChanged().collect { owner ->
                    queueJob?.cancel()
                    queueApplyJob?.cancel()
                    queueDebounceJob?.cancel()
                    queueOwner = owner
                    queueQuotaExceeded = false
                    queueBase = null
                    confirmedQueue = PlaybackSession(confirmedRevision = 0)
                    mutableState.update { it.copy(queueReady = true, queueSession = confirmedQueue,
                        queueTracks = emptyMap(), queueEditable = false, queueActivation = false, queueReactivate = false,
                        queueNotice = null, queuePartiallyObserved = false) }
                    scheduleQueueRefresh(0)
                }
        }
        viewModelScope.launch {
            val loadedGames = withContext(Dispatchers.IO) { container.gamesStore.read() }
            val recent = withContext(Dispatchers.IO) { container.preferences.recentSearches() }
            val pinned = withContext(Dispatchers.IO) { container.preferences.pinnedCollections() }
            val grid = withContext(Dispatchers.IO) { container.preferences.libraryGridMode }
            mutableState.update {
                it.copy(
                    games = loadedGames,
                    recentSearches = recent,
                    pinnedIds = pinned,
                    libraryGridMode = grid,
                )
            }
        }
        viewModelScope.launch {
            container.sdkListening.state.collect { stats ->
                mutableState.update { it.copy(sdkListening = stats) }
                container.insights.refreshLocal()
            }
        }
        viewModelScope.launch {
            container.insights.state.collect { insights ->
                mutableState.update { it.copy(insights = insights,
                    weeklyRecaps = insights.recaps.filterKeys { id -> Couple.identify(id) != null },
                    recapLoading = insights.refreshing || insights.queued) }
            }
        }
        container.sdkListening.acquireObservation(this, container.player.observations)
        viewModelScope.launch {
            container.googleAuth.session.collect { session ->
                mutableState.update { it.copy(googleEmail = session?.email,
                    insights = com.kinderman.pudinzinho.data.spotify.ListeningInsightsState()) }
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
                viewModelScope.launch { container.insights.refreshLocal() }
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
        container.player.beginForegroundPlaybackHandoff()
        container.player.acquire(this)
        if (synced.hasToken && state.value.partner != null) {
            refreshWebPlayback(force = true)
        }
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
        if (queueDebounceJob?.isActive == true) {
            queueDebounceJob?.cancel()
            mutableState.update { it.copy(queueSession = it.queueSession.copy(
                error = queueText(R.string.queue_unconfirmed))) }
        }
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
        container.player.beginForegroundPlaybackHandoff()
        container.player.refresh(force = true)
        refreshWebPlayback(force = true)
        scheduleQueueRefresh(delayMs = 550L)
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
        queueBase = null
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
        queueBase = null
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
        if (!com.kinderman.pudinzinho.core.PlaybackRefreshPolicy.shouldReadWeb(
                container.player.isReady, now, lastWebRefreshMs, webRetryAtMs, force,
            )) return
        webPlaybackJob?.cancel()
        lastWebRefreshMs = now
        val revision = container.player.revision
        webPlaybackJob = viewModelScope.launch {
            try {
                val snapshot = container.spotify.playback(force = force)
                container.player.applyWebPlayback(snapshot, revision)
                if (snapshot?.deviceId != state.value.playbackDeviceId) scheduleQueueRefresh(400)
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
        val keepExisting = state.value.collection == MusicCollection.Saved && state.value.sharedLikes
        mutableState.update {
            it.copy(
                collection = MusicCollection.Saved,
                sharedLikes = true,
                searching = true,
                searchResults = if (keepExisting) it.searchResults else emptyList(),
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

    private fun observeQueuePlayback(live: PlaybackState) {
        val key = Triple(live.track?.uri, live.contextUri, live.connected)
        if (key == lastPlaybackKey) return
        lastPlaybackKey = key
        scheduleQueueRefresh(450)
    }

    fun openQueue() {
        mutableState.update { it.copy(queueVisible = true) }
        scheduleQueueRefresh(0)
    }

    fun closeQueue() {
        queueJob?.cancel()
        mutableState.update { it.copy(queueVisible = false) }
    }

    private fun scheduleQueueRefresh(delayMs: Long) {
        if (!foreground || !state.value.queueVisible || queueQuotaExceeded) return
        queueJob?.cancel()
        queueJob = viewModelScope.launch {
            delay(delayMs)
            while (foreground && state.value.queueVisible && !queueQuotaExceeded) {
                if (queueApplyJob?.isActive != true) refreshQueue()
                delay(15_000)
            }
        }
    }

    private fun queueText(id: Int) = container.resources.getString(id)

    private suspend fun refreshQueue(discard: Boolean = false): Boolean = queueReads.withLock {
        readQueue(discard)
    }

    private suspend fun readQueue(discard: Boolean): Boolean {
        val owner = queueOwner
        if (owner == null || !container.auth.hasScope("user-read-playback-state")) {
            val song = playback.value.track
            val entries = listOfNotNull(song?.let { QueueEntry("sdk", it.uri) })
            confirmedQueue = PlaybackSession(entries, entries.firstOrNull()?.id, confirmedRevision = 0)
            queueBase = null
            mutableState.update { it.copy(queueSession = confirmedQueue, queueReady = true,
                queueTracks = listOfNotNull(song).associateBy { t -> t.uri },
                queueNotice = queueText(R.string.queue_web_needed), queuePartiallyObserved = true,
                queueEditable = false, queueObservedCount = 0,
                queueActivation = false, queueReactivate = false) }
            return false
        }
        return try {
            val base = managedQueue.read(owner, queueBase)
            if (owner != queueOwner) return false
            val prior = queueBase
            if (!discard && state.value.queueSession.hasPendingChanges && prior != null &&
                prior.samePlayback(base.player) && prior.matches(base.live) && prior.version == base.version
            ) {
                mutableState.update { it.copy(queueEditable = base.editable, queueNotice = null) }
                return true
            }
            val (session, tracks) = base.session(confirmedQueue, queueText(R.string.queue_unknown))
            val changed = !discard && state.value.queueSession.hasPendingChanges
            val divergent = base.managed && base.cursor == null
            val notice = when {
                divergent -> R.string.queue_diverged
                !base.editable && base.live.next.isNotEmpty() -> R.string.queue_incompatible
                changed -> R.string.queue_conflict
                else -> null
            }
            queueBase = base
            confirmedQueue = session
            mutableState.update { it.copy(queueSession = session, queueReady = true,
                queueTracks = tracks + it.queueTracks.filterKeys { uri ->
                    session.undoEntries?.any { entry -> entry.uri == uri } == true && uri !in tracks
                },
                queueActivation = false, queuePartiallyObserved = !base.managed || divergent,
                queueEditable = base.editable, queueObservedCount = base.live.next.size,
                queueReactivate = divergent && base.playlist.count { t -> t.uri == base.live.current?.uri } == 1,
                queueNotice = notice?.let(::queueText)) }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (owner != queueOwner) return false
            if (e is HttpFailure && e.reason == "QUOTA_EXCEEDED") queueQuotaExceeded = true
            mutableState.update { it.copy(queueNotice = queueText(R.string.queue_stale),
                queueReady = true, queuePartiallyObserved = true, queueEditable = false) }
            false
        }
    }

    fun discardQueueEdits() {
        if (queueApplyJob?.isActive == true) return
        queueDebounceJob?.cancel()
        queueQuotaExceeded = false
        mutableState.update { it.copy(queueSession = confirmedQueue, queueActivation = false) }
        scheduleQueueRefresh(0)
    }

    fun addToQueue(track: MusicTrack) = enqueueTracks(listOf(track), false)
    fun playNextInQueue(track: MusicTrack) = enqueueTracks(listOf(track), true)

    private fun enqueueTracks(tracks: List<MusicTrack>, next: Boolean, source: String? = null) {
        val owner = queueOwner
        viewModelScope.launch {
            commandRouter.serialized {
                if (owner != queueOwner) return@serialized
                if (queueApplyJob?.isActive == true) {
                    reportError(queueText(R.string.queue_applying))
                    return@serialized
                }
                val native = !next && tracks.size == 1
                val read = refreshQueue()
                if (owner != queueOwner) return@serialized
                if (native && (queueOwner == null || (read && queueBase?.managed == false &&
                        !state.value.queueSession.hasPendingChanges))) {
                    val song = tracks.single()
                    val old = queueBase?.live
                    try {
                        if (container.player.isReady) container.player.enqueueTrack(song.uri)
                        else container.spotify.addToQueue(song.uri, queueBase?.player?.deviceId)
                        if (old != null) {
                            delay(500)
                            refreshQueue()
                            if (queueBase?.live == old) {
                                delay(900)
                                refreshQueue()
                            }
                            val count = old.next.count { it?.uri == song.uri }
                            if ((queueBase?.live?.next?.count { it?.uri == song.uri } ?: 0) <= count) {
                                reportError(queueText(R.string.queue_unconfirmed))
                            }
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        reportError(queueText(R.string.queue_unconfirmed))
                        refreshQueue()
                    }
                    return@serialized
                }
                if (!read || queueBase?.editable != true) {
                    reportError(queueText(if (queueOwner == null) R.string.queue_web_needed
                        else R.string.queue_unconfirmed))
                    return@serialized
                }
                var session = state.value.queueSession
                if (tracks.size > PlaybackSession.MAX_ENTRIES - session.entries.size) {
                    reportError(container.resources.getString(R.string.queue_limit, PlaybackSession.MAX_ENTRIES))
                    return@serialized
                }
                tracks.forEach {
                    session = session.append(QueueEntry(UUID.randomUUID().toString(), it.uri, source?.take(256)), next)
                }
                updateQueue(session, state.value.queueTracks + tracks.associateBy { it.uri })
            }
        }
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
    ) {
        if (queueApplyJob?.isActive == true || session == state.value.queueSession) return
        val base = queueBase
        if (!state.value.queueEditable || base?.editable != true || !container.auth.hasScope("playlist-modify-private")) {
            reportError(queueText(if (base?.editable == true) R.string.queue_playlist_authorize
                else R.string.queue_unconfirmed))
            return
        }
        queueDebounceJob?.cancel()
        val pending = session.entries != confirmedQueue.entries || session.currentId != confirmedQueue.currentId
        val activate = pending && (!base.managed || session.currentId != confirmedQueue.currentId)
        mutableState.update { it.copy(queueSession = if (pending) session else confirmedQueue,
            queueActivation = activate, queueTracks = tracks, queueNotice = null) }
        if (activate && !state.value.queueVisible) openQueue()
        if (pending && !activate) queueDebounceJob = viewModelScope.launch {
            delay(700)
            if (foreground && state.value.queueSession == session) applyQueue(false)
        }
    }

    fun jumpToQueueEntry(id: String) = updateQueue(state.value.queueSession.jumpTo(id))
    fun resumeQueue() = applyQueue(true)
    fun retryQueueSync() {
        if (state.value.queueSession.hasPendingChanges && !state.value.queueActivation) applyQueue(false)
        else scheduleQueueRefresh(0)
    }

    private fun applyQueue(activate: Boolean) {
        val base = queueBase ?: return
        val draft = state.value.queueSession
        val reactivate = state.value.queueReactivate
        if (queueApplyJob?.isActive == true || (!draft.hasPendingChanges && !reactivate)) return
        if (!reactivate && !state.value.queueEditable) {
            scheduleQueueRefresh(0)
            return
        }
        if (activate != (reactivate || state.value.queueActivation)) return
        queueJob?.cancel()
        queueApplyJob = viewModelScope.launch {
            mutableState.update { it.copy(queueSession = draft.beginApply(), queueReady = false) }
            try {
                val playlistId = commandRouter.serialized {
                    check(base === queueBase && base.owner == queueOwner)
                    managedQueue.apply(base, confirmedQueue, draft, activate, reactivate)
                }
                if (base.owner != queueOwner) return@launch
                val saved = draft.beginApply().acknowledge(draft.revision)
                    .copy(contextUri = "spotify:playlist:$playlistId", source = "Fila - Pudinzinho")
                delay(600)
                val previous = confirmedQueue
                if (!reactivate) confirmedQueue = saved
                if (!refreshQueue(discard = true)) {
                    confirmedQueue = previous
                    mutableState.update { it.copy(queueSession = previous, queueActivation = false,
                        queueNotice = queueText(R.string.queue_saved_unverified)) }
                } else if (queueBase?.managed != true || queueBase?.cursor == null) {
                    mutableState.update { it.copy(queueNotice = queueText(R.string.queue_diverged)) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (base.owner == queueOwner) {
                    val message = e.userMessage(container.resources) ?: queueText(R.string.queue_unconfirmed)
                    mutableState.update { it.copy(queueSession = draft.copy(error = message), queueReady = true) }
                    reportError(message)
                }
            } finally {
                if (base.owner == queueOwner) {
                    mutableState.update { it.copy(queueReady = true) }
                    scheduleQueueRefresh(15_000)
                }
            }
        }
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

    fun setLibraryFilter(query: String) {
        mutableState.update { it.copy(libraryFilter = query) }
    }

    fun setLibrarySort(sort: com.kinderman.pudinzinho.core.LibrarySort) {
        mutableState.update { it.copy(librarySort = sort) }
    }

    private var lastCatalogQuery = ""

    fun openCatalogSearch() {
        if (state.value.collection == MusicCollection.Search) return
        browse(MusicCollection.Search)
        search(lastCatalogQuery)
        loadPlaylists()
    }

    fun search(query: String, debounceMs: Long = 0L) {
        lastCatalogQuery = query
        val trimmed = query.trim()
        mutableState.update { it.copy(catalogQuery = query) }
        if (trimmed.isBlank()) {
            searchJob?.cancel()
            mutableState.update {
                it.copy(
                    collection = MusicCollection.Search,
                    searching = false,
                    searchResults = emptyList(),
                    searchAlbums = emptyList(),
                    searchArtists = emptyList(),
                    selectedPlaylist = null,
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
                val updatedRecent = com.kinderman.pudinzinho.core.LibraryFilter.updateRecentQueries(
                    state.value.recentSearches, trimmed,
                )
                withContext(Dispatchers.IO) { container.preferences.saveRecentSearches(updatedRecent) }
                mutableState.update {
                    it.copy(
                        searchResults = result.tracks,
                        searchAlbums = result.albums,
                        searchArtists = result.artists,
                        nextCursor = result.nextTrackCursor,
                        recentSearches = updatedRecent,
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
        val sameAlbum = state.value.selectedAlbum?.id == album.id
        mutableState.update {
            it.copy(
                selectedAlbum = album,
                selectedArtist = null,
                detailTracks = if (sameAlbum) it.detailTracks else emptyList(),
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
        val sameArtist = state.value.selectedArtist?.id == artist.id
        mutableState.update {
            it.copy(
                selectedArtist = artist,
                selectedAlbum = null,
                detailTracks = if (sameArtist) it.detailTracks else emptyList(),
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
        queueDebounceJob?.cancel()
        queueBase = null
        if (remaining.size > MAX_PLAYBACK_SEQUENCE && (shuffle || contextUri == null)) {
            reportError(container.resources.getString(R.string.queue_large_pending, MAX_PLAYBACK_SEQUENCE))
            return
        }
        runPlaybackControl(
            sdk = {
                if (!shuffle && contextUri != null) {
                    container.player.playContextTrack(contextUri, safeIndex)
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
            fallback = { container.player.openUri(contextUri ?: ordered[safeIndex].uri) },
        )
        scheduleQueueRefresh(800)
    }

    fun enqueueCollectionTracks(tracks: List<MusicTrack>, source: String) {
        if (tracks.isNotEmpty()) enqueueTracks(tracks, false, source)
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
        val sameContext = snapshot.collection == source &&
            snapshot.selectedPlaylist?.id == playlist?.id &&
            snapshot.catalogQuery == query &&
            !snapshot.sharedLikes
        mutableState.update {
            it.copy(
                collection = source,
                sharedLikes = false,
                catalogQuery = query,
                selectedPlaylist = playlist,
                searchResults = if (cursor == null && !sameContext) emptyList() else it.searchResults,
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

    fun loadSavedAlbums(force: Boolean = false) {
        if (state.value.partner == null || state.value.loadingAlbums || (loadedAlbums && !force)) return
        albumsJob?.cancel()
        albumsJob = viewModelScope.launch {
            mutableState.update { it.copy(loadingAlbums = true) }
            runAction {
                val albums = container.spotify.savedAlbums()
                mutableState.update { it.copy(savedAlbums = albums) }
                loadedAlbums = true
            }
            mutableState.update { it.copy(loadingAlbums = false) }
        }
    }

    fun loadFollowedArtists(force: Boolean = false) {
        if (state.value.partner == null || state.value.loadingArtists || (loadedArtists && !force)) return
        artistsJob?.cancel()
        artistsJob = viewModelScope.launch {
            mutableState.update { it.copy(loadingArtists = true) }
            runAction {
                val artists = container.spotify.followedArtists()
                mutableState.update { it.copy(followedArtists = artists) }
                loadedArtists = true
            }
            mutableState.update { it.copy(loadingArtists = false) }
        }
    }

    fun openAlbumForTrack(track: MusicTrack): Boolean {
        val albumId = track.albumId ?: return false
        openAlbum(
            com.kinderman.pudinzinho.data.spotify.MusicAlbum(
                id = albumId,
                uri = "spotify:album:$albumId",
                name = track.album.ifBlank { track.title },
                artist = track.artist,
                imageUrl = track.imageUrl,
            ),
        )
        return true
    }

    fun openArtistForTrack(track: MusicTrack): Boolean {
        val artistId = track.artistId ?: return false
        openArtist(
            com.kinderman.pudinzinho.data.spotify.MusicArtist(
                id = artistId,
                uri = "spotify:artist:$artistId",
                name = track.artists.firstOrNull().orEmpty().ifBlank { track.artist },
                imageUrl = track.imageUrl,
            ),
        )
        return true
    }

    fun clearRecentSearches() {
        mutableState.update { it.copy(recentSearches = emptyList()) }
        viewModelScope.launch(Dispatchers.IO) { container.preferences.saveRecentSearches(emptyList()) }
    }

    fun togglePinned(id: String) {
        val updated = com.kinderman.pudinzinho.core.LibraryFilter.togglePinned(state.value.pinnedIds, id)
        mutableState.update { it.copy(pinnedIds = updated) }
        viewModelScope.launch(Dispatchers.IO) { container.preferences.savePinnedCollections(updated) }
    }

    fun setLibraryGridMode(grid: Boolean) {
        mutableState.update { it.copy(libraryGridMode = grid) }
        viewModelScope.launch(Dispatchers.IO) { container.preferences.libraryGridMode = grid }
    }

    fun setDiscoveryFeedback(key: String, feedback: String) {
        mutableState.update { it.copy(discoveryFeedback = it.discoveryFeedback + (key to feedback)) }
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
            container.insights.refreshLocal()
            container.requestStatisticsSync()
        }
    }

    fun requestStatisticsRefresh() {
        container.requestStatisticsSync(manual = true)
        refreshSdkStatistics()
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
        queueBase = null
        container.player.playContent(item)
        scheduleQueueRefresh(delayMs = 800L)
    }

    suspend fun sdkContentArtwork(item: com.spotify.protocol.types.ListItem) = container.player.contentArtwork(item)

    suspend fun gameTrackArtwork(uri: String, imageUrl: String?) =
        container.artwork.loadGameCover(uri, imageUrl ?: state.value.sdkListening.artwork[uri])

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
        if (force) requestStatisticsRefresh() else container.requestStatisticsSync()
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
                android.util.Log.w(
                    "LyricsTranslator",
                    "Lyrics translation failed: ${e::class.java.simpleName}: ${e.message.orEmpty()}",
                )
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
        viewModelScope.launch(Dispatchers.IO) {
            container.gamesStore.save(next)
            runCatching { container.gamesCloud.sync(next) }.getOrNull()?.let { merged ->
                mutableState.update { it.copy(games = merged) }
            }
        }
    }

    fun syncGames() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.sdkListening.sync() }
            runCatching { container.gamesCloud.sync(state.value.games) }.getOrNull()?.let { merged ->
                mutableState.update { it.copy(games = merged) }
            }
            refreshTwoSidesWeeklyTrack()
            ensureWeeklyGuessChallenge()
        }
    }

    private fun weeklyFirebasePlays(accountId: String): List<com.kinderman.pudinzinho.core.ListeningPlay> {
        val now = System.currentTimeMillis()
        val sdkPlays = container.sdkListening.playsFor(accountId)
        val recapPlays = container.listeningHistory.read(accountId, now)
        return (sdkPlays + recapPlays).distinctBy { it.trackUri to it.playedAtMs }
    }

    fun loadTwoSidesLyrics(track: MusicTrack) {
        if (state.value.twoSidesLyricsTrackUri == track.uri &&
            (state.value.twoSidesLyrics != null || twoSidesLyricsJob?.isActive == true)
        ) return
        twoSidesLyricsJob?.cancel()
        mutableState.update {
            it.copy(twoSidesLyricsTrackUri = track.uri, twoSidesLyrics = null, twoSidesLyricsLoading = true)
        }
        twoSidesLyricsJob = viewModelScope.launch {
            try {
                val doc = container.lyrics.find(track, refresh = false)
                if (state.value.twoSidesLyricsTrackUri == track.uri) {
                    mutableState.update { it.copy(twoSidesLyrics = doc, twoSidesLyricsLoading = false) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (state.value.twoSidesLyricsTrackUri == track.uri) {
                    mutableState.update { it.copy(twoSidesLyricsLoading = false) }
                }
            }
        }
    }

    fun pickWeeklyTwoSidesTrack() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.sdkListening.sync() }
            refreshTwoSidesWeeklyTrack(excludeCurrent = true)
        }
    }

    private fun refreshTwoSidesWeeklyTrack(excludeCurrent: Boolean = false) {
        val playsA = weeklyFirebasePlays(Couple.kinderman.spotifyId)
        val playsB = weeklyFirebasePlays(Couple.lyndsay.spotifyId)
        val exclude = buildSet {
            state.value.games.twoSidesRounds
                .filter { it.status != com.kinderman.pudinzinho.core.TwoSidesStatus.ARCHIVED }
                .mapTo(this) { it.trackUri }
            if (excludeCurrent) state.value.twoSidesSuggestedTrack?.uri?.let { add(it) }
        }
        val picked = com.kinderman.pudinzinho.core.TwoSidesEngine.pickWeeklyTrack(playsA, playsB, exclude)
        if (picked == null) return
        val (play, shared) = picked
        val artwork = state.value.sdkListening.artwork[play.trackUri]
        val track = MusicTrack(
            uri = play.trackUri,
            title = play.title,
            artist = play.artists.joinToString(", "),
            album = play.album,
            durationMs = play.durationMs,
            imageUrl = artwork,
            artists = play.artists,
        )
        mutableState.update {
            it.copy(twoSidesSuggestedTrack = track, twoSidesSuggestedShared = shared)
        }
    }

    fun playAnnualCapsule(playlist: com.kinderman.pudinzinho.core.AnnualCapsulePlaylist) {
        if (!playlist.unlocked || playlist.tracks.isEmpty()) return
        val tracks = playlist.tracks.map { c ->
            MusicTrack(
                uri = c.trackUri,
                title = c.trackTitle,
                artist = c.trackArtist,
                album = "Cápsula ${playlist.year}",
                durationMs = 0L,
                imageUrl = c.imageUrl,
            )
        }
        playCollectionTracks(tracks, startIndex = 0, source = "Cápsula ${playlist.year}")
    }

    fun generateWeeklyGuessChallenge(force: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.sdkListening.sync() }
            ensureWeeklyGuessChallenge(force)
        }
    }

    private suspend fun ensureWeeklyGuessChallenge(force: Boolean = false) {
        val now = java.time.LocalDate.now()
        val wf = java.time.temporal.WeekFields.ISO
        val weekId = "%04d-W%02d".format(java.util.Locale.ROOT, now.get(wf.weekBasedYear()), now.get(wf.weekOfWeekBasedYear()))
        val existingWeek = state.value.games.guessWeeks.firstOrNull { it.weekId == weekId }
        if (!force && existingWeek != null && existingWeek.questions.isNotEmpty()) return

        val myId = currentGameAuthorId()
        val partnerId = Couple.other(myId)?.spotifyId ?: Couple.lyndsay.spotifyId
        val partnerPlays = weeklyFirebasePlays(partnerId)
        val myPlays = weeklyFirebasePlays(myId)
        val targetId = if (partnerPlays.isNotEmpty()) partnerId else myId
        val sourcePlays = if (partnerPlays.isNotEmpty()) partnerPlays else myPlays
        if (sourcePlays.isEmpty()) return

        val artwork = state.value.sdkListening.artwork
        fun com.kinderman.pudinzinho.core.ListeningPlay.toGuessTrack() =
            com.kinderman.pudinzinho.core.GuessTrack(
                uri = trackUri,
                title = title,
                artist = artists.joinToString(", "),
                imageUrl = artwork[trackUri],
            )
        val targetTracks = sourcePlays.map { it.toGuessTrack() }
        val memoryDistractors = runCatching { container.memories.load() }.getOrDefault(emptyList()).map { m ->
            com.kinderman.pudinzinho.core.GuessTrack(m.trackUri, m.title, m.artist, m.imageUrl)
        }
        val pool = (myPlays.map { it.toGuessTrack() } + targetTracks + memoryDistractors).distinctBy { it.uri }
        val questions = com.kinderman.pudinzinho.core.GuessPlayEngine.generateQuestions(
            weekId = weekId,
            targetPartnerId = targetId,
            partnerPlays = targetTracks,
            distractorPool = pool,
            maxQuestions = 5,
        )
        if (questions.isEmpty()) return
        updateGames { current ->
            val idx = current.guessWeeks.indexOfFirst { it.weekId == weekId }
            val updated = if (idx >= 0) {
                current.guessWeeks.toMutableList().apply {
                    val prev = this[idx]
                    this[idx] = prev.copy(questions = questions)
                }
            } else {
                listOf(com.kinderman.pudinzinho.core.GuessPlayWeek(weekId, questions)) + current.guessWeeks
            }
            current.copy(guessWeeks = updated)
        }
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
        queueActivation = previous.queueActivation, queueReactivate = previous.queueReactivate,
        queueNotice = previous.queueNotice, queueEditable = previous.queueEditable,
        queueObservedCount = previous.queueObservedCount,
        sdkListening = previous.sdkListening, insights = previous.insights, sdkContent = previous.sdkContent,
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
        container.sdkListening.releaseObservation(this)
        container.audioOutput.stop()
        container.player.release(this)
    }

    private companion object {
    }
}
