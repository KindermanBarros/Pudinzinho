package com.kinderman.pudinzinho.ui.settings

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.data.spotify.ListeningTrackingService
import com.kinderman.pudinzinho.ui.components.memoryFrost

@Composable
internal fun BackgroundStatisticsSettings() {
    val context = LocalContext.current
    val title = stringResource(R.string.background_stats_title)
    var enabled by remember { mutableStateOf(ListeningTrackingService.isEnabled(context)) }
    var allowed by remember { mutableStateOf(ListeningTrackingService.notificationsAllowed(context)) }
    LifecycleResumeEffect(Unit) {
        enabled = ListeningTrackingService.isEnabled(context)
        allowed = ListeningTrackingService.notificationsAllowed(context)
        onPauseOrDispose { }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        allowed = granted
        if (granted && enabled) ListeningTrackingService.startIfAllowed(context)
    }
    Column(Modifier.fillMaxWidth()
        .memoryFrost(RoundedCornerShape(24.dp), MaterialTheme.colorScheme.primary).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium)
            Switch(enabled, onCheckedChange = {
                enabled = it
                ListeningTrackingService.setEnabled(context, it)
            }, modifier = Modifier.testTag("background-stats-switch").semantics { contentDescription = title })
        }
        Text(stringResource(R.string.background_stats_description), style = MaterialTheme.typography.bodySmall)
        if (enabled && !allowed) {
            Text(stringResource(R.string.background_stats_permission_hint), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = { permission.launch(Manifest.permission.POST_NOTIFICATIONS) }) {
                Text(stringResource(R.string.background_stats_permission))
            }
        }
    }
}
