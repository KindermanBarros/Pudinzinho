package com.kinderman.pudinzinho

import android.content.Intent
import android.os.Bundle
import com.kinderman.pudinzinho.data.isSpotifyCallback
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.SystemBarStyle
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.kinderman.pudinzinho.ui.PudinzinhoApp
import com.kinderman.pudinzinho.ui.PudinzinhoViewModel
import java.security.MessageDigest

class MainActivity : ComponentActivity() {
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
        enableEdgeToEdge(navigationBarStyle = SystemBarStyle.auto(
            android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        handledCallbackFingerprint = savedInstanceState?.getString(STATE_HANDLED_CALLBACK)
        handleCallback(intent)
        setContent { PudinzinhoApp(model) }
    }
    override fun onStart() { super.onStart(); model.start() }
    override fun onResume() { super.onResume(); model.resume() }
    override fun onStop() { model.stop(); super.onStop() }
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
        val fingerprint = MessageDigest.getInstance("SHA-256").digest(uri.toString().toByteArray())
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
