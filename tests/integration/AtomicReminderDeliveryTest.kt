package tests.integration

import adapters.*
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import domain.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
class AtomicReminderDeliveryTest {
    private lateinit var context: Context
    private lateinit var db: MarkDatabase
    private val now = Instant.parse("2026-12-26T10:00:00Z")
    private val due = now.minusSeconds(60)
    private fun notes() = RoomBackedNoteRepository(db.noteDao())
    private fun chats() = RoomBackedChatRepository(db.chatDao())
    private fun queue() = RoomNotificationQueue(db.chatDao())
    private fun chat(id: String) = Chat.createReminderStartedChat(id, "Dentist", "note", now).apply {
        addMessage(Message.assistantPlainText("message-$id", "Call your dentist", now))
    }

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase("atomic-reminder.db")
        db = MarkDatabase.create(context, "atomic-reminder.db")
        notes().save(Note.createAssistantNote("note", "Dentist", emptyList(), due, due))
    }

    @After
    fun tearDown() { db.close(); context.deleteDatabase("atomic-reminder.db") }

    @Test
    fun commitsChatDoneAndQueueOnceAndSurvivesReopeningDatabase() {
        val delivery = RoomReminderDeliveryRepository(db)
        assertTrue(delivery.completeDelivery("note", due, chat("one"), now))
        assertFalse(delivery.completeDelivery("note", due, chat("two"), now))
        db.close()
        db = MarkDatabase.create(context, "atomic-reminder.db")
        assertEquals(ReminderState.DONE, notes().list().single().reminderState)
        assertEquals("one", chats().list().single().id)
        assertEquals("one", queue().pending().single().id)
        assertTrue(db.deliveryDao().exists("note", due.toString()))
    }

    @Test
    fun failureAtLastWriteRollsBackEntireDeliveryAndAllowsRetry() {
        db.openHelper.writableDatabase.execSQL("CREATE TRIGGER fail_delivery BEFORE INSERT ON reminder_deliveries BEGIN SELECT RAISE(ABORT, 'disk error'); END")
        try {
            RoomReminderDeliveryRepository(db).completeDelivery("note", due, chat("one"), now)
            fail("Expected transaction failure")
        } catch (_: android.database.sqlite.SQLiteException) { }
        assertTrue(chats().list().isEmpty())
        assertTrue(queue().pending().isEmpty())
        assertEquals(ReminderState.ACTIVE, notes().list().single().reminderState)
        assertFalse(db.deliveryDao().exists("note", due.toString()))
        db.openHelper.writableDatabase.execSQL("DROP TRIGGER fail_delivery")
        assertTrue(RoomReminderDeliveryRepository(db).completeDelivery("note", due, chat("retry"), now))
    }

    @Test
    fun concurrentWorkersCommitOnlyOneChat() {
        val other = MarkDatabase.create(context, "atomic-reminder.db")
        val executor = Executors.newFixedThreadPool(2)
        val start = CountDownLatch(1)
        try {
            val futures = listOf(db, other).mapIndexed { index, connection -> executor.submit<Boolean> {
                start.await()
                RoomReminderDeliveryRepository(connection).completeDelivery("note", due, chat("chat-$index"), now)
            } }
            start.countDown()
            assertEquals(1, futures.count { it.get(10, TimeUnit.SECONDS) })
            assertEquals(1, chats().list().size)
            assertEquals(1, queue().pending().size)
        } finally { executor.shutdownNow(); other.close() }
    }

    @Test
    fun changedDeletedDoneAndNotYetDueRemindersAreNotCommitted() {
        val delivery = RoomReminderDeliveryRepository(db)
        val note = notes().list().single()
        note.edit(note.text, note.tags, now.plusSeconds(60), now)
        notes().save(note)
        assertFalse(delivery.completeDelivery("note", due, chat("stale"), now))
        assertFalse(delivery.completeDelivery("note", note.reminderTime!!, chat("early"), now))
        note.markReminderDone(now); notes().save(note)
        assertFalse(delivery.completeDelivery("note", note.reminderTime!!, chat("done"), now.plusSeconds(120)))
        notes().delete("note")
        assertFalse(delivery.completeDelivery("note", due, chat("deleted"), now))
        assertTrue(chats().list().isEmpty())
        assertTrue(queue().pending().isEmpty())
    }

    @Test
    fun uniqueOccurrenceKeyPreventsResendingOldTimeButAllowsNewTime() {
        val delivery = RoomReminderDeliveryRepository(db)
        assertTrue(delivery.completeDelivery("note", due, chat("one"), now))
        val note = notes().list().single()
        note.edit(note.text, note.tags, due.plusSeconds(10), now)
        note.edit(note.text, note.tags, due, now)
        notes().save(note)
        assertFalse(delivery.completeDelivery("note", due, chat("duplicate"), now))
        assertEquals(ReminderState.DONE, notes().list().single().reminderState)
        note.edit(note.text, note.tags, due.plusSeconds(10), now); notes().save(note)
        assertTrue(delivery.completeDelivery("note", due.plusSeconds(10), chat("new-occurrence"), now))
        assertEquals(2, chats().list().size)
    }
    @Test(expected = IllegalArgumentException::class)
    fun mismatchedChatCannotCompleteAnotherReminder() {
        val invalid = Chat.createReminderStartedChat("invalid", "Title", "another-note", now)
        RoomReminderDeliveryRepository(db).completeDelivery("note", due, invalid, now)
    }

}
