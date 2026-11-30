package com.kinderman.pudinzinho.data.tts

import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.kinderman.pudinzinho.PudinzinhoApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Background Media3 playback service for Pudinzinho audiobooks.
 * Declared `android:exported="false"` in AndroidManifest.xml.
 */
class AudiobookMediaService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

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
        serviceScope.launch {
            controller.state.collect { state ->
                if (state.activeBookId != null && state.isGenerating) {
                    ProgressNotificationHelper.notifyNarrationGeneration(
                        this@AudiobookMediaService,
                        state.synthesisProgress,
                    )
                } else {
                    ProgressNotificationHelper.cancelNotification(
                        this@AudiobookMediaService,
                        ProgressNotificationHelper.NOTIFICATION_ID_NARRATION,
                    )
                }
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CANCEL_GENERATION) {
            (application as PudinzinhoApplication).container.ttsController.cancelGeneration()
            return START_NOT_STICKY
        }
        return super.onStartCommand(intent, flags, startId)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onDestroy() {
        serviceScope.cancel()
        ProgressNotificationHelper.cancelNotification(
            this, ProgressNotificationHelper.NOTIFICATION_ID_NARRATION,
        )
        mediaSession?.release()
        mediaSession = null
        super.onDestroy()
    }

    companion object {
        const val ACTION_CANCEL_GENERATION = "com.kinderman.pudinzinho.tts.CANCEL_GENERATION"
    }
}
