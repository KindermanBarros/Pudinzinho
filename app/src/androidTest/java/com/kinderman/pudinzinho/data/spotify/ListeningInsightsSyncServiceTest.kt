package com.kinderman.pudinzinho.data.spotify

import android.content.ComponentName
import android.content.pm.PackageManager
import android.app.job.JobInfo
import androidx.test.platform.app.InstrumentationRegistry
import com.kinderman.pudinzinho.core.ListeningSyncPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListeningInsightsSyncServiceTest {
    @Test fun periodicWorkIsPersistedNetworkConstrainedAndProtectedBySystemPermission() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = context.packageManager.getServiceInfo(
            ComponentName(context, ListeningInsightsSyncService::class.java), 0)
        assertEquals("android.permission.BIND_JOB_SERVICE", info.permission)
        assertEquals(PackageManager.PERMISSION_GRANTED,
            context.checkSelfPermission("android.permission.ACCESS_NETWORK_STATE"))
        assertEquals(PackageManager.PERMISSION_GRANTED,
            context.checkSelfPermission("android.permission.RECEIVE_BOOT_COMPLETED"))
        val job = ListeningInsightsSyncService.periodicJob(context)
        assertTrue(job.isPersisted)
        assertEquals(ListeningSyncPolicy.INTERVAL_MS, job.intervalMillis)
        assertEquals(JobInfo.NETWORK_TYPE_ANY, job.networkType)
        assertTrue(job.isRequireBatteryNotLow)
    }
}
