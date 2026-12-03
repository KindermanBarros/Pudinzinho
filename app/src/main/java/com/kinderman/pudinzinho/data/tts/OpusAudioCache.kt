package com.kinderman.pudinzinho.data.tts

import android.content.Context
import android.media.MediaCodec
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import com.google.gson.Gson
import com.kinderman.pudinzinho.core.OrpheusVoiceReference
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.Locale

object OrpheusVoiceReferenceLoader {
    private val gson = Gson()

    fun parseJson(json: String): OrpheusVoiceReference {
        return gson.fromJson(json, OrpheusVoiceReference::class.java)
            ?: OrpheusVoiceReference("", "")
    }

    fun loadFromAssets(context: Context, language: String): OrpheusVoiceReference? {
        val assetName = if (language.startsWith("pt", ignoreCase = true)) {
            "tts/orpheus_voice_pt.json"
        } else {
            "tts/orpheus_voice_en.json"
        }
        return runCatching {
            context.assets.open(assetName).bufferedReader().use { parseJson(it.readText()) }
        }.getOrNull()?.takeIf { it.transcript.isNotBlank() && it.audioTokens.isNotBlank() }
    }
}

object PcmAudioEncoder {
    fun trimEdges(
        samples: FloatArray,
        sampleRate: Int = 24_000,
        threshold: Float = 0.0035f,
        keepMarginMs: Int = 20,
    ): FloatArray {
        if (samples.isEmpty()) return samples
        var first = -1
        for (i in samples.indices) {
            if (kotlin.math.abs(samples[i]) > threshold) {
                first = i
                break
            }
        }
        if (first < 0) return samples
        var last = first
        for (i in samples.indices.reversed()) {
            if (kotlin.math.abs(samples[i]) > threshold) {
                last = i
                break
            }
        }
        val marginSamples = (sampleRate * keepMarginMs) / 1_000
        val start = (first - marginSamples).coerceAtLeast(0)
        val endExclusive = (last + 1 + marginSamples).coerceAtMost(samples.size)
        if (start == 0 && endExclusive == samples.size) return samples
        return samples.copyOfRange(start, endExclusive)
    }

    fun applyMicroFade(
        samples: FloatArray,
        sampleRate: Int = 24_000,
        fadeMs: Int = 10,
    ): FloatArray {
        if (samples.size < 4 || fadeMs <= 0) return samples
        val fadeSamples = minOf(samples.size / 4, (sampleRate * fadeMs) / 1_000)
        if (fadeSamples <= 1) return samples
        val out = samples.copyOf()
        val pi = kotlin.math.PI
        for (i in 0 until fadeSamples) {
            val w = (0.5 * (1.0 - kotlin.math.cos(pi * i.toDouble() / fadeSamples.toDouble()))).toFloat()
            out[i] *= w
            out[out.size - 1 - i] *= w
        }
        return out
    }

    fun stitchSegments(
        segments: List<Pair<FloatArray, Int>>,
        sampleRate: Int = 24_000,
    ): FloatArray {
        if (segments.isEmpty()) return FloatArray(0)
        val prepared = ArrayList<Pair<FloatArray, Int>>(segments.size)
        var totalSamples = 0
        for ((raw, pauseMs) in segments) {
            if (raw.isEmpty()) continue
            val trimmed = trimEdges(raw, sampleRate, threshold = 0.003f, keepMarginMs = 18)
            val faded = applyMicroFade(trimmed, sampleRate, fadeMs = 10)
            val padSamples = if (pauseMs > 0) (sampleRate * pauseMs) / 1_000 else 0
            prepared.add(faded to padSamples)
            totalSamples += faded.size + padSamples
        }
        if (totalSamples <= 0) return FloatArray(0)
        val out = FloatArray(totalSamples)
        var cursor = 0
        for ((pcm, padSamples) in prepared) {
            System.arraycopy(pcm, 0, out, cursor, pcm.size)
            cursor += pcm.size + padSamples
        }
        return out
    }

    fun appendSilence(samples: FloatArray, silenceMs: Int, sampleRate: Int = 24_000): FloatArray {
        if (silenceMs <= 0 || samples.isEmpty()) return samples
        val padSamples = (sampleRate * silenceMs) / 1_000
        if (padSamples <= 0) return samples
        val out = FloatArray(samples.size + padSamples)
        System.arraycopy(samples, 0, out, 0, samples.size)
        return out
    }

