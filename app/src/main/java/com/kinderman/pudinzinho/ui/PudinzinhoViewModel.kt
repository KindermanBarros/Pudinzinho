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
import com.kinderman.pudinzinho.data.PlaybackState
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
        mutableState.update { it.copy(partner = partner, error = null) }
        if (foreground) container.player.connect(showAuthView = true)
    }

    fun start() {
        foreground = true
        if (state.value.partner != null) container.player.connect()
        playbackRefreshJob?.cancel()
        playbackRefreshJob = viewModelScope.launch {
            while (true) {
                delay(5_000)
                if (state.value.partner != null) container.player.refresh()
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
        container.player.disconnect()
    }
    fun resume() {
        if (state.value.partner != null) container.player.refresh(force = true)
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

    fun search(query: String) {
        searchJob?.cancel()
        if (query.isBlank()) { mutableState.update { it.copy(searchResults = emptyList(), searching = false) }; return }
        searchJob = viewModelScope.launch {
            mutableState.update { it.copy(searching = true) }
            runAction {
                val results = container.spotify.search(query.trim())
                mutableState.update { it.copy(searchResults = results) }
            }
            mutableState.update { it.copy(searching = false) }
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
        sessionJob?.cancel(); searchJob?.cancel(); lyricsJob?.cancel(); playlistsJob?.cancel()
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
