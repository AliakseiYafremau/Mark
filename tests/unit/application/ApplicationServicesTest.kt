package tests.unit.application

import application.AssistantChatService
import application.AssistantReply
import application.AssistantToolBus
import application.ChatRepository
import application.Clock
import application.IdGenerator
import application.LlmGateway
import application.LlmRequest
import application.NoteRepository
import application.NotesService
import application.SettingsRepository
import application.SettingsService
import application.ToolCallRequest
import domain.AppLocale
import domain.AppSettings
import domain.AppTheme
import domain.Chat
import domain.LlmConfiguration
import domain.MessageKind
import domain.Note
import domain.NoteSource
import domain.ReminderState
import domain.SpeakerRole
import java.time.Instant

fun runApplicationServiceTests() {
    notesCrudPersistsAndUpdatesReminderState()
    notesManualCrudUsesSpaceSeparatedTagsAndKeepsReminderMetadata()
    notesServiceRejectsBlankText()
    domainFactoriesNormalizeAndEncapsulateBehavior()
    chatServiceSupportsMultipleChatsAndSelection()
    chatServiceCreatesDistinctTitlesWithinSameMinute()
    chatServiceCreatesChatAndPostsConfiguredReply()
    chatServiceFallsBackToSystemMessageWithoutConfiguration()
    chatServiceExecutesToolCallAndSavesAssistantNote()
    chatServiceUpdatesClearNoteFromToolCall()
    chatServiceRequestsConfirmationForUncertainCreate()
    chatServiceRequestsConfirmationForUncertainUpdate()
    chatServiceRepeatsConfirmationPromptForInvalidReply()
    chatServiceRequestsChoiceForAmbiguousUpdate()
    chatServiceRepeatsChoicePromptForInvalidSelection()
    chatServiceRequiresConfirmationBeforeDeletingNote()
    chatServiceRequestsChoiceBeforeDeletingAmbiguousNote()
    chatServiceReportsNoMatchForUpdate()
    chatServiceReportsNoMatchForDelete()
    settingsServiceRoundTripsThemeLocaleAndLlmConfig()
}

private fun notesCrudPersistsAndUpdatesReminderState() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:00:00Z"))
    val notesService = NotesService(noteRepository, clock, SequenceIdGenerator())

    val created = notesService.createNote(
        text = "Book dentist appointment",
        tags = listOf("health", "health", "admin"),
        reminderTime = Instant.parse("2026-08-10T08:30:00Z"),
    )
    check(created.tags == listOf("health", "admin"))
    check(notesService.listNotes().size == 1)

    val updated = notesService.updateNote(
        noteId = created.id,
        text = "Book annual dentist appointment",
        tags = listOf("health"),
        reminderTime = null,
    )
    check(updated.text.contains("annual"))
    check(updated.reminderTime == null)
    check(updated.id == created.id)

    notesService.deleteNote(created.id)
    check(notesService.listNotes().isEmpty())
}

private fun notesServiceRejectsBlankText() {
    val notesService = NotesService(InMemoryNoteRepository(), FixedClock(Instant.EPOCH), SequenceIdGenerator())
    var failed = false
    try {
        notesService.createNote("   ", emptyList(), null)
    } catch (_: IllegalArgumentException) {
        failed = true
    }
    check(failed)
}

