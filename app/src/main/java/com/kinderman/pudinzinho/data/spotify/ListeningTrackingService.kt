package com.kinderman.pudinzinho.data.spotify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.core.content.edit
import com.kinderman.pudinzinho.MainActivity
import com.kinderman.pudinzinho.PudinzinhoApplication
import com.kinderman.pudinzinho.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Keeps SDK observations alive independently of the Activity, without Web playback polling. */
class ListeningTrackingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val container get() = (application as PudinzinhoApplication).container
    private var started = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            setEnabled(this, false)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!isEnabled(this) || !notificationsAllowed(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) {
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel(CHANNEL,
                getString(R.string.background_stats_title), NotificationManager.IMPORTANCE_LOW))
            val open = PendingIntent.getActivity(this, 0,
                Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val stop = PendingIntent.getService(this, 1, Intent(this, javaClass).setAction(STOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            startForeground(ID, NotificationCompat.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_launcher_plum)
                .setContentTitle(getString(R.string.background_stats_title))
                .setContentText(getString(R.string.background_stats_notification))
                .setContentIntent(open).setOngoing(true).setSilent(true)
                .addAction(0, getString(R.string.background_stats_stop), stop).build())
            started = true
            _active.value = true
            container.player.acquire(this)
            container.sdkListening.acquireObservation(this, container.player.observations)
            scope.launch {
                while (isActive) {
                    container.player.refresh()
                    delay(10_000)
                }
            }
            scope.launch {
                while (isActive) {
                    container.sdkListening.refresh()
                    container.sdkListening.sync()
                    container.insights.refreshLocal()
                    delay(30_000)
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        scope.cancel()
        _active.value = false
        if (started) {
            container.sdkListening.releaseObservation(this)
            container.player.release(this)
        }
        super.onDestroy()
    }

    companion object {
        private val _active = kotlinx.coroutines.flow.MutableStateFlow(false)
        val active: kotlinx.coroutines.flow.StateFlow<Boolean> = _active
        private const val CHANNEL = "listening-statistics"
        private const val ID = 62003
        private const val STOP = "com.kinderman.pudinzinho.STOP_STATISTICS"
        private fun preferences(context: Context) =
            context.getSharedPreferences("background-statistics", Context.MODE_PRIVATE)
        fun isEnabled(context: Context): Boolean = preferences(context).getBoolean("enabled", true)
        fun notificationsAllowed(context: Context): Boolean = Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        fun setEnabled(context: Context, enabled: Boolean) {
            preferences(context).edit { putBoolean("enabled", enabled) }
            if (enabled) startIfAllowed(context)
            else context.stopService(Intent(context, ListeningTrackingService::class.java))
        }
        /** Call only from visible UI; Android retains control over service/process lifetime. */
        fun startIfAllowed(context: Context) {
            val app = context.applicationContext as PudinzinhoApplication
            if (active.value || !isEnabled(context) || !notificationsAllowed(context) || !app.container.player.isReady) return
            runCatching { ContextCompat.startForegroundService(context,
                Intent(context, ListeningTrackingService::class.java)) }
        }
    }
}
