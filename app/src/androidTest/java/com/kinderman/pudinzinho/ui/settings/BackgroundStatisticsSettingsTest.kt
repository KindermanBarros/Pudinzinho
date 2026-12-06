package com.kinderman.pudinzinho.ui.settings

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.core.content.ContextCompat
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.platform.io.PlatformTestStorageRegistry
import com.kinderman.pudinzinho.data.spotify.ListeningTrackingService
import com.kinderman.pudinzinho.ui.theme.PudinzinhoTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class BackgroundStatisticsSettingsTest {
    @get:Rule val compose = createComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext

    @Test fun settingPersistsAndServiceNotificationCanStopBackgroundObservation() {
        if (Build.VERSION.SDK_INT >= 33) instrumentation.uiAutomation.grantRuntimePermission(
            context.packageName, Manifest.permission.POST_NOTIFICATIONS)
        ListeningTrackingService.setEnabled(context, false)
        try {
            compose.setContent { PudinzinhoTheme { Surface { BackgroundStatisticsSettings() } } }
            compose.onNodeWithTag("background-stats-switch").assertIsOff().performClick().assertIsOn()
            assertTrue(ListeningTrackingService.isEnabled(context))
            PlatformTestStorageRegistry.getInstance().openOutputFile("screenshots/background-stats-settings.png").use {
                compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
            }
            ContextCompat.startForegroundService(context, Intent(context, ListeningTrackingService::class.java))
            val manager = context.getSystemService(NotificationManager::class.java)
            compose.waitUntil(10_000) { ListeningTrackingService.active.value &&
                manager.activeNotifications.any { it.id == 62003 } }
            val notification = manager.activeNotifications.single { it.id == 62003 }.notification
            assertTrue(notification.actions.isNotEmpty())
            val hold = InstrumentationRegistry.getArguments().getString("screenshotHoldMs")?.toLongOrNull() ?: 0
            if (hold > 0) Thread.sleep(hold.coerceAtMost(30_000))
            notification.actions.last().actionIntent.send()
            compose.waitUntil(10_000) { !ListeningTrackingService.active.value }
            assertFalse(ListeningTrackingService.isEnabled(context))
        } finally {
            ListeningTrackingService.setEnabled(context, false)
            context.getSharedPreferences("background-statistics", 0).edit().clear().commit()
        }
    }
}
