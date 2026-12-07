package com.kinderman.pudinzinho.core

/** Serializes snapshots and prevents delayed responses from replacing newer SDK events. */
class PlaybackRefreshPolicy {
    companion object {
        fun shouldReadWeb(sdkReady: Boolean, nowMs: Long, lastAtMs: Long,
            retryAtMs: Long, force: Boolean): Boolean =
            !sdkReady && nowMs >= retryAtMs && (force || nowMs - lastAtMs >= 15_000)
    }

    @ConsistentCopyVisibility
    data class Ticket internal constructor(val id: Long, internal val revision: Long)

    private var sequence = 0L
    private var revision = 0L
    private var pending: Ticket? = null
    private var requestedAtMs: Long? = null

    fun begin(nowMs: Long, force: Boolean = false): Ticket? {
        val elapsed = requestedAtMs?.let { nowMs - it }
        if (pending != null && elapsed != null && elapsed < 10_000) return null
        if (!force && elapsed != null && elapsed < 5_000) return null
        return Ticket(++sequence, revision).also {
            pending = it
            requestedAtMs = nowMs
        }
    }

    fun onEvent() { revision++ }

    fun finish(ticket: Ticket): Boolean {
        if (pending != ticket) return false
        pending = null
        return ticket.revision == revision
    }

    fun reset() {
        revision++
        pending = null
        requestedAtMs = null
    }
}
