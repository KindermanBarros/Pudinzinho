package com.kinderman.pudinzinho.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import com.kinderman.pudinzinho.R
import androidx.compose.ui.unit.dp
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.ui.components.ActionCard
import com.kinderman.pudinzinho.ui.floating.FloatingLyricsSettings
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.home.AccountSetupCard

@Composable
fun SettingsScreen(
    state: AppUiState,
    configured: Boolean,
    login: () -> Unit,
    logout: () -> Unit,
    darkMode: (Boolean) -> Unit,
    openLink: (String) -> Unit,
    clearSharedLikes: () -> Unit = {},
    exportLikes: ((String) -> Unit) -> Unit = {},
    importLikes: (String) -> Unit = {},
    googleLogin: () -> Unit = {},
    googleLogout: () -> Unit = {},
    notificationAccessEnabled: Boolean = false,
    onNotificationAccessSettings: (() -> Unit)? = null,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text("Do nosso jeitinho", style = MaterialTheme.typography.headlineLarge)
        Text("Kinderman & Lyndsay", style = MaterialTheme.typography.titleLarge)
        Text(state.partner?.let { "Conectada como ${it.name}" }
            ?: stringResource(R.string.spotify_library_account_hint))
        if (!configured) {
            Text(
                "A conexão Spotify será habilitada quando o Client ID for configurado nesta versão.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        AccountSetupCard(state, googleLogin, googleLogout, login, logout)
        if (onNotificationAccessSettings != null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.notification_access_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(if (notificationAccessEnabled) R.string.notification_access_enabled
                        else R.string.notification_access_explanation),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(onClick = onNotificationAccessSettings) {
                    Text(stringResource(if (notificationAccessEnabled) R.string.notification_access_open_settings
                        else R.string.notification_access_enable))
                }
            }
        }
        state.playbackApiError?.let {
            Text(stringResource(R.string.spotify_api_status), style = MaterialTheme.typography.titleMedium)
            Text(it, color = MaterialTheme.colorScheme.error)
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Rosa à meia-noite")
                Text("Ativar tema escuro", style = MaterialTheme.typography.bodySmall)
            }
            Switch(checked = state.darkMode, onCheckedChange = darkMode,
                modifier = Modifier.testTag("theme-dark-switch"))
        }
        BackgroundStatisticsSettings()
        FloatingLyricsSettings()
        Text(stringResource(R.string.lyrics_lookup_disclosure), style = MaterialTheme.typography.bodySmall)
        Text(stringResource(R.string.album_artwork_disclosure), style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = { openLink("https://musicbrainz.org/") }) {
            Text(stringResource(R.string.album_artwork_musicbrainz))
        }
        TextButton(onClick = { openLink("https://coverartarchive.org/") }) {
            Text(stringResource(R.string.album_artwork_caa))
        }
        SharedLikesSettings(state, exportLikes, importLikes, clearSharedLikes)
        Couple.members.forEach { member ->
            ActionCard(member.name, "Abrir perfil Spotify", Icons.Rounded.Person) {
                openLink("https://open.spotify.com/user/${member.spotifyId}")
            }
        }
        HorizontalDivider()
        Text(
            "Kinderman fez o primeiro Pudinzinho. Lyndsay fez o segundo. Este é o terceiro capítulo da nossa história.",
            style = MaterialTheme.typography.bodyMedium,
        )
        TextButton(onClick = { openLink("https://github.com/marizitoss/pudinzinho") }) {
            Text("Revisitar o segundo Pudinzinho")
        }
    }
}
