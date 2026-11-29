package com.kinderman.pudinzinho.data

import android.content.Context
import android.graphics.Bitmap
import android.os.SystemClock
import com.kinderman.pudinzinho.BuildConfig
import com.kinderman.pudinzinho.core.PlaybackAnchor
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
    private var generation = 0

    fun connect() {
        if (remote?.isConnected == true || mutableState.value.connecting) return
        if (BuildConfig.SPOTIFY_CLIENT_ID.isBlank()) return
        if (!SpotifyAppRemote.isSpotifyInstalled(context)) {
            mutableState.value = mutableState.value.copy(error = "Instale o Spotify para conectar a reprodução.")
            return
        }
        val attempt = ++generation
        mutableState.value = mutableState.value.copy(connecting = true, error = null)
        val params = ConnectionParams.Builder(BuildConfig.SPOTIFY_CLIENT_ID)
            .setRedirectUri(BuildConfig.SPOTIFY_REDIRECT_URI).showAuthView(true).build()
        SpotifyAppRemote.connect(context, params, object : Connector.ConnectionListener {
            override fun onConnected(appRemote: SpotifyAppRemote) {
                if (attempt != generation) { SpotifyAppRemote.disconnect(appRemote); return }
                remote = appRemote
                mutableState.value = mutableState.value.copy(connected = true, connecting = false)
                val updates = appRemote.playerApi.subscribeToPlayerState()
                subscription = updates
                updates.setEventCallback { player ->
                    if (attempt != generation) return@setEventCallback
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
                    error = "Abra o Spotify e tente conectar a reprodução novamente.")
            }
        })
    }

    fun disconnect() {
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
    fun seek(positionMs: Long) {
        if (mutableState.value.canSeek) remote?.playerApi?.seekTo(positionMs)?.setErrorCallback(::report)
    }
}
