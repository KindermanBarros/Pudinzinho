package com.kinderman.pudinzinho.data.spotify

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.os.PersistableBundle
import com.kinderman.pudinzinho.PudinzinhoApplication
import com.kinderman.pudinzinho.core.ListeningSyncPolicy
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** System-bound, lifecycle-owned work; manual refresh survives closing the Activity. */
class ListeningInsightsSyncService : JobService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val running = ConcurrentHashMap<Int, Job>()

    override fun onStartJob(params: JobParameters): Boolean {
        if (params.jobId != PERIODIC_ID && params.jobId != REQUEST_ID) return false
        val work = scope.launch(start = CoroutineStart.LAZY) {
            val container = (application as PudinzinhoApplication).container
            try {
                container.insights.markQueued(true)
                val completed = withTimeoutOrNull(90_000) {
                    container.sdkListening.refresh()
                    container.sdkListening.sync()
                    container.insights.sync(params.extras.getBoolean("manual", false))
                    true
                }
                if (completed != true) container.insights.markQueued(false, failed = true)
                jobFinished(params, false)
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                container.insights.markQueued(false, failed = true)
                android.util.Log.w("ListeningInsights", "Scheduled refresh failed: ${error.javaClass.simpleName}")
                jobFinished(params, false)
            } finally {
                running.remove(params.jobId)
                if (running.isEmpty()) container.insights.markQueued(false)
            }
        }
        running.put(params.jobId, work)?.cancel()
        work.start()
        return true
    }

    override fun onStopJob(params: JobParameters): Boolean {
        running.remove(params.jobId)?.cancel()
        return false
    }

    override fun onDestroy() {
        scope.cancel()
        running.clear()
        super.onDestroy()
    }

    companion object {
        private const val PERIODIC_ID = 62001
        private const val REQUEST_ID = 62002

        internal fun periodicJob(context: Context): JobInfo = JobInfo.Builder(PERIODIC_ID,
            ComponentName(context, ListeningInsightsSyncService::class.java))
            .setPeriodic(ListeningSyncPolicy.INTERVAL_MS)
            .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
            .setRequiresBatteryNotLow(true)
            .setPersisted(true)
            .build()

        fun schedule(context: Context) {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return
            if (scheduler.getPendingJob(PERIODIC_ID) == null) scheduler.schedule(periodicJob(context))
        }

        fun request(context: Context, manual: Boolean): Boolean {
            val scheduler = context.getSystemService(JobScheduler::class.java) ?: return false
            if (scheduler.getPendingJob(REQUEST_ID) != null) return true
            val extras = PersistableBundle().apply { putBoolean("manual", manual) }
            val job = JobInfo.Builder(REQUEST_ID,
                ComponentName(context, ListeningInsightsSyncService::class.java))
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .setPersisted(true)
                .setExtras(extras)
                .build()
            return scheduler.schedule(job) == JobScheduler.RESULT_SUCCESS
        }
    }
}
