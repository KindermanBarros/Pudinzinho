package com.kinderman.pudinzinho.ui.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.LyricsContribution
import com.kinderman.pudinzinho.ui.state.LyricsContributionState

@Composable
internal fun LyricsContributionDialog(
    state: LyricsContributionState,
    edit: (LyricsContribution) -> Unit,
    review: () -> Unit,
    submit: () -> Unit,
    close: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = close,
        title = { Text(stringResource(when {
            state.published -> R.string.lyrics_contribution_published
            state.reviewing -> R.string.lyrics_contribution_review
            else -> R.string.lyrics_contribution_add
        })) },
        text = {
            Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(state.track.title, style = MaterialTheme.typography.titleMedium)
                Text(state.track.artist)
                when {
                    state.published -> Text(stringResource(R.string.lyrics_contribution_sync_notice))
                    state.reviewing -> {
                        Text(stringResource(R.string.lyrics_contribution_public_notice))
                        Text(state.draft.synced.ifBlank { state.draft.plainLyrics })
                    }
                    else -> {
                        OutlinedTextField(
                            value = state.draft.plain,
                            onValueChange = { edit(state.draft.copy(plain = it)) },
                            label = { Text(stringResource(R.string.lyrics_contribution_plain)) },
                            minLines = 4, modifier = Modifier.fillMaxWidth(),
                        )
                        OutlinedTextField(
                            value = state.draft.synced,
                            onValueChange = { edit(state.draft.copy(synced = it)) },
                            label = { Text(stringResource(R.string.lyrics_contribution_lrc)) },
                            supportingText = { Text(stringResource(R.string.lyrics_contribution_lrc_help)) },
                            minLines = 3, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
                if (state.submitting) LinearProgressIndicator(Modifier.fillMaxWidth())
                state.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = !state.submitting, onClick = when {
                state.published -> close
                state.reviewing -> submit
                else -> review
            }) {
                Text(stringResource(when {
                    state.published -> R.string.dismiss
                    state.submitting -> R.string.lyrics_contribution_submitting
                    state.reviewing -> R.string.lyrics_contribution_submit
                    else -> R.string.lyrics_contribution_review
                }))
            }
        },
        dismissButton = {
            if (!state.published) TextButton(enabled = !state.submitting, onClick = {
                if (state.reviewing) edit(state.draft) else close()
            }) {
                Text(stringResource(if (state.reviewing) R.string.lyrics_contribution_edit
                    else R.string.lyrics_contribution_save_close))
            }
        },
    )
}
