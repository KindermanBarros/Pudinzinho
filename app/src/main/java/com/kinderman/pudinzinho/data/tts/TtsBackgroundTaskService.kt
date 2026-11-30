package com.kinderman.pudinzinho.data.tts

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.kinderman.pudinzinho.PudinzinhoApplication

/**
 * Private foreground service (`android:exported="false"`, `dataSync`) that keeps
 * model downloads and whole-book audiobook pre-rendering alive in the background
 * and handles notification Cancel actions.
 */
class TtsBackgroundTaskService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val container = (application as PudinzinhoApplication).container
        when (intent?.action) {
            ACTION_START_DOWNLOAD -> {
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Modelo neural" }
                val dl = container.ttsModels.downloadState.value
                val notif = ProgressNotificationHelper.buildDownloadNotification(
                    this,
                    title,
                    dl.downloadedBytes,
                    dl.totalBytes,
                    dl.etaText,
                )
                startForegroundCompat(ProgressNotificationHelper.NOTIFICATION_ID_MODEL_DOWNLOAD, notif)
            }
            ACTION_START_PRERENDER -> {
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "Audiolivro" }
                val pr = container.ttsController.preRenderState.value
                val notif = ProgressNotificationHelper.buildPreRenderNotification(
                    this,
                    title,
                    pr.completedParagraphs,
                    pr.totalParagraphs.coerceAtLeast(1),
                    pr.progress,
                    pr.etaText,
                )
                startForegroundCompat(ProgressNotificationHelper.NOTIFICATION_ID_BOOK_PRERENDER, notif)
            }
            ACTION_CANCEL_DOWNLOAD -> {
                container.ttsModels.requestCancelActiveDownload()
                ProgressNotificationHelper.cancelNotification(this, ProgressNotificationHelper.NOTIFICATION_ID_MODEL_DOWNLOAD)
                stopForegroundCompat()
            }
            ACTION_CANCEL_PRERENDER -> {
                container.ttsController.cancelPreRender()
                ProgressNotificationHelper.cancelNotification(this, ProgressNotificationHelper.NOTIFICATION_ID_BOOK_PRERENDER)
                stopForegroundCompat()
            }
            ACTION_STOP -> {
                stopForegroundCompat()
            }
        }
        return START_NOT_STICKY
    }

    private fun startForegroundCompat(notificationId: Int, notification: android.app.Notification) {
        val type = if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        runCatching {
            ServiceCompat.startForeground(this, notificationId, notification, type)
        }
    }

    private fun stopForegroundCompat() {
        runCatching { ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_DETACH) }
        stopSelf()
    }

    companion object {
        const val ACTION_START_DOWNLOAD = "com.kinderman.pudinzinho.tts.START_DOWNLOAD"
        const val ACTION_START_PRERENDER = "com.kinderman.pudinzinho.tts.START_PRERENDER"
        const val ACTION_CANCEL_DOWNLOAD = "com.kinderman.pudinzinho.tts.CANCEL_DOWNLOAD"
        const val ACTION_CANCEL_PRERENDER = "com.kinderman.pudinzinho.tts.CANCEL_PRERENDER"
        const val ACTION_STOP = "com.kinderman.pudinzinho.tts.STOP_TASK"
        private const val EXTRA_TITLE = "title"

        fun startDownload(context: Context, title: String) {
            val intent = Intent(context, TtsBackgroundTaskService::class.java).apply {
                action = ACTION_START_DOWNLOAD
                putExtra(EXTRA_TITLE, title)
            }
            runCatching { context.startService(intent) }
        }

        fun startPreRender(context: Context, title: String) {
            val intent = Intent(context, TtsBackgroundTaskService::class.java).apply {
                action = ACTION_START_PRERENDER
                putExtra(EXTRA_TITLE, title)
            }
            runCatching { context.startService(intent) }
        }

        fun stop(context: Context) {
            val intent = Intent(context, TtsBackgroundTaskService::class.java).apply {
                action = ACTION_STOP
            }
            runCatching { context.startService(intent) }
        }
    }
}
