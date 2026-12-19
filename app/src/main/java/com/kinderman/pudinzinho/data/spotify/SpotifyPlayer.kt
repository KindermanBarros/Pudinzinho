package com.kinderman.pudinzinho.data.spotify

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.media.AudioManager
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.util.LruCache
import android.view.KeyEvent
import com.kinderman.pudinzinho.BuildConfig
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.ArtworkRequestPolicy
import com.kinderman.pudinzinho.core.ArtworkSource
import com.kinderman.pudinzinho.core.MemoryCardEntry
import com.kinderman.pudinzinho.core.PlaybackAnchor
import com.kinderman.pudinzinho.core.PlaybackRefreshPolicy
import com.spotify.android.appremote.api.ConnectionParams
import com.spotify.android.appremote.api.Connector
import com.spotify.android.appremote.api.SpotifyAppRemote
import com.spotify.protocol.client.Subscription
import com.spotify.protocol.types.PlayerState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.withLock

private const val APP_REMOTE_CONNECT_TIMEOUT_MS = 15_000L
private const val SPOTIFY_PLAYER_TAG = "SpotifyPlayer"

class SpotifyPlayer(private val context: Context) {
    private val mutableState = MutableStateFlow(PlaybackState())
    val state = mutableState.asStateFlow()
    private val mutableObservations = MutableStateFlow(PlaybackState())
    val observations = mutableObservations.asStateFlow()

    private val contentMutex = kotlinx.coroutines.sync.Mutex()
    private val contentCache = android.util.LruCache<String,
        Pair<Long, com.spotify.protocol.types.ListItems>>(32)

    suspend fun content(parent: com.spotify.protocol.types.ListItem? = null, offset: Int = 0):
        com.spotify.protocol.types.ListItems = contentMutex.withLock {
        val key = "${parent?.id.orEmpty()}:$offset"
        contentCache.get(key)?.takeIf { SystemClock.elapsedRealtime() - it.first < 300_000 }
            ?.let { return@withLock it.second }
        kotlinx.coroutines.withTimeout(8000) {
        check(ensureConnected(4000)) { "SDK disconnected" }
        val appRemote = checkNotNull(remote)
        val result = if (parent == null) appRemote.contentApi
            .getRecommendedContentItems(com.spotify.android.appremote.api.ContentApi.ContentType.DEFAULT)
        else appRemote.contentApi.getChildrenOfItem(parent, 20, offset.coerceIn(0, 500))
        val items = result.awaitSdk()
        check(remote === appRemote && isReady) { "SDK connection changed" }
        contentCache.put(key, SystemClock.elapsedRealtime() to items)
        items
        }
    }

    fun playContent(item: com.spotify.protocol.types.ListItem) {
        if (item.playable) remote?.contentApi?.playContentItem(item)?.setErrorCallback(::report)
    }

    private val contentImageMutex = kotlinx.coroutines.sync.Mutex()

    suspend fun contentArtwork(item: com.spotify.protocol.types.ListItem): Bitmap? {
        val image = item.imageUri ?: return null
        return imageArtwork(image, "content:${image.raw}")
    }

    private val trackImages = LruCache<String, com.spotify.protocol.types.ImageUri>(128)

    suspend fun trackArtwork(uri: String): Bitmap? {
        coverCache.get(uri)?.takeUnless { it.isRecycled }?.let { return it }
        val image = trackImages.get(uri) ?: return null
        return imageArtwork(image, uri)
    }

