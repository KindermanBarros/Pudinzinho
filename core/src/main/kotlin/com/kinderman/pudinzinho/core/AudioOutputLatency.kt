package com.kinderman.pudinzinho.core

enum class AudioOutputRoute {
    SPEAKER_OR_WIRED,
    USB,
    BLUETOOTH_LE,
    HDMI_OR_CAST,
    BLUETOOTH_A2DP,
    REMOTE_SPOTIFY_CONNECT,
}

enum class AudioFormatEncoding {
    PCM_16_OR_FLOAT,
    PCM_HIGH_RES,
    COMPRESSED_PASSTHROUGH,
    BLUETOOTH_PACKETIZED,
}

data class AudioPipelineProfile(
    val route: AudioOutputRoute = AudioOutputRoute.SPEAKER_OR_WIRED,
    val encoding: AudioFormatEncoding = AudioFormatEncoding.PCM_16_OR_FLOAT,
    val sampleRateHz: Int = 48_000,
    val framesPerBuffer: Int = 256,
    val mediaStreamActive: Boolean = true,
) {
    val acousticLatencyMs: Long
        get() {
            if (route == AudioOutputRoute.REMOTE_SPOTIFY_CONNECT) return 0L
            val bufferMs = if (sampleRateHz > 0 && framesPerBuffer > 0) {
                (framesPerBuffer * 1000L / sampleRateHz).coerceIn(4L, 60L)
            } else 10L
            return when (route) {
                AudioOutputRoute.SPEAKER_OR_WIRED ->
                    bufferMs * 2 + if (encoding == AudioFormatEncoding.PCM_HIGH_RES) 28L else 22L
                AudioOutputRoute.USB ->
                    bufferMs * 2 + if (encoding == AudioFormatEncoding.PCM_HIGH_RES) 38L else 32L
                AudioOutputRoute.BLUETOOTH_LE -> bufferMs + 68L
                AudioOutputRoute.HDMI_OR_CAST ->
                    bufferMs + if (encoding == AudioFormatEncoding.COMPRESSED_PASSTHROUGH) 140L else 115L
                AudioOutputRoute.BLUETOOTH_A2DP -> bufferMs + 175L
                AudioOutputRoute.REMOTE_SPOTIFY_CONNECT -> 0L
            }
        }
}
