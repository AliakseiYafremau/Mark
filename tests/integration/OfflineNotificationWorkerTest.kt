package tests.integration

import adapters.*
import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.work.*
import androidx.work.testing.*
import app.NotificationWorker
import domain.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant
import java.util.concurrent.Executor

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OfflineNotificationWorkerTest {
    @Test
    fun publishesSavedQueueWithoutNetworkOrValidLlmConfiguration() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.deleteDatabase("mark.db")
        WorkManagerTestInitHelper.initializeTestWorkManager(context, Configuration.Builder().setExecutor(Executor { it.run() }).build())
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        // No connectivity is provided by TestDriver. A publisher must have no network constraint.
        NotificationWorker.schedule(context)
        val info = WorkManager.getInstance(context).getWorkInfosForUniqueWork(NotificationWorker.PERIODIC_WORK_NAME).get().single()
        assertEquals(NetworkType.NOT_REQUIRED, info.constraints.requiredNetworkType)
        val db = MarkDatabase.create(context)
        try {
            val now = Instant.now()
            val note = Note.createAssistantNote("offline-note", "Dentist", emptyList(), now.minusSeconds(60), now)
            RoomBackedNoteRepository(db.noteDao()).save(note)
            val chat = Chat.createReminderStartedChat("offline-chat", "Dentist", note.id, now).apply {
                addMessage(Message.assistantPlainText("message", "Call your dentist", now))
            }
            assertTrue(RoomReminderDeliveryRepository(db).completeDelivery(note.id, note.reminderTime!!, chat, now))
            // Default settings are incomplete: any attempt to regenerate through LLM would fail.
            val worker = TestWorkerBuilder<NotificationWorker>(context, Executor { it.run() }).build()
            assertEquals(ListenableWorker.Result.success(), worker.doWork())
            assertTrue(RoomNotificationQueue(db.chatDao()).pending().isEmpty())
            assertEquals("offline-chat", context.getSystemService(NotificationManager::class.java).activeNotifications.single().tag)
            assertEquals(ListenableWorker.Result.success(), worker.doWork())
            assertEquals(1, context.getSystemService(NotificationManager::class.java).activeNotifications.size)
        } finally {
            WorkManager.getInstance(context).cancelAllWork().result.get()
            db.close(); context.deleteDatabase("mark.db")
        }
    }
}
