package tests.unit.application

import application.AssistantChatService
import application.AssistantReply
import application.AssistantToolBus
import application.AppLogger
import application.ChatRepository
import application.Clock
import application.IdGenerator
import application.LlmGateway
import application.LogLevel
import application.LlmRequest
import application.NoteRepository
import application.NotesService
import application.ReminderService
import application.SettingsRepository
import application.SettingsService
import domain.AppLocale
import domain.AppSettings
import domain.AppTheme
import domain.Chat
import domain.LlmConfiguration
import domain.MessageKind
import domain.Note
import domain.NoteSource
import domain.ReminderState
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class ApplicationServicesTest {
    @Test
    fun notesServiceCreatesUserNote() {
        val noteRepository = mockk<NoteRepository>()
        every { noteRepository.save(any()) } just runs
        val savedNote = slot<Note>()
        every { noteRepository.save(capture(savedNote)) } just runs

        val service = NotesService(
            noteRepository = noteRepository,
            clock = FixedClock(Instant.parse("2026-08-06T09:00:00Z")),
            idGenerator = SequenceIdGenerator(),
        )

        val created = service.createNote(
            text = "Book dentist appointment",
            tags = listOf("health", "health", "admin"),
            reminderTime = Instant.parse("2026-08-10T08:30:00Z"),
        )

        assertEquals("id-1", created.id)
        assertEquals(NoteSource.USER, created.source)
        assertEquals(listOf("health", "admin"), created.tags)
        assertEquals(ReminderState.ACTIVE, created.reminderState)
        assertEquals(created, savedNote.captured)
    }

    @Test
    fun settingsServiceSavesCurrentProviderConfigurationEvenWhenItIsIncomplete() {
        val repository = mockk<SettingsRepository>()
        val existingSettings = AppSettings.create(
            llmConfiguration = LlmConfiguration.create("Groq", "test-model", "groq-secret"),
            theme = AppTheme.DARK,
            locale = AppLocale.ENGLISH,
        )
        every { repository.load() } returns existingSettings
        every { repository.save(any()) } just runs
        val savedSettings = slot<AppSettings>()
        every { repository.save(capture(savedSettings)) } just runs

        val service = SettingsService(repository)
        val updated = service.save(
            provider = "Groq",
            model = "",
            apiKey = "",
            theme = AppTheme.LIGHT,
            locale = AppLocale.SPANISH,
        )

        assertEquals(AppTheme.LIGHT, updated.theme)
        assertEquals(AppLocale.SPANISH, updated.locale)
        assertEquals("Groq", updated.llmConfiguration.provider)
        assertEquals("", updated.llmConfiguration.model)
        assertEquals("", updated.llmConfiguration.apiKey)
        assertEquals(updated, savedSettings.captured)
    }

    @Test
    fun assistantChatServiceCreatesChatAndPostsReply() {
        val chatRepository = mockk<ChatRepository>()
        val settingsRepository = mockk<SettingsRepository>()
        val noteRepository = mockk<NoteRepository>()
        val llmGateway = mockk<LlmGateway>()

        val storedChats = linkedMapOf<String, Chat>()
        every { chatRepository.list() } answers { storedChats.values.toList() }
        every { chatRepository.save(any()) } answers {
            val chat = firstArg<Chat>()
            storedChats[chat.id] = chat
        }
        every { settingsRepository.load() } returns AppSettings.create(
            llmConfiguration = LlmConfiguration.create("Groq", "llama-test", "secret"),
            theme = AppTheme.DARK,
            locale = AppLocale.ENGLISH,
        )
        every { noteRepository.list() } returns emptyList()
        every { llmGateway.respond(any()) } returnsMany listOf(
            AssistantReply("Trip planning"),
            AssistantReply("Hello from Preview"),
        )

        val service = AssistantChatService(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            llmGateway = llmGateway,
            toolBus = AssistantToolBus(
                noteRepository = noteRepository,
                clock = FixedClock(Instant.parse("2026-08-06T09:05:00Z")),
                idGenerator = SequenceIdGenerator(),
            ),
            clock = FixedClock(Instant.parse("2026-08-06T09:05:00Z")),
            idGenerator = SequenceIdGenerator(),
        )

        val chat = service.listChats().single()
        val result = service.sendMessage(chat.id, "Hello")

        assertEquals(2, result.chat.messages.size)
        assertEquals("Trip planning", result.chat.title)
        assertEquals(MessageKind.PLAIN_TEXT, result.assistantMessage.kind)
        assertEquals("Hello from Preview", result.assistantMessage.text)
        verify(atLeast = 1) { chatRepository.save(any()) }
        verify(exactly = 2) { llmGateway.respond(any()) }
    }

    @Test
    fun assistantChatServiceRenamesOnlyFreshUserChats() {
        val chatRepository = mockk<ChatRepository>()
        val settingsRepository = mockk<SettingsRepository>()
        val noteRepository = mockk<NoteRepository>()
        val llmGateway = mockk<LlmGateway>()

        val storedChats = linkedMapOf<String, Chat>()
        every { chatRepository.list() } answers { storedChats.values.toList() }
        every { chatRepository.save(any()) } answers {
            val chat = firstArg<Chat>()
            storedChats[chat.id] = chat
        }
        every { settingsRepository.load() } returns AppSettings.create(
            llmConfiguration = LlmConfiguration.create("Groq", "llama-test", "secret"),
            theme = AppTheme.DARK,
            locale = AppLocale.ENGLISH,
        )
        every { noteRepository.list() } returns emptyList()
        every { llmGateway.respond(any()) } returnsMany listOf(
            AssistantReply("Weekly groceries"),
            AssistantReply("First reply"),
            AssistantReply("Second reply"),
        )

        val service = AssistantChatService(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            llmGateway = llmGateway,
            toolBus = AssistantToolBus(
                noteRepository = noteRepository,
                clock = FixedClock(Instant.parse("2026-08-06T09:05:00Z")),
                idGenerator = SequenceIdGenerator(),
            ),
            clock = FixedClock(Instant.parse("2026-08-06T09:05:00Z")),
            idGenerator = SequenceIdGenerator(),
        )

        val chat = service.listChats().single()
        val firstTurn = service.sendMessage(chat.id, "Plan groceries for the week")
        val secondTurn = service.sendMessage(chat.id, "Add fruit")

        assertEquals("Weekly groceries", firstTurn.chat.title)
        assertEquals("Weekly groceries", secondTurn.chat.title)
        verify(exactly = 3) { llmGateway.respond(any()) }
    }

    @Test
    fun reminderServiceLeavesDueReminderActiveWithoutConfiguration() {
        val chatRepository = mockk<ChatRepository>()
        val noteRepository = mockk<NoteRepository>()
        val settingsRepository = mockk<SettingsRepository>()
        val llmGateway = mockk<LlmGateway>()
        val reminder = Note.createAssistantNote(
            id = "note-1",
            text = "Pay rent",
            tags = listOf("finance"),
            reminderTime = Instant.parse("2026-08-12T08:30:00Z"),
            now = Instant.parse("2026-08-11T09:00:00Z"),
        )
        every { noteRepository.list() } returns listOf(reminder)
        every { settingsRepository.load() } returns AppSettings.defaults()

        val service = ReminderService(
            chatRepository = chatRepository,
            noteRepository = noteRepository,
            settingsRepository = settingsRepository,
            llmGateway = llmGateway,
            clock = FixedClock(Instant.parse("2026-08-12T09:19:30Z")),
            idGenerator = SequenceIdGenerator(),
        )

        val result = service.deliverDueReminders()

        assertTrue(result.deliveredChatIds.isEmpty())
        assertEquals(listOf("note-1"), result.skippedReminderIds)
        assertEquals(ReminderState.ACTIVE, reminder.reminderState)
        verify(exactly = 0) { chatRepository.save(any()) }
        verify(exactly = 0) { noteRepository.save(any()) }
        verify(exactly = 0) { llmGateway.respond(any()) }
    }

    @Test
    fun reminderServiceGeneratesChatTitleFromDeliveredMessage() {
        val chatRepository = mockk<ChatRepository>()
        val noteRepository = mockk<NoteRepository>()
        val settingsRepository = mockk<SettingsRepository>()
        val llmGateway = mockk<LlmGateway>()
        val reminder = Note.createAssistantNote(
            id = "note-1",
            text = "Call the dentist",
            tags = listOf("health"),
            reminderTime = Instant.parse("2026-08-12T08:30:00Z"),
            now = Instant.parse("2026-08-11T09:00:00Z"),
        )
        val storedChats = linkedMapOf<String, Chat>()
        every { chatRepository.list() } answers { storedChats.values.toList() }
        every { chatRepository.save(any()) } answers {
            val chat = firstArg<Chat>()
            storedChats[chat.id] = chat
        }
        every { noteRepository.list() } returns listOf(reminder)
        every { noteRepository.save(any()) } just runs
        every { settingsRepository.load() } returns AppSettings.create(
            llmConfiguration = LlmConfiguration.create("Preview", "", ""),
            theme = AppTheme.DARK,
            locale = AppLocale.ENGLISH,
        )
        every { llmGateway.respond(any()) } answers {
            val request = firstArg<LlmRequest>()
            if (request.conversation.title == "Title generation") {
                assertTrue(request.latestUserMessage.contains("Reminder: Call the dentist"))
                AssistantReply("Dentist appointment")
            } else AssistantReply("Reminder: Call the dentist")
        }

        val service = ReminderService(
            chatRepository = chatRepository,
            noteRepository = noteRepository,
            settingsRepository = settingsRepository,
            llmGateway = llmGateway,
            clock = FixedClock(Instant.parse("2026-08-12T09:19:30Z")),
            idGenerator = SequenceIdGenerator(),
        )

        service.deliverDueReminders()

        assertEquals("Dentist appointment", storedChats.values.single().title)
        assertEquals(ReminderState.DONE, reminder.reminderState)
    }

    @Test
    fun applicationServicesEmitStructuredLogsWithoutPayloadContent() {
        val logger = RecordingLogger()
        val noteRepository = mockk<NoteRepository>()
        val settingsRepository = mockk<SettingsRepository>()
        val chatRepository = mockk<ChatRepository>()
        val llmGateway = mockk<LlmGateway>()
        val storedChats = linkedMapOf<String, Chat>()
        every { noteRepository.list() } returns emptyList()
        every { noteRepository.save(any()) } just runs
        every { settingsRepository.load() } returns AppSettings.create(
            llmConfiguration = LlmConfiguration.create("Preview", "", ""),
            theme = AppTheme.DARK,
            locale = AppLocale.ENGLISH,
        )
        every { settingsRepository.save(any()) } just runs
        every { chatRepository.list() } answers { storedChats.values.toList() }
        every { chatRepository.save(any()) } answers {
            val chat = firstArg<Chat>()
            storedChats[chat.id] = chat
        }
        every { llmGateway.respond(any()) } returns AssistantReply("Hi")

        val notesService = NotesService(
            noteRepository = noteRepository,
            clock = FixedClock(Instant.parse("2026-08-06T09:22:00Z")),
            idGenerator = SequenceIdGenerator(),
            logger = logger,
        )
        val settingsService = SettingsService(settingsRepository, logger)
        val chatService = AssistantChatService(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            llmGateway = llmGateway,
            toolBus = AssistantToolBus(
                noteRepository = noteRepository,
                clock = FixedClock(Instant.parse("2026-08-06T09:22:00Z")),
                idGenerator = SequenceIdGenerator(),
                logger = logger,
            ),
            clock = FixedClock(Instant.parse("2026-08-06T09:22:00Z")),
            idGenerator = SequenceIdGenerator(),
            logger = logger,
        )

        notesService.createNote("Inspect logs", listOf("debug"), null)
        settingsService.save("Preview", "", "", AppTheme.DARK, AppLocale.ENGLISH)
        val chat = chatService.listChats().single()
        chatService.sendMessage(chat.id, "hello")

        assertTrue(logger.hasEvent("notes.create.completed"))
        assertTrue(logger.hasEvent("settings.save.completed"))
        assertTrue(logger.hasEvent("chat.send.completed"))
        assertFalse(logger.entries.any { entry -> entry.metadata.values.any { it.contains("Inspect") || it.contains("hello") } })
    }
}

private class FixedClock(private val instant: Instant) : Clock {
    override fun now(): Instant = instant
}

private class SequenceIdGenerator : IdGenerator {
    private var next = 1

    override fun newId(): String = "id-${next++}"
}

private class RecordingLogger : AppLogger {
    val entries = mutableListOf<LogEntry>()

    override fun log(level: LogLevel, event: String, metadata: Map<String, String>, error: Throwable?) {
        entries += LogEntry(level, event, metadata, error)
    }

    fun hasEvent(event: String): Boolean = entries.any { it.event == event }
}

private data class LogEntry(
    val level: LogLevel,
    val event: String,
    val metadata: Map<String, String>,
    val error: Throwable?,
)
