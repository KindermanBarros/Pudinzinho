package com.kinderman.pudinzinho.ui.library

import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.QueueEntry
import com.kinderman.pudinzinho.data.spotify.MusicTrack
import com.kinderman.pudinzinho.ui.state.AppUiState

data class QueueActions(
    val move: (String, Int) -> Unit = { _, _ -> },
    val remove: (Set<String>) -> Unit = {},
    val undo: () -> Unit = {},
    val clear: () -> Unit = {},
    val shuffle: () -> Unit = {},
    val restore: () -> Unit = {},
    val play: () -> Unit = {},
    val retry: () -> Unit = {},
    val jump: (String) -> Unit = {},
    val addCurrent: () -> Unit = {},
    val addNext: () -> Unit = {},
    val discard: () -> Unit = {},
    val savePlaylist: () -> Unit = {},
)

@Composable
fun QueueEditor(
    state: AppUiState,
    nowPlaying: MusicTrack?,
    actions: QueueActions,
    modifier: Modifier = Modifier,
) {
    val session = state.queueSession
    var selected by rememberSaveable { mutableStateOf(listOf<String>()) }
    var jumpId by rememberSaveable { mutableStateOf<String?>(null) }
    val selectedIds = selected.toSet().intersect(session.upcoming.map { it.id }.toSet())
    LazyColumn(modifier.fillMaxWidth().testTag("queue-editor"),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        item {
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.queue_title), style = MaterialTheme.typography.headlineSmall)
                session.source?.let { source ->
                    Text(
                        stringResource(R.string.queue_source_label, source),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(stringResource(R.string.queue_automatic), style = MaterialTheme.typography.bodySmall)
                if (!state.queueReady || session.applyingRevision != null) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
                Text(stringResource(when {
                    session.conflict -> R.string.queue_conflict
                    session.applyingRevision != null -> R.string.queue_applying
                    session.hasPendingChanges -> R.string.queue_pending
                    state.queuePartiallyObserved -> R.string.queue_partial
                    else -> R.string.queue_confirmed
                }), style = MaterialTheme.typography.bodySmall)
                session.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (session.error != null || session.conflict) {
                    Row {
                        TextButton(onClick = actions.retry) { Text(stringResource(R.string.queue_retry)) }
                        TextButton(onClick = actions.discard) { Text(stringResource(R.string.queue_discard)) }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(onClick = actions.undo, enabled = state.queueReady && session.undoEntries != null) {
                        Text(stringResource(R.string.queue_undo))
                    }
                    TextButton(onClick = actions.shuffle, enabled = state.queueReady && session.upcoming.size > 1) {
                        Text(stringResource(R.string.queue_shuffle))
                    }
                    TextButton(onClick = actions.restore, enabled = state.queueReady && session.upcoming.isNotEmpty()) {
                        Text(stringResource(R.string.queue_restore_order))
                    }
                    TextButton(onClick = actions.clear, enabled = state.queueReady && session.upcoming.isNotEmpty()) {
                        Text(stringResource(R.string.queue_clear))
                    }
                    TextButton(
                        onClick = actions.savePlaylist,
                        enabled = state.queueReady && session.entries.isNotEmpty() && session.applyingRevision == null,
                    ) {
                        Text(stringResource(R.string.queue_save_playlist))
                    }
                }
                if (nowPlaying != null) Row(Modifier.horizontalScroll(rememberScrollState())) {
                    TextButton(onClick = actions.addCurrent, enabled = state.queueReady) {
                        Text(stringResource(R.string.queue_add_current))
                    }
                    TextButton(onClick = actions.addNext, enabled = state.queueReady) {
                        Text(stringResource(R.string.queue_add_next))
                    }
                }
                if (session.entries.isEmpty()) Text(stringResource(R.string.queue_empty))
                else Button(onClick = actions.play, enabled = state.queueReady && session.applyingRevision == null) {
                    Text(stringResource(if (session.currentId == null) R.string.queue_start
                        else R.string.queue_resume))
                }
                if (selectedIds.isNotEmpty()) TextButton(onClick = {
                    actions.remove(selectedIds)
                    selected = emptyList()
                }) { Text(stringResource(R.string.queue_remove_selected, selectedIds.size)) }
                session.current?.let { current ->
                    val currentTrack = state.queueTracks[current.uri]
                    Text(stringResource(R.string.queue_current), style = MaterialTheme.typography.titleMedium)
                    Text(currentTrack?.title ?: current.uri, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                    currentTrack?.artist?.takeIf { it.isNotBlank() }?.let { artist ->
                        Text(
                            artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
        val sections = listOf(R.string.queue_priority to session.upcoming.filter { it.priority },
            R.string.queue_remaining to session.upcoming.filterNot { it.priority })
        sections.forEach { (title, entries) ->
            if (entries.isNotEmpty()) item {
                Text(stringResource(title), Modifier.padding(horizontal = 20.dp),
                    style = MaterialTheme.typography.titleMedium)
            }
            items(entries, key = { it.id }) { entry ->
                val index = session.upcoming.indexOfFirst { it.id == entry.id }
                val ordinal = session.entries.indexOfFirst { it.id == entry.id } + 1
                QueueEntryRow(entry, state.queueTracks[entry.uri], ordinal,
                    selected = entry.id in selectedIds,
                    select = { checked -> selected = if (checked) selected + entry.id else selected - entry.id },
                    canMoveUp = index > 0 && session.upcoming[index - 1].priority == entry.priority,
                    canMoveDown = index < session.upcoming.lastIndex &&
                        session.upcoming[index + 1].priority == entry.priority,
                    move = { actions.move(entry.id, it) },
                    remove = { actions.remove(setOf(entry.id)) },
                    jump = { jumpId = entry.id })
            }
        }
        if (session.played.isNotEmpty()) {
            item { Text(stringResource(R.string.queue_history), Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.titleMedium) }
            items(session.played, key = { "played:${it.id}" }) { entry ->
                TextButton(onClick = { jumpId = entry.id }, modifier = Modifier.fillMaxWidth()) {
                    Text(state.queueTracks[entry.uri]?.title ?: entry.uri)
                }
            }
        }
    }
    jumpId?.let { id ->
        AlertDialog(onDismissRequest = { jumpId = null },
            title = { Text(stringResource(R.string.queue_jump_title)) },
            text = { Text(stringResource(R.string.queue_jump_description)) },
            confirmButton = { TextButton(onClick = { jumpId = null; actions.jump(id) }) {
                Text(stringResource(R.string.queue_jump))
            } }, dismissButton = { TextButton(onClick = { jumpId = null }) {
                Text(stringResource(R.string.queue_cancel))
            } })
    }
}

@Composable
private fun QueueEntryRow(
    entry: QueueEntry,
    track: MusicTrack?,
    ordinal: Int,
    selected: Boolean,
    select: (Boolean) -> Unit,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    move: (Int) -> Unit,
    remove: () -> Unit,
    jump: () -> Unit,
) {
    val title = track?.title ?: entry.uri
    val latestMove by rememberUpdatedState(move)
    Row(Modifier.fillMaxWidth().heightIn(min = 72.dp).testTag("queue-entry-${entry.id}")
        .padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        val selectDescription = stringResource(R.string.queue_select, ordinal, title)
        Checkbox(selected, select, Modifier.semantics { contentDescription = selectDescription })
        TextButton(onClick = jump, modifier = Modifier.weight(1f)) {
            Column(Modifier.fillMaxWidth()) {
                Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
                track?.artist?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1) }
            }
        }
        Icon(Icons.Rounded.DragHandle, stringResource(R.string.queue_drag, title),
            Modifier.padding(8.dp).pointerInput(entry.id) {
                var distance = 0f
                detectDragGesturesAfterLongPress(onDragStart = { distance = 0f }) { change, amount ->
                    change.consume()
                    distance += amount.y
                    if (distance > 72.dp.toPx()) { latestMove(1); distance = 0f }
                    else if (distance < -72.dp.toPx()) { latestMove(-1); distance = 0f }
                }
            })
        IconButton(onClick = { move(-1) }, enabled = canMoveUp) {
            Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.queue_move_up, title))
        }
        IconButton(onClick = { move(1) }, enabled = canMoveDown) {
            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.queue_move_down, title))
        }
        IconButton(onClick = remove) {
            Icon(Icons.Rounded.Close, stringResource(R.string.queue_remove, ordinal, title))
        }
    }
}
