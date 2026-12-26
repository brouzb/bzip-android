package ir.brouzb.bzip.cache

import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class CacheCleanupJobService : JobService() {

    override fun onStartJob(params: JobParameters?): Boolean {
        thread(isDaemon = true, name = "bzip-job-cache-sweep") {
            try {
                val previewRoot = File(applicationContext.cacheDir, PreviewCacheManager.PREVIEW_ROOT_NAME)
                if (previewRoot.exists()) {
                    runCatching { previewRoot.deleteRecursively() }
                }
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean = false

    companion object {
        private const val JOB_ID = 7021

        fun scheduleOrphanSweep(context: Context, delayHours: Long = 3L) {
            runCatching {
                val scheduler = context.applicationContext.getSystemService(JobScheduler::class.java) ?: return
                val component = ComponentName(context.applicationContext, CacheCleanupJobService::class.java)
                val info = JobInfo.Builder(JOB_ID, component)
                    .setMinimumLatency(TimeUnit.HOURS.toMillis(delayHours))
                    .build()
                scheduler.schedule(info)
            }
        }

        fun cancelScheduledSweep(context: Context) {
            runCatching {
                val scheduler = context.applicationContext.getSystemService(JobScheduler::class.java) ?: return
                scheduler.cancel(JOB_ID)
            }
        }
    }
}