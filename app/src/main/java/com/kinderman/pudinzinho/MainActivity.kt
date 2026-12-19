package com.kinderman.pudinzinho

import android.content.ActivityNotFoundException
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.kinderman.pudinzinho.data.auth.isSpotifyCallback
import com.kinderman.pudinzinho.data.spotify.SpotifyNotificationListenerService
import com.kinderman.pudinzinho.ui.navigation.PudinzinhoApp
import com.kinderman.pudinzinho.ui.state.PudinzinhoViewModel
import java.security.MessageDigest

class MainActivity : ComponentActivity() {
    override fun onStop() {
        super.onStop()
        com.kinderman.pudinzinho.ui.theme.LauncherIconSwitcher.applyPending(applicationContext)
    }
    private var handledCallbackFingerprint: String? = null
    private val model: PudinzinhoViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                PudinzinhoViewModel((application as PudinzinhoApplication).container) as T
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            navigationBarStyle = SystemBarStyle.auto(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT,
            )
        )
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                (application as PudinzinhoApplication).container.player.state.collect {
                    com.kinderman.pudinzinho.data.spotify.ListeningTrackingService.startIfAllowed(this@MainActivity)
                }
            }
        }
        handledCallbackFingerprint = savedInstanceState?.getString(STATE_HANDLED_CALLBACK)
        handleCallback(intent)
        setContent {
            val prefs = (application as PudinzinhoApplication).container.preferences
            var accessEnabled by remember { mutableStateOf(SpotifyNotificationListenerService.isEnabled(this)) }
            var prompted by remember { mutableStateOf(prefs.mediaListenerPrompted) }
            LifecycleResumeEffect(Unit) {
                accessEnabled = SpotifyNotificationListenerService.isEnabled(this@MainActivity)
                onPauseOrDispose { }
            }
            val dismissPrompt: () -> Unit = {
                prefs.mediaListenerPrompted = true
                prompted = true
            }
            PudinzinhoApp(
                model = model,
                notificationAccessEnabled = accessEnabled,
                onNotificationAccessSettings = ::openNotificationAccessSettings,
                dismissNotificationAccessPrompt = dismissPrompt.takeUnless { prompted || accessEnabled },
            )
        }
    }

    private fun openNotificationAccessSettings() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val detail = Intent(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS)
                .putExtra(
                    Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME,
                    SpotifyNotificationListenerService.component(this).flattenToString(),
                )
            if (launchSettings(detail)) return
        }
        if (!launchSettings(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))) {
            model.reportError(getString(R.string.notification_access_settings_unavailable))
        }
    }

    private fun launchSettings(intent: Intent): Boolean = try {
        startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleCallback(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        outState.putString(STATE_HANDLED_CALLBACK, handledCallbackFingerprint)
        super.onSaveInstanceState(outState)
    }

    private fun handleCallback(incoming: Intent) {
        if (incoming.action != Intent.ACTION_VIEW && incoming.action != ACTION_SPOTIFY_CALLBACK) return
        val uri = incoming.data ?: return
        if (!isSpotifyCallback(uri)) return
        val fingerprint = MessageDigest.getInstance("SHA-256")
            .digest(uri.toString().toByteArray())
            .joinToString("") { "%02x".format(it) }
        if (fingerprint == handledCallbackFingerprint) return
        handledCallbackFingerprint = fingerprint
        // Preserve Android's launch intent. Save only a digest to avoid exchanging a code twice.
        model.onCallback(uri)
    }

    companion object {
        const val ACTION_SPOTIFY_CALLBACK = "com.kinderman.pudinzinho.SPOTIFY_CALLBACK"
        private const val STATE_HANDLED_CALLBACK = "spotify_handled_callback"
    }
}
