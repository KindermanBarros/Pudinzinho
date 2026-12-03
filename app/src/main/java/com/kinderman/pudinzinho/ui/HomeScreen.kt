package com.kinderman.pudinzinho.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.Couple
import com.kinderman.pudinzinho.data.PlaybackState

@Composable
fun HomeScreen(state: AppUiState, login: () -> Unit, memories: () -> Unit, search: () -> Unit, player: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)) {
        Spacer(Modifier.height(4.dp))
        Text("UM CANTINHO SÓ NOSSO", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(if (state.partner == null) "Hey, pudinzinho ♡" else "Oi, ${state.partner.name} ♡", style = MaterialTheme.typography.displaySmall)
        Text("Tem músicas que dizem o que a saudade sente.", style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Card(shape = RoundedCornerShape(32.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
            Box(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(
                MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.secondaryContainer)))) {
                Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Image(painterResource(R.drawable.amorzinho), "Ilustração do presente original", Modifier.size(132.dp))
                    Text("In case you miss me…", style = MaterialTheme.typography.headlineMedium)
                    Text("Um pouquinho de nós, em cada lembrança.", style = MaterialTheme.typography.bodyMedium)
                    FilledTonalButton(onClick = memories) {
                        Icon(Icons.Rounded.Favorite, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Abrir nossas lembranças")
                    }
                }
            }
        }
        if (state.restoring || state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        else if (state.partner == null) Button(onClick = login, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(Icons.Rounded.MusicNote, null); Spacer(Modifier.width(8.dp)); Text("Conectar meu Spotify")
        } else {
            ActionCard("A nossa trilha", "Encontre uma música para este momento.", Icons.Rounded.Search, search)
            ActionCard("Acompanhar a letra", "Seu trecho favorito, no tempo da música.", Icons.Rounded.Lyrics, player)
        }
        Text("Feito de carinho. De Kinderman e Lyndsay.", style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun ActionCard(title: String, subtitle: String, icon: ImageVector, onClick: () -> Unit) {
    OutlinedCard(onClick = onClick, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun MessageBanner(text: String, action: String, onAction: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
fun SettingsScreen(state: AppUiState, configured: Boolean, login: () -> Unit, logout: () -> Unit,
    darkMode: (Boolean) -> Unit, openLink: (String) -> Unit, clearSharedLikes: () -> Unit = {},
    exportLikes: ((String) -> Unit) -> Unit = {}, importLikes: (String) -> Unit = {}) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        Text("Do nosso jeitinho", style = MaterialTheme.typography.headlineLarge)
        Text("Kinderman & Lyndsay", style = MaterialTheme.typography.titleLarge)
        Text(state.partner?.let { "Conectada como ${it.name}" } ?: "Conecte sua conta para ouvir e explorar as playlists.")
        if (!configured) Text("A conexão Spotify será habilitada quando o Client ID for configurado nesta versão.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (state.partner == null) Button(onClick = login) { Text("Conectar Spotify") }
        else {
            OutlinedButton(onClick = login) { Text("Atualizar acesso ao Spotify") }
            OutlinedButton(onClick = logout) { Text("Desconectar Spotify") }
        }
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("Rosa à meia-noite"); Text("Ativar tema escuro", style = MaterialTheme.typography.bodySmall) }
            Switch(checked = state.darkMode, onCheckedChange = darkMode)
        }
        FloatingLyricsSettings(state.partner != null)
        SharedLikesSettings(state, exportLikes, importLikes, clearSharedLikes)
        Couple.members.forEach { member ->
            ActionCard(member.name, "Abrir perfil Spotify", Icons.Rounded.Person) { openLink("https://open.spotify.com/user/${member.spotifyId}") }
        }
        HorizontalDivider()
        Text("Kinderman fez o primeiro Pudinzinho. Lyndsay fez o segundo. Este é o terceiro capítulo da nossa história.", style = MaterialTheme.typography.bodyMedium)
        TextButton(onClick = { openLink("https://github.com/marizitoss/pudinzinho") }) { Text("Revisitar o segundo Pudinzinho") }
    }
}

@Composable
fun MiniPlayer(state: PlaybackState, toggle: () -> Unit, canControl: Boolean = state.connected,
    tint: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.primaryContainer,
    open: () -> Unit) {
    val sheen = MaterialTheme.colorScheme.onSurface
    Surface(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
        shape = RoundedCornerShape(24.dp), color = tint.copy(alpha = .4f),
        border = BorderStroke(1.dp, sheen.copy(alpha = .12f)), tonalElevation = 0.dp) {
        Row(Modifier.background(Brush.linearGradient(listOf(sheen.copy(alpha = .07f),
            sheen.copy(alpha = .015f)))).clickable(onClick = open).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            AlbumArtwork(state, size = 36.dp)
            Column(Modifier.weight(1f).padding(12.dp)) {
                Text(state.track?.title.orEmpty(), maxLines = 1, style = MaterialTheme.typography.titleSmall)
                Text(state.track?.artist.orEmpty(), maxLines = 1, style = MaterialTheme.typography.bodySmall)
            }
            IconButton(onClick = toggle, enabled = canControl) {
                Icon(if (state.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (state.paused) "Reproduzir" else "Pausar")
            }
        }
    }
}

@Preview(name = "Phone", widthDp = 390, heightDp = 844, showBackground = true)
@Preview(name = "Foldable", widthDp = 720, heightDp = 740, showBackground = true)
@Preview(name = "Tablet", widthDp = 1000, heightDp = 800, showBackground = true)
@Preview(name = "Desktop", widthDp = 1280, heightDp = 800, showBackground = true)
@Preview(name = "Large text", widthDp = 390, heightDp = 844, fontScale = 1.5f, showBackground = true)
@Composable
fun HomePreview() { PudinzinhoTheme { HomeScreen(AppUiState(restoring = false), {}, {}, {}, {}) } }