private fun notesManualCrudUsesSpaceSeparatedTagsAndKeepsReminderMetadata() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T10:00:00Z"))
    val notesService = NotesService(noteRepository, clock, SequenceIdGenerator())
    val assistantReminder = Note.createAssistantNote(
        id = "assistant-1",
        text = "Water the plants",
        tags = listOf("home"),
        reminderTime = Instant.parse("2026-08-10T08:30:00Z"),
        now = Instant.parse("2026-08-06T09:59:00Z"),
    )
    noteRepository.save(assistantReminder)

    val created = notesService.createNote(
        text = " Buy groceries ",
        tags = listOf("errands", "weekly", "weekly"),
        reminderTime = null,
    )
    check(created.source == NoteSource.USER)
    check(created.tags == listOf("errands", "weekly"))
    check(created.reminderTime == null)

    val updated = notesService.updateNote(
        noteId = assistantReminder.id,
        text = "Water the balcony plants",
        tags = listOf("home", "urgent"),
        reminderTime = assistantReminder.reminderTime,
    )
    check(updated.source == NoteSource.ASSISTANT)
    check(updated.tags == listOf("home", "urgent"))
    check(updated.reminderTime == Instant.parse("2026-08-10T08:30:00Z"))
    check(updated.reminderState == ReminderState.ACTIVE)
}

private fun domainFactoriesNormalizeAndEncapsulateBehavior() {
    val now = Instant.parse("2026-08-06T09:03:00Z")
    val created = Note.createUserNote(
        id = "note-1",
        text = "  Dentist appointment  ",
        tags = listOf(" health ", "", "health", "admin"),
        reminderTime = Instant.parse("2026-08-10T08:30:00Z"),
        now = now,
    )
    check(created.text == "Dentist appointment")
    check(created.tags == listOf("health", "admin"))
    check(created.source == NoteSource.USER)
    check(created.reminderState == ReminderState.ACTIVE)

    val assistantNote = Note.createAssistantNote(
        id = "note-2",
        text = "  Bring umbrella  ",
        tags = listOf("weather"),
        reminderTime = null,
        now = now,
    )
    check(assistantNote.source == NoteSource.ASSISTANT)
    check(assistantNote.reminderState == ReminderState.DONE)

    created.edit(
        text = "  Annual dentist appointment ",
        tags = listOf("admin", "admin"),
        reminderTime = null,
        now = now.plusSeconds(60),
    )
    check(created.text == "Annual dentist appointment")
    check(created.tags == listOf("admin"))
    check(created.reminderState == ReminderState.DONE)

    val chat = Chat.createUserStartedChat(id = "chat-1", title = "2026-08-06 09:03", now = now)
    chat.addMessage(domain.Message.userPlainText("msg-1", " hello ", now))
    check(chat.messages.single().text == "hello")
}

private fun chatServiceSupportsMultipleChatsAndSelection() {
    val chatRepository = InMemoryChatRepository()
    val settingsRepository = InMemorySettingsRepository(AppSettings.defaults())
    val chatService = AssistantChatService(
        chatRepository = chatRepository,
        settingsRepository = settingsRepository,
        llmGateway = PreviewGateway(),
        toolBus = AssistantToolBus(InMemoryNoteRepository(), FixedClock(Instant.parse("2026-08-06T09:04:00Z")), SequenceIdGenerator()),
        clock = FixedClock(Instant.parse("2026-08-06T09:04:00Z")),
        idGenerator = SequenceIdGenerator(),
    )

    val firstChat = chatService.listChats().single()
    val secondChat = chatService.createChat()
    check(firstChat.id != secondChat.id)
    check(chatService.listChats().size == 2)
    check(firstChat.title == "2026-08-06 09:04")
    check(secondChat.title == "2026-08-06 09:04 (2)")

    chatService.sendMessage(secondChat.id, "hello")
    check(chatService.loadChat(secondChat.id).messages.size == 2)
    check(chatService.loadChat(firstChat.id).messages.isEmpty())
}

private fun chatServiceCreatesDistinctTitlesWithinSameMinute() {
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = InMemorySettingsRepository(AppSettings.defaults()),
        llmGateway = PreviewGateway(),
        toolBus = AssistantToolBus(InMemoryNoteRepository(), FixedClock(Instant.parse("2026-08-06T09:04:00Z")), SequenceIdGenerator()),
        clock = FixedClock(Instant.parse("2026-08-06T09:04:00Z")),
        idGenerator = SequenceIdGenerator(),
    )

    val firstChat = chatService.listChats().single()
    val secondChat = chatService.createChat()
    val thirdChat = chatService.createChat()

    check(firstChat.title == "2026-08-06 09:04")
    check(secondChat.title == "2026-08-06 09:04 (2)")
    check(thirdChat.title == "2026-08-06 09:04 (3)")
}

