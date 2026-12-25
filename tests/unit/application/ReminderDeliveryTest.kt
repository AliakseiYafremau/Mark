package tests.unit.application

import application.*
import domain.*
import io.mockk.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class ReminderDeliveryTest {
    private val now = Instant.parse("2026-12-25T10:00:00Z")

    @Test
    fun failedDeliveryRemainsActiveAndCanBeDeliveredOnLaterAttempt() {
        listOf<LlmOutcome?>(LlmError("offline"), ToolCallRequest("search_notes", emptyMap()), AssistantReply(" "), null).forEach { failure ->
            val notes = mockk<NoteRepository>()
            val chats = mockk<ChatRepository>()
            val settings = mockk<SettingsRepository>()
            val gateway = mockk<LlmGateway>()
            val reminder = Note.createAssistantNote("note", "Call the dentist", emptyList(), now, now)
            every { notes.list() } returns listOf(reminder)
            every { notes.save(any()) } just runs
            every { chats.save(any()) } just runs
            every { settings.load() } returns AppSettings.create(
                LlmConfiguration.create("Preview", "", ""), AppTheme.DARK, AppLocale.ENGLISH,
            )
            every { gateway.respond(any()) } answers { failure ?: throw IllegalStateException("offline") }
            var time = now
            var id = 0
            val service = ReminderService(chats, notes, settings, gateway,
                object : Clock { override fun now() = time },
                object : IdGenerator { override fun newId() = "id-${++id}" })

            val failed = service.deliverDueReminders()
            assertEquals(listOf("note"), failed.skippedReminderIds)
            assertTrue(failed.deliveredChatIds.isEmpty())
            assertEquals(ReminderState.ACTIVE, reminder.reminderState)
            assertEquals(now, reminder.reminderTime)
            verify(exactly = 0) { chats.save(any()) }
            verify(exactly = 0) { notes.save(any()) }

            time = now.plusSeconds(900)
            every { gateway.respond(any()) } returns AssistantReply("Time to call your dentist")
            val delivered = service.deliverDueReminders()
            assertEquals(1, delivered.deliveredChatIds.size)
            assertEquals(ReminderState.DONE, reminder.reminderState)
            // A completed reminder must never be delivered again.
            assertTrue(service.deliverDueReminders().deliveredChatIds.isEmpty())
        }
    }

    @Test
    fun titleFailureDoesNotLoseSuccessfulReminderAndFallsBackToAssistantMessage() {
        val notes = mockk<NoteRepository>()
        val chats = mockk<ChatRepository>()
        val settings = mockk<SettingsRepository>()
        val gateway = mockk<LlmGateway>()
        val reminder = Note.createAssistantNote("note", "Dentist", emptyList(), now, now)
        every { notes.list() } returns listOf(reminder)
        every { notes.save(any()) } just runs
        val chat = slot<Chat>()
        every { chats.save(capture(chat)) } just runs
        every { settings.load() } returns AppSettings.create(
            LlmConfiguration.create("Preview", "", ""), AppTheme.DARK, AppLocale.ENGLISH,
        )
        listOf<LlmOutcome?>(LlmError("offline"), ToolCallRequest("unexpected", emptyMap()), AssistantReply(" "), null).forEachIndexed { index, failure ->
            reminder.edit(reminder.text, reminder.tags, now.minusSeconds(index.toLong() + 1), now)
            every { gateway.respond(any()) } answers {
                val request = firstArg<LlmRequest>()
                if (request.conversation.title == "Title generation") failure ?: throw IllegalStateException("offline")
                else AssistantReply("It is time to call your dentist")
            }
            var id = 0
            val service = ReminderService(chats, notes, settings, gateway,
                object : Clock { override fun now() = now.plusSeconds(2) },
                object : IdGenerator { override fun newId() = "id-${++id}" })
            assertEquals(1, service.deliverDueReminders().deliveredChatIds.size)
            assertEquals("It is time to call", chat.captured.title)
            assertEquals("It is time to call your dentist", chat.captured.messages.single().text)
        }
    }
}
