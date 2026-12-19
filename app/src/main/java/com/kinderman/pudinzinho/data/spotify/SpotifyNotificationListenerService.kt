package com.kinderman.pudinzinho.data.spotify

import android.content.ComponentName
import android.content.Context
import android.app.NotificationManager
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.os.Build
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log

/** Reads active Android media session duration when Spotify SDK and Web API are unavailable. */
class SpotifyNotificationListenerService : NotificationListenerService() {
    override fun onListenerDisconnected() {
        runCatching { requestRebind(component(this)) }
            .onFailure { Log.w(TAG, "Failed to request notification listener rebind: ${it::class.java.simpleName}") }
    }

    companion object {
        private const val TAG = "SpotifyMediaListener"
        private const val SPOTIFY_PACKAGE = "com.spotify.music"

        fun component(context: Context) = ComponentName(context, SpotifyNotificationListenerService::class.java)

        fun isEnabled(context: Context): Boolean {
            val listener = component(context)
            val grantedByManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                runCatching {
                    context.getSystemService(NotificationManager::class.java)
                        ?.isNotificationListenerAccessGranted(listener) == true
                }.getOrDefault(false)
            } else {
                false
            }
            if (grantedByManager) return true
            val flat = runCatching {
                Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
            }.getOrNull() ?: return false
            return flat.split(':').any { ComponentName.unflattenFromString(it.trim()) == listener }
        }

        fun activeDurationMs(context: Context): Long? {
            val preferred = activeController(context) ?: return null
            return preferred.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION)?.takeIf { it > 0L }
        }

        fun seekTo(context: Context, positionMs: Long): Boolean {
            val controller = activeController(context) ?: return false
            controller.transportControls.seekTo(positionMs.coerceAtLeast(0L))
            return true
        }

        private fun activeController(context: Context): android.media.session.MediaController? {
            if (!isEnabled(context)) return null
            val manager = context.getSystemService(MediaSessionManager::class.java) ?: return null
            val listener = component(context)
            val sessions = try {
                manager.getActiveSessions(listener)
            } catch (error: SecurityException) {
                Log.w(TAG, "Notification listener access denied for active sessions: ${error::class.java.simpleName}")
                runCatching { requestRebind(listener) }
                emptyList()
            }
            return sessions.firstOrNull { it.packageName == SPOTIFY_PACKAGE }
        }
    }
}