private fun chatServiceCreatesChatAndPostsConfiguredReply() {
    val chatRepository = InMemoryChatRepository()
    val settingsRepository = InMemorySettingsRepository(
        AppSettings.create(
            llmConfiguration = LlmConfiguration.create("OpenAI", "gpt-test", "secret"),
            theme = AppTheme.DARK,
            locale = AppLocale.ENGLISH,
        ),
    )
    val chatService = AssistantChatService(
        chatRepository = chatRepository,
        settingsRepository = settingsRepository,
        llmGateway = PreviewGateway(),
        toolBus = AssistantToolBus(InMemoryNoteRepository(), FixedClock(Instant.parse("2026-08-06T09:05:00Z")), SequenceIdGenerator()),
        clock = FixedClock(Instant.parse("2026-08-06T09:05:00Z")),
        idGenerator = SequenceIdGenerator(),
    )

    val chat = chatService.listChats().single()
    val result = chatService.sendMessage(chat.id, "Remember my lunch tomorrow")
    check(result.chat.messages.size == 2)
    check(result.assistantMessage.role == SpeakerRole.ASSISTANT)
    check(result.assistantMessage.kind == MessageKind.PLAIN_TEXT)
    check(result.assistantMessage.text.contains("OpenAI/gpt-test"))
    check(chatRepository.list().single().messages.size == 2)
}

private fun chatServiceFallsBackToSystemMessageWithoutConfiguration() {
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = InMemorySettingsRepository(AppSettings.defaults()),
        llmGateway = PreviewGateway(),
        toolBus = AssistantToolBus(InMemoryNoteRepository(), FixedClock(Instant.parse("2026-08-06T09:10:00Z")), SequenceIdGenerator()),
        clock = FixedClock(Instant.parse("2026-08-06T09:10:00Z")),
        idGenerator = SequenceIdGenerator(),
    )

    val chat = chatService.listChats().single()
    val result = chatService.sendMessage(chat.id, "Hello")
    check(result.assistantMessage.role == SpeakerRole.SYSTEM)
    check(result.assistantMessage.kind == MessageKind.SYSTEM_EVENT)
    check(result.assistantMessage.text.contains("Settings"))
}

