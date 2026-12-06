package com.kinderman.pudinzinho.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioOutputLatencyTest {
    @Test fun computesAcousticLatencyByRouteAndFormat() {
        val remote = AudioPipelineProfile(route = AudioOutputRoute.REMOTE_SPOTIFY_CONNECT)
        assertEquals(0L, remote.acousticLatencyMs)

        val speakerPcm = AudioPipelineProfile(
            route = AudioOutputRoute.SPEAKER_OR_WIRED,
            encoding = AudioFormatEncoding.PCM_16_OR_FLOAT,
            sampleRateHz = 48_000,
            framesPerBuffer = 240,
        )
        val speakerHiRes = speakerPcm.copy(encoding = AudioFormatEncoding.PCM_HIGH_RES)
        assertTrue(speakerPcm.acousticLatencyMs in 25L..45L)
        assertTrue(speakerHiRes.acousticLatencyMs > speakerPcm.acousticLatencyMs)

        val ble = AudioPipelineProfile(
            route = AudioOutputRoute.BLUETOOTH_LE,
            encoding = AudioFormatEncoding.BLUETOOTH_PACKETIZED,
            sampleRateHz = 48_000,
            framesPerBuffer = 240,
        )
        assertTrue(ble.acousticLatencyMs in 60L..99L)

        val hdmiPcm = AudioPipelineProfile(route = AudioOutputRoute.HDMI_OR_CAST)
        val hdmiPassthrough = hdmiPcm.copy(encoding = AudioFormatEncoding.COMPRESSED_PASSTHROUGH)
        assertTrue(hdmiPassthrough.acousticLatencyMs > hdmiPcm.acousticLatencyMs)

        val a2dp = AudioPipelineProfile(
            route = AudioOutputRoute.BLUETOOTH_A2DP,
            encoding = AudioFormatEncoding.BLUETOOTH_PACKETIZED,
        )
        assertTrue(a2dp.acousticLatencyMs > ble.acousticLatencyMs)
        assertTrue(a2dp.acousticLatencyMs > speakerPcm.acousticLatencyMs)
    }
}
