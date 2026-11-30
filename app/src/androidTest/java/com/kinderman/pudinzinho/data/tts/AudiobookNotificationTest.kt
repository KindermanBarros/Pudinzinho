package com.kinderman.pudinzinho.data.tts

import android.content.ComponentName
import android.app.Notification
import android.app.NotificationManager
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.PudinzinhoApplication
import java.io.File
import com.google.common.util.concurrent.ListenableFuture
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class AudiobookNotificationTest {
    @Test
    fun generationProgressAndPlaybackControlsAppearInNotifications() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        fun shell(command: String) {
            ParcelFileDescriptor.AutoCloseInputStream(
                instrumentation.uiAutomation.executeShellCommand(command),
            ).use { it.readBytes() }
        }
        shell("pm grant ${context.packageName} android.permission.POST_NOTIFICATIONS")
        val manager = context.getSystemService(NotificationManager::class.java)
        val controller = (context.applicationContext as PudinzinhoApplication).container.ttsController
        val audio = File(context.cacheDir, "notification-test.wav")
        audio.writeBytes(PcmAudioEncoder.toWavBytes(FloatArray(24_000 * 30)))
        var future: ListenableFuture<MediaController>? = null
        try {
            ProgressNotificationHelper.notifyNarrationGeneration(context, 0.42f)
            awaitCondition {
                manager.activeNotifications.any {
                    it.id == ProgressNotificationHelper.NOTIFICATION_ID_NARRATION &&
                        it.notification.extras.getInt(Notification.EXTRA_PROGRESS) == 42
                }
            }
            shell("cmd statusbar expand-notifications")
            Thread.sleep(5_000)
            shell("screencap -p /sdcard/Download/pudinzinho-reader-generation.png")
            ProgressNotificationHelper.cancelNotification(
                context, ProgressNotificationHelper.NOTIFICATION_ID_NARRATION,
            )
            awaitCondition {
                manager.activeNotifications.none {
                    it.id == ProgressNotificationHelper.NOTIFICATION_ID_NARRATION
                }
            }
            instrumentation.runOnMainSync {
                future = MediaController.Builder(context, SessionToken(
                    context, ComponentName(context, AudiobookMediaService::class.java),
                )).buildAsync()
            }
            requireNotNull(future).get(10, TimeUnit.SECONDS)
            instrumentation.runOnMainSync {
                controller.getOrCreatePlayer().apply {
                    setMediaItem(MediaItem.Builder()
                        .setUri(Uri.fromFile(audio))
                        .setMediaMetadata(MediaMetadata.Builder().setTitle("Paragraph notification test").build())
                        .build())
                    prepare()
                    play()
                }
            }
            awaitCondition {
                manager.activeNotifications.any {
                    it.notification.category == Notification.CATEGORY_TRANSPORT &&
                        it.notification.extras.getString(Notification.EXTRA_TITLE) == "Paragraph notification test"
                }
            }
            shell("cmd statusbar expand-notifications")
            Thread.sleep(5_000)
            shell("screencap -p /sdcard/Download/pudinzinho-reader-playback.png")
        } finally {
            shell("cmd statusbar collapse")
            ProgressNotificationHelper.cancelNotification(context, ProgressNotificationHelper.NOTIFICATION_ID_NARRATION)
            instrumentation.runOnMainSync {
                controller.stop()
                controller.getOrCreatePlayer().clearMediaItems()
                future?.let(MediaController::releaseFuture)
            }
            audio.delete()
        }
    }

    private fun awaitCondition(condition: () -> Boolean) {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (!condition() && System.nanoTime() < deadline) Thread.sleep(100)
        assertTrue("Expected notification state within ten seconds", condition())
    }

    @Test
    fun readerCanConnectToPrivatePlaybackService() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val component = ComponentName(context, AudiobookMediaService::class.java)
        val token = SessionToken(context, component)
        assertEquals(SessionToken.TYPE_SESSION_SERVICE, token.type)
        assertTrue(!context.packageManager.getServiceInfo(component, 0).exported)
        lateinit var future: ListenableFuture<MediaController>
        instrumentation.runOnMainSync {
            future = MediaController.Builder(context, token).buildAsync()
        }
        try {
            val controller = future.get(10, TimeUnit.SECONDS)
            instrumentation.runOnMainSync { assertTrue(controller.isConnected) }
        } finally {
            instrumentation.runOnMainSync { MediaController.releaseFuture(future) }
        }
    }
}