    fun toWavBytes(samples: FloatArray, sampleRate: Int = 24_000): ByteArray {
        val pcmBytes = samples.size * 2
        val out = ByteArrayOutputStream(44 + pcmBytes)
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + pcmBytes)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(1) // Mono
            putInt(sampleRate)
            putInt(sampleRate * 2)
            putShort(2) // Block align
            putShort(16) // Bits per sample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(pcmBytes)
        }.array()
        out.write(header)
        val pcmBuf = ByteBuffer.allocate(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        for (sample in samples) {
            val clamped = (sample.coerceIn(-1f, 1f) * 32767f).toInt().toShort()
            pcmBuf.putShort(clamped)
        }
        out.write(pcmBuf.array())
        return out.toByteArray()
    }
}

/**
 * Caches synthesized 24 kHz mono sentences as compact Ogg Opus (API 29+) or WAV (API 26–28)
 * under `cacheDir/tts_opus/` for zero-gap Media3 ExoPlayer playback.
 */
class OpusAudioCache(val cacheDir: File) {
    init {
        cacheDir.mkdirs()
    }

    fun cacheKey(
        engine: String,
        modelId: String,
        voiceId: String,
        speed: Float,
        text: String,
        pauseMs: Int = 0,
    ): String {
        val raw = "v3|$engine|$modelId|$voiceId|${"%.2f".format(Locale.ROOT, speed)}|$pauseMs|$text"
        return MessageDigest.getInstance("SHA-256").digest(raw.toByteArray())
            .joinToString("") { "%02x".format(Locale.ROOT, it) }
    }

    fun getCachedIfPresent(key: String, persistentDir: File? = null): File? {
        if (persistentDir != null) {
            val pOgg = File(persistentDir, "$key.ogg")
            if (pOgg.isFile && pOgg.length() > 0L) return pOgg
            val pWav = File(persistentDir, "$key.wav")
            if (pWav.isFile && pWav.length() > 44L) return pWav
        }
        val oggFile = File(cacheDir, "$key.ogg")
        if (oggFile.isFile && oggFile.length() > 0L) return oggFile
        val wavFile = File(cacheDir, "$key.wav")
        if (wavFile.isFile && wavFile.length() > 44L) return wavFile
        return null
    }

    fun getOrEncode(
        key: String,
        samples: FloatArray,
        sampleRate: Int = 24_000,
        preferFastWav: Boolean = false,
        outputDir: File = cacheDir,
    ): File {
        outputDir.mkdirs()
        getCachedIfPresent(key, outputDir)?.let { return it }

        val oggFile = File(outputDir, "$key.ogg")
        val wavFile = File(outputDir, "$key.wav")

        if (!preferFastWav && Build.VERSION.SDK_INT >= 29) {
            val tmpOgg = File(outputDir, "$key.ogg.tmp")
            val encoded = runCatching { encodeOggOpus(tmpOgg, samples, sampleRate) }.isSuccess
            if (encoded && tmpOgg.isFile && tmpOgg.length() > 0L && tmpOgg.renameTo(oggFile)) return oggFile
            tmpOgg.delete()
            oggFile.delete()
        }
        val tmpWav = File(outputDir, "$key.wav.tmp")
        tmpWav.writeBytes(PcmAudioEncoder.toWavBytes(samples, sampleRate))
        if (!tmpWav.renameTo(wavFile)) {
            wavFile.writeBytes(tmpWav.readBytes())
            tmpWav.delete()
        }
        return wavFile
    }

    private fun encodeOggOpus(outFile: File, samples: FloatArray, sampleRate: Int) {
        if (Build.VERSION.SDK_INT < 29) return
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_BIT_RATE, 32_000)
        }
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
        var muxer: MediaMuxer? = null
        try {
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG)
            var trackIndex = -1
            var muxerStarted = false
            val pcm = ByteArray(samples.size * 2)
            ByteBuffer.wrap(pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().apply {
                for (s in samples) put((s.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            }
            var offset = 0
            var eosSent = false
            val info = MediaCodec.BufferInfo()
            while (true) {
                if (!eosSent) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)!!
                        inBuf.clear()
                        val remaining = pcm.size - offset
                        if (remaining <= 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            eosSent = true
                        } else {
                            val chunk = minOf(remaining, inBuf.capacity())
                            inBuf.put(pcm, offset, chunk)
                            val ptsUs = (offset.toLong() / 2L) * 1_000_000L / sampleRate
                            codec.queueInputBuffer(inIdx, 0, chunk, ptsUs, 0)
                            offset += chunk
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, if (eosSent) 10_000L else 0L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        trackIndex = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)!!
                        if (info.size > 0 && muxerStarted && (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            muxer.writeSampleData(trackIndex, outBuf, info)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) break
                    }
                }
            }
        } finally {
            runCatching { codec.stop() }
            runCatching { codec.release() }
            runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
        }
    }
}
