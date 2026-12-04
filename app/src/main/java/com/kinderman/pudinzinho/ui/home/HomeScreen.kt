package com.kinderman.pudinzinho.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.testTag
import com.kinderman.pudinzinho.ui.components.memoryFrost
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.GoogleAccountPolicy
import com.kinderman.pudinzinho.ui.components.ActionCard
import com.kinderman.pudinzinho.ui.state.AppUiState
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme

@Composable
fun HomeScreen(
    state: AppUiState,
    login: () -> Unit,
    memories: () -> Unit,
    search: () -> Unit,
    player: () -> Unit,
    refreshRecap: () -> Unit = {},
    googleLogin: () -> Unit = {},
    googleLogout: () -> Unit = {},
    spotifyLogout: () -> Unit = {},
) {
    LaunchedEffect(state.partner?.spotifyId) { refreshRecap() }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        Spacer(Modifier.height(4.dp))
        Text("UM CANTINHO SÓ NOSSO", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            if (state.partner == null) "Hey, pudinzinho ♡" else "Oi, ${state.partner.name} ♡",
            style = MaterialTheme.typography.displaySmall,
        )
        Text(
            "Tem músicas que dizem o que a saudade sente.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (state.partner == null ||
            GoogleAccountPolicy.partner(state.googleEmail, true, "google.com") != state.partner) {
            AccountSetupCard(state, googleLogin, googleLogout, login, spotifyLogout)
        }
        if (state.partner != null) {
            Column(
                Modifier.fillMaxWidth().testTag("home-sync-card")
                    .memoryFrost(RoundedCornerShape(28.dp), MaterialTheme.colorScheme.primary)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.home_sync_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(if (state.googleEmail == null) R.string.home_sync_google_required
                    else R.string.home_sync_ready), style = MaterialTheme.typography.bodySmall)
                state.googleEmail?.let { Text(it, style = MaterialTheme.typography.labelSmall) }
                Text(stringResource(R.string.google_sync_disclosure), style = MaterialTheme.typography.bodySmall)
                if (state.likesSyncLoading) LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(stringResource(if (state.likesCloudSynced) R.string.home_likes_synced
                    else R.string.home_likes_pending), style = MaterialTheme.typography.labelMedium)
                state.likesSyncError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                TextButton(onClick = refreshRecap, enabled = !state.recapLoading && !state.likesSyncLoading) {
                    Text(stringResource(R.string.home_sync_refresh))
                }
            }
        }
        if (state.partner != null) WeeklyRecapPanel(state, refreshRecap)
        Card(
            shape = RoundedCornerShape(32.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
        ) {
            Box(
                Modifier.fillMaxWidth().background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.secondaryContainer,
                        )
                    )
                )
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Image(painterResource(R.drawable.amorzinho), "Ilustração do presente original", Modifier.size(132.dp))
                    Text("In case you miss me…", style = MaterialTheme.typography.headlineMedium)
                    Text("Um pouquinho de nós, em cada lembrança.", style = MaterialTheme.typography.bodyMedium)
                    FilledTonalButton(onClick = memories) {
                        Icon(Icons.Rounded.Favorite, null, Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Abrir nossas lembranças")
                    }
                }
            }
        }
        if (state.restoring || state.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else if (state.partner != null) {
            ActionCard("A nossa trilha", "Encontre uma música para este momento.", Icons.Rounded.Search, search)
            ActionCard("Acompanhar a letra", "Seu trecho favorito, no tempo da música.", Icons.Rounded.Lyrics, player)
        }
        Text(
            "Feito de carinho. De Kinderman e Lyndsay.",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Preview(name = "Phone", widthDp = 390, heightDp = 844, showBackground = true)
@Preview(name = "Foldable", widthDp = 720, heightDp = 740, showBackground = true)
@Preview(name = "Tablet", widthDp = 1000, heightDp = 800, showBackground = true)
@Preview(name = "Desktop", widthDp = 1280, heightDp = 800, showBackground = true)
@Preview(name = "Large text", widthDp = 390, heightDp = 844, fontScale = 1.5f, showBackground = true)
@Composable
fun HomePreview() {
    PudinzinhoTheme {
        HomeScreen(AppUiState(restoring = false), {}, {}, {}, {})
    }
}
