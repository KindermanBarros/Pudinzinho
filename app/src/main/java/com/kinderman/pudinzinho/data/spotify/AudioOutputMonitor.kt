package com.kinderman.pudinzinho.data.spotify

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.kinderman.pudinzinho.core.AudioFormatEncoding
import com.kinderman.pudinzinho.core.AudioOutputRoute
import com.kinderman.pudinzinho.core.AudioPipelineProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Estimates latency from media routing and format capabilities; Spotify's active format is private. */
class AudioOutputMonitor(context: Context) {
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val mutableProfile = MutableStateFlow(AudioPipelineProfile())
    val profile = mutableProfile.asStateFlow()

    private var started = false
    private var observedAnyMediaConfig = false

    private val deviceCallback = object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) = refresh()
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) = refresh()
    }

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: List<AudioPlaybackConfiguration>) {
            refresh(configs)
        }
    }

    fun start() {
        if (started || audioManager == null) return
        started = true
        audioManager.registerAudioDeviceCallback(deviceCallback, handler)
        audioManager.registerAudioPlaybackCallback(playbackCallback, handler)
        refresh()
    }

    fun stop() {
        if (!started || audioManager == null) return
        started = false
        audioManager.unregisterAudioDeviceCallback(deviceCallback)
        audioManager.unregisterAudioPlaybackCallback(playbackCallback)
    }

    private fun refresh(configs: List<AudioPlaybackConfiguration>? = null) {
        val manager = audioManager ?: return
        val sampleRate = manager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)?.toIntOrNull() ?: 48_000
        val frames = manager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)?.toIntOrNull() ?: 256
        val activeConfigs = configs ?: manager.activePlaybackConfigurations
        val hasMedia = activeConfigs.any {
            val usage = it.audioAttributes.usage
            usage == AudioAttributes.USAGE_MEDIA || usage == AudioAttributes.USAGE_UNKNOWN
        }
        if (hasMedia) observedAnyMediaConfig = true
        val mediaActive = if (observedAnyMediaConfig) hasMedia else true

        val outputs = if (Build.VERSION.SDK_INT >= 33) {
            runCatching {
                manager.getAudioDevicesForAttributes(AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA).build()).toTypedArray()
            }.getOrNull()?.takeIf { it.isNotEmpty() } ?: manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        } else manager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
        val (route, encoding) = classifyOutput(outputs)
        mutableProfile.value = AudioPipelineProfile(
            route = route,
            encoding = encoding,
            sampleRateHz = sampleRate,
            framesPerBuffer = frames,
            mediaStreamActive = mediaActive,
        )
    }

    private fun classifyOutput(devices: Array<AudioDeviceInfo>): Pair<AudioOutputRoute, AudioFormatEncoding> {
        val a2dp = devices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP }
        if (a2dp != null) return AudioOutputRoute.BLUETOOTH_A2DP to AudioFormatEncoding.BLUETOOTH_PACKETIZED

        if (Build.VERSION.SDK_INT >= 31) {
            val ble = devices.firstOrNull {
                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET || it.type == AudioDeviceInfo.TYPE_BLE_SPEAKER ||
                    (Build.VERSION.SDK_INT >= 33 && it.type == AudioDeviceInfo.TYPE_BLE_BROADCAST)
            }
            if (ble != null) return AudioOutputRoute.BLUETOOTH_LE to AudioFormatEncoding.BLUETOOTH_PACKETIZED
        }

        val usb = devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_USB_HEADSET || it.type == AudioDeviceInfo.TYPE_USB_DEVICE ||
                it.type == AudioDeviceInfo.TYPE_USB_ACCESSORY
        }
        if (usb != null) return AudioOutputRoute.USB to detectPcmEncoding(usb)

        val hdmi = devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_HDMI || it.type == AudioDeviceInfo.TYPE_HDMI_ARC ||
                (Build.VERSION.SDK_INT >= 31 && it.type == AudioDeviceInfo.TYPE_HDMI_EARC) ||
                it.type == AudioDeviceInfo.TYPE_REMOTE_SUBMIX
        }
        if (hdmi != null) return AudioOutputRoute.HDMI_OR_CAST to detectHdmiEncoding(hdmi)

        val wiredOrSpeaker = devices.firstOrNull {
            it.type == AudioDeviceInfo.TYPE_WIRED_HEADPHONES || it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
        }
        return AudioOutputRoute.SPEAKER_OR_WIRED to (wiredOrSpeaker?.let(::detectPcmEncoding)
            ?: AudioFormatEncoding.PCM_16_OR_FLOAT)
    }

    private fun detectPcmEncoding(device: AudioDeviceInfo): AudioFormatEncoding {
        val hiResRate = device.sampleRates.any { it >= 88_200 }
        val hiResFormat = device.encodings.any {
            it == AudioFormat.ENCODING_PCM_FLOAT ||
                (Build.VERSION.SDK_INT >= 31 && (it == AudioFormat.ENCODING_PCM_24BIT_PACKED || it == AudioFormat.ENCODING_PCM_32BIT))
        }
        return if (hiResRate || hiResFormat) AudioFormatEncoding.PCM_HIGH_RES else AudioFormatEncoding.PCM_16_OR_FLOAT
    }

    private fun detectHdmiEncoding(device: AudioDeviceInfo): AudioFormatEncoding {
        val compressed = device.encodings.any {
            it == AudioFormat.ENCODING_AC3 || it == AudioFormat.ENCODING_E_AC3 || it == AudioFormat.ENCODING_DTS
        }
        return if (compressed) AudioFormatEncoding.COMPRESSED_PASSTHROUGH else detectPcmEncoding(device)
    }
}
