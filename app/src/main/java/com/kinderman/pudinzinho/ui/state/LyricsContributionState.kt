package com.kinderman.pudinzinho.ui.state

import com.kinderman.pudinzinho.core.LyricsContribution
import com.kinderman.pudinzinho.data.spotify.MusicTrack

data class LyricsContributionState(
    val track: MusicTrack,
    val draft: LyricsContribution = LyricsContribution(),
    val reviewing: Boolean = false,
    val submitting: Boolean = false,
    val published: Boolean = false,
    val error: String? = null,
)
