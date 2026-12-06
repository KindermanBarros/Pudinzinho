package com.kinderman.pudinzinho.data.spotify

import android.content.ComponentName
import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSessionManager
import android.provider.Settings
import android.service.notification.NotificationListenerService

/** Reads active Android media session duration when Spotify SDK and Web API are unavailable. */
class SpotifyNotificationListenerService : NotificationListenerService() {
    companion object {
        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners") ?: return false
            val component = ComponentName(context, SpotifyNotificationListenerService::class.java).flattenToString()
            return flat.split(':').any { it.equals(component, ignoreCase = true) }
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
            val component = ComponentName(context, SpotifyNotificationListenerService::class.java)
            val sessions = runCatching { manager.getActiveSessions(component) }.getOrNull().orEmpty()
            return sessions.firstOrNull { it.packageName == "com.spotify.music" } ?: sessions.firstOrNull()
        }
    }
}