    private suspend fun imageArtwork(image: com.spotify.protocol.types.ImageUri, key: String): Bitmap? {
        return try {
            withTimeoutOrNull(5000) {
                contentImageMutex.lock()
                try {
                    val cached = coverCache.get(key)?.takeUnless { it.isRecycled }
                    if (cached != null) return@withTimeoutOrNull cached
                    val appRemote = remote?.takeIf { it.isConnected } ?: return@withTimeoutOrNull null
                    if (!artworkRequests.begin(key, SystemClock.elapsedRealtime())) return@withTimeoutOrNull null
                    var success = false
                    try {
                        val bitmap = appRemote.imagesApi.getImage(image).awaitSdk()
                        if (remote !== appRemote || bitmap.isRecycled) return@withTimeoutOrNull null
                        coverCache.put(key, bitmap)
                        success = true
                        bitmap
                    } finally { artworkRequests.finish(key, success, SystemClock.elapsedRealtime()) }
                } finally { contentImageMutex.unlock() }
            }
        } catch (error: kotlinx.coroutines.CancellationException) { throw error }
        catch (_: Exception) { null }
    }

    private suspend fun <T> com.spotify.protocol.client.CallResult<T>.awaitSdk(): T =
        kotlinx.coroutines.suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation { cancel() }
            setResultCallback { if (continuation.isActive) continuation.resumeWith(Result.success(it)) }
            setErrorCallback { if (continuation.isActive) continuation.resumeWith(Result.failure(it)) }
        }
    private val owners = mutableSetOf<Any>()
    private val artworkRequests = ArtworkRequestPolicy()
    private val coverCache = object : LruCache<String, Bitmap>(8 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private var remote: SpotifyAppRemote? = null
    private var playerStateReady = false
    val isConnected: Boolean get() = remote?.isConnected == true
    val isReady: Boolean get() = isConnected && playerStateReady

    /** Wait for connection and initial restrictions silently; explicit connect may show authentication. */
    suspend fun ensureConnected(timeoutMs: Long = 8_000): Boolean {
        if (isReady) return true
        connect(showAuthView = false, force = true)
        if (!mutableState.value.connecting && !isConnected) return false
        withTimeoutOrNull(timeoutMs) {
            state.first { isReady || (!it.connecting && !isConnected) }
        }
        return isReady
    }

    /** Keep App Remote alive while either the Activity or the floating service needs it. */
    fun acquire(owner: Any) {
        owners.add(owner)
        connect()
    }

    fun release(owner: Any) {
        owners.remove(owner)
        if (owners.isEmpty()) disconnect()
    }

    private var subscription: Subscription<PlayerState>? = null
    private var contextSubscription: Subscription<com.spotify.protocol.types.PlayerContext>? = null
    private var stateRevision = 0L
    val revision get() = stateRevision
    private var generation = 0
    private var connectionStartedAtMs = 0L
    private var nextConnectAtMs = 0L
    private var foregroundHandoffUntilMs = 0L

    /** App Remote can need a new snapshot after the Activity regains focus. */
    internal fun beginForegroundPlaybackHandoff(nowMs: Long = SystemClock.elapsedRealtime()) {
        if (!isReady && mutableState.value.track != null) {
            foregroundHandoffUntilMs = nowMs + APP_REMOTE_CONNECT_TIMEOUT_MS
        }
    }

    private data class PendingSeek(
        val request: Long,
        val uri: String,
        val positionMs: Long,
        val accepted: Boolean = false,
    )

    private var playRequest = 0L
    private var pendingSeek: PendingSeek? = null
    private val refreshPolicy = PlaybackRefreshPolicy()
    private var lastKnownPlaybackSpeed = 1f

    fun connect(showAuthView: Boolean = false, force: Boolean = false) {
        if (remote?.isConnected == true) return
        val now = SystemClock.elapsedRealtime()
        if (mutableState.value.connecting) {
            if (now - connectionStartedAtMs < APP_REMOTE_CONNECT_TIMEOUT_MS) return
            disconnect()
        }
        if (remote != null || mutableState.value.connected) disconnect()
        if (!showAuthView && !force && now < nextConnectAtMs) return
        if (BuildConfig.SPOTIFY_CLIENT_ID.isBlank()) {
            Log.w(SPOTIFY_PLAYER_TAG, "Missing SPOTIFY_CLIENT_ID; skipping App Remote connect.")
            return
        }
        if (!SpotifyAppRemote.isSpotifyInstalled(context)) {
            Log.w(SPOTIFY_PLAYER_TAG, "Spotify app is not installed; skipping App Remote connect.")
            if (showAuthView) {
                mutableState.value = mutableState.value.copy(error = "Instale o Spotify para conectar a reprodução.")
            }
            return
        }
        connectionStartedAtMs = SystemClock.elapsedRealtime()
        val attempt = ++generation
        mutableState.value = mutableState.value.copy(connected = false, connecting = true, error = null)
        val params = ConnectionParams.Builder(BuildConfig.SPOTIFY_CLIENT_ID)
            .setRedirectUri(BuildConfig.SPOTIFY_REDIRECT_URI)
            .showAuthView(showAuthView)
            .build()
        SpotifyAppRemote.connect(
            context,
            params,
            object : Connector.ConnectionListener {
                override fun onConnected(appRemote: SpotifyAppRemote) {
                    if (attempt != generation) {
                        SpotifyAppRemote.disconnect(appRemote)
                        return
                    }
                    Log.i(SPOTIFY_PLAYER_TAG, "App Remote connected.")
                    remote = appRemote
                    nextConnectAtMs = 0L
                    mutableState.value = mutableState.value.copy(connected = true, connecting = false, error = null)
                    val updates = appRemote.playerApi.subscribeToPlayerState()
                    subscription = updates
                    updates.setEventCallback { player ->
                        if (attempt != generation) return@setEventCallback
                        refreshPolicy.onEvent()
                        applyPlayerState(appRemote, player, attempt)
                    }
                    contextSubscription = appRemote.playerApi.subscribeToPlayerContext().also { contexts ->
                        contexts.setEventCallback { playerContext ->
                            if (attempt == generation) {
                                mutableState.value = mutableState.value.copy(
                                    contextUri = playerContext.uri?.takeIf(String::isNotBlank),
                                    contextTitle = playerContext.title?.takeIf(String::isNotBlank),
                                )
                            }
                        }
                    }
                    refresh(force = true)
                    updates.setErrorCallback { error ->
                        Log.w(SPOTIFY_PLAYER_TAG, "Player state subscription failed: ${error::class.java.simpleName}")
                        if (attempt == generation) {
                            disconnect()
                            mutableState.value = mutableState.value.copy(
                                error = "Player desconectado. Conecte a reprodução novamente."
                            )
                        }
                    }
                }

                override fun onFailure(error: Throwable) {
                    Log.w(
                        SPOTIFY_PLAYER_TAG,
                        "App Remote connect failed (showAuthView=$showAuthView): " +
                            "${error::class.java.simpleName}: ${error.message.orEmpty()}",
                    )
                    if (attempt == generation) {
                        nextConnectAtMs = SystemClock.elapsedRealtime() + 15_000
                        mutableState.value = mutableState.value.copy(
                            connected = false,
                            connecting = false,
                            error = if (showAuthView) "Abra o Spotify e tente conectar a reprodução novamente." else mutableState.value.error,
                        )
                    }
                }
            },
        )
    }

    /** Fetch a snapshot even when the SDK connection still claims to be connected. */
    fun refresh(force: Boolean = false) {
        val appRemote = remote
        if (appRemote?.isConnected != true) {
            if (mutableState.value.connecting &&
                SystemClock.elapsedRealtime() - connectionStartedAtMs < APP_REMOTE_CONNECT_TIMEOUT_MS
            ) return
            if (remote != null || mutableState.value.connecting || mutableState.value.connected) disconnect()
            connect(showAuthView = false, force = force)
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
        pendingSeek?.takeIf { it.accepted && it.uri == player.track?.uri }?.let { pending ->
            pendingSeek = null
            appRemote.playerApi.seekTo(pending.positionMs).setErrorCallback(::report)
        }
        stateRevision++
        val previous = mutableState.value
        if (player.track == null && previous.track != null) {
            val now = SystemClock.elapsedRealtime()
            playerStateReady = true
            mutableState.value = previous.copy(connected = true, connecting = false, paused = true,
                canSeek = false, canSkipNext = false, canSkipPrevious = player.playbackRestrictions.canSkipPrev,
                sdkObservedAtMs = null,
                anchor = previous.anchor.copy(positionMs = previous.anchor.positionAt(now), observedAtMs = now, speed = 0f))
            mutableObservations.value = mutableState.value
            return
        }
        val track = player.track?.let {
            it.uri?.let { trackUri -> it.imageUri?.let { image -> trackImages.put(trackUri, image) } }
            MusicTrack(
                it.uri,
                it.name,
                it.artists.joinToString(", ") { artist -> artist.name },
                it.album.name,
                it.duration,
                ArtworkSource.url(it.imageUri?.raw)
                    ?: previous.track?.takeIf { old -> old.uri == it.uri }?.imageUrl,
                artists = it.artists.map { artist -> artist.name },
            )
        }
        val changed = previous.track?.uri != track?.uri
        if (changed) lastKnownPlaybackSpeed = 1f
        if (!player.isPaused && player.playbackSpeed > 0f) lastKnownPlaybackSpeed = player.playbackSpeed
        playerStateReady = true
        val observedAt = SystemClock.elapsedRealtime()
        mutableState.value = PlaybackState(
            connected = true,
            sdkObservedAtMs = observedAt,
            savedInLibrary = previous.savedInLibrary.takeIf { !changed },
            contextUri = previous.contextUri,
            contextTitle = previous.contextTitle,
            track = track,
            paused = player.isPaused,
            cover = (if (changed) coverCache.get(track?.uri.orEmpty()) else previous.cover)
                ?.takeUnless { it.isRecycled },
            canSeek = player.playbackRestrictions.canSeek,
            canSkipNext = player.playbackRestrictions.canSkipNext,
            canSkipPrevious = player.playbackRestrictions.canSkipPrev,
            anchor = PlaybackAnchor(
                player.playbackPosition,
                observedAt,
                if (player.isPaused) 0f else player.playbackSpeed,
                track?.durationMs ?: 0,
            ),
        )
        mutableObservations.value = mutableState.value
        if (changed && track != null) {
            appRemote.userApi.getLibraryState(track.uri).setResultCallback { library ->
                if (attempt == generation && mutableState.value.track?.uri == track.uri) {
                    mutableState.value = mutableState.value.copy(savedInLibrary = library.isAdded)
                }
            }.setErrorCallback { /* Optional metadata never interrupts playback. */ }
        }
        if (track != null && mutableState.value.cover == null) {
            player.track?.imageUri?.let { imageUri ->
                if (artworkRequests.begin(track.uri, SystemClock.elapsedRealtime())) {
                    appRemote.imagesApi.getImage(imageUri).setResultCallback { bitmap ->
                        if (attempt == generation) {
                            val valid = bitmap != null && !bitmap.isRecycled
                            artworkRequests.finish(track.uri, valid, SystemClock.elapsedRealtime())
                            if (valid) {
                                coverCache.put(track.uri, bitmap)
                                if (mutableState.value.track?.uri == track.uri) {
                                    mutableState.value = mutableState.value.copy(cover = bitmap)
                                }
                            }
                        }
                    }.setErrorCallback {
                        if (attempt == generation) {
                            artworkRequests.finish(track.uri, false, SystemClock.elapsedRealtime())
                        }
                    }
                }
            }
        }
    }

    /** The SDK remains authoritative; Web API supplies display data while it is disconnected. */
    fun applyWebPlayback(snapshot: WebPlayback?, expectedRevision: Long) {
        val currentTrack = mutableState.value.track
        val webTrack = snapshot?.track
        if (currentTrack != null && currentTrack.uri == webTrack?.uri && currentTrack.imageUrl.isNullOrBlank()) {
            ArtworkSource.url(webTrack.imageUrl)?.let { url ->
                mutableState.value = mutableState.value.copy(track = currentTrack.copy(imageUrl = url))
            }
        }
        if (stateRevision != expectedRevision || remote?.isConnected == true) return
        stateRevision++
        val current = mutableState.value
        val now = SystemClock.elapsedRealtime()
        if (webTrack == null && current.track != null && now < foregroundHandoffUntilMs) {
            mutableState.value = current.copy(anchor = current.anchor.copy(
                positionMs = current.anchor.positionAt(now), observedAtMs = now, speed = 0f,
            ))
            return
        }
        val track = snapshot?.track?.let { incoming ->
            if (incoming.imageUrl.isNullOrBlank() && incoming.uri == current.track?.uri) {
                incoming.copy(imageUrl = current.track.imageUrl)
            } else {
                incoming
            }
        }
        mutableState.value = current.copy(
            connected = false,
            track = track,
            cover = (if (current.track?.uri == track?.uri) current.cover else track?.uri?.let(coverCache::get))
                ?.takeUnless { it.isRecycled },
            contextUri = snapshot?.contextUri,
            contextTitle = current.contextTitle.takeIf { current.contextUri == snapshot?.contextUri },
            paused = snapshot?.playing != true,
            canSeek = false,
            canSkipNext = false,
            canSkipPrevious = false,
            anchor = PlaybackAnchor(
                snapshot?.progressMs ?: 0L,
                snapshot?.observedAtMs ?: now,
                if (snapshot?.playing == true && track != null) 1f else 0f,
                track?.durationMs ?: 0L,
            ),
        )
    }

    fun disconnect() {
        playerStateReady = false
        artworkRequests.clear()
        pendingSeek = null
        playRequest++
        stateRevision++
        refreshPolicy.reset()
        generation++
        subscription?.cancel()
        subscription = null
        contextSubscription?.cancel()
        contextSubscription = null
        remote?.let(SpotifyAppRemote::disconnect)
        remote = null
        val current = mutableState.value
        mutableState.value = current.copy(
            connected = false,
            connecting = false,
            anchor = current.anchor.copy(
                positionMs = current.anchor.positionAt(SystemClock.elapsedRealtime()),
                observedAtMs = SystemClock.elapsedRealtime(),
                speed = 0f,
            ),
        )
        mutableObservations.value = mutableState.value.copy(sdkObservedAtMs = null)
    }

    private fun report(@Suppress("UNUSED_PARAMETER") error: Throwable) {
        mutableState.value = mutableState.value.copy(error = context.getString(R.string.spotify_control_failed))
    }

    fun clear() {
        disconnect()
        coverCache.evictAll()
        foregroundHandoffUntilMs = 0L
        nextConnectAtMs = 0L
        lastKnownPlaybackSpeed = 1f
        mutableState.value = PlaybackState()
    }

    fun play(uri: String) {
        pendingSeek = null
        playRequest++
        remote?.playerApi?.play(uri)?.setErrorCallback(::report)
    }

    fun playSequence(uris: List<String>) {
        if (uris.isEmpty()) return
        val appRemote = remote ?: return
        pendingSeek = null
        val request = ++playRequest
        fun enqueue(index: Int) {
            if (index >= uris.size || request != playRequest || remote !== appRemote) return
            appRemote.playerApi.queue(uris[index])
                .setResultCallback { enqueue(index + 1) }
                .setErrorCallback(::report)
        }
        appRemote.playerApi.play(uris.first())
            .setResultCallback { enqueue(1) }
            .setErrorCallback(::report)
    }

    fun dispatchMediaKey(keyCode: Int): Boolean = runCatching {
        val manager = context.getSystemService(AudioManager::class.java) ?: return false
        val now = SystemClock.uptimeMillis()
        manager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0))
        manager.dispatchMediaKeyEvent(KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0))
        true
    }.getOrDefault(false)

    fun seekViaAndroid(positionMs: Long): Boolean =
        SpotifyNotificationListenerService.seekTo(context, positionMs)

    fun openUri(uri: String): Boolean = runCatching {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    fun playContextTrack(contextUri: String, index: Int) {
        if ((!contextUri.startsWith("spotify:playlist:") &&
                !contextUri.startsWith("spotify:album:")) || index < 0) {
            report(IllegalArgumentException("Invalid Spotify context URI"))
            return
        }
        pendingSeek = null
        playRequest++
        remote?.playerApi?.skipToIndex(contextUri, index)?.setErrorCallback(::report)
    }

    suspend fun enqueueTrack(uri: String) {
        require(SPOTIFY_TRACK_URI_REGEX.matches(uri))
        val player = checkNotNull(remote?.takeIf { it.isConnected }) { "Spotify disconnected" }
        withTimeout(5_000) { player.playerApi.queue(uri).awaitSdk() }
    }

    /** App Remote confirms the requested track before seeking; newer play requests supersede it. */
    fun playFromPosition(uri: String, startMs: Long) {
        require(SPOTIFY_TRACK_URI_REGEX.matches(uri) && startMs >= 0)
        val appRemote = remote?.takeIf { it.isConnected } ?: return
        val request = ++playRequest
        pendingSeek = PendingSeek(request, uri, startMs)
        appRemote.playerApi.play(uri).setResultCallback {
            if (pendingSeek?.request == request) {
                pendingSeek = pendingSeek?.copy(accepted = true)
                refresh(force = true)
            }
        }.setErrorCallback { error ->
            if (pendingSeek?.request == request) {
                pendingSeek = null
                report(error)
            }
        }
    }

    fun previewMemory(entry: MemoryCardEntry) {
        if (remote?.isConnected == true) return
        stateRevision++
        mutableState.value = mutableState.value.copy(
            track = MusicTrack(
                entry.trackUri,
                entry.title,
                entry.artist,
                entry.album,
                entry.durationMs,
                "file:///android_asset/memories/art/${entry.id}.jpg",
            ),
            cover = null,
            paused = false,
            anchor = PlaybackAnchor(entry.startMs, SystemClock.elapsedRealtime(), 1f, entry.durationMs),
        )
    }

    fun queue(uri: String) {
        require(SPOTIFY_TRACK_URI_REGEX.matches(uri))
        remote?.playerApi?.queue(uri)?.setErrorCallback(::report)
    }

    fun toggle() = setPaused(!mutableState.value.paused)

    fun setPaused(paused: Boolean) {
        pendingSeek = null
        remote?.playerApi?.let { api ->
            (if (paused) api.pause() else api.resume()).setErrorCallback(::report)
        }
    }

    fun next() {
        pendingSeek = null
        if (mutableState.value.canSkipNext) remote?.playerApi?.skipNext()?.setErrorCallback(::report)
    }

    fun previous() {
        pendingSeek = null
        if (mutableState.value.canSkipPrevious) remote?.playerApi?.skipPrevious()?.setErrorCallback(::report)
    }

    fun seek(positionMs: Long, resumeIfPaused: Boolean = false) {
        pendingSeek = null
        val current = mutableState.value
        val clamped = positionMs.coerceIn(0L, current.track?.durationMs?.coerceAtLeast(0L) ?: Long.MAX_VALUE)
        if (current.canSeek) {
            remote?.playerApi?.let { api ->
                refreshPolicy.onEvent()
                stateRevision++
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
                        speed = if (playing) lastKnownPlaybackSpeed else 0f,
                    ),
                )
            }
        }
    }

    fun previewWebSeek(positionMs: Long, playing: Boolean) {
        if (remote?.isConnected == true) return
        stateRevision++
        val current = mutableState.value
        val duration = current.track?.durationMs?.coerceAtLeast(0L) ?: 0L
        val clamped = positionMs.coerceIn(0L, duration)
        mutableState.value = current.copy(
            paused = !playing,
            anchor = PlaybackAnchor(
                clamped,
                SystemClock.elapsedRealtime(),
                if (playing && current.track != null) 1f else 0f,
                duration,
            ),
        )
    }
}