private fun chatServiceExecutesToolCallAndSavesAssistantNote() {
    val chatRepository = InMemoryChatRepository()
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:12:00Z"))
    val idGenerator = SequenceIdGenerator()
    val chatService = AssistantChatService(
        chatRepository = chatRepository,
        settingsRepository = InMemorySettingsRepository(
            AppSettings.create(
                llmConfiguration = LlmConfiguration.create("OpenAI", "gpt-tool", "secret"),
                theme = AppTheme.DARK,
                locale = AppLocale.ENGLISH,
            ),
        ),
        llmGateway = ToolCallingGateway(),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    val result = chatService.sendMessage(chat.id, "Remember to buy milk")

    check(result.assistantMessage.role == SpeakerRole.ASSISTANT)
    check(result.assistantMessage.text.contains("Saved the note"))
    check(result.chat.messages.size == 3)
    check(result.chat.messages[1].kind == MessageKind.SYSTEM_EVENT)
    check(result.chat.messages[1].text.contains("create_note saved note"))
    val savedNote = noteRepository.list().single()
    check(savedNote.source == NoteSource.ASSISTANT)
    check(savedNote.text == "Buy milk")
    check(savedNote.tags == listOf("shopping", "errands"))
}

private fun chatServiceUpdatesClearNoteFromToolCall() {
    val chatRepository = InMemoryChatRepository()
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:13:00Z"))
    val idGenerator = SequenceIdGenerator()
    val existingNote = Note.createAssistantNote(
        id = "note-1",
        text = "Buy milk",
        tags = listOf("shopping"),
        reminderTime = null,
        now = Instant.parse("2026-08-06T09:00:00Z"),
    )
    noteRepository.save(existingNote)
    val chatService = AssistantChatService(
        chatRepository = chatRepository,
        settingsRepository = configuredSettingsRepository("gpt-update"),
        llmGateway = UpdateNoteGateway(),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    val result = chatService.sendMessage(chat.id, "Update my milk note")

    check(result.assistantMessage.role == SpeakerRole.ASSISTANT)
    check(result.assistantMessage.text.contains("Updated the note"))
    check(result.chat.messages[1].kind == MessageKind.SYSTEM_EVENT)
    check(result.chat.messages[1].text.contains("update_note updated note"))
    val savedNote = noteRepository.list().single()
    check(savedNote.text == "Buy oat milk")
    check(savedNote.tags == listOf("shopping", "weekly"))
}

private fun chatServiceRequestsConfirmationForUncertainCreate() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:14:00Z"))
    val idGenerator = SequenceIdGenerator()
    val llmGateway = OneShotToolGateway(
        ToolCallRequest(
            toolName = "create_note",
            arguments = mapOf(
                "text" to "Prefers aisle seats",
                "tags" to "travel preference",
                "confirmationRequired" to "true",
            ),
        ),
    )
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = configuredSettingsRepository("gpt-confirm"),
        llmGateway = llmGateway,
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    val firstTurn = chatService.sendMessage(chat.id, "Maybe remember I prefer aisle seats")

    check(firstTurn.assistantMessage.kind == MessageKind.CONFIRMATION)
    check(firstTurn.chat.pendingInteraction != null)
    check(noteRepository.list().isEmpty())

    val secondTurn = chatService.sendMessage(chat.id, "yes")

    check(secondTurn.assistantMessage.kind == MessageKind.SYSTEM_EVENT)
    check(secondTurn.assistantMessage.text.contains("create_note saved note"))
    check(secondTurn.chat.pendingInteraction == null)
    check(noteRepository.list().single().text == "Prefers aisle seats")
    check(llmGateway.callCount == 1)
}

private fun chatServiceRequestsConfirmationForUncertainUpdate() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:14:30Z"))
    val idGenerator = SequenceIdGenerator()
    noteRepository.save(
        Note.createAssistantNote(
            id = "note-1",
            text = "Book dentist appointment",
            tags = listOf("health"),
            reminderTime = null,
            now = Instant.parse("2026-08-06T09:00:00Z"),
        ),
    )
    val llmGateway = OneShotToolGateway(
        ToolCallRequest(
            toolName = "update_note",
            arguments = mapOf(
                "query" to "dentist",
                "text" to "Book annual dentist appointment",
                "tags" to "health yearly",
                "confirmationRequired" to "true",
            ),
        ),
    )
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = configuredSettingsRepository("gpt-confirm-update"),
        llmGateway = llmGateway,
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    val firstTurn = chatService.sendMessage(chat.id, "Update my dentist note")
    check(firstTurn.assistantMessage.kind == MessageKind.CONFIRMATION)
    check(firstTurn.assistantMessage.text.contains("Update this note?"))
    check(noteRepository.list().single().text == "Book dentist appointment")

    val secondTurn = chatService.sendMessage(chat.id, "yes")
    check(secondTurn.assistantMessage.kind == MessageKind.SYSTEM_EVENT)
    check(secondTurn.assistantMessage.text.contains("update_note updated note note-1"))
    check(noteRepository.list().single().text == "Book annual dentist appointment")
    check(llmGateway.callCount == 1)
}

