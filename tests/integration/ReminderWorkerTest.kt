package tests.integration

import adapters.MarkDatabase
import adapters.RoomBackedChatRepository
import adapters.RoomBackedNoteRepository
import adapters.RoomBackedSettingsRepository
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ListenableWorker
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import app.ReminderWorker
import domain.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
class ReminderWorkerTest {
    private lateinit var context: Context
    private lateinit var database: MarkDatabase
    private val executor = Executor { it.run() }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase("mark.db")
        org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
            .grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        database = MarkDatabase.create(context)
        WorkManagerTestInitHelper.initializeTestWorkManager(context,
            Configuration.Builder().setExecutor(executor).build())
    }

    @After
    fun tearDown() {
        WorkManager.getInstance(context).cancelAllWork().result.get()
        database.close()
        context.deleteDatabase("mark.db")
    }

    @Test
    fun workerRetriesFailedDeliveryAndPersistsOneChatOnSuccess() {
        val notes = RoomBackedNoteRepository(database.noteDao())
        val settings = RoomBackedSettingsRepository(database.settingsDao())
        val chats = RoomBackedChatRepository(database.chatDao())
        val due = Instant.parse("2026-01-01T10:00:00Z")
        notes.save(Note.createAssistantNote("note", "Call the dentist", emptyList(), due, due))
        settings.save(AppSettings.create(LlmConfiguration.create("Unsupported", "model", "key"), AppTheme.DARK, AppLocale.ENGLISH))
        fun worker() = TestWorkerBuilder<ReminderWorker>(context, executor).build()
        assertEquals(ListenableWorker.Result.retry(), worker().doWork())
        assertEquals(ReminderState.ACTIVE, notes.list().single().reminderState)
        assertEquals(due, notes.list().single().reminderTime)
        assertTrue(chats.list().isEmpty())

        settings.save(AppSettings.create(LlmConfiguration.create("Preview", "", ""), AppTheme.DARK, AppLocale.ENGLISH))
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertEquals(ReminderState.DONE, notes.list().single().reminderState)
        assertEquals(ChatOrigin.REMINDER, chats.list().single().origin)
        val publisher = TestWorkerBuilder<app.NotificationWorker>(context, executor).build()
        assertEquals(ListenableWorker.Result.success(), publisher.doWork())
        val notifications = context.getSystemService(android.app.NotificationManager::class.java).activeNotifications
        assertEquals(1, notifications.size)
        assertEquals(chats.list().single().id, notifications.single().tag)
        assertTrue(adapters.RoomNotificationQueue(database.chatDao()).pending().isEmpty())
        assertEquals(ListenableWorker.Result.success(), worker().doWork())
        assertEquals(1, chats.list().size)
    }

    @Test
    fun repeatedSchedulingKeepsOnePersistentPeriodicJob() {
        ReminderWorker.schedule(context)
        ReminderWorker.schedule(context)
        val work = WorkManager.getInstance(context).getWorkInfosForUniqueWork(ReminderWorker.WORK_NAME).get()
        assertEquals(1, work.size)
        assertEquals(WorkInfo.State.ENQUEUED, work.single().state)
        assertEquals(900_000L, work.single().periodicityInfo!!.repeatIntervalMillis)
    }
}
