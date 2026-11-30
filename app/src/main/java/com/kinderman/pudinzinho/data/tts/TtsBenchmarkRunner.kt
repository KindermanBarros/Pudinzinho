package com.kinderman.pudinzinho.data.tts

import android.content.Context
import android.os.BatteryManager
import android.os.Debug
import com.google.gson.GsonBuilder
import java.io.File

data class TtsBenchmarkResult(
    val packageId: String,
    val language: String,
    val voiceId: String,
    val useGpu: Boolean,
    val loadMs: Long,
    val synthMs: Long,
    val audioDurationMs: Long,
    val rtf: Float,
    val pssDeltaMb: Float,
    val batteryCurrentUa: Long,
    val thermalLevelBefore: Int,
    val thermalLevelAfter: Int,
    val thermalHeadroom: Float,
    val timestampMs: Long = System.currentTimeMillis(),
)

/**
 * Runs standardized PT-BR and EN synthesis benchmarks on installed Kokoro / Orpheus GGUF models
 * and exports JSON reports to `filesDir/benchmarks/`.
 */
class TtsBenchmarkRunner(
    private val context: Context,
    private val controller: TtsPlaybackController,
    private val thermalScheduler: ThermalScheduler,
) {
    private val gson = GsonBuilder().setPrettyPrinting().create()
    private val batteryManager = context.getSystemService(BatteryManager::class.java)

    fun runBenchmark(
        packageId: String,
        voiceId: String,
        language: String,
        useGpu: Boolean,
    ): Result<TtsBenchmarkResult> = runCatching {
        val sampleText = if (language.startsWith("pt", ignoreCase = true)) {
            "Não há distância que apague o que sentimos em cada lembrança nossa."
        } else {
            "There is no distance that can fade what we feel in every memory."
        }
        val pssBeforeKb = Debug.getPss()
        val thermalBefore = thermalScheduler.currentThermalLevel()
        val (_, metrics) = controller.synthesizeToCachedFile(
            packageId = packageId,
            voiceId = voiceId,
            language = language,
            speed = 1.0f,
            useGpu = useGpu,
            text = sampleText,
        )
        val pssAfterKb = Debug.getPss()
        val thermalAfter = thermalScheduler.currentThermalLevel()
        val currentUa = batteryManager?.getLongProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW) ?: 0L
        val result = TtsBenchmarkResult(
            packageId = packageId,
            language = language,
            voiceId = voiceId,
            useGpu = useGpu,
            loadMs = metrics.loadMs,
            synthMs = metrics.synthMs,
            audioDurationMs = metrics.audioDurationMs,
            rtf = metrics.rtf,
            pssDeltaMb = ((pssAfterKb - pssBeforeKb).coerceAtLeast(0L)) / 1024f,
            batteryCurrentUa = currentUa,
            thermalLevelBefore = thermalBefore,
            thermalLevelAfter = thermalAfter,
            thermalHeadroom = thermalScheduler.currentThermalHeadroom(),
        )
        val dir = File(context.filesDir, "benchmarks").apply { mkdirs() }
        File(dir, "tts_benchmark_${result.timestampMs}.json").writeText(gson.toJson(result))
        result
    }
}
