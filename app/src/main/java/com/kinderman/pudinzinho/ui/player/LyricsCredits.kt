package com.kinderman.pudinzinho.ui.player

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import com.kinderman.pudinzinho.R
import com.kinderman.pudinzinho.core.LyricsCredit

/** Credits stay with the lyrics and link directly to the community entry and its curator. */
@Composable
internal fun LyricsCredits(credit: LyricsCredit, modifier: Modifier = Modifier) {
    val links = LocalUriHandler.current
    Column(modifier) {
        TextButton(onClick = { links.openUri(credit.providerUrl) }) {
            Text(stringResource(R.string.lyrics_from_provider, credit.providerName))
        }
        TextButton(onClick = { links.openUri(credit.contributorUrl) }) {
            Text(stringResource(R.string.lyrics_submitted_by, credit.contributorName))
        }
    }
}
