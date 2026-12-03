package com.kinderman.pudinzinho.core

import java.util.Locale

data class EtaSnapshot(
    val fraction: Float,
    val ratePerSec: Double,
    val remainingSeconds: Long?,
    val formattedEta: String?,
)

/**
 * Exponentially smoothed throughput and remaining-time estimator.
 * Records the initial baseline on first update so already-cached work on resume
 * does not skew the estimated rate.
 */
class EtaTracker(private val alpha: Double = 0.25) {
    private var startWork: Long = -1L
    private var startMs: Long = -1L
    private var lastWork: Long = -1L
    private var lastMs: Long = -1L
    private var emaRate: Double = 0.0

    fun reset(initialCompletedWork: Long, nowElapsedMs: Long) {
        startWork = initialCompletedWork.coerceAtLeast(0L)
        startMs = nowElapsedMs
        lastWork = startWork
        lastMs = nowElapsedMs
        emaRate = 0.0
    }

    fun update(completedWork: Long, totalWork: Long, nowElapsedMs: Long): EtaSnapshot {
        if (totalWork <= 0L) {
            return EtaSnapshot(0f, 0.0, null, null)
        }
        val clampedDone = completedWork.coerceIn(0L, totalWork)
        val fraction = clampedDone.toFloat() / totalWork.toFloat()
        if (clampedDone >= totalWork) {
            return EtaSnapshot(1f, emaRate, 0L, formatDurationShort(0L))
        }

        if (startMs < 0L) {
            startWork = clampedDone
            startMs = nowElapsedMs
            lastWork = clampedDone
            lastMs = nowElapsedMs
            return EtaSnapshot(fraction, 0.0, null, null)
        }

        val dtMs = (nowElapsedMs - lastMs).coerceAtLeast(0L)
        val dw = (clampedDone - lastWork).coerceAtLeast(0L)
        if (dtMs >= 250L && dw > 0L) {
            val instantRate = (dw.toDouble() * 1_000.0) / dtMs.toDouble()
            emaRate = if (emaRate <= 0.0) instantRate else alpha * instantRate + (1.0 - alpha) * emaRate
            lastWork = clampedDone
            lastMs = nowElapsedMs
        }

        val totalElapsedMs = (nowElapsedMs - startMs).coerceAtLeast(0L)
        val totalDeltaWork = (clampedDone - startWork).coerceAtLeast(0L)
        if (totalElapsedMs < 800L || totalDeltaWork <= 0L) {
            return EtaSnapshot(fraction, emaRate, null, null)
        }

        val cumulativeRate = (totalDeltaWork.toDouble() * 1_000.0) / totalElapsedMs.toDouble()
        val effectiveRate = if (emaRate > 0.0) 0.6 * emaRate + 0.4 * cumulativeRate else cumulativeRate
        if (effectiveRate <= 0.0) {
            return EtaSnapshot(fraction, 0.0, null, null)
        }

        val remainingWork = (totalWork - clampedDone).coerceAtLeast(0L)
        val remainingSec = (remainingWork.toDouble() / effectiveRate).toLong().coerceAtLeast(1L)
        return EtaSnapshot(
            fraction = fraction,
            ratePerSec = effectiveRate,
            remainingSeconds = remainingSec,
            formattedEta = formatDurationShort(remainingSec),
        )
    }
}

fun formatDurationShort(totalSeconds: Long): String {
    val sec = totalSeconds.coerceAtLeast(0L)
    if (sec < 60L) return "~$sec s"
    val mins = sec / 60L
    val remSec = sec % 60L
    if (mins < 60L) {
        return if (remSec == 0L) "~$mins min" else "~$mins min $remSec s"
    }
    val hours = mins / 60L
    val remMin = mins % 60L
    return "~$hours h ${"%02d".format(Locale.ROOT, remMin)} min"
}

fun computeBlendedProgress(
    completedUnitsWork: Long,
    activeUnitWork: Long,
    activeUnitFraction: Float,
    totalWork: Long,
): Float {
    if (totalWork <= 0L) return 0f
    val blended = completedUnitsWork.coerceAtLeast(0L).toDouble() +
        activeUnitWork.coerceAtLeast(0L).toDouble() * activeUnitFraction.coerceIn(0f, 1f).toDouble()
    return (blended / totalWork.toDouble()).toFloat().coerceIn(0f, 1f)
}