private fun chatServiceRepeatsConfirmationPromptForInvalidReply() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:14:45Z"))
    val idGenerator = SequenceIdGenerator()
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = configuredSettingsRepository("gpt-confirm-invalid"),
        llmGateway = OneShotToolGateway(
            ToolCallRequest(
                toolName = "create_note",
                arguments = mapOf(
                    "text" to "Prefers window seats",
                    "confirmationRequired" to "true",
                ),
            ),
        ),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    chatService.sendMessage(chat.id, "Maybe remember I prefer window seats")
    val followUp = chatService.sendMessage(chat.id, "maybe")

    check(followUp.assistantMessage.kind == MessageKind.CONFIRMATION)
    check(followUp.assistantMessage.text.contains("Reply yes or no."))
    check(chatService.loadChat(chat.id).pendingInteraction != null)
    check(noteRepository.list().isEmpty())
}

private fun chatServiceRequestsChoiceForAmbiguousUpdate() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:15:00Z"))
    val idGenerator = SequenceIdGenerator()
    noteRepository.save(
        Note.createAssistantNote(
            id = "note-1",
            text = "Buy milk",
            tags = listOf("shopping"),
            reminderTime = null,
            now = Instant.parse("2026-08-06T09:00:00Z"),
        ),
    )
    noteRepository.save(
        Note.createAssistantNote(
            id = "note-2",
            text = "Buy milk for office",
            tags = listOf("shopping", "office"),
            reminderTime = null,
            now = Instant.parse("2026-08-06T09:01:00Z"),
        ),
    )
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = configuredSettingsRepository("gpt-choice"),
        llmGateway = AmbiguousUpdateGateway(),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    val firstTurn = chatService.sendMessage(chat.id, "Update my milk note")

    check(firstTurn.assistantMessage.kind == MessageKind.CHOICE_REQUEST)
    check(firstTurn.assistantMessage.text.contains("1."))
    check(chatService.loadChat(chat.id).pendingInteraction != null)

    val secondTurn = chatService.sendMessage(chat.id, "2")

    check(secondTurn.assistantMessage.kind == MessageKind.SYSTEM_EVENT)
    check(secondTurn.assistantMessage.text.contains("update_note updated note note-2"))
    check(chatService.loadChat(chat.id).pendingInteraction == null)
    val updatedOfficeNote = noteRepository.list().first { it.id == "note-2" }
    check(updatedOfficeNote.text == "Buy milk and fruit for office")
    check(noteRepository.list().first { it.id == "note-1" }.text == "Buy milk")
}

private fun chatServiceRepeatsChoicePromptForInvalidSelection() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:15:30Z"))
    val idGenerator = SequenceIdGenerator()
    noteRepository.save(
        Note.createAssistantNote(
            id = "note-1",
            text = "Buy milk",
            tags = listOf("shopping"),
            reminderTime = null,
            now = Instant.parse("2026-08-06T09:00:00Z"),
        ),
    )
    noteRepository.save(
        Note.createAssistantNote(
            id = "note-2",
            text = "Buy milk for office",
            tags = listOf("shopping", "office"),
            reminderTime = null,
            now = Instant.parse("2026-08-06T09:01:00Z"),
        ),
    )
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = configuredSettingsRepository("gpt-choice-invalid"),
        llmGateway = AmbiguousUpdateGateway(),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    chatService.sendMessage(chat.id, "Update my milk note")
    val followUp = chatService.sendMessage(chat.id, "banana")

    check(followUp.assistantMessage.kind == MessageKind.CHOICE_REQUEST)
    check(followUp.assistantMessage.text.contains("Reply with a number or note id."))
    check(chatService.loadChat(chat.id).pendingInteraction != null)
    check(noteRepository.list().first { it.id == "note-1" }.text == "Buy milk")
    check(noteRepository.list().first { it.id == "note-2" }.text == "Buy milk for office")
}

