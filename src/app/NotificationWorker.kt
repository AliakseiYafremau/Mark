package app

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

/** Publishes persisted messages without a network or LLM requirement. */
class NotificationWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result = try {
        AppBootstrap(applicationContext).openScope().use { scope ->
            val result = scope.notificationPublisher.publishPending()
            if (result.deferred == 0) Result.success() else Result.retry()
        }
    } catch (error: Exception) {
        Result.retry()
    }

    companion object {
        const val PERIODIC_WORK_NAME = "reminder-notifications"
        const val IMMEDIATE_WORK_NAME = "reminder-notifications-pending"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<NotificationWorker>(15, TimeUnit.MINUTES)
                .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC_WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }

        fun enqueue(context: Context) {
            // A new delivery or permission grant should not wait behind an earlier retry.
            // Pending entries remain durable if an older run is cancelled.
            val request = OneTimeWorkRequestBuilder<NotificationWorker>()
                .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.MINUTES).build()
            WorkManager.getInstance(context).enqueueUniqueWork(IMMEDIATE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
        }
    }
}
