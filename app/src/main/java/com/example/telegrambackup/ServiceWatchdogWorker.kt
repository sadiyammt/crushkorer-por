package com.example.telegrambackup

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import androidx.work.*
import java.util.concurrent.TimeUnit

/** Best-effort recovery watchdog. Android controls exact execution time. */
class ServiceWatchdogWorker(context: Context, params: WorkerParameters) : Worker(context, params) {
    companion object {
        const val WORK_NAME = "backup_watchdog"
        private val STALE_THRESHOLD_MS = TimeUnit.MINUTES.toMillis(7)

        fun schedule(context: Context) {
            val wm = WorkManager.getInstance(context)
            val periodic = PeriodicWorkRequestBuilder<ServiceWatchdogWorker>(15, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            wm.enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, periodic)

            val immediate = OneTimeWorkRequestBuilder<ServiceWatchdogWorker>()
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 30, TimeUnit.SECONDS)
                .build()
            wm.enqueueUniqueWork("${WORK_NAME}_startup", ExistingWorkPolicy.KEEP, immediate)
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
            WorkManager.getInstance(context).cancelUniqueWork("${WORK_NAME}_startup")
        }
    }

    override fun doWork(): Result {
        val prefs = PrefsManager(applicationContext)
        if (!prefs.isRunning) return Result.success()
        if (!prefs.isConfigured() || prefs.activationToken.isBlank() || prefs.activationCode.isBlank()) {
            return Result.success()
        }

        val heartbeat = prefs.lastHeartbeat
        val stale = heartbeat <= 0L || System.currentTimeMillis() - heartbeat > STALE_THRESHOLD_MS
        if (!stale) return Result.success()

        return try {
            ContextCompat.startForegroundService(
                applicationContext,
                Intent(applicationContext, BackupForegroundService::class.java)
            )
            Result.success()
        } catch (_: Exception) {
            // Retry later; Android/OEM background-start restrictions can be temporary.
            Result.retry()
        }
    }
}
