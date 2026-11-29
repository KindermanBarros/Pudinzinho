package com.kinderman.pudinzinho.ui

import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kinderman.pudinzinho.AppContainer
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.Partner
import com.kinderman.pudinzinho.data.MusicPlaylist
import com.kinderman.pudinzinho.data.MusicTrack
import com.kinderman.pudinzinho.data.MusicCollection
import com.kinderman.pudinzinho.data.HttpFailure
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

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
    val playbackApiError: String? = null,
    val playlists: List<MusicPlaylist> = emptyList(),
    val loadingPlaylists: Boolean = false,
    val lyrics: LyricsDocument? = null,
    val lyricsLoading: Boolean = false,
    val lyricsError: String? = null,
    val lyricOffsetMs: Long = 0,
    val darkMode: Boolean = true,
)

class PudinzinhoViewModel(private val container: AppContainer) : ViewModel() {
    private val mutableState = MutableStateFlow(AppUiState(darkMode = container.preferences.getBoolean("dark", true)))
    val state = mutableState.asStateFlow()
    val playback = container.player.state
    private val mutablePosition = MutableStateFlow(0L)
    val position = mutablePosition.asStateFlow()
    val configured get() = container.auth.configured
    private var foreground = false
    private var ticker: Job? = null
    private var playbackRefreshJob: Job? = null
    private var webPlaybackJob: Job? = null
    private var lastWebRefreshMs = -15_000L
    private var searchJob: Job? = null
    private var playlistsJob: Job? = null
    private var lyricsJob: Job? = null
    private var sessionJob: Job? = null
    private var loadedPlaylists = false

    init {
        sessionJob = viewModelScope.launch {
            if (container.auth.hasSession()) runAction { identify() }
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
            container.player.connect(showAuthView = true)
            refreshWebPlayback(force = true)
        }
    }

    fun start() {
        foreground = true
        if (state.value.partner != null) container.player.connect()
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
    fun togglePlayback() = container.player.toggle()
    fun next() = container.player.next()
    fun previous() = container.player.previous()
    fun seek(position: Long) = container.player.seek(position)
    fun play(uri: String) {
        if (!playback.value.connected) {
            reconnect()
            mutableState.update { it.copy(error = "Conecte a reprodução e toque novamente na música.") }
        } else container.player.play(uri)
    }

    private fun refreshWebPlayback(force: Boolean = false) {
        if (!foreground || state.value.partner == null || webPlaybackJob?.isActive == true ||
            !container.auth.hasScope("user-read-playback-state")) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastWebRefreshMs < 15_000) return
        lastWebRefreshMs = now
        val revision = container.player.revision
        webPlaybackJob = viewModelScope.launch {
            try {
                val snapshot = container.spotify.playback()
                container.player.applyWebPlayback(snapshot, revision)
                mutableState.update { it.copy(playbackDevice = snapshot?.deviceName, playbackApiError = null) }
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
        sessionJob?.cancel(); searchJob?.cancel(); lyricsJob?.cancel(); playlistsJob?.cancel(); webPlaybackJob?.cancel()
        container.player.clear()
        container.auth.logout()
        loadedPlaylists = false
        mutableState.value = AppUiState(restoring = false, darkMode = state.value.darkMode)
    }

    private suspend fun runAction(block: suspend () -> Unit) {
        try { block() } catch (e: CancellationException) { throw e }
        catch (e: Exception) { mutableState.update { it.copy(error = e.message ?: "Não foi possível concluir. Tente novamente.") } }
    }

    override fun onCleared() { container.player.disconnect() }
}
