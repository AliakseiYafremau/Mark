package app

import android.content.Context
import android.content.pm.ApplicationInfo
import application.LogLevel
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

class ReminderWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result {
        val debug = applicationContext.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        val logger = defaultAppLogger(if (debug) LogLevel.DEBUG else LogLevel.WARN)
        return try {
            AppBootstrap(applicationContext, logger).openScope().use { scope ->
                val result = scope.reminders.deliverDueReminders()
                if (result.skippedReminderIds.isEmpty()) Result.success() else Result.retry()
            }
        } catch (error: Exception) {
            logger.warn("reminder.worker.failed", mapOf("error_type" to error.javaClass.simpleName))
            Result.retry()
        } finally {
            NotificationWorker.enqueue(applicationContext)
        }
    }

    companion object {
        const val WORK_NAME = "reminder-delivery"

        fun enqueue(context: Context, occurrence: String) {
            val builder = OneTimeWorkRequestBuilder<ReminderWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.MINUTES)
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
            }
            val request = builder.build()
            // A new alarm must not wait behind a failed occurrence's backoff.
            WorkManager.getInstance(context).enqueueUniqueWork(
                "reminder-due:$occurrence", ExistingWorkPolicy.KEEP, request,
            )
        }

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<ReminderWorker>(15, TimeUnit.MINUTES)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.MINUTES)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request,
            )
        }
    }
}
