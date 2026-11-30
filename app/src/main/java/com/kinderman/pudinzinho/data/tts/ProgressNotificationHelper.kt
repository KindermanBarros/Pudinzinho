package com.kinderman.pudinzinho.data.tts

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.kinderman.pudinzinho.MainActivity
import com.kinderman.pudinzinho.R

/**
 * Manages determinate progress notifications (with ETA and Cancel actions)
 * for TTS model downloads and whole-book audiobook pre-rendering.
 */
object ProgressNotificationHelper {
    const val CHANNEL_ID = "pudinzinho_tasks"
    const val NOTIFICATION_ID_MODEL_DOWNLOAD = 4101
    const val NOTIFICATION_ID_BOOK_PRERENDER = 4102
    const val NOTIFICATION_ID_NARRATION = 4103

    private const val MIN_UPDATE_INTERVAL_MS = 500L
    private var lastDownloadNotifyMs = 0L
    private var lastPreRenderNotifyMs = 0L
    private var lastNarrationPercent = -1

    @SuppressLint("MissingPermission")
    fun notifyNarrationGeneration(context: Context, progress: Float) {
        if (!canPostNotifications(context)) return
        val percent = (progress.coerceIn(0f, 1f) * 100).toInt()
        if (percent == lastNarrationPercent) return
        ensureChannel(context)
        val cancelIntent = PendingIntent.getService(
            context,
            3,
            Intent(context, AudiobookMediaService::class.java).apply {
                action = AudiobookMediaService.ACTION_CANCEL_GENERATION
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(context.getString(R.string.reader_synthesizing))
            .setContentText(context.getString(R.string.reader_generation_percent, percent))
            .setProgress(100, percent, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppPendingIntent(context))
            .addAction(0, context.getString(R.string.reader_cancel_generation), cancelIntent)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_NARRATION, notification)
        lastNarrationPercent = percent
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= 26) {
            val mgr = context.getSystemService(NotificationManager::class.java) ?: return
            if (mgr.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Downloads e audiolivros",
                    NotificationManager.IMPORTANCE_LOW,
                ).apply {
                    description = "Progresso de downloads de voz e pré-geração de audiolivros"
                    setShowBadge(false)
                }
                mgr.createNotificationChannel(channel)
            }
        }
    }

    fun canPostNotifications(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 33) return true
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun buildDownloadNotification(
        context: Context,
        title: String,
        downloadedBytes: Long,
        totalBytes: Long,
        etaText: String?,
    ): Notification {
        ensureChannel(context)
        val dlMb = (downloadedBytes / (1024L * 1024L)).toInt()
        val totMb = (totalBytes / (1024L * 1024L)).toInt().coerceAtLeast(1)
        val pct = if (totalBytes > 0L) ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100) else 0
        val progress = if (totalBytes > 0L) ((downloadedBytes * 1000L) / totalBytes).toInt().coerceIn(0, 1000) else 0
        val etaSuffix = if (!etaText.isNullOrBlank()) " · Restante: $etaText" else ""

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Baixando modelo · $title")
            .setContentText("$dlMb MB / $totMb MB ($pct%)$etaSuffix")
            .setProgress(1000, progress, totalBytes <= 0L)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppPendingIntent(context))
            .addAction(0, "Cancelar", cancelPendingIntent(context, TtsBackgroundTaskService.ACTION_CANCEL_DOWNLOAD, 1))
            .build()
    }

    fun buildPreRenderNotification(
        context: Context,
        bookTitle: String,
        completedParagraphs: Int,
        totalParagraphs: Int,
        progress: Float,
        etaText: String?,
    ): Notification {
        ensureChannel(context)
        val pct = (progress.coerceIn(0f, 1f) * 100f).toInt()
        val bar = (progress.coerceIn(0f, 1f) * 1000f).toInt()
        val etaSuffix = if (!etaText.isNullOrBlank()) " · Restante: $etaText" else ""

        return NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle("Gerando audiolivro · $bookTitle")
            .setContentText("Parágrafo $completedParagraphs/$totalParagraphs ($pct%)$etaSuffix")
            .setProgress(1000, bar, false)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppPendingIntent(context))
            .addAction(0, "Cancelar", cancelPendingIntent(context, TtsBackgroundTaskService.ACTION_CANCEL_PRERENDER, 2))
            .build()
    }

    @SuppressLint("MissingPermission")
    fun notifyModelDownload(
        context: Context,
        title: String,
        downloadedBytes: Long,
        totalBytes: Long,
        etaText: String?,
        force: Boolean = false,
    ) {
        if (!canPostNotifications(context)) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastDownloadNotifyMs < MIN_UPDATE_INTERVAL_MS) return
        lastDownloadNotifyMs = now
        val notif = buildDownloadNotification(context, title, downloadedBytes, totalBytes, etaText)
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_MODEL_DOWNLOAD, notif) }
    }

    @SuppressLint("MissingPermission")
    fun notifyModelDownloadFinished(context: Context, title: String, success: Boolean, error: String? = null) {
        if (!canPostNotifications(context)) return
        ensureChannel(context)
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(if (success) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentTitle(if (success) "Modelo pronto · $title" else "Falha no download · $title")
            .setContentText(if (success) "Pronto para narração offline." else (error ?: "Tente novamente."))
            .setOngoing(false)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent(context))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_MODEL_DOWNLOAD, notif) }
    }

    @SuppressLint("MissingPermission")
    fun notifyBookPreRender(
        context: Context,
        bookTitle: String,
        completedParagraphs: Int,
        totalParagraphs: Int,
        progress: Float,
        etaText: String?,
        force: Boolean = false,
    ) {
        if (!canPostNotifications(context)) return
        val now = SystemClock.elapsedRealtime()
        if (!force && now - lastPreRenderNotifyMs < MIN_UPDATE_INTERVAL_MS) return
        lastPreRenderNotifyMs = now
        val notif = buildPreRenderNotification(context, bookTitle, completedParagraphs, totalParagraphs, progress, etaText)
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_BOOK_PRERENDER, notif) }
    }

    @SuppressLint("MissingPermission")
    fun notifyBookPreRenderFinished(context: Context, bookTitle: String, totalParagraphs: Int, success: Boolean, error: String? = null) {
        if (!canPostNotifications(context)) return
        ensureChannel(context)
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(if (success) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_notify_error)
            .setContentTitle(if (success) "Audiolivro pronto · $bookTitle" else "Pré-geração interrompida · $bookTitle")
            .setContentText(
                if (success) "$totalParagraphs parágrafos prontos para ouvir offline."
                else (error ?: "Você pode retomar de onde parou."),
            )
            .setOngoing(false)
            .setAutoCancel(true)
            .setContentIntent(openAppPendingIntent(context))
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_BOOK_PRERENDER, notif) }
    }

    fun cancelNotification(context: Context, notificationId: Int) {
        if (notificationId == NOTIFICATION_ID_NARRATION) lastNarrationPercent = -1
        runCatching { NotificationManagerCompat.from(context).cancel(notificationId) }
    }

    private fun openAppPendingIntent(context: Context): PendingIntent {
        val intent = Intent().apply {
            component = ComponentName(context, MainActivity::class.java)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    private fun cancelPendingIntent(context: Context, action: String, requestCode: Int): PendingIntent {
        val intent = Intent(action).apply {
            component = ComponentName(context, TtsBackgroundTaskService::class.java)
        }
        return PendingIntent.getService(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}
