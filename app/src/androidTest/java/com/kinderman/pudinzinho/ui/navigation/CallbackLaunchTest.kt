package com.kinderman.pudinzinho.ui.navigation

import com.kinderman.pudinzinho.data.auth.SecureStore

import android.content.Intent
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.kinderman.pudinzinho.MainActivity
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class CallbackLaunchTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @After fun closeActivity() {
        instrumentation.runOnMainSync {
            Stage.values().flatMap { ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(it) }
                .filterIsInstance<MainActivity>().distinct().forEach { it.finish() }
        }
        SecureStore(instrumentation.targetContext).clear()
    }

    @Test fun browserReturnStartsTheAppWithNoActivityRunning() {
        val context = instrumentation.targetContext
        val store = SecureStore(context)
        store.clear()
        store.write("pending", JSONObject().put("state", "cold-browser-return")
            .put("verifier", "test-verifier").put("created", System.currentTimeMillis()).toString())
        context.startActivity(Intent(Intent.ACTION_VIEW,
            Uri.parse("pudinzinho://callback?state=cold-browser-return&error=access_denied"))
            .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        compose.waitUntil(10_000) {
            compose.onAllNodesWithText("Conexão Spotify cancelada.")
                .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
        }
        compose.onNodeWithText("Conexão Spotify cancelada.").assertIsDisplayed()
        compose.onNodeWithText("Hey, pudinzinho ♡").assertIsDisplayed()
        assertNull(store.read("pending"))
    }

    @Test fun browserReturnCapturesCallbackAfterBackgroundActivityDestruction() {
        val context = instrumentation.targetContext
        val store = SecureStore(context)
        store.clear()
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            // Simulate OS destroying MainActivity while the browser is open, then delivering the OAuth callback.
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            scenario.recreate()
            store.write("pending", JSONObject().put("state", "recreated-return")
                .put("verifier", "test-verifier").put("created", System.currentTimeMillis()).toString())
            context.startActivity(Intent(Intent.ACTION_VIEW,
                Uri.parse("pudinzinho://callback?state=recreated-return&error=access_denied"))
                .addCategory(Intent.CATEGORY_BROWSABLE).setPackage(context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            compose.waitUntil(10_000) {
                compose.onAllNodesWithText("Conexão Spotify cancelada.")
                    .fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()
            }
            compose.onNodeWithText("Conexão Spotify cancelada.").assertIsDisplayed()
            assertNull(store.read("pending"))
        }
    }
}
