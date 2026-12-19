package com.kinderman.pudinzinho.data.spotify

internal const val MAX_PLAYBACK_SEQUENCE = 100

/** A full observation window may hide more remote items after the desired queue ends. */
internal fun observedQueueMatches(desired: List<String>, observed: List<String?>?): Boolean =
    observed != null && observed.size < 20 && observed == desired
