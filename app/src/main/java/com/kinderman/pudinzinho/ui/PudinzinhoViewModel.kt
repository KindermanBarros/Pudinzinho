package com.kinderman.pudinzinho.ui

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kinderman.pudinzinho.AppContainer
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.Partner
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.data.SharedLikesStore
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
    val collection: MusicCollection = MusicCollection.Saved,
    val sharedLikes: Boolean = false,
    val transferringLikes: Boolean = false,
    val queueDraft: List<MusicTrack> = emptyList(),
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
    val lyricsTrackUri: String? = null,
    val lyricsLoading: Boolean = false,
    val lyricsError: String? = null,
    val lyricOffsetMs: Long = 0,
    val darkMode: Boolean = true,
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
    private var webRetryAtMs = 0L
    private var searchJob: Job? = null
    private var playlistsJob: Job? = null
    private var lyricsJob: Job? = null
    private var sessionJob: Job? = null
    private var loadedPlaylists = false
    private val sharedLikesStore = SharedLikesStore(container.preferences)
    private var queueJob: Job? = null
    private var likesTransferJob: Job? = null

    init {
        viewModelScope.launch {
            container.auth.state.collect { authState ->
                if (!authState.hasToken) {
                    if (mutableState.value.partner != null) {
                        searchJob?.cancel(); lyricsJob?.cancel(); playlistsJob?.cancel(); webPlaybackJob?.cancel(); queueJob?.cancel(); likesTransferJob?.cancel()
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
                mutableState.update { it.copy(lyrics = null, lyricsTrackUri = null, lyricsError = null, lyricOffsetMs = offset, lyricsLoading = false) }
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
        val previous = state.value.partner
        val partner = container.spotify.currentPartner()
        if (previous != null && previous != partner) {
            searchJob?.cancel(); lyricsJob?.cancel(); playlistsJob?.cancel(); webPlaybackJob?.cancel(); queueJob?.cancel(); controlJob?.cancel(); likesTransferJob?.cancel()
            container.player.clear()
            loadedPlaylists = false
            mutableState.update { AppUiState(partner = partner, restoring = it.restoring, busy = it.busy, darkMode = it.darkMode) }
        }
        mutableState.update { it.copy(partner = partner, error = null,
            needsMusicAuthorization = container.auth.needsMusicAuthorization()) }
        if (foreground) {
            container.player.acquire(this)
            refreshWebPlayback(force = true)
        }
    }

    fun start() {
        foreground = true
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
                delay(100)
            }
        }
    }

    fun stop() {
        foreground = false
        ticker?.cancel()
        playbackRefreshJob?.cancel()
        webPlaybackJob?.cancel()
        container.player.release(this)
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
        if (now < webRetryAtMs) return
        val interval = if (playback.value.connected) 15_000 else 5_000
        if (!force && now - lastWebRefreshMs < interval) return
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
                if (e is HttpFailure && e.status == 429) {
                    webRetryAtMs = SystemClock.elapsedRealtime() +
                        (e.retryAfter?.toLongOrNull() ?: 30L).coerceIn(1L, 86_400L) * 1000L
                }
                mutableState.update { it.copy(playbackApiError = e.message) }
            }
        }
    }

    fun showSharedLikes(shared: Boolean) {
        if (!shared) {
            mutableState.update { it.copy(sharedLikes = false) }
            loadCollection(MusicCollection.Saved)
            return
        }
        val partner = state.value.partner ?: return
        searchJob?.cancel()
        mutableState.update { it.copy(collection = MusicCollection.Saved, sharedLikes = true,
            searching = true, searchResults = emptyList(), nextCursor = null, catalogError = null, selectedPlaylist = null) }
        searchJob = viewModelScope.launch {
            try {
                val mine = container.spotify.allSavedTracks()
                if (state.value.partner != partner) return@launch
                sharedLikesStore.save(partner.spotifyId, mine.map { it.uri })
                val other = Couple.other(partner.spotifyId)?.let { sharedLikesStore.read(it.spotifyId) }
                mutableState.update { it.copy(searching = false,
                    searchResults = if (other == null) emptyList() else mine.filter { track -> track.uri in other },
                    catalogError = if (other == null) "Importe as curtidas da outra conta em Configurações ou conecte-a neste aparelho e abra Nossas." else null) }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                mutableState.update { it.copy(searching = false, catalogError = e.message ?: "Não foi possível atualizar as curtidas.") }
            }
        }
    }

    fun clearSharedLikes() {
        likesTransferJob?.cancel()
        sharedLikesStore.clear()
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
                sharedLikesStore.save(partner.spotifyId, tracks)
                onReady(payload)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { reportError(e.message ?: "Não foi possível exportar as curtidas.") }
            finally { mutableState.update { it.copy(transferringLikes = false) } }
        }
    }

    fun importSharedLikes(payload: String) {
        val partner = state.value.partner ?: return
        val other = Couple.other(partner.spotifyId) ?: return
        if (likesTransferJob?.isActive == true) return
        likesTransferJob = viewModelScope.launch {
            mutableState.update { it.copy(transferringLikes = true) }
            try {
                val uris = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    SharedLikesStore.decode(payload, other.spotifyId)
                }
                if (state.value.partner != partner) return@launch
                sharedLikesStore.save(other.spotifyId, uris)
                if (state.value.sharedLikes) showSharedLikes(true)
                reportError("Curtidas da outra conta importadas. Abra Nossas para conferir.")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { reportError(e.message ?: "Arquivo de curtidas inválido.") }
            finally { mutableState.update { it.copy(transferringLikes = false) } }
        }
    }

    fun addToQueue(track: MusicTrack) {
        if (queueJob?.isActive == true) {
            reportError("Aguarde o comando anterior da fila.")
            return
        }
        queueJob = viewModelScope.launch {
            runAction {
                container.spotify.addToQueue(track.uri, state.value.playbackDeviceId)
                if (state.value.collection == MusicCollection.Queue) retryTracks()
                reportError("Música adicionada à fila do Spotify.")
            }
        }
    }

    fun addToSequence(track: MusicTrack) {
        if (state.value.queueDraft.size >= 100) { reportError("A sequência aceita até 100 músicas."); return }
        mutableState.update { it.copy(queueDraft = it.queueDraft + track) }
    }

    fun moveSequence(index: Int, delta: Int) {
        mutableState.update { current ->
            val target = index + delta
            if (index !in current.queueDraft.indices || target !in current.queueDraft.indices) current
            else current.copy(queueDraft = current.queueDraft.toMutableList().apply { add(target, removeAt(index)) })
        }
    }

    fun removeSequence(index: Int) {
        mutableState.update { current ->
            if (index !in current.queueDraft.indices) current
            else current.copy(queueDraft = current.queueDraft.toMutableList().apply { removeAt(index) })
        }
    }

    fun copyNativeQueue() {
        mutableState.update { current -> current.copy(queueDraft = current.searchResults.take(100)) }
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
        if (current.sharedLikes) showSharedLikes(true)
        else loadCollection(current.collection, current.catalogQuery, current.selectedPlaylist)
    }

    private fun loadCollection(source: MusicCollection, query: String = "",
        playlist: MusicPlaylist? = null, cursor: String? = null) {
        searchJob?.cancel()
        mutableState.update { it.copy(collection = source, sharedLikes = false, catalogQuery = query, selectedPlaylist = playlist,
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
                    if (source == MusicCollection.Playlist) "O Spotify restringe playlists de terceiros em Development Mode. Peça um convite de colaborador ou abra a playlist no Spotify." else "Atualize o acesso ao Spotify nas configurações e tente novamente."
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
            mutableState.update { it.copy(lyricsLoading = true, lyricsError = null, lyricsTrackUri = null) }
            try {
                val lyrics = container.lyrics.find(track, refresh)
                if (playback.value.track?.uri == track.uri) mutableState.update { it.copy(lyrics = lyrics, lyricsTrackUri = track.uri, lyricsLoading = false) }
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
        sessionJob?.cancel(); searchJob?.cancel(); lyricsJob?.cancel(); playlistsJob?.cancel(); webPlaybackJob?.cancel(); controlJob?.cancel(); queueJob?.cancel(); likesTransferJob?.cancel()
        container.player.clear()
        container.auth.logout()
        loadedPlaylists = false
        mutableState.value = AppUiState(restoring = false, darkMode = state.value.darkMode)
    }

    private suspend fun runAction(block: suspend () -> Unit) {
        try { block() } catch (e: CancellationException) { throw e }
        catch (e: Exception) { mutableState.update { it.copy(error = e.message ?: "Não foi possível concluir. Tente novamente.") } }
    }

    override fun onCleared() { container.player.release(this) }
}
