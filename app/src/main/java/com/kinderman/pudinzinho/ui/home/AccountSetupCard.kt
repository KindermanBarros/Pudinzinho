package com.kinderman.pudinzinho.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.ui.state.AppUiState

@Composable
fun AccountSetupCard(
    state: AppUiState,
    googleLogin: () -> Unit,
    googleLogout: () -> Unit,
    spotifyLogin: () -> Unit,
    spotifyLogout: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedCard(modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.account_setup_title), style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(R.string.account_setup_google), style = MaterialTheme.typography.titleMedium)
            if (state.googleBusy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (state.googleEmail == null) {
                Text(stringResource(R.string.google_allowed_accounts), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.google_sync_disclosure), style = MaterialTheme.typography.bodySmall)
                Button(onClick = googleLogin, enabled = !state.googleBusy) {
                    Text(stringResource(R.string.google_sign_in))
                }
            } else {
                Text(state.googleEmail)
                TextButton(onClick = googleLogout, enabled = !state.googleBusy) {
                    Text(stringResource(R.string.google_sign_out))
                }
            }
            state.googleError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            HorizontalDivider()
            Text(stringResource(R.string.account_setup_spotify), style = MaterialTheme.typography.titleMedium)
            if (state.partner == null) {
                Button(onClick = spotifyLogin, enabled = state.googleEmail != null && !state.googleBusy) {
                    Text(stringResource(R.string.setup_spotify_connect))
                }
            } else {
                Text(stringResource(R.string.setup_spotify_connected, state.partner.name))
                TextButton(onClick = spotifyLogin) { Text(stringResource(R.string.setup_spotify_refresh)) }
                TextButton(onClick = spotifyLogout) { Text(stringResource(R.string.setup_spotify_logout)) }
            }
        }
    }
}