private fun chatServiceRequiresConfirmationBeforeDeletingNote() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:16:00Z"))
    val idGenerator = SequenceIdGenerator()
    noteRepository.save(
        Note.createAssistantNote(
            id = "note-1",
            text = "Cancel gym membership",
            tags = listOf("admin"),
            reminderTime = null,
            now = Instant.parse("2026-08-06T09:00:00Z"),
        ),
    )
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = configuredSettingsRepository("gpt-delete"),
        llmGateway = DeleteNoteGateway(),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    val firstTurn = chatService.sendMessage(chat.id, "Delete my gym note")

    check(firstTurn.assistantMessage.kind == MessageKind.CONFIRMATION)
    check(noteRepository.list().size == 1)

    val secondTurn = chatService.sendMessage(chat.id, "no")

    check(secondTurn.assistantMessage.kind == MessageKind.SYSTEM_EVENT)
    check(secondTurn.assistantMessage.text.contains("canceled"))
    check(noteRepository.list().size == 1)
    check(chatService.loadChat(chat.id).pendingInteraction == null)
}

private fun chatServiceRequestsChoiceBeforeDeletingAmbiguousNote() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:17:00Z"))
    val idGenerator = SequenceIdGenerator()
    noteRepository.save(
        Note.createAssistantNote(
            id = "note-1",
            text = "Call mom",
            tags = listOf("family"),
            reminderTime = null,
            now = Instant.parse("2026-08-06T09:00:00Z"),
        ),
    )
    noteRepository.save(
        Note.createAssistantNote(
            id = "note-2",
            text = "Call mom about tickets",
            tags = listOf("family", "travel"),
            reminderTime = null,
            now = Instant.parse("2026-08-06T09:01:00Z"),
        ),
    )
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = configuredSettingsRepository("gpt-delete-choice"),
        llmGateway = AmbiguousDeleteGateway(),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    val firstTurn = chatService.sendMessage(chat.id, "Delete the call mom note")
    check(firstTurn.assistantMessage.kind == MessageKind.CHOICE_REQUEST)

    val secondTurn = chatService.sendMessage(chat.id, "note-2")
    check(secondTurn.assistantMessage.kind == MessageKind.CONFIRMATION)
    check(noteRepository.list().size == 2)

    val thirdTurn = chatService.sendMessage(chat.id, "yes")
    check(thirdTurn.assistantMessage.kind == MessageKind.SYSTEM_EVENT)
    check(thirdTurn.assistantMessage.text.contains("delete_note removed note note-2"))
    check(noteRepository.list().map { it.id } == listOf("note-1"))
}

private fun chatServiceReportsNoMatchForUpdate() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:18:00Z"))
    val idGenerator = SequenceIdGenerator()
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = configuredSettingsRepository("gpt-update-miss"),
        llmGateway = NoMatchUpdateGateway(),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    val turn = chatService.sendMessage(chat.id, "Update my passport note")

    check(turn.assistantMessage.kind == MessageKind.SYSTEM_EVENT)
    check(turn.assistantMessage.text.contains("update_note found no notes"))
    check(chatService.loadChat(chat.id).pendingInteraction == null)
}

private fun chatServiceReportsNoMatchForDelete() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:18:30Z"))
    val idGenerator = SequenceIdGenerator()
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = configuredSettingsRepository("gpt-delete-miss"),
        llmGateway = NoMatchDeleteGateway(),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    val turn = chatService.sendMessage(chat.id, "Delete my passport note")

    check(turn.assistantMessage.kind == MessageKind.SYSTEM_EVENT)
    check(turn.assistantMessage.text.contains("delete_note found no notes"))
    check(chatService.loadChat(chat.id).pendingInteraction == null)
}

private fun settingsServiceRoundTripsThemeLocaleAndLlmConfig() {
    val repository = InMemorySettingsRepository(AppSettings.defaults())
    val service = SettingsService(repository)

    val saved = service.save(
        provider = "Anthropic",
        model = "claude-test",
        apiKey = "key",
        theme = AppTheme.LIGHT,
        locale = AppLocale.SPANISH,
    )

    check(saved.theme == AppTheme.LIGHT)
    check(saved.locale == AppLocale.SPANISH)
    check(service.load().llmConfiguration.provider == "Anthropic")
}

