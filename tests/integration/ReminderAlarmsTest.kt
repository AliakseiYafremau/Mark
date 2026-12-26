package tests.integration

import adapters.*
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.WorkManagerTestInitHelper
import androidx.work.testing.TestWorkerBuilder
import app.*
import domain.Note
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class ReminderAlarmsTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val executor = Executor { it.run() }
    private lateinit var db: MarkDatabase
    private lateinit var alarms: AlarmManager

    @Before fun setup() {
        context.deleteDatabase("mark.db")
        db = MarkDatabase.create(context)
        alarms = context.getSystemService(AlarmManager::class.java)
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(true)
        WorkManagerTestInitHelper.initializeTestWorkManager(context,
            Configuration.Builder().setExecutor(executor).build())
    }
    @After fun cleanup() {
        WorkManager.getInstance(context).cancelAllWork().result.get()
        db.close()
        context.deleteDatabase("mark.db")
    }

    @Test fun oneMinuteReminderSchedulesExactAlarmAndRescheduleReplacesIt() {
        val notes = SchedulingNoteRepository(RoomBackedNoteRepository(db.noteDao()), ReminderAlarms(context))
        val now = Instant.now()
        val due = now.plusSeconds(60)
        val note = Note.createAssistantNote("one", "Pasta", emptyList(), due, now)
        notes.save(note)
        var alarm = shadowOf(alarms).scheduledAlarms.single()
        assertEquals(due.toEpochMilli(), alarm.triggerAtTime)
        assertEquals(0L, alarm.windowLengthMs)
        assertTrue(alarm.isAllowWhileIdle)
        note.edit("Pasta", emptyList(), due.plusSeconds(60), now)
        notes.save(note)
        alarm = shadowOf(alarms).scheduledAlarms.single()
        assertEquals(due.plusSeconds(60).toEpochMilli(), alarm.triggerAtTime)
        note.markReminderDone(now)
        notes.save(note)
        assertTrue(shadowOf(alarms).scheduledAlarms.isEmpty())
    }

    @Test fun independentAlarmsAndDeletion() {
        val notes = SchedulingNoteRepository(RoomBackedNoteRepository(db.noteDao()), ReminderAlarms(context))
        val now = Instant.now()
        for (id in listOf("one", "two")) notes.save(Note.createUserNote(id, id, emptyList(), now.plusSeconds(60), now))
        assertEquals(2, shadowOf(alarms).scheduledAlarms.size)
        notes.delete("one")
        assertEquals(1, shadowOf(alarms).scheduledAlarms.size)
        val remaining = shadowOf(shadowOf(alarms).scheduledAlarms.single().operation).savedIntent
        assertEquals("two", remaining.data!!.lastPathSegment)
    }

    @Test fun deniedPermissionFallsBackWithoutLosingReminder() {
        org.robolectric.shadows.ShadowAlarmManager.setCanScheduleExactAlarms(false)
        val notes = SchedulingNoteRepository(RoomBackedNoteRepository(db.noteDao()), ReminderAlarms(context))
        val now = Instant.now()
        notes.save(Note.createUserNote("one", "Pasta", emptyList(), now.plusSeconds(60), now))
        assertNotEquals(0L, shadowOf(alarms).scheduledAlarms.single().windowLengthMs)
        assertEquals(1, notes.list().size)
    }

    @Test fun alarmDeliveryCreatesChatWithoutWaitingForPeriodicCheckAndDoesNotDuplicate() {
        val now = Instant.now()
        val notes = RoomBackedNoteRepository(db.noteDao())
        notes.save(Note.createAssistantNote("due", "Pasta", emptyList(), now.minusSeconds(1), now))
        RoomBackedSettingsRepository(db.settingsDao()).save(domain.AppSettings.create(
            domain.LlmConfiguration.create("Preview", "", ""), domain.AppTheme.SYSTEM, domain.AppLocale.ENGLISH,
        ))
        ReminderAlarmReceiver().onReceive(context, Intent(ReminderAlarms.ACTION_DUE))
        val manager = WorkManager.getInstance(context)
        val work = manager.getWorkInfosByTag(ReminderWorker::class.java.name).get().single()
        androidx.work.testing.WorkManagerTestInitHelper.getTestDriver(context)!!.setAllConstraintsMet(work.id)
        assertEquals(domain.ReminderState.DONE, notes.list().single().reminderState)
        assertEquals(domain.ChatOrigin.REMINDER, RoomBackedChatRepository(db.chatDao()).list().single().origin)
        val worker = TestWorkerBuilder<ReminderWorker>(context, executor).build()
        assertEquals(androidx.work.ListenableWorker.Result.success(), worker.doWork())
        assertEquals(1, RoomBackedChatRepository(db.chatDao()).list().size)
    }

    @Test fun restoreRebuildsFutureAlarmAndReceiverStartsDeliveryWithoutPeriodicTick() {
        val now = Instant.now()
        RoomBackedNoteRepository(db.noteDao()).save(Note.createAssistantNote("one", "Pasta", emptyList(), now.plusSeconds(60), now))
        val worker = TestWorkerBuilder<RestoreReminderAlarmsWorker>(context, executor).build()
        assertEquals(androidx.work.ListenableWorker.Result.success(), worker.doWork())
        assertEquals(1, shadowOf(alarms).scheduledAlarms.size)
        ReminderAlarmReceiver().onReceive(context, Intent(ReminderAlarms.ACTION_DUE))
        val work = WorkManager.getInstance(context).getWorkInfosByTag(ReminderWorker::class.java.name).get()
        assertEquals(1, work.size)
        assertNull(work.single().periodicityInfo)
    }
}
