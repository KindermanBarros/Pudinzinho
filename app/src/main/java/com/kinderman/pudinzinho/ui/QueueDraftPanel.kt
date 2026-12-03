package com.kinderman.pudinzinho.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun QueueDraftPanel(state: AppUiState, move: (Int, Int) -> Unit, remove: (Int) -> Unit,
    copy: () -> Unit, play: () -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    OutlinedCard {
        Column(Modifier.fillMaxWidth().padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Sequência editável · ${state.queueDraft.size}", Modifier.weight(1f))
                TextButton(onClick = { expanded = !expanded }) { Text(if (expanded) "Fechar" else "Editar") }
            }
            if (expanded) {
                Text("Organize a sequência no Pudinzinho. A fila nativa do Spotify é somente consultável e aceita novas faixas.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = copy, enabled = state.searchResults.isNotEmpty()) { Text("Copiar fila atual para edição") }
                LazyColumn(Modifier.heightIn(max = 180.dp)) {
                    itemsIndexed(state.queueDraft) { index, track ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(track.title, Modifier.weight(1f), maxLines = 1)
                            IconButton(onClick = { move(index, -1) }, enabled = index > 0) { Icon(Icons.Rounded.KeyboardArrowUp, "Subir ${track.title}") }
                            IconButton(onClick = { move(index, 1) }, enabled = index < state.queueDraft.lastIndex) { Icon(Icons.Rounded.KeyboardArrowDown, "Descer ${track.title}") }
                            IconButton(onClick = { remove(index) }) { Icon(Icons.Rounded.Close, "Remover ${track.title}") }
                        }
                    }
                }
                Button(onClick = { confirm = true }, enabled = state.queueDraft.isNotEmpty()) { Text("Tocar nesta ordem") }
            }
        }
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Iniciar nova sequência?") },
        text = { Text("Isso inicia outra reprodução no Spotify. A fila manual já existente pode ter prioridade.") },
        confirmButton = { TextButton(onClick = { confirm = false; play() }) { Text("Iniciar") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancelar") } })
}
