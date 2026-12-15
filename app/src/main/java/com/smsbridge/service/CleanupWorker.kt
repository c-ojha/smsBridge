package com.smsbridge.service

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.smsbridge.SMSBridgeApp
import com.smsbridge.data.repository.SmsRepository
import com.smsbridge.util.AppSettings
import java.util.concurrent.TimeUnit

/**
 * Daily housekeeping. The foreground service keeps the process alive for weeks, so cleaning
 * only in Application.onCreate would almost never run — this job does it on a schedule:
 *   - delivery logs older than the retention window, over the max-entries cap, or
 *     successful ones when only failures are kept
 *   - messages forwarded longer ago than the auto-delete window (when enabled)
 */
class CleanupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result =
        runCatching { cleanNow(applicationContext) }.fold({ Result.success() }, { Result.retry() })

    companion object {
        private const val WORK_NAME = "smsbridge_cleanup"

        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<CleanupWorker>(1, TimeUnit.DAYS).build()
            )
        }

        suspend fun cleanNow(context: Context) {
            val app = context.applicationContext as SMSBridgeApp
            val settings = AppSettings(app)
            val repo = SmsRepository(app.database.messageDao(), app.database.deliveryLogDao())
            repo.pruneOldLogs(settings.logRetentionDays)
            if (settings.keepOnlyFailedLogs) repo.deleteSuccessfulLogs()
            settings.maxLogEntries.takeIf { it > 0 }?.let { repo.trimLogs(it) }
            val keepDays = settings.autoDeleteForwardedDays
            if (keepDays > 0) repo.pruneForwardedMessages(keepDays)
        }
    }
}
