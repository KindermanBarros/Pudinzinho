package com.kinderman.pudinzinho

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.launch
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.kinderman.pudinzinho.data.auth.isSpotifyCallback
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
            val showMediaPermission = androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf(
                    !prefs.mediaListenerPrompted &&
                        !com.kinderman.pudinzinho.data.spotify.SpotifyNotificationListenerService.isEnabled(this)
                )
            }
            PudinzinhoApp(model)
            if (showMediaPermission.value) {
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = {
                        prefs.mediaListenerPrompted = true
                        showMediaPermission.value = false
                    },
                    title = { androidx.compose.material3.Text("Permitir leitura de mídia") },
                    text = {
                        androidx.compose.material3.Text(
                            "Para ler a duração da música pelo Android quando a API ou o SDK do Spotify não estiverem disponíveis, ative o acesso às notificações."
                        )
                    },
                    confirmButton = {
                        androidx.compose.material3.TextButton(onClick = {
                            prefs.mediaListenerPrompted = true
                            showMediaPermission.value = false
                            startActivity(Intent(android.provider.Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        }) { androidx.compose.material3.Text("Abrir configurações") }
                    },
                    dismissButton = {
                        androidx.compose.material3.TextButton(onClick = {
                            prefs.mediaListenerPrompted = true
                            showMediaPermission.value = false
                        }) { androidx.compose.material3.Text("Agora não") }
                    },
                )
            }
        }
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
