package tests.unit.application

import application.*
import domain.*
import io.mockk.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class ReminderDeliveryTest {
    private val now = Instant.parse("2026-12-25T10:00:00Z")
    private class Fixture {
        val notes = mockk<NoteRepository>()
        val delivery = mockk<ReminderDeliveryRepository>()
        val settings = mockk<SettingsRepository>()
        val gateway = mockk<LlmGateway>()
        val titles = mockk<ChatTitleGenerator>()
        val reminder = Note.createAssistantNote("note", "Call the dentist", emptyList(), Instant.EPOCH, Instant.EPOCH)
        var time = Instant.parse("2026-12-25T10:00:00Z")
        var id = 0
        val service = ReminderService(delivery, notes, settings, gateway,
            object : Clock { override fun now() = time },
            object : IdGenerator { override fun newId() = "id-${++id}" }, titles)
        init {
            every { notes.list() } returns listOf(reminder)
            tests.support.stubNoteQueries(notes)
            every { settings.load() } returns AppSettings.create(LlmConfiguration.create("Preview", "", ""), AppTheme.DARK, AppLocale.ENGLISH)
            every { gateway.respond(any()) } returns AssistantReply("Time to call your dentist")
            every { titles.generateTitle(any(), any(), any()) } returns "Dentist appointment"
            every { delivery.completeDelivery(any(), any(), any(), any()) } answers {
                reminder.markReminderDone(arg(3)); true
            }
        }
    }

    @Test
    fun reminderMessagesCarryAssistantSuggestedReplies() {
        val f = Fixture()
        every { f.gateway.respond(any()) } returns AssistantReply("Ready to call?", listOf("Ready", "Later"))
        val chat = slot<Chat>()
        every { f.delivery.completeDelivery(any(), any(), capture(chat), any()) } returns true
        f.service.deliverDueReminders()
        assertEquals(listOf("Ready", "Later"), chat.captured.messages.single().suggestedReplies)
    }

    @Test
    fun failedDeliveryRemainsActiveAndCanBeDeliveredOnLaterAttempt() {
        listOf<LlmOutcome?>(LlmError("offline"), ToolCallRequest("search_notes", emptyMap()), AssistantReply(" "), null).forEach { failure ->
            val f = Fixture()
            every { f.gateway.respond(any()) } answers { failure ?: throw IllegalStateException("offline") }
            assertEquals(listOf("note"), f.service.deliverDueReminders().skippedReminderIds)
            assertEquals(ReminderState.ACTIVE, f.reminder.reminderState)
            verify(exactly = 0) { f.delivery.completeDelivery(any(), any(), any(), any()) }
            f.time = now.plusSeconds(900)
            every { f.gateway.respond(any()) } returns AssistantReply("Time to call your dentist")
            assertEquals(1, f.service.deliverDueReminders().deliveredChatIds.size)
            assertEquals(ReminderState.DONE, f.reminder.reminderState)
            assertTrue(f.service.deliverDueReminders().deliveredChatIds.isEmpty())
        }
    }

    @Test
    fun titleModuleReceivesAssistantMessageAndSuccessfulDeliveryIsCommittedOnce() {
        val f = Fixture()
        val chat = slot<Chat>()
        every { f.delivery.completeDelivery("note", Instant.EPOCH, capture(chat), any()) } returns true
        assertEquals(1, f.service.deliverDueReminders().deliveredChatIds.size)
        assertEquals("Dentist appointment", chat.captured.title)
        verify { f.titles.generateTitle("Time to call your dentist", any(), now) }
        verify(exactly = 0) { f.notes.save(any()) }
    }

    @Test
    fun staleOrAlreadyCommittedDeliveryIsNotReportedAsNew() {
        val f = Fixture()
        every { f.delivery.completeDelivery(any(), any(), any(), any()) } returns false
        assertTrue(f.service.deliverDueReminders().deliveredChatIds.isEmpty())
    }

    @Test
    fun incompleteConfigurationDoesNotGenerateOrCommit() {
        val f = Fixture()
        every { f.settings.load() } returns AppSettings.defaults()
        assertEquals(listOf("note"), f.service.deliverDueReminders().skippedReminderIds)
        verify(exactly = 0) { f.gateway.respond(any()) }
        verify(exactly = 0) { f.delivery.completeDelivery(any(), any(), any(), any()) }
    }

    @Test(expected = IllegalStateException::class)
    fun storageFailurePropagatesForWorkerRetry() {
        val f = Fixture()
        every { f.delivery.completeDelivery(any(), any(), any(), any()) } throws IllegalStateException("disk full")
        f.service.deliverDueReminders()
    }

    @Test fun failedDueQueryPropagatesBeforeAnyGenerationOrCompletion() {
        val f = Fixture()
        every { f.notes.dueReminders(any(), any(), any()) } throws IllegalStateException("read failed")
        assertThrows(IllegalStateException::class.java) { f.service.deliverDueReminders() }
        verify(exactly = 0) { f.gateway.respond(any()); f.delivery.completeDelivery(any(), any(), any(), any()) }
    }
}
