package com.kinderman.pudinzinho.data

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.IBinder
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.ScrollView
import com.kinderman.pudinzinho.MainActivity
import com.kinderman.pudinzinho.PudinzinhoApplication
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.LyricsDocument
import com.kinderman.pudinzinho.core.LyricsTimeline
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Explicitly user-started, non-sticky service; no overlay or polling after stop/logout. */
class FloatingLyricsService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val container get() = (application as PudinzinhoApplication).container
    private val windows get() = requireNotNull(getSystemService(WindowManager::class.java))
    private val notifications get() = requireNotNull(getSystemService(NotificationManager::class.java))
    private var panel: LinearLayout? = null
    private var title: TextView? = null
    private var verse: TextView? = null
    private var scroll: ScrollView? = null
    private var modeButton: Button? = null
    private var fullLyrics = false
    private var minimized = false
    private var partnerId: String? = null
    private var pollJob: Job? = null
    private var tickerJob: Job? = null
    private var snapshot: WebPlayback? = null
    private var document: LyricsDocument? = null
    private var lyricsUri: String? = null
    private var status = "Buscando a música atual…"

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) { stopSelf(); return START_NOT_STICKY }
        if (!Settings.canDrawOverlays(this) || !notifications.areNotificationsEnabled() ||
            container.auth.syncState().partner == null) {
            stopSelf(); return START_NOT_STICKY
        }
        if (pollJob == null) {
            notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Letra flutuante", NotificationManager.IMPORTANCE_LOW))
            partnerId = container.auth.state.value.partner?.spotifyId
            startForeground(ID, notification())
            mutableActive.value = true
            minimized = false
            if (!showPanel()) { stopSelf(); return START_NOT_STICKY }
            pollJob = scope.launch { poll() }
            tickerJob = scope.launch {
                while (isActive) {
                    if (!Settings.canDrawOverlays(this@FloatingLyricsService) || !notifications.areNotificationsEnabled() ||
                        container.auth.state.value.partner?.spotifyId != partnerId) {
                        stopSelf()
                        break
                    }
                    render()
                    delay(350)
                }
            }
        } else if (intent?.action == TOGGLE) {
            togglePanel()
        }
        return START_NOT_STICKY
    }

    private suspend fun poll() {
        var nextDelay = 15_000L
        while (currentCoroutineContext().isActive) {
            try {
                val fresh = container.spotify.playback()
                val track = fresh?.track
                if (track?.uri != lyricsUri) {
                    document = null
                    lyricsUri = null
                    scroll?.scrollTo(0, 0)
                }
                if (container.auth.state.value.partner?.spotifyId != partnerId) { stopSelf(); return }
                snapshot = fresh
                status = if (track == null) "Nenhuma música tocando." else if (lyricsUri == track.uri) "Letra indisponível." else "Buscando a letra…"
                if (track != null && lyricsUri != track.uri) {
                    document = container.lyrics.find(track)
                    lyricsUri = track.uri
                    status = if (document == null) "Letra indisponível." else ""
                }
                nextDelay = 15_000L
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                snapshot = null
                document = null
                lyricsUri = null
                status = "Não foi possível atualizar o Spotify. Tentando novamente."
                nextDelay = if (e is HttpFailure && e.status == 429)
                    (e.retryAfter?.toLongOrNull() ?: 30L).coerceIn(15L, 86_400L) * 1000L else 30_000L
            }
            delay(nextDelay)
        }
    }

    private fun render() {
        val current = snapshot
        val track = current?.track
        title?.text = if (track == null) "Pudinzinho · Letra" else "${track.title} — ${track.artist}"
        if (current == null || track == null) { verse?.text = status; return }
        if (fullLyrics) {
            val content = document?.let { if (it.instrumental) "Música instrumental" else it.plainText.ifBlank { it.lines.joinToString("\n") { line -> line.text } } }
                ?.take(100_000) ?: status.ifBlank { "Letra indisponível." }
            if (verse?.text?.toString() != content) { verse?.text = content; scroll?.scrollTo(0, 0) }
            return
        }
        val lines = document?.lines.orEmpty()
        val position = (current.progressMs + if (current.playing)
            (SystemClock.elapsedRealtime() - current.observedAtMs).coerceAtLeast(0) else 0L).coerceAtMost(track.durationMs)
        val offset = container.preferences.getLong("offset:${track.uri}", 0)
        val index = LyricsTimeline.activeLine(lines, position, offset)
        verse?.text = when {
            document?.instrumental == true -> "Música instrumental"
            lines.isEmpty() -> if (document != null) "Letra sem sincronização disponível." else status.ifBlank { "Letra indisponível." }
            index !in lines.indices -> "Aguardando o primeiro verso…"
            else -> lines[index].text.ifBlank { "♪" }
        }
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()
    private fun showPanel(): Boolean {
        if (panel != null) return true
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(22).toFloat()
                setColor(Color.rgb(46, 26, 48))
                setStroke(dp(1), Color.rgb(179, 123, 160))
            }
        }
        title = TextView(this).apply { setTextColor(Color.rgb(244, 199, 226)); textSize = 14f; maxLines = 2 }
        verse = TextView(this).apply { setTextColor(Color.WHITE); textSize = 20f; maxLines = 5; setPadding(0, dp(8), 0, dp(8)) }
        root.addView(requireNotNull(title))
        scroll = ScrollView(this).apply { addView(requireNotNull(verse)); isFillViewport = false }
        root.addView(requireNotNull(scroll), LinearLayout.LayoutParams(-1, if (fullLyrics) dp(200) else -2))
        modeButton = Button(this).apply { text = if (fullLyrics) "Letra sincronizada" else "Letra completa"; setOnClickListener { toggleLyricsMode() } }
        root.addView(requireNotNull(modeButton))
        verse?.maxLines = if (fullLyrics) Int.MAX_VALUE else 5
        val controls = LinearLayout(this)
        controls.addView(Button(this).apply { text = "Minimizar"; setOnClickListener { togglePanel() } },
            LinearLayout.LayoutParams(0, -2, 1f))
        controls.addView(Button(this).apply { text = "Desativar"; setOnClickListener { stopSelf() } },
            LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(controls)
        val width = minOf(dp(340), resources.displayMetrics.widthPixels - dp(24))
        val params = WindowManager.LayoutParams(width, -2, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(64)
        }
        return runCatching { windows.addView(root, params); panel = root; render() }.isSuccess
    }

    private fun hidePanel() {
        panel?.let { runCatching { windows.removeView(it) } }
        panel = null; title = null; verse = null; scroll = null; modeButton = null
    }

    private fun toggleLyricsMode() {
        fullLyrics = !fullLyrics
        verse?.maxLines = if (fullLyrics) Int.MAX_VALUE else 5
        scroll?.let { view -> view.layoutParams = LinearLayout.LayoutParams(-1, if (fullLyrics) dp(200) else -2); view.scrollTo(0, 0) }
        modeButton?.text = if (fullLyrics) "Letra sincronizada" else "Letra completa"
        render()
    }

    private fun togglePanel() {
        minimized = !minimized
        if (minimized) hidePanel() else if (!showPanel()) { stopSelf(); return }
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            stopSelf(); return
        }
        notifications.notify(ID, notification())
    }

    private fun notification(): Notification {
        fun action(value: String, request: Int) = PendingIntent.getService(this, request,
            Intent(this, FloatingLyricsService::class.java).setAction(value),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.icon_pudding)
            .setContentTitle("Letra flutuante · Pudinzinho")
            .setContentText(if (minimized) "Minimizada" else "Ativa sobre outros aplicativos")
            .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
            .addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, R.drawable.icon_pudding),
                if (minimized) "Mostrar" else "Minimizar", action(TOGGLE, 1)).build())
            .addAction(Notification.Action.Builder(android.graphics.drawable.Icon.createWithResource(this, R.drawable.icon_pudding),
                "Desativar", action(STOP, 2)).build()).build()
    }

    override fun onDestroy() {
        scope.cancel()
        hidePanel()
        mutableActive.value = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        private const val CHANNEL = "floating_lyrics"
        private const val ID = 413
        private const val TOGGLE = "com.kinderman.pudinzinho.FLOATING_LYRICS_TOGGLE"
        private const val STOP = "com.kinderman.pudinzinho.FLOATING_LYRICS_STOP"
        private val mutableActive = MutableStateFlow(false)
        val active = mutableActive.asStateFlow()
    }
}
