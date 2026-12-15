package com.kinderman.pudinzinho.core

import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

/** Shared, persisted-attempt gates for scheduled and user-requested statistics imports. */
object ListeningSyncPolicy {
    const val INTERVAL_MS = 6 * 3_600_000L
    const val MANUAL_MIN_MS = 15 * 60_000L

    fun canSync(nowMs: Long, lastAttemptMs: Long, retryAtMs: Long = 0, manual: Boolean = false): Boolean {
        if (nowMs < retryAtMs || nowMs < lastAttemptMs) return false
        return lastAttemptMs == 0L || nowMs - lastAttemptMs >=
            if (manual) MANUAL_MIN_MS else INTERVAL_MS
    }

    fun retryAt(nowMs: Long, retryAfter: String?): Long {
        val seconds = retryAfter?.trim()?.toLongOrNull()?.takeIf { it >= 0 }
        val serverAt = if (seconds != null) {
            nowMs + seconds.coerceAtMost((Long.MAX_VALUE - nowMs) / 1000) * 1000
        } else {
            runCatching {
                ZonedDateTime.parse(retryAfter, DateTimeFormatter.RFC_1123_DATE_TIME)
                    .toInstant().toEpochMilli()
            }.getOrDefault(0)
        }
        return maxOf(nowMs + MANUAL_MIN_MS, serverAt)
    }
}
