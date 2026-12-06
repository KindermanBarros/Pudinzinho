package com.kinderman.pudinzinho.ui.theme

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.kinderman.pudinzinho.MainActivity
import com.kinderman.pudinzinho.core.AlbumPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LauncherIconSwitcherTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test fun iconChangeAfterHomePreservesRecentTaskAndResumesSameActivity() {
        val context = instrumentation.targetContext
        val manager = context.getSystemService(ActivityManager::class.java)
        val pm = context.packageManager
        val aliases = pm.getPackageInfo(context.packageName,
            PackageManager.GET_ACTIVITIES or PackageManager.MATCH_DISABLED_COMPONENTS)
            .activities.orEmpty().filter { it.targetActivity != null }
            .associate { ComponentName(context.packageName, it.name) to
                pm.getComponentEnabledSetting(ComponentName(context.packageName, it.name)) }
        try {
            val launch = requireNotNull(pm.getLaunchIntentForPackage(context.packageName))
            context.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            compose.waitUntil(10_000) { resumedActivity() != null }
            val activity = requireNotNull(resumedActivity())
            val taskId = activity.taskId
            val task = manager.appTasks.single { it.taskInfo?.taskId == taskId }
            assertEquals(MainActivity::class.java.name, task.taskInfo?.baseIntent?.component?.className)

            val target = if (launch.component?.className?.endsWith("Crimson") == true) {
                ".MainActivityCobalt" to 0xFF0000FF.toInt()
            } else ".MainActivityCrimson" to 0xFFFF0000.toInt()
            LauncherIconSwitcher.update(AlbumPalette(target.second, target.second, target.second))
            instrumentation.uiAutomation.executeShellCommand("input keyevent KEYCODE_HOME").close()
            compose.waitUntil(10_000) { resumedActivity() == null }
            compose.waitUntil(10_000) {
                pm.getComponentEnabledSetting(ComponentName(context.packageName,
                    context.packageName + target.first)) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            }
            assertTrue(manager.appTasks.any { it.taskInfo?.taskId == taskId })

            context.startActivity(requireNotNull(pm.getLaunchIntentForPackage(context.packageName)))
            compose.waitUntil(10_000) { resumedActivity() != null }
            assertSame(activity, resumedActivity())
            assertEquals(taskId, requireNotNull(resumedActivity()).taskId)
            assertEquals(MainActivity::class.java.name,
                manager.appTasks.single { it.taskInfo?.taskId == taskId }.taskInfo?.baseIntent?.component?.className)
        } finally {
            manager.appTasks.forEach { it.finishAndRemoveTask() }
            aliases.forEach { (component, state) ->
                pm.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP)
            }
        }
    }

    private fun resumedActivity(): MainActivity? {
        var activity: MainActivity? = null
        instrumentation.runOnMainSync {
            activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
                .filterIsInstance<MainActivity>().singleOrNull()
        }
        return activity
    }
}
