package com.kinderman.pudinzinho

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.kinderman.pudinzinho.ui.PudinzinhoApp
import com.kinderman.pudinzinho.ui.PudinzinhoViewModel

class MainActivity : ComponentActivity() {
    private val model: PudinzinhoViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T =
                PudinzinhoViewModel((application as PudinzinhoApplication).container) as T
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleCallback(intent)
        setContent { PudinzinhoApp(model) }
    }
    override fun onStart() { super.onStart(); model.start() }
    override fun onStop() { model.stop(); super.onStop() }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); handleCallback(intent) }
    private fun handleCallback(incoming: Intent) {
        if (incoming.action == Intent.ACTION_VIEW) incoming.data?.let(model::onCallback)
        // Do not exchange the same authorization code on Activity recreation.
        setIntent(Intent(this, MainActivity::class.java))
    }
}