private class InMemoryChatRepository : ChatRepository {
    private val chats = linkedMapOf<String, Chat>()

    override fun list(): List<Chat> {
        return chats.values.toList()
    }

    override fun save(chat: Chat) {
        chats[chat.id] = chat
    }
}

private class InMemoryNoteRepository : NoteRepository {
    private val notes = linkedMapOf<String, Note>()

    override fun list(): List<Note> {
        return notes.values.toList()
    }

    override fun save(note: Note) {
        notes[note.id] = note
    }

    override fun delete(noteId: String) {
        notes.remove(noteId)
    }
}

private class InMemorySettingsRepository(private var settings: AppSettings) : SettingsRepository {
    override fun load(): AppSettings {
        return settings
    }

    override fun save(settings: AppSettings) {
        this.settings = settings
    }
}

private class FixedClock(private val instant: Instant) : Clock {
    override fun now(): Instant {
        return instant
    }
}

private class SequenceIdGenerator : IdGenerator {
    private var next = 1

    override fun newId(): String {
        return "id-${next++}"
    }
}

private class PreviewGateway : LlmGateway {
    override fun respond(request: LlmRequest): AssistantReply {
        return AssistantReply("[${request.configuration.provider}/${request.configuration.model}] ${request.latestUserMessage}")
    }
}

private class ToolCallingGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        if (request.toolResults.isEmpty()) {
            return ToolCallRequest(
                toolName = "create_note",
                arguments = mapOf(
                    "text" to "Buy milk",
                    "tags" to "shopping errands",
                ),
            )
        }

        check(request.toolResults.single().toolName == "create_note")
        return AssistantReply("Saved the note. ${request.toolResults.single().summary}")
    }
}

private class UpdateNoteGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        if (request.toolResults.isEmpty()) {
            return ToolCallRequest(
                toolName = "update_note",
                arguments = mapOf(
                    "query" to "milk",
                    "text" to "Buy oat milk",
                    "tags" to "shopping weekly",
                ),
            )
        }

        return AssistantReply("Updated the note. ${request.toolResults.single().summary}")
    }
}

private class AmbiguousUpdateGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        return ToolCallRequest(
            toolName = "update_note",
            arguments = mapOf(
                "query" to "milk",
                "text" to "Buy milk and fruit for office",
                "tags" to "shopping office",
            ),
        )
    }
}

private class DeleteNoteGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        return ToolCallRequest(
            toolName = "delete_note",
            arguments = mapOf("query" to "gym"),
        )
    }
}

private class AmbiguousDeleteGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        return ToolCallRequest(
            toolName = "delete_note",
            arguments = mapOf("query" to "call mom"),
        )
    }
}

private class NoMatchUpdateGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        return ToolCallRequest(
            toolName = "update_note",
            arguments = mapOf(
                "query" to "passport",
                "text" to "Renew passport",
                "tags" to "travel",
            ),
        )
    }
}

private class NoMatchDeleteGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        return ToolCallRequest(
            toolName = "delete_note",
            arguments = mapOf("query" to "passport"),
        )
    }
}

private class OneShotToolGateway(
    private val initialOutcome: application.LlmOutcome,
) : LlmGateway {
    var callCount: Int = 0
        private set

    override fun respond(request: LlmRequest): application.LlmOutcome {
        callCount += 1
        check(callCount == 1) { "LLM should not be called again while resolving a pending interaction." }
        return initialOutcome
    }
}

private fun configuredSettingsRepository(model: String): SettingsRepository {
    return InMemorySettingsRepository(
        AppSettings.create(
            llmConfiguration = LlmConfiguration.create("OpenAI", model, "secret"),
            theme = AppTheme.DARK,
            locale = AppLocale.ENGLISH,
        ),
    )
}
