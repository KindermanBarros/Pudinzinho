package com.kinderman.pudinzinho.data.tts

import android.content.Context
import android.os.Build
import android.os.PerformanceHintManager
import android.os.PowerManager

data class ThermalSchedule(
    val threads: Int,
    val lookaheadDepth: Int,
    val cooldownMs: Long,
    val preferGpu: Boolean,
)

object ThermalPolicy {
    fun compute(
        thermalLevel: Int,
        availableCores: Int,
        preferGpu: Boolean = false,
        isLargeLlm: Boolean = false,
    ): ThermalSchedule {
        val maxThreads = availableCores.coerceAtLeast(2)
        return when {
            thermalLevel >= 4 -> ThermalSchedule(
                threads = 2,
                lookaheadDepth = 1,
                cooldownMs = 500L,
                preferGpu = false,
            )
            thermalLevel == 3 -> ThermalSchedule(
                threads = 2,
                lookaheadDepth = 1,
                cooldownMs = 250L,
                preferGpu = false,
            )
            thermalLevel == 2 -> ThermalSchedule(
                threads = (maxThreads / 2).coerceIn(2, 4),
                lookaheadDepth = 2,
                cooldownMs = 80L,
                preferGpu = preferGpu,
            )
            else -> ThermalSchedule(
                threads = if (isLargeLlm) (maxThreads / 2).coerceIn(2, 4) else (maxThreads - 2).coerceIn(2, 6),
                lookaheadDepth = 3,
                cooldownMs = 0L,
                preferGpu = preferGpu,
            )
        }
    }
}

/**
 * Monitors Android thermal status (`PowerManager`, API 29+) and ADPF `PerformanceHintManager`
 * (API 31+) to dynamically scale GGML thread count and lookahead burst depth.
 */
class ThermalScheduler(context: Context) {
    private val powerManager = context.getSystemService(PowerManager::class.java)
    private val hintSession: PerformanceHintManager.Session? =
        if (Build.VERSION.SDK_INT >= 31) {
            runCatching {
                val mgr = context.getSystemService(PerformanceHintManager::class.java)
                val tids = intArrayOf(android.os.Process.myTid())
                mgr?.createHintSession(tids, 16_000_000L)
            }.getOrNull()
        } else null

    fun currentThermalLevel(): Int =
        if (Build.VERSION.SDK_INT >= 29) {
            runCatching { powerManager?.currentThermalStatus ?: 0 }.getOrDefault(0)
        } else 0

    fun currentThermalHeadroom(forecastSeconds: Int = 5): Float =
        if (Build.VERSION.SDK_INT >= 30) {
            runCatching { powerManager?.getThermalHeadroom(forecastSeconds) ?: Float.NaN }.getOrDefault(Float.NaN)
        } else Float.NaN

    fun schedule(preferGpu: Boolean = false, isLargeLlm: Boolean = false): ThermalSchedule =
        ThermalPolicy.compute(
            thermalLevel = currentThermalLevel(),
            availableCores = Runtime.getRuntime().availableProcessors(),
            preferGpu = preferGpu,
            isLargeLlm = isLargeLlm,
        )

    fun reportActualWorkDuration(durationNs: Long) {
        if (Build.VERSION.SDK_INT >= 31 && durationNs > 0L) {
            runCatching { hintSession?.reportActualWorkDuration(durationNs) }
        }
    }

    fun close() {
        if (Build.VERSION.SDK_INT >= 31) {
            runCatching { hintSession?.close() }
        }
    }
}
