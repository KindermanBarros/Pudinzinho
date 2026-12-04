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
    private var playlistsJob: Job? = null
    private var lyricsJob: Job? = null
    private var sessionJob: Job? = null
    private var loadedPlaylists = false
    private var cachedSavedTracks: Pair<String, List<MusicTrack>>? = null
    private var queueJob: Job? = null
    private var likesTransferJob: Job? = null
    private var contributionJob: Job? = null
    private var recapJob: Job? = null
    private var recapRefreshJob: Job? = null
    private var googleJob: Job? = null
    private var likesSyncJob: Job? = null

    init {
        viewModelScope.launch {
            container.googleAuth.session.collect { session ->
                mutableState.update { it.copy(googleEmail = session?.email) }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { container.memories.load() }
        }
        viewModelScope.launch {
            playback.collect {
                if (container.player.isReady) clearPlaybackControlFailure()
            }
        }
        viewModelScope.launch {
            container.auth.state.collect { authState ->
                if (!authState.hasToken) {
                    if (mutableState.value.partner != null) {
                        cancelAllWork()
                        container.player.clear()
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
                val offset = state.track?.let { container.preferences.lyricOffsetMs(it.uri) } ?: 0
                mutableState.update {
                    it.copy(
                        lyrics = null,
                        lyricsTrackUri = null,
                        lyricsError = null,
                        lyricOffsetMs = offset,
                        lyricsLoading = false,
                    )
                }
                if (state.track != null) {
                    loadLyrics()
                    syncLastPlayed(state.track)
                }
            }
        }
    }

    private var lastUploadedPlayedUri: String? = null
    private var lastRecapRefreshAtMs = 0L

    private fun syncLastPlayed(track: MusicTrack) {
        val partner = state.value.partner ?: return
        if (container.googleAuth.session.value?.partner?.spotifyId != partner.spotifyId) return
        if (track.uri == lastUploadedPlayedUri) return
        lastUploadedPlayedUri = track.uri
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                container.recapCloud.uploadLastPlayed(
                    partner.spotifyId,
                    com.kinderman.pudinzinho.core.LastPlayedTrack(
                        trackUri = track.uri,
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        observedAtMs = System.currentTimeMillis(),
                    ),
                )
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

    fun authorizationUri(): Uri? = try {
        container.auth.authorizationUri()
    } catch (e: Exception) {
        mutableState.update { it.copy(error = e.message) }
        null
    }

    fun reportError(message: String) {
        mutableState.update { it.copy(error = message) }
    }

    fun onCallback(uri: Uri) {
        sessionJob?.cancel()
        sessionJob = viewModelScope.launch {
            mutableState.update { it.copy(busy = true, error = null) }
            try {
                runAction {
                    container.auth.complete(uri)
                    identify()
                }
            } finally {
                mutableState.update { it.copy(busy = false, restoring = false) }
            }
        }
    }

    private suspend fun identify() {
        val previous = state.value.partner
        val partner = container.spotify.currentPartner()
        if (previous != null && previous != partner) {
            cancelAllWork()
            container.player.clear()
            loadedPlaylists = false
            mutableState.update { AppUiState(partner = partner, restoring = it.restoring,
                busy = it.busy, darkMode = it.darkMode, googleEmail = it.googleEmail,
                googleBusy = it.googleBusy, googleError = it.googleError) }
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
        val synced = container.auth.syncState()
        if (!synced.hasToken && state.value.partner != null) {
            logout()
        } else if (state.value.partner != null) {
            container.player.acquire(this)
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
                delay(250)
            }
        }
    }

    fun stop() {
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
        if (state.value.partner != null) container.player.refresh(force = true)
        refreshWebPlayback(force = true)
        if (loadedPlaylists) loadPlaylists(force = true)
    }

    fun reconnect() {
        if (state.value.partner != null) container.player.connect(showAuthView = true)
    }

    fun togglePlayback() {
        val pause = !playback.value.paused
        runPlaybackControl(
            sdk = { container.player.setPaused(pause) },
            web = { deviceId ->
                if (pause) container.spotify.pause(deviceId) else container.spotify.resume(deviceId)
            },
        )
    }

    fun next() = runPlaybackControl(
        sdk = { container.player.next() },
        web = { container.spotify.next(it) },
    )

    fun previous() = runPlaybackControl(
        sdk = { container.player.previous() },
        web = { container.spotify.previous(it) },
    )

    fun seek(position: Long) = runPlaybackControl(
        sdk = { container.player.seek(position) },
        web = { deviceId ->
            container.spotify.seek(position, deviceId)
            container.player.previewWebSeek(position, playing = !playback.value.paused)
        },
    )

    fun seekToLyric(position: Long) = runPlaybackControl(
        sdk = { container.player.seek(position, resumeIfPaused = true) },
        web = { deviceId ->
            val wasPaused = playback.value.paused
            container.spotify.seek(position, deviceId)
            if (wasPaused) container.spotify.resume(deviceId)
            container.player.previewWebSeek(position, playing = true)
        },
    )

    fun play(uri: String) = runPlaybackControl(
        sdk = { container.player.play(uri) },
        web = { container.spotify.play(uri, it) },
    )

    fun playPlaylistTrack(uri: String) {
        val snapshot = state.value
        val playlist = snapshot.selectedPlaylist ?: return
        val index = snapshot.searchResults.indexOfFirst { it.uri == uri }
        if (index < 0) return
        runPlaybackControl(
            sdk = { container.player.playPlaylistTrack(playlist.uri, index) },
            web = { container.spotify.playPlaylistTrack(playlist.uri, index, it) },
        )
    }

    fun playFromPosition(entry: MemoryCardEntry): Boolean {
        if (state.value.partner == null) {
            reportError(container.resources.getString(R.string.memory_connect))
            return false
        }
        runPlaybackControl(
            sdk = { container.player.playFromPosition(entry.trackUri, entry.startMs) },
            web = { deviceId ->
                container.spotify.playFromPosition(entry.trackUri, entry.startMs, deviceId)
                container.player.previewMemory(entry)
            },
        )
        return true
    }

    private fun clearPlaybackControlFailure() {
        val previous = playbackControlFailure ?: return
        playbackControlFailure = null
        mutableState.update { if (it.error == previous) it.copy(error = null) else it }
    }

    private fun runPlaybackControl(sdk: () -> Unit, web: suspend (String?) -> Unit) {
        if (state.value.partner == null) {
            reportError(container.resources.getString(R.string.memory_connect))
            return
        }
        controlJob?.cancel()
        val deviceId = state.value.playbackDeviceId
        controlJob = viewModelScope.launch {
            try {
                val handled = commandRouter.execute(
                    hasWebDevice = !deviceId.isNullOrBlank(),
                    canUseWeb = container.auth.hasScope("user-modify-playback-state"),
                    sdk = sdk,
                    web = { web(deviceId) },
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
                refreshWebPlayback(force = true)
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                reportPlaybackControlFailure(error)
            }
        }
    }

    private fun reportPlaybackControlFailure(error: Exception) {
        val message = error.message ?: container.resources.getString(R.string.spotify_control_failed)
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
                mutableState.update { it.copy(playbackApiError = e.message) }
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
                    it.copy(searching = false, catalogError = e.message ?: "Não foi possível atualizar as curtidas.")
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
                reportError(e.message ?: "Não foi possível exportar as curtidas.")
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
                reportError(e.message ?: "Arquivo de curtidas inválido.")
            } finally {
                mutableState.update { it.copy(transferringLikes = false) }
            }
        }
    }

    fun addToQueue(track: MusicTrack) {
        if (state.value.partner == null) {
            reportError(container.resources.getString(R.string.memory_connect))
            return
        }
        if (queueJob?.isActive == true) {
            reportError("Aguarde o comando anterior da fila.")
            return
        }
        queueJob = viewModelScope.launch {
            try {
                val deviceId = state.value.playbackDeviceId
                val handled = commandRouter.execute(
                    hasWebDevice = !deviceId.isNullOrBlank(),
                    canUseWeb = container.auth.hasScope("user-modify-playback-state"),
                    sdk = { container.player.queue(track.uri) },
                    web = { container.spotify.addToQueue(track.uri, deviceId) },
                )
                if (!handled) error(container.resources.getString(R.string.spotify_reconnect_playback))
                clearPlaybackControlFailure()
                if (state.value.collection == MusicCollection.Queue) retryTracks()
                reportError("Música adicionada à fila do Spotify.")
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                reportPlaybackControlFailure(error)
            }
        }
    }

    fun addToSequence(track: MusicTrack) {
        val updated = QueueDraft.add(state.value.queueDraft, track)
        if (updated == null) {
            reportError("A sequência aceita até ${QueueDraft.MAX_SIZE} músicas.")
            return
        }
        mutableState.update { it.copy(queueDraft = updated) }
    }

    fun moveSequence(index: Int, delta: Int) {
        mutableState.update { current ->
            current.copy(queueDraft = QueueDraft.move(current.queueDraft, index, delta))
        }
    }

    fun removeSequence(index: Int) {
        mutableState.update { current ->
            current.copy(queueDraft = QueueDraft.remove(current.queueDraft, index))
        }
    }

    fun copyNativeQueue() {
        mutableState.update { current -> current.copy(queueDraft = current.searchResults.take(QueueDraft.MAX_SIZE)) }
    }

    fun playSequence() {
        val sequence = state.value.queueDraft
        if (sequence.isEmpty()) return
        runWebControl { container.spotify.playSequence(sequence.map { it.uri }, state.value.playbackDeviceId) }
    }

    fun search(query: String) {
        if (query.isBlank()) return
        loadCollection(MusicCollection.Search, query = query.trim())
    }

    fun browse(source: MusicCollection) {
        mutableState.update { it.copy(sharedLikes = false) }
        if (source == MusicCollection.Search) {
            searchJob?.cancel()
            mutableState.update {
                it.copy(
                    collection = source,
                    selectedPlaylist = null,
                    searchResults = emptyList(),
                    nextCursor = null,
                    catalogError = null,
                    searching = false,
                )
            }
        } else {
            loadCollection(source)
        }
    }

    fun openPlaylist(playlist: MusicPlaylist) = loadCollection(MusicCollection.Playlist, playlist = playlist)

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
                val page = container.spotify.tracks(source, cursor, query, playlist?.id)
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
                            e.message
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
                refreshWeeklyRecap()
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
        recapRefreshJob = viewModelScope.launch {
            while (true) {
                refreshWeeklyRecap()
                delay(300_000)
            }
        }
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
                    mutableState.update { it.copy(recapError = container.resources.getString(R.string.recap_spotify_failed)) }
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
        lyricsJob = viewModelScope.launch {
            mutableState.update { it.copy(lyricsLoading = true, lyricsError = null, lyricsTrackUri = null) }
            try {
                val lyrics = container.lyrics.find(track, refresh)
                if (playback.value.track?.uri == track.uri) {
                    mutableState.update { it.copy(lyrics = lyrics, lyricsTrackUri = track.uri, lyricsLoading = false) }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                mutableState.update {
                    it.copy(lyricsLoading = false, lyricsError = e.message ?: "Não foi possível buscar a letra.")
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
            googleBusy = state.value.googleBusy, googleError = state.value.googleError)
    }

    private suspend fun runAction(block: suspend () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            mutableState.update { it.copy(error = e.message ?: "Não foi possível concluir. Tente novamente.") }
        }
    }

    override fun onCleared() {
        container.audioOutput.stop()
        container.player.release(this)
    }
}
