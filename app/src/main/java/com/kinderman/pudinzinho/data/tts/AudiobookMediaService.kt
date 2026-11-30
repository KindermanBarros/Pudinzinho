package com.kinderman.pudinzinho.data.tts

import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.kinderman.pudinzinho.PudinzinhoApplication

/**
 * Background Media3 playback service for Pudinzinho audiobooks.
 * Declared `android:exported="false"` in AndroidManifest.xml.
 */
class AudiobookMediaService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val controller = (application as PudinzinhoApplication).container.ttsController
        val basePlayer = controller.getOrCreatePlayer()
        val forwardingPlayer = object : ForwardingPlayer(basePlayer) {
            override fun getAvailableCommands(): Player.Commands {
                return super.getAvailableCommands().buildUpon()
                    .add(COMMAND_SEEK_TO_NEXT)
                    .add(COMMAND_SEEK_TO_PREVIOUS)
                    .add(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
                    .add(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
                    .build()
            }

            override fun seekToNext() = controller.nextSentence()
            override fun seekToNextMediaItem() = controller.nextSentence()
            override fun seekToPrevious() = controller.previousSentence()
            override fun seekToPreviousMediaItem() = controller.previousSentence()
        }
        mediaSession = MediaSession.Builder(this, forwardingPlayer).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }
}