package app

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.work.*
import application.ReminderSchedule
import domain.Note
import domain.ReminderState
import java.time.Instant

/** One durable PendingIntent per note; rescheduling replaces only that occurrence. */
class ReminderAlarms(private val context: Context) : ReminderSchedule {
    private val alarms = context.getSystemService(AlarmManager::class.java)

    fun canScheduleExactly() = Build.VERSION.SDK_INT < 31 || alarms.canScheduleExactAlarms()

    override fun update(note: Note) {
        val time = note.reminderTime
        if (time == null || note.reminderState != ReminderState.ACTIVE) {
            cancel(note.id)
            return
        }
        if (time <= Instant.now()) {
            cancel(note.id)
            ReminderWorker.enqueue(context, "${note.id}:${time}")
            return
        }
        val operation = operation(note.id, time.toString())
        try {
            if (canScheduleExactly()) {
                alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time.toEpochMilli(), operation)
            } else {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time.toEpochMilli(), operation)
            }
        } catch (_: SecurityException) {
            // Permission may be revoked between checking and scheduling.
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, time.toEpochMilli(), operation)
        }
    }

    override fun cancel(noteId: String) = alarms.cancel(operation(noteId))

    private fun operation(noteId: String, time: String = ""): PendingIntent = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, ReminderAlarmReceiver::class.java)
            .setAction(ACTION_DUE)
            .putExtra("occurrence", "$noteId:$time")
            .setData(Uri.Builder().scheme("mark").authority("reminder-alarm").appendPath(noteId).build()),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    companion object {
        const val ACTION_DUE = "mark.mobile.REMINDER_DUE"

        fun restore(context: Context) {
            val request = OneTimeWorkRequestBuilder<RestoreReminderAlarmsWorker>().build()
            WorkManager.getInstance(context).enqueueUniqueWork("restore-reminder-alarms", ExistingWorkPolicy.KEEP, request)
        }
    }
}

class ReminderAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ReminderAlarms.ACTION_DUE -> ReminderWorker.enqueue(context,
                intent.getStringExtra("occurrence") ?: java.util.UUID.randomUUID().toString())
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED, AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED -> {
                ReminderWorker.schedule(context)
                NotificationWorker.schedule(context)
                ReminderAlarms.restore(context)
            }
        }
    }
}

class RestoreReminderAlarmsWorker(context: Context, parameters: WorkerParameters) : Worker(context, parameters) {
    override fun doWork(): Result = try {
        AppBootstrap(applicationContext).openScope().use { scope ->
            val alarms = ReminderAlarms(applicationContext)
            scope.container.notesService.listNotes().forEach(alarms::update)
        }
        Result.success()
    } catch (_: Exception) {
        Result.retry()
    }
}
