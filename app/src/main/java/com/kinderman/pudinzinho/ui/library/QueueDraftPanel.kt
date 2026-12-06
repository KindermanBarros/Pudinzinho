package com.kinderman.pudinzinho.ui.library

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.kinderman.pudinzinho.ui.state.AppUiState

@Composable
fun QueueDraftPanel(
    state: AppUiState,
    move: (Int, Int) -> Unit,
    remove: (Int) -> Unit,
    copy: () -> Unit,
    play: () -> Unit,
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    var confirm by rememberSaveable { mutableStateOf(false) }
    OutlinedCard(colors = libraryCardColors()) {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sequência editável · ${state.queueDraft.size}", Modifier.weight(1f))
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Fechar" else "Editar") }
            }
            if (expanded) {
                Text(
                    "Organize a sequência no Pudinzinho. A fila nativa do Spotify é somente consultável e aceita novas faixas.",
                    style = MaterialTheme.typography.bodySmall,
                )
                TextButton(onClick = copy, enabled = state.searchResults.isNotEmpty()) {
                    Text("Copiar fila atual para edição")
                }
                LazyColumn(Modifier.heightIn(max = 180.dp)) {
                    itemsIndexed(
                        items = state.queueDraft,
                        key = { index, track -> "$index:${track.uri}" },
                        contentType = { _, _ -> "queue_draft_track" },
                    ) { index, track ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(track.title, Modifier.weight(1f), maxLines = 1)
                            IconButton(onClick = { move(index, -1) }, enabled = index > 0) {
                                Icon(Icons.Rounded.KeyboardArrowUp, "Subir ${track.title}")
                            }
                            IconButton(onClick = { move(index, 1) }, enabled = index < state.queueDraft.lastIndex) {
                                Icon(Icons.Rounded.KeyboardArrowDown, "Descer ${track.title}")
                            }
                            IconButton(onClick = { remove(index) }) {
                                Icon(Icons.Rounded.Close, "Remover ${track.title}")
                            }
                        }
                    }
                }
                Button(onClick = { confirm = true }, enabled = state.queueDraft.isNotEmpty()) {
                    Text("Tocar nesta ordem")
                }
            }
        }
    }
    if (confirm) {
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text("Iniciar nova sequência?") },
            text = { Text("Isso inicia outra reprodução no Spotify. A fila manual já existente pode ter prioridade.") },
            confirmButton = { TextButton(onClick = { confirm = false; play() }) { Text("Iniciar") } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } },
        )
    }
}
