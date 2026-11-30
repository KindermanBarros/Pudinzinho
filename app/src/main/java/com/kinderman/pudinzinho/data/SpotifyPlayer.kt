package com.kinderman.pudinzinho.data

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.kinderman.pudinzinho.BuildConfig
import com.kinderman.pudinzinho.core.PlaybackAnchor
import com.kinderman.pudinzinho.core.PlaybackRefreshPolicy
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote
import com.spotify.protocol.client.Subscription
import com.spotify.protocol.types.PlayerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

data class PlaybackState(
    val connected: Boolean = false,
    val connecting: Boolean = false,
    val track: MusicTrack? = null,
    val cover: Bitmap? = null,
    val paused: Boolean = true,
    val canSeek: Boolean = false,
    val canSkipNext: Boolean = false,
    val canSkipPrevious: Boolean = false,
    val anchor: PlaybackAnchor = PlaybackAnchor(),
    val error: String? = null,
)

class SpotifyPlayer(private val context: Context) {
    private val mutableState = MutableStateFlow(PlaybackState())
    val state = mutableState.asStateFlow()
    private var remote: SpotifyAppRemote? = null
    private var subscription: Subscription<PlayerState>? = null
    private var stateRevision = 0L
    val revision get() = stateRevision
    private var generation = 0
    private var connectionStartedAtMs = 0L

    private val refreshPolicy = PlaybackRefreshPolicy()

    fun connect(showAuthView: Boolean = false) {
        if (remote?.isConnected == true || mutableState.value.connecting) return
        if (BuildConfig.SPOTIFY_CLIENT_ID.isBlank()) return
        if (!SpotifyAppRemote.isSpotifyInstalled(context)) {
            if (showAuthView) {
                mutableState.value = mutableState.value.copy(error = "Instale o Spotify para conectar a reprodução.")
            }
            return
        }
        connectionStartedAtMs = SystemClock.elapsedRealtime()
        val attempt = ++generation
        mutableState.value = mutableState.value.copy(connecting = true, error = null)
        val params = ConnectionParams.Builder(BuildConfig.SPOTIFY_CLIENT_ID)
            .setRedirectUri(BuildConfig.SPOTIFY_REDIRECT_URI).showAuthView(showAuthView).build()
        SpotifyAppRemote.connect(context, params, object : Connector.ConnectionListener {
            override fun onConnected(appRemote: SpotifyAppRemote) {
                if (attempt != generation) { SpotifyAppRemote.disconnect(appRemote); return }
                remote = appRemote
                mutableState.value = mutableState.value.copy(connected = true, connecting = false, error = null)
                val updates = appRemote.playerApi.subscribeToPlayerState()
                subscription = updates
                updates.setEventCallback { player ->
                    if (attempt != generation) return@setEventCallback
                    refreshPolicy.onEvent()
                    applyPlayerState(appRemote, player, attempt)
                }
                refresh(force = true)
                updates.setErrorCallback { _ ->
                    if (attempt == generation) {
                        disconnect()
                        mutableState.value = mutableState.value.copy(error = "Player desconectado. Conecte a reprodução novamente.")
                    }
                }
            }
            override fun onFailure(error: Throwable) {
                if (attempt == generation) mutableState.value = mutableState.value.copy(
                    connected = false, connecting = false,
                    error = if (showAuthView) "Abra o Spotify e tente conectar a reprodução novamente." else mutableState.value.error)
            }
        })
    }

    /** Fetch a snapshot even when the SDK connection still claims to be connected. */
    fun refresh(force: Boolean = false) {
        val appRemote = remote
        if (appRemote?.isConnected != true) {
            if (mutableState.value.connecting &&
                SystemClock.elapsedRealtime() - connectionStartedAtMs < 15_000) return
            if (remote != null || mutableState.value.connecting || mutableState.value.connected) disconnect()
            connect()
            return
        }
        val ticket = refreshPolicy.begin(SystemClock.elapsedRealtime(), force) ?: return
        val attempt = generation
        appRemote.playerApi.getPlayerState().setResultCallback { player ->
            if (attempt == generation && refreshPolicy.finish(ticket)) {
                applyPlayerState(appRemote, player, attempt)
            }
        }.setErrorCallback {
            if (attempt == generation && refreshPolicy.finish(ticket)) {
                disconnect()
                // Automatic recovery must not open a new Spotify authorization screen.
                connect()
            }
        }
    }

