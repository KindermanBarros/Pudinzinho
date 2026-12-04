package com.kinderman.pudinzinho.ui.floating

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri

@Composable
fun FloatingLyricsSettings(connected: Boolean) {
    val context = LocalContext.current
    val active by FloatingLyricsService.active.collectAsState()
    fun start() {
        runCatching {
            ContextCompat.startForegroundService(context, Intent(context, FloatingLyricsService::class.java))
        }.onFailure {
            Toast.makeText(context, "Não foi possível ativar a letra flutuante.", Toast.LENGTH_LONG).show()
        }
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted && connected && Settings.canDrawOverlays(context)) start()
        else Toast.makeText(context, "A notificação é necessária para controlar e encerrar a janela.", Toast.LENGTH_LONG).show()
    }
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Letra flutuante", style = MaterialTheme.typography.titleMedium)
            Text(
                "Mostra a letra sobre outros aplicativos. Use a notificação para minimizar, restaurar ou desligar. Requer acesso ao Spotify.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Switch(
            checked = active,
            modifier = Modifier.semantics { contentDescription = "Ativar letra flutuante" },
            enabled = connected || active,
            onCheckedChange = { enabled ->
                if (!enabled) {
                    context.stopService(Intent(context, FloatingLyricsService::class.java))
                } else if (!Settings.canDrawOverlays(context)) {
                    runCatching {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri())
                        )
                    }
                    Toast.makeText(context, "Autorize a sobreposição e volte para ativar a letra.", Toast.LENGTH_LONG).show()
                } else if (Build.VERSION.SDK_INT >= 33 &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    start()
                }
            },
        )
    }
}
