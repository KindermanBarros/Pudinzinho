package com.kinderman.pudinzinho.data.tts

import androidx.annotation.Keep
import java.io.File

data class SynthesisMetrics(
    val loadMs: Long,
    val synthMs: Long,
    val audioDurationMs: Long,
    val rtf: Float,
    val sampleCount: Int,
)

/**
 * Hardened JNI bridge to `libedgetts.so` (shared GGML/GGUF runtime for Kokoro-82M & Orpheus-3B).
 * All raw `external` methods are `private`; public wrappers validate canonical paths and bounds.
 */
@Keep
object EdgeTtsBridge {
    @Volatile
    private var loaded = false

    fun ensureLoaded(): Boolean {
        if (loaded) return true
        return synchronized(this) {
            if (!loaded) {
                loaded = runCatching { System.loadLibrary("edgetts") }.isSuccess
            }
            loaded
        }
    }

    fun systemInfo(): String =
        if (ensureLoaded()) runCatching { nativeGetSystemInfo() }.getOrDefault("EdgeTTS GGML")
        else "EdgeTTS GGML (native library not loaded)"

    fun initKokoro(
        modelFile: File,
        voiceArg: String,
        language: String,
        threads: Int,
        useGpu: Boolean,
    ): Long {
        require(ensureLoaded()) { "libedgetts.so failed to load" }
        require(modelFile.isFile) { "Kokoro model file missing: ${modelFile.name}" }
        return nativeInitKokoro(
            modelFile.canonicalPath,
            voiceArg,
            language,
            threads.coerceIn(1, 8),
            useGpu,
        )
    }

    fun synthesizeKokoro(handle: Long, text: String, speed: Float): FloatArray {
        require(handle != 0L) { "Kokoro handle is closed" }
        if (text.isBlank()) return FloatArray(0)
        return nativeSynthesizeKokoro(handle, text.trim(), speed.coerceIn(0.5f, 2.0f))
    }

    fun setKokoroVoice(handle: Long, voiceArg: String): Int {
        if (handle == 0L || voiceArg.isBlank()) return -1
        return nativeSetKokoroVoice(handle, voiceArg)
    }

    fun setKokoroLanguage(handle: Long, language: String): Int {
        if (handle == 0L || language.isBlank()) return -1
        return nativeSetKokoroLanguage(handle, language)
    }

    fun freeKokoro(handle: Long) {
        if (handle != 0L) nativeFreeKokoro(handle)
    }

    fun initOrpheus(
        modelFile: File,
        snacFile: File,
        threads: Int,
        useGpu: Boolean,
        temperature: Float = 0.6f,
    ): Long {
        require(ensureLoaded()) { "libedgetts.so failed to load" }
        require(modelFile.isFile) { "Orpheus model file missing: ${modelFile.name}" }
        require(snacFile.isFile) { "SNAC codec file missing: ${snacFile.name}" }
        return nativeInitOrpheus(
            modelFile.canonicalPath,
            snacFile.canonicalPath,
            threads.coerceIn(1, 8),
            useGpu,
            temperature.coerceIn(0.1f, 1.5f),
        )
    }

    fun synthesizeOrpheus(handle: Long, text: String, speaker: String): FloatArray {
        require(handle != 0L) { "Orpheus handle is closed" }
        if (text.isBlank()) return FloatArray(0)
        return nativeSynthesizeOrpheus(handle, text.trim(), speaker.trim())
    }

    fun synthesizeOrpheusZeroShot(
        handle: Long,
        refTranscript: String,
        refTokenNums: IntArray,
        targetText: String,
    ): FloatArray {
        require(handle != 0L) { "Orpheus handle is closed" }
        if (targetText.isBlank()) return FloatArray(0)
        return nativeSynthesizeOrpheusZeroShot(handle, refTranscript.trim(), refTokenNums, targetText.trim())
    }

    fun getOrpheusProgress(handle: Long): Float =
        if (handle != 0L) nativeGetOrpheusProgress(handle).coerceIn(0f, 1f) else 0f

    fun abortOrpheus(handle: Long) {
        if (handle != 0L) nativeAbortOrpheus(handle)
    }

    fun setOrpheusThreads(handle: Long, threads: Int) {
        if (handle != 0L) nativeSetOrpheusThreads(handle, threads.coerceIn(1, 8))
    }

    fun freeOrpheus(handle: Long) {
        if (handle != 0L) nativeFreeOrpheus(handle)
    }

    private external fun nativeInitKokoro(
        modelPath: String,
        voicePathOrId: String,
        lang: String,
        threads: Int,
        useGpu: Boolean,
    ): Long

    private external fun nativeSynthesizeKokoro(handle: Long, text: String, speed: Float): FloatArray
    private external fun nativeSetKokoroVoice(handle: Long, voicePathOrId: String): Int
    private external fun nativeSetKokoroLanguage(handle: Long, lang: String): Int
    private external fun nativeFreeKokoro(handle: Long)

    private external fun nativeInitOrpheus(
        modelPath: String,
        snacPath: String,
        threads: Int,
        useGpu: Boolean,
        temperature: Float,
    ): Long

    private external fun nativeSynthesizeOrpheus(handle: Long, text: String, speakerOrEmpty: String): FloatArray
    private external fun nativeSynthesizeOrpheusZeroShot(
        handle: Long,
        refTranscript: String,
        refTokenNums: IntArray,
        targetText: String,
    ): FloatArray
    private external fun nativeGetOrpheusProgress(handle: Long): Float
    private external fun nativeAbortOrpheus(handle: Long)
    private external fun nativeSetOrpheusThreads(handle: Long, threads: Int)
    private external fun nativeFreeOrpheus(handle: Long)
    private external fun nativeGetSystemInfo(): String
}