    private fun applyPlayerState(appRemote: SpotifyAppRemote, player: PlayerState, attempt: Int) {
        stateRevision++
        val track = player.track?.let {
            MusicTrack(it.uri, it.name, it.artists.joinToString(", ") { artist -> artist.name }, it.album.name, it.duration)
        }
        val previous = mutableState.value
        val changed = previous.track?.uri != track?.uri
        mutableState.value = PlaybackState(
            connected = true, track = track, paused = player.isPaused,
            cover = if (changed) null else previous.cover,
            canSeek = player.playbackRestrictions.canSeek,
            canSkipNext = player.playbackRestrictions.canSkipNext,
            canSkipPrevious = player.playbackRestrictions.canSkipPrev,
            anchor = PlaybackAnchor(player.playbackPosition, SystemClock.elapsedRealtime(),
                if (player.isPaused) 0f else player.playbackSpeed, track?.durationMs ?: 0),
        )
        if (changed && track != null) player.track?.imageUri?.let { imageUri ->
            appRemote.imagesApi.getImage(imageUri).setResultCallback { bitmap ->
                if (attempt == generation && mutableState.value.track?.uri == track.uri) {
                    mutableState.value = mutableState.value.copy(cover = bitmap)
                }
            }.setErrorCallback { /* Missing artwork does not stop the player. */ }
        }
    }

    /** The SDK remains authoritative; Web API supplies display data while it is disconnected. */
    fun applyWebPlayback(snapshot: WebPlayback?, expectedRevision: Long) {
        if (stateRevision != expectedRevision || remote?.isConnected == true) return
        val current = mutableState.value
        val track = snapshot?.track
        mutableState.value = current.copy(connected = false, track = track, cover = null,
            paused = snapshot?.playing != true, canSeek = false, canSkipNext = false, canSkipPrevious = false,
            anchor = PlaybackAnchor(snapshot?.progressMs ?: 0L,
                snapshot?.observedAtMs ?: SystemClock.elapsedRealtime(),
                if (snapshot?.playing == true && track != null) 1f else 0f, track?.durationMs ?: 0L))
    }

    fun disconnect() {
        stateRevision++
        refreshPolicy.reset()
        generation++
        subscription?.cancel()
        subscription = null
        remote?.let(SpotifyAppRemote::disconnect)
        remote = null
        val current = mutableState.value
        mutableState.value = current.copy(connected = false, connecting = false,
            anchor = current.anchor.copy(positionMs = current.anchor.positionAt(SystemClock.elapsedRealtime()),
                observedAtMs = SystemClock.elapsedRealtime(), speed = 0f))
    }

    private fun report(error: Throwable) {
        mutableState.value = mutableState.value.copy(error = error.message ?: "Não foi possível controlar a reprodução.")
    }
    fun clear() { disconnect(); mutableState.value = PlaybackState() }
    fun play(uri: String) { remote?.playerApi?.play(uri)?.setErrorCallback(::report) }
    fun toggle() {
        remote?.playerApi?.let { api ->
            (if (mutableState.value.paused) api.resume() else api.pause()).setErrorCallback(::report)
        }
    }
    fun next() { if (mutableState.value.canSkipNext) remote?.playerApi?.skipNext()?.setErrorCallback(::report) }
    fun previous() { if (mutableState.value.canSkipPrevious) remote?.playerApi?.skipPrevious()?.setErrorCallback(::report) }
    fun seek(positionMs: Long, resumeIfPaused: Boolean = false) {
        val current = mutableState.value
        val clamped = positionMs.coerceIn(0L, current.track?.durationMs?.coerceAtLeast(0L) ?: Long.MAX_VALUE)
        if (current.canSeek) {
            remote?.playerApi?.let { api ->
                api.seekTo(clamped).setErrorCallback(::report)
                if (resumeIfPaused && current.paused) {
                    api.resume().setErrorCallback(::report)
                }
                val playing = !current.paused || resumeIfPaused
                mutableState.value = current.copy(
                    paused = !playing,
                    anchor = current.anchor.copy(
                        positionMs = clamped,
                        observedAtMs = SystemClock.elapsedRealtime(),
                        speed = if (playing) 1f else 0f,
                    ),
                )
            }
        }
    }
    fun previewWebSeek(positionMs: Long, playing: Boolean) {
        if (remote?.isConnected == true) return
        val current = mutableState.value
        val duration = current.track?.durationMs?.coerceAtLeast(0L) ?: 0L
        val clamped = positionMs.coerceIn(0L, duration)
        mutableState.value = current.copy(
            paused = !playing,
            anchor = PlaybackAnchor(clamped, SystemClock.elapsedRealtime(), if (playing && current.track != null) 1f else 0f, duration),
        )
    }
}
