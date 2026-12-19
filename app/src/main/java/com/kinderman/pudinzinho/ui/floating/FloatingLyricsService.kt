package com.kinderman.pudinzinho.ui.floating

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.PixelFormat
import android.graphics.drawable.Icon
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.WindowInsets
import android.view.WindowManager
import androidx.compose.material3.ColorScheme
import com.kinderman.pudinzinho.PudinzinhoApplication
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.LyricsTimeline
import com.kinderman.pudinzinho.core.OverlayBounds
import com.kinderman.pudinzinho.core.TimedLyricsText
import com.kinderman.pudinzinho.core.AlbumPalette
import com.kinderman.pudinzinho.ui.theme.albumColorScheme
import com.kinderman.pudinzinho.ui.theme.bitmapAlbumPalette
import com.kinderman.pudinzinho.data.network.HttpFailure
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** User-started overlay sharing the app's SDK state; Web API is a disconnected fallback. */
class FloatingLyricsService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val container get() = (application as PudinzinhoApplication).container
    private val windows get() = requireNotNull(getSystemService(WindowManager::class.java))
    private val notifications get() = requireNotNull(getSystemService(NotificationManager::class.java))
    private var panel: FloatingLyricsView? = null
    private var albumColors: ColorScheme? = null
    private var params: WindowManager.LayoutParams? = null
    private var bounds = OverlayBounds(0, 0, 1, 1)
    private var compactBounds = bounds
    private var bubbleBounds = bounds
    private var screenWidth = 1
    private var screenHeight = 1
    private var fullLyrics = false
    private var minimized = false
    private var hidden = false
    private var panelAttached = false
    private var expanded = false
    private var started = false
    private var lyricsJob: Job? = null
    private var document: LyricsDocument? = null
    private var timedText: TimedLyricsText? = null
    private var lyricsUri: String? = null
    private var lyricsRetryAtMs = 0L
    private var lastRenderedUri: String? = null
    private var status = R.string.floating_searching_track

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        container.auth.syncState()
        if (!authorized()) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            started = true
            notifications.createNotificationChannel(
                NotificationChannel(CHANNEL, getString(R.string.floating_channel), NotificationManager.IMPORTANCE_LOW)
            )
            try {
                startForeground(ID, notification())
            } catch (_: SecurityException) {
                stopSelf()
                return START_NOT_STICKY
            } catch (_: IllegalStateException) {
                stopSelf()
                return START_NOT_STICKY
            }
            restoreGeometry()
            if (!showPanel()) {
                stopSelf()
                return START_NOT_STICKY
            }
            mutableActive.value = true
            container.player.acquire(this)
            scope.launch {
                container.player.state.collectLatest { playback ->
                    loadLyrics(playback.track)
                    render()
                }
            }
            container.sdkListening.acquireObservation(this, container.player.observations)
            scope.launch { poll() }
            scope.launch { tickLyrics() }
            scope.launch {
                container.player.state.map { it.track to it.cover }.distinctUntilChanged()
                    .collectLatest { (track, cover) ->
                        val dark = container.preferences.darkMode
                        val fallback = AlbumPalette.fromPixels(intArrayOf(), dark)
                        val (bitmap, palette, texture) = try {
                            val loaded = if (track == null) null else container.artwork.load(track, cover)
                            val usable = loaded?.takeUnless { it.isRecycled }
                            Triple(
                                usable,
                                usable?.let { bitmapAlbumPalette(it, dark) } ?: fallback,
                                usable?.let {
                                    com.kinderman.pudinzinho.ui.theme.artworkFrostTexture(it, 0.35f, 96, 96)
                                },
                            )
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            Triple(null, fallback, null)
                        }
                        albumColors = albumColorScheme(palette, dark)
                        com.kinderman.pudinzinho.ui.theme.LauncherIconSwitcher.update(palette)
                        panel?.setArtworkTexture(texture)
                        panel?.setAlbumColors(requireNotNull(albumColors))
                        render()
                    }
            }
            scope.launch {
                while (isActive) {
                    if (!authorized()) {
                        stopSelf()
                        break
                    }
                    render()
                    delay(200)
                }
            }
        } else if (intent?.action == RESTORE) {
            restorePanel()
        } else if (intent?.action == TOGGLE) {
            togglePanel()
        } else if (intent?.action == KEEP_NOTIFICATION) {
            updateNotification()
        }
        return START_NOT_STICKY
    }

    private fun authorized() = Settings.canDrawOverlays(this) && notifications.areNotificationsEnabled() &&
        (Build.VERSION.SDK_INT < 33 || checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)

    private suspend fun tickLyrics() {
        while (currentCoroutineContext().isActive) {
            val current = container.player.state.value
            val hasTimed = document?.lines?.isNotEmpty() == true && document?.instrumental != true
            if (!minimized && !hidden && !current.paused && hasTimed) {
                render()
                delay(40L)
            } else {
                delay(250L)
            }
        }
    }

    private var sdkCloudJob: kotlinx.coroutines.Job? = null

    private suspend fun poll() {
        var nextWebAtMs = 0L
        while (currentCoroutineContext().isActive) {
            container.player.refresh()
            if (sdkCloudJob?.isActive != true) sdkCloudJob = scope.launch { container.sdkListening.sync() }
            if (!container.player.state.value.connected && container.auth.state.value.partner != null &&
                SystemClock.elapsedRealtime() >= nextWebAtMs) {
                val revision = container.player.revision
                val partnerId = container.auth.state.value.partner?.spotifyId
                try {
                    val fresh = container.spotify.playback(force = false)
                    if (container.auth.state.value.partner?.spotifyId != partnerId) {
                        continue
                    }
                    container.player.applyWebPlayback(fresh, revision)
                    status = if (fresh?.track == null) R.string.floating_no_track else R.string.floating_searching_lyrics
                    nextWebAtMs = SystemClock.elapsedRealtime() + 8_000
                } catch (error: CancellationException) {
                    throw error
                } catch (error: Exception) {
                    // Keep the last confirmed track on transient failures; don't flash an empty player.
                    status = R.string.floating_retry
                    val retryMs = if (error is HttpFailure && error.status == 429) {
                        (error.retryAfter?.toLongOrNull() ?: 30L).coerceIn(5L, 86_400L) * 1000
                    } else {
                        15_000L
                    }
                    nextWebAtMs = SystemClock.elapsedRealtime() + retryMs
                }
            }
            loadLyrics(container.player.state.value.track)
            delay(5_000)
        }
    }

    private fun loadLyrics(track: MusicTrack?) {
        if (track?.uri == lyricsUri && (document != null || lyricsJob?.isActive == true ||
                SystemClock.elapsedRealtime() < lyricsRetryAtMs)
        ) return
        lyricsJob?.cancel()
        lyricsUri = track?.uri
        document = null
        timedText = null
        lyricsRetryAtMs = 0
        status = if (track == null) R.string.floating_no_track else R.string.floating_searching_lyrics
        if (track == null) return
        lyricsJob = scope.launch {
            try {
                val found = container.lyrics.find(track)
                if (lyricsUri == track.uri) {
                    document = found
                    found?.let { lyrics ->
                        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            container.lyricsAutoPublisher.publishIfNeeded(track, lyrics)
                        }
                    }
                    timedText = found?.lines?.takeIf { it.isNotEmpty() }?.let { TimedLyricsText.from(it) }
                    status = if (found == null) R.string.floating_unavailable else 0
                    lyricsRetryAtMs = SystemClock.elapsedRealtime() + 60_000
                }
            } catch (error: CancellationException) {
                throw error
            } catch (_: Exception) {
                status = R.string.floating_unavailable
                lyricsRetryAtMs = SystemClock.elapsedRealtime() + 30_000
            }
            render()
        }
    }

    private fun render() {
        if (minimized || hidden) return
        val current = container.player.state.value
        val track = current.track
        val doc = document?.takeIf { track?.uri == lyricsUri }
        val position = current.anchor.positionAt(SystemClock.elapsedRealtime())
        val offset = track?.let { container.preferences.lyricOffsetMs(it.uri) } ?: 0
        val active = LyricsTimeline.activeLine(doc?.lines.orEmpty(), position, offset)
        val fullText = timedText?.takeIf { doc != null && doc.lines.isNotEmpty() }
        val content = when {
            track == null -> getString(status.takeIf { it != 0 } ?: R.string.floating_no_track)
            doc?.instrumental == true -> getString(R.string.floating_instrumental)
            doc == null -> getString(status.takeIf { it != 0 } ?: R.string.floating_searching_lyrics)
            fullLyrics && fullText != null -> fullText.text
            fullLyrics || doc.lines.isEmpty() -> doc.plainText.ifBlank {
                doc.lines.joinToString("\n\n") { it.text }
            }.take(100_000)
            else -> {
                if (active !in doc.lines.indices) getString(R.string.floating_waiting_verse)
                else doc.lines[active].text.ifBlank { "♪" }
            }
        }
        val title = track?.title ?: getString(R.string.floating_title)
        val artist = track?.artist.orEmpty()
        val subtitle = if (track != null && current.paused) getString(R.string.floating_paused, artist) else artist
        val charProgress = if (doc != null && active in doc.lines.indices && doc.instrumental != true) {
            LyricsTimeline.charProgress(doc.lines, active, position, offset)
        } else null
        panel?.render(
            title,
            subtitle,
            content,
            track?.uri != lastRenderedUri || !fullLyrics,
            if (fullLyrics && doc?.instrumental != true) fullText?.ranges?.getOrNull(active) else null,
            doc?.credit,
            charProgress,
        )
        lastRenderedUri = track?.uri
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    @Suppress("DEPRECATION")
    private fun updateScreenSize() {
        if (Build.VERSION.SDK_INT >= 30) {
            val metrics = windows.currentWindowMetrics
            val insets = metrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()
            )
            screenWidth = (metrics.bounds.width() - insets.left - insets.right).coerceAtLeast(1)
            screenHeight = (metrics.bounds.height() - insets.top - insets.bottom).coerceAtLeast(1)
        } else {
            val metrics = android.util.DisplayMetrics()
            windows.defaultDisplay.getMetrics(metrics)
            screenWidth = metrics.widthPixels.coerceAtLeast(1)
            screenHeight = metrics.heightPixels.coerceAtLeast(1)
        }
    }

    private fun fit(value: OverlayBounds, bubble: Boolean = false) = value.fit(
        screenWidth,
        screenHeight,
        dp(if (bubble) 64 else 280),
        dp(if (bubble) 64 else 240),
    )

    private fun restoreGeometry() {
        updateScreenSize()
        val prefs = container.preferences
        bounds = fit(
            prefs.readFloatingBounds(
                OverlayBounds(dp(12), screenHeight - dp(460), dp(340), dp(380))
            )
        )
        compactBounds = bounds
        bubbleBounds = fit(
            prefs.readFloatingBubbleBounds(screenWidth - dp(80), screenHeight / 2, dp(64)),
            bubble = true,
        )
        fullLyrics = prefs.isFloatingFullLyrics()
    }

    private fun saveGeometry() {
        val saved = if (expanded) compactBounds else bounds
        container.preferences.saveFloatingGeometry(saved, bubbleBounds, fullLyrics)
    }

    @SuppressLint("RtlHardcoded")
    private fun showPanel(): Boolean {
        val root = FloatingLyricsView(
            this,
            onMove = { dx, dy ->
                if (minimized) bubbleBounds = bubbleBounds.move(dx, dy, screenWidth, screenHeight)
                else bounds = bounds.move(dx, dy, screenWidth, screenHeight)
                updateWindow()
            },
            onResize = { edges, dx, dy ->
                bounds = bounds.resize(edges, dx, dy, screenWidth, screenHeight, dp(280), dp(240))
                if (!expanded) compactBounds = bounds
                updateWindow()
            },
            onScale = { scaleX, scaleY ->
                bounds = bounds.scale(scaleX, scaleY, screenWidth, screenHeight, dp(280), dp(240))
                if (!expanded) compactBounds = bounds
                updateWindow()
            },
            onGestureEnd = ::saveGeometry,
            onMinimize = ::togglePanel,
            onExpand = ::toggleExpanded,
            onMode = { fullLyrics = !fullLyrics; updateMode(); saveGeometry(); render() },
            onClose = ::hidePanel,
        )
        val layout = WindowManager.LayoutParams(
            bounds.width,
            bounds.height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT,
        ).apply {
            // OverlayBounds coordinates are absolute screen-space pixels matching rawX/rawY deltas.
            gravity = Gravity.TOP or Gravity.LEFT
            x = bounds.x
            y = bounds.y
        }
        return try {
            windows.addView(root, layout)
            panelAttached = true
            panel = root
            albumColors?.let(root::setAlbumColors)
            params = layout
            updateMode()
            render()
            true
        } catch (_: WindowManager.BadTokenException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun updateMode() = panel?.setMode(minimized, expanded, fullLyrics)

    private fun updateWindow() {
        if (hidden) return
        val root = panel ?: return
        val layout = params ?: return
        val geometry = if (minimized) bubbleBounds else bounds
        layout.width = geometry.width
        layout.height = geometry.height
        layout.x = geometry.x
        layout.y = geometry.y
        try {
            if (panelAttached) {
                windows.updateViewLayout(root, layout)
            } else {
                windows.addView(root, layout)
                panelAttached = true
            }
        } catch (_: WindowManager.BadTokenException) {
            stopSelf()
        } catch (_: IllegalArgumentException) {
            stopSelf()
        } catch (_: SecurityException) {
            stopSelf()
        }
    }

    private fun toggleExpanded() {
        if (!expanded) {
            compactBounds = bounds
            bounds = fit(
                bounds.copy(
                    width = maxOf(bounds.width, dp(400)),
                    height = maxOf(bounds.height, (screenHeight * .75f).toInt()),
                )
            )
        } else {
            bounds = fit(compactBounds)
        }
        expanded = !expanded
        updateMode()
        updateWindow()
        render()
    }

    private fun hidePanel() {
        hidden = true
        saveGeometry()
        if (panelAttached) {
            panel?.let { root -> runCatching { windows.removeViewImmediate(root) } }
            panelAttached = false
        }
        updateNotification()
    }

    private fun restorePanel() {
        hidden = false
        minimized = false
        updateMode()
        updateWindow()
        render()
        updateNotification()
    }

    private fun updateNotification() {
        if (authorized()) notifications.notify(ID, notification()) else stopSelf()
    }

    private fun togglePanel() {
        if (hidden) {
            restorePanel()
            return
        }
        minimized = !minimized
        updateMode()
        updateWindow()
        render()
        updateNotification()
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateScreenSize()
        bounds = fit(bounds)
        compactBounds = fit(compactBounds)
        bubbleBounds = fit(bubbleBounds, bubble = true)
        updateWindow()
        saveGeometry()
    }

    private fun notification(): Notification {
        fun action(value: String, request: Int) = PendingIntent.getService(
            this,
            request,
            Intent(this, FloatingLyricsService::class.java).setAction(value),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val open = action(RESTORE, 0)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_floating_lyrics)
            .setContentTitle(getString(R.string.floating_notification))
            .setContentText(
                getString(
                    when {
                        hidden -> R.string.floating_hidden
                        minimized -> R.string.floating_minimized
                        else -> R.string.floating_active
                    }
                )
            )
            .setContentIntent(open)
            .setDeleteIntent(action(KEEP_NOTIFICATION, 3))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(
                Notification.Action.Builder(
                    null as Icon?,
                    getString(if (minimized || hidden) R.string.floating_restore else R.string.floating_minimize),
                    action(if (minimized || hidden) RESTORE else TOGGLE, 1),
                ).build()
            )
            .addAction(
                Notification.Action.Builder(null as Icon?, getString(R.string.floating_close), action(STOP, 2)).build()
            )
            .build()
            .apply { flags = flags or Notification.FLAG_NO_CLEAR or Notification.FLAG_ONGOING_EVENT }
    }

    override fun onDestroy() {
        scope.cancel()
        if (started) saveGeometry()
        if (panelAttached) panel?.let { runCatching { windows.removeView(it) } }
        panelAttached = false
        panel = null
        params = null
        container.sdkListening.releaseObservation(this)
        container.player.release(this)
        mutableActive.value = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "floating_lyrics"
        private const val ID = 413
        private const val RESTORE = "com.kinderman.pudinzinho.FLOATING_LYRICS_RESTORE"
        private const val TOGGLE = "com.kinderman.pudinzinho.FLOATING_LYRICS_TOGGLE"
        private const val KEEP_NOTIFICATION = "com.kinderman.pudinzinho.FLOATING_LYRICS_KEEP_NOTIFICATION"
        private const val STOP = "com.kinderman.pudinzinho.FLOATING_LYRICS_STOP"
        private val mutableActive = MutableStateFlow(false)
        val active = mutableActive.asStateFlow()
    }
}
