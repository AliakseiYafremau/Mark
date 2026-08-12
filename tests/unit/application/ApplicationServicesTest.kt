package tests.unit.application

import adapters.GroqLlmGateway
import adapters.JsonHttpTransport
import adapters.LocalPreviewLlmGateway
import adapters.ProviderRoutingLlmGateway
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
import application.NoOpAppLogger
import application.NotesService
import application.ReminderService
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
    chatServiceAllowsPreviewProviderWithoutApiKey()
    chatServiceFallsBackToSystemMessageWithoutConfiguration()
    chatServiceExecutesToolCallAndSavesAssistantNote()
    chatServiceCreatesReminderFromToolCall()
    chatServiceUpdatesClearNoteFromToolCall()
    chatServiceTurnsExistingNoteIntoReminderFromToolCall()
    chatServiceRequestsConfirmationForUncertainCreate()
    chatServiceRequestsConfirmationForUncertainUpdate()
    chatServiceRepeatsConfirmationPromptForInvalidReply()
    chatServiceRequestsChoiceForAmbiguousUpdate()
    chatServiceRepeatsChoicePromptForInvalidSelection()
    chatServiceRequiresConfirmationBeforeDeletingNote()
    chatServiceRequestsChoiceBeforeDeletingAmbiguousNote()
    chatServiceReportsNoMatchForUpdate()
    chatServiceReportsNoMatchForDelete()
    chatServiceUsesRelevantRecalledNoteInReply()
    chatServiceSurfacesMaterialConstraintFromRecalledNote()
    chatServiceKeepsRecallSilentForIrrelevantNotes()
    toolBusCloseReminderKeepsReminderTimeAndMarksDone()
    reminderServiceCreatesReminderOriginChatAndClosesDueReminder()
    reminderServiceSkipsAlreadyDeliveredReminder()
    reminderServiceLeavesDueReminderActiveWithoutConfiguration()
    settingsServiceRoundTripsThemeLocaleAndLlmConfig()
    settingsServiceRestoresProviderSpecificSavedConfiguration()
    settingsServiceKeepsPreviousValidLlmConfigurationWhenNewOneIsInvalid()
    settingsServiceAllowsPreviewWithoutPersistingModelOrApiKey()
    applicationServicesEmitStructuredLogs()
    providerRoutingGatewaySupportsPreviewProvider()
    providerRoutingGatewayReportsUnsupportedProvider()
    groqGatewayParsesPlainAssistantReply()
    groqGatewayParsesToolCallResponse()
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

    val reminder = Note.createAssistantNote(
        id = "note-3",
        text = "Take vitamins",
        tags = listOf("health"),
        reminderTime = Instant.parse("2026-08-10T08:30:00Z"),
        now = now,
    )
    reminder.markReminderDone(now.plusSeconds(120))
    check(reminder.reminderTime == Instant.parse("2026-08-10T08:30:00Z"))
    check(reminder.reminderState == ReminderState.DONE)
    reminder.edit(
        text = "Take vitamins after breakfast",
        tags = listOf("health", "morning"),
        reminderTime = Instant.parse("2026-08-10T08:30:00Z"),
        now = now.plusSeconds(180),
    )
    check(reminder.reminderTime == Instant.parse("2026-08-10T08:30:00Z"))
    check(reminder.reminderState == ReminderState.DONE)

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

private fun chatServiceAllowsPreviewProviderWithoutApiKey() {
    val chatRepository = InMemoryChatRepository()
    val settingsRepository = InMemorySettingsRepository(
        AppSettings.create(
            llmConfiguration = LlmConfiguration.create("Preview", "", ""),
            theme = AppTheme.DARK,
            locale = AppLocale.ENGLISH,
        ),
    )
    val chatService = AssistantChatService(
        chatRepository = chatRepository,
        settingsRepository = settingsRepository,
        llmGateway = PreviewGateway(),
        toolBus = AssistantToolBus(InMemoryNoteRepository(), FixedClock(Instant.parse("2026-08-06T09:07:00Z")), SequenceIdGenerator()),
        clock = FixedClock(Instant.parse("2026-08-06T09:07:00Z")),
        idGenerator = SequenceIdGenerator(),
    )

    val chat = chatService.listChats().single()
    val result = chatService.sendMessage(chat.id, "Hello")
    check(result.assistantMessage.role == SpeakerRole.ASSISTANT)
    check(result.assistantMessage.kind == MessageKind.PLAIN_TEXT)
    check(result.assistantMessage.text.contains("Preview/"))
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
    check(result.assistantMessage.text.contains("required settings"))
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

private fun chatServiceCreatesReminderFromToolCall() {
    val chatRepository = InMemoryChatRepository()
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:12:30Z"))
    val idGenerator = SequenceIdGenerator()
    val chatService = AssistantChatService(
        chatRepository = chatRepository,
        settingsRepository = InMemorySettingsRepository(
            AppSettings.create(
                llmConfiguration = LlmConfiguration.create("OpenAI", "gpt-reminder", "secret"),
                theme = AppTheme.DARK,
                locale = AppLocale.ENGLISH,
            ),
        ),
        llmGateway = ReminderToolGateway(),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    val result = chatService.sendMessage(chat.id, "Remind me to stretch tomorrow")

    check(result.assistantMessage.role == SpeakerRole.ASSISTANT)
    check(result.assistantMessage.text.contains("Saved the reminder"))
    check(result.chat.messages[1].kind == MessageKind.SYSTEM_EVENT)
    check(result.chat.messages[1].text.contains("create_reminder saved reminder"))
    val savedNote = noteRepository.list().single()
    check(savedNote.source == NoteSource.ASSISTANT)
    check(savedNote.text == "Stretch")
    check(savedNote.tags == listOf("health"))
    check(savedNote.reminderTime == Instant.parse("2026-08-07T09:00:00Z"))
    check(savedNote.reminderState == ReminderState.ACTIVE)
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

private fun chatServiceTurnsExistingNoteIntoReminderFromToolCall() {
    val chatRepository = InMemoryChatRepository()
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:13:30Z"))
    val idGenerator = SequenceIdGenerator()
    val existingNote = Note.createAssistantNote(
        id = "note-1",
        text = "Pay rent",
        tags = listOf("finance"),
        reminderTime = null,
        now = Instant.parse("2026-08-06T09:00:00Z"),
    )
    noteRepository.save(existingNote)
    val chatService = AssistantChatService(
        chatRepository = chatRepository,
        settingsRepository = configuredSettingsRepository("gpt-reminder-update"),
        llmGateway = UpdateReminderGateway(),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    val result = chatService.sendMessage(chat.id, "Remind me to pay rent tomorrow morning")

    check(result.assistantMessage.role == SpeakerRole.ASSISTANT)
    check(result.assistantMessage.text.contains("Updated the note"))
    val savedNote = noteRepository.list().single()
    check(savedNote.text == "Pay rent tomorrow morning")
    check(savedNote.tags == listOf("finance", "reminder"))
    check(savedNote.reminderTime == Instant.parse("2026-08-07T09:00:00Z"))
    check(savedNote.reminderState == ReminderState.ACTIVE)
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

private fun chatServiceUsesRelevantRecalledNoteInReply() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:18:45Z"))
    val idGenerator = SequenceIdGenerator()
    noteRepository.save(
        Note.createAssistantNote(
            id = "note-1",
            text = "Prefers aisle seats",
            tags = listOf("travel", "preference"),
            reminderTime = null,
            now = Instant.parse("2026-08-06T09:00:00Z"),
        ),
    )
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = configuredSettingsRepository("gpt-recall"),
        llmGateway = RelevantRecallGateway(),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    val turn = chatService.sendMessage(chat.id, "Book a flight for me")

    check(turn.assistantMessage.kind == MessageKind.PLAIN_TEXT)
    check(turn.assistantMessage.text.contains("aisle"))
    check(turn.chat.messages.size == 2)
}

private fun chatServiceSurfacesMaterialConstraintFromRecalledNote() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:18:50Z"))
    val idGenerator = SequenceIdGenerator()
    noteRepository.save(
        Note.createAssistantNote(
            id = "note-1",
            text = "When I ask for recipes, remind me that I have a nut allergy",
            tags = listOf("recipes", "allergy"),
            reminderTime = Instant.parse("2026-08-07T09:00:00Z"),
            now = Instant.parse("2026-08-06T09:00:00Z"),
        ),
    )
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = configuredSettingsRepository("gpt-recall-constraint"),
        llmGateway = ConstraintRecallGateway(),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    val turn = chatService.sendMessage(chat.id, "Suggest a dessert recipe")

    check(turn.assistantMessage.kind == MessageKind.PLAIN_TEXT)
    check(turn.assistantMessage.text.contains("nut allergy"))
    check(!turn.assistantMessage.text.contains("I found a note"))
    check(turn.chat.messages.size == 2)
}

private fun chatServiceKeepsRecallSilentForIrrelevantNotes() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:18:55Z"))
    val idGenerator = SequenceIdGenerator()
    noteRepository.save(
        Note.createAssistantNote(
            id = "note-1",
            text = "Renew passport next spring",
            tags = listOf("travel", "admin"),
            reminderTime = null,
            now = Instant.parse("2026-08-06T09:00:00Z"),
        ),
    )
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = configuredSettingsRepository("gpt-recall-silent"),
        llmGateway = IrrelevantRecallGateway(),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
        clock = clock,
        idGenerator = idGenerator,
    )

    val chat = chatService.listChats().single()
    val turn = chatService.sendMessage(chat.id, "Say hello")

    check(turn.assistantMessage.kind == MessageKind.PLAIN_TEXT)
    check(turn.assistantMessage.text == "Hello.")
    check(!turn.assistantMessage.text.contains("note"))
    check(!turn.assistantMessage.text.contains("passport"))
    check(turn.chat.messages.size == 2)
}

private fun toolBusCloseReminderKeepsReminderTimeAndMarksDone() {
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:19:10Z"))
    val reminder = Note.createAssistantNote(
        id = "note-1",
        text = "Stretch",
        tags = listOf("health"),
        reminderTime = Instant.parse("2026-08-10T08:30:00Z"),
        now = Instant.parse("2026-08-06T09:00:00Z"),
    )
    noteRepository.save(reminder)
    val toolBus = AssistantToolBus(noteRepository, clock, SequenceIdGenerator())

    val result = toolBus.execute(
        ToolCallRequest(
            toolName = "close_reminder",
            arguments = mapOf("noteId" to "note-1"),
        ),
    )

    check(result is application.ToolExecutionCompleted)
    val savedNote = noteRepository.list().single()
    check(savedNote.reminderTime == Instant.parse("2026-08-10T08:30:00Z"))
    check(savedNote.reminderState == ReminderState.DONE)
}

private fun reminderServiceCreatesReminderOriginChatAndClosesDueReminder() {
    val chatRepository = InMemoryChatRepository()
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-12T09:19:20Z"))
    val reminder = Note.createAssistantNote(
        id = "note-1",
        text = "Call the dentist",
        tags = listOf("health"),
        reminderTime = Instant.parse("2026-08-12T08:30:00Z"),
        now = Instant.parse("2026-08-11T09:00:00Z"),
    )
    noteRepository.save(reminder)
    val service = ReminderService(
        chatRepository = chatRepository,
        noteRepository = noteRepository,
        settingsRepository = configuredSettingsRepository("gpt-reminder-delivery"),
        llmGateway = ReminderDeliveryGateway(),
        clock = clock,
        idGenerator = SequenceIdGenerator(),
    )

    val result = service.deliverDueReminders()

    check(result.deliveredChatIds.size == 1)
    check(result.skippedReminderIds.isEmpty())
    val deliveredChat = chatRepository.list().single()
    check(deliveredChat.origin.name == "REMINDER")
    check(deliveredChat.triggerNoteId == "note-1")
    check(deliveredChat.title == "2026-08-12 09:19")
    check(deliveredChat.messages.size == 1)
    check(deliveredChat.messages.single().role == SpeakerRole.ASSISTANT)
    check(deliveredChat.messages.single().kind == MessageKind.PLAIN_TEXT)
    check(deliveredChat.messages.single().text.contains("Call the dentist"))
    val savedReminder = noteRepository.list().single()
    check(savedReminder.reminderState == ReminderState.DONE)
    check(savedReminder.reminderTime == Instant.parse("2026-08-12T08:30:00Z"))
}

private fun reminderServiceSkipsAlreadyDeliveredReminder() {
    val chatRepository = InMemoryChatRepository()
    val noteRepository = InMemoryNoteRepository()
    val reminder = Note.createAssistantNote(
        id = "note-1",
        text = "Stretch",
        tags = listOf("health"),
        reminderTime = Instant.parse("2026-08-12T08:30:00Z"),
        now = Instant.parse("2026-08-11T09:00:00Z"),
    )
    reminder.markReminderDone(Instant.parse("2026-08-12T08:31:00Z"))
    noteRepository.save(reminder)
    val service = ReminderService(
        chatRepository = chatRepository,
        noteRepository = noteRepository,
        settingsRepository = configuredSettingsRepository("gpt-reminder-delivery"),
        llmGateway = ReminderDeliveryGateway(),
        clock = FixedClock(Instant.parse("2026-08-12T09:19:25Z")),
        idGenerator = SequenceIdGenerator(),
    )

    val result = service.deliverDueReminders()

    check(result.deliveredChatIds.isEmpty())
    check(result.skippedReminderIds.isEmpty())
    check(chatRepository.list().isEmpty())
    check(noteRepository.list().single().reminderState == ReminderState.DONE)
}

private fun reminderServiceLeavesDueReminderActiveWithoutConfiguration() {
    val chatRepository = InMemoryChatRepository()
    val noteRepository = InMemoryNoteRepository()
    val reminder = Note.createAssistantNote(
        id = "note-1",
        text = "Pay rent",
        tags = listOf("finance"),
        reminderTime = Instant.parse("2026-08-12T08:30:00Z"),
        now = Instant.parse("2026-08-11T09:00:00Z"),
    )
    noteRepository.save(reminder)
    val service = ReminderService(
        chatRepository = chatRepository,
        noteRepository = noteRepository,
        settingsRepository = InMemorySettingsRepository(AppSettings.defaults()),
        llmGateway = ReminderDeliveryGateway(),
        clock = FixedClock(Instant.parse("2026-08-12T09:19:30Z")),
        idGenerator = SequenceIdGenerator(),
    )

    val result = service.deliverDueReminders()

    check(result.deliveredChatIds.isEmpty())
    check(result.skippedReminderIds == listOf("note-1"))
    check(chatRepository.list().isEmpty())
    check(noteRepository.list().single().reminderState == ReminderState.ACTIVE)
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

private fun settingsServiceRestoresProviderSpecificSavedConfiguration() {
    val repository = InMemorySettingsRepository(AppSettings.defaults())
    val service = SettingsService(repository)

    service.save(
        provider = "Groq",
        model = "llama-3.3-70b-versatile",
        apiKey = "groq-secret",
        theme = AppTheme.DARK,
        locale = AppLocale.ENGLISH,
    )
    service.save(
        provider = "Preview",
        model = "",
        apiKey = "",
        theme = AppTheme.LIGHT,
        locale = AppLocale.SPANISH,
    )

    val restoredGroq = service.selectProvider("Groq")
    check(restoredGroq.theme == AppTheme.LIGHT)
    check(restoredGroq.locale == AppLocale.SPANISH)
    check(restoredGroq.llmConfiguration.provider == "Groq")
    check(restoredGroq.llmConfiguration.model == "llama-3.3-70b-versatile")
    check(restoredGroq.llmConfiguration.apiKey == "groq-secret")

    val restoredPreview = service.selectProvider("Preview")
    check(restoredPreview.llmConfiguration.provider == "Preview")
    check(restoredPreview.llmConfiguration.model.isBlank())
    check(restoredPreview.llmConfiguration.apiKey.isBlank())
}

private fun settingsServiceKeepsPreviousValidLlmConfigurationWhenNewOneIsInvalid() {
    val repository = InMemorySettingsRepository(AppSettings.defaults())
    val service = SettingsService(repository)

    val initial = service.save(
        provider = "Groq",
        model = "llama-3.3-70b-versatile",
        apiKey = "groq-secret",
        theme = AppTheme.DARK,
        locale = AppLocale.ENGLISH,
    )
    check(initial.llmConfiguration.isComplete())

    val updated = service.save(
        provider = "Groq",
        model = "",
        apiKey = "",
        theme = AppTheme.LIGHT,
        locale = AppLocale.SPANISH,
    )

    check(updated.theme == AppTheme.LIGHT)
    check(updated.locale == AppLocale.SPANISH)
    check(updated.llmConfiguration.provider == "Groq")
    check(updated.llmConfiguration.model == "llama-3.3-70b-versatile")
    check(updated.llmConfiguration.apiKey == "groq-secret")
}

private fun settingsServiceAllowsPreviewWithoutPersistingModelOrApiKey() {
    val repository = InMemorySettingsRepository(AppSettings.defaults())
    val service = SettingsService(repository)

    val saved = service.save(
        provider = "Preview",
        model = "ignored-preview-model",
        apiKey = "ignored-preview-key",
        theme = AppTheme.SYSTEM,
        locale = AppLocale.ENGLISH,
    )

    check(saved.llmConfiguration.provider == "Preview")
    check(saved.llmConfiguration.model.isBlank())
    check(saved.llmConfiguration.apiKey.isBlank())
    check(saved.llmConfiguration.isComplete())
}

private fun applicationServicesEmitStructuredLogs() {
    val logger = RecordingLogger()
    val noteRepository = InMemoryNoteRepository()
    val clock = FixedClock(Instant.parse("2026-08-06T09:22:00Z"))
    val idGenerator = SequenceIdGenerator()
    val notesService = NotesService(noteRepository, clock, idGenerator, logger)
    val settingsService = SettingsService(InMemorySettingsRepository(AppSettings.defaults()), logger)
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = configuredSettingsRepository("gpt-logs"),
        llmGateway = PreviewGateway(),
        toolBus = AssistantToolBus(noteRepository, clock, idGenerator, logger),
        clock = clock,
        idGenerator = idGenerator,
        logger = logger,
    )

    val note = notesService.createNote("Inspect logs", listOf("debug"), null)
    notesService.updateNote(note.id, "Inspect structured logs", listOf("debug", "flow"), null)
    settingsService.save("Preview", "local", "", AppTheme.DARK, AppLocale.ENGLISH)
    val chat = chatService.listChats().single()
    chatService.sendMessage(chat.id, "hello")

    check(logger.hasEvent("notes.create.completed"))
    check(logger.hasEvent("notes.update.completed"))
    check(logger.hasEvent("settings.save.completed"))
    check(logger.hasEvent("chat.send.started"))
    check(logger.hasEvent("chat.send.completed"))
    check(logger.entries.none { entry -> entry.metadata.values.any { it.contains("Inspect") || it.contains("hello") } })
}

private fun providerRoutingGatewaySupportsPreviewProvider() {
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = InMemorySettingsRepository(
            AppSettings.create(
                llmConfiguration = LlmConfiguration.create("Preview", "local", "unused"),
                theme = AppTheme.DARK,
                locale = AppLocale.ENGLISH,
            ),
        ),
        llmGateway = ProviderRoutingLlmGateway(listOf(LocalPreviewLlmGateway())),
        toolBus = AssistantToolBus(InMemoryNoteRepository(), FixedClock(Instant.parse("2026-08-06T09:19:00Z")), SequenceIdGenerator()),
        clock = FixedClock(Instant.parse("2026-08-06T09:19:00Z")),
        idGenerator = SequenceIdGenerator(),
    )

    val chat = chatService.listChats().single()
    val turn = chatService.sendMessage(chat.id, "Hello from preview")

    check(turn.assistantMessage.kind == MessageKind.PLAIN_TEXT)
    check(turn.assistantMessage.text.contains("Preview/local"))
}

private fun providerRoutingGatewayReportsUnsupportedProvider() {
    val chatService = AssistantChatService(
        chatRepository = InMemoryChatRepository(),
        settingsRepository = InMemorySettingsRepository(
            AppSettings.create(
                llmConfiguration = LlmConfiguration.create("Anthropic", "claude-test", "secret"),
                theme = AppTheme.DARK,
                locale = AppLocale.ENGLISH,
            ),
        ),
        llmGateway = ProviderRoutingLlmGateway(listOf(LocalPreviewLlmGateway())),
        toolBus = AssistantToolBus(InMemoryNoteRepository(), FixedClock(Instant.parse("2026-08-06T09:19:30Z")), SequenceIdGenerator()),
        clock = FixedClock(Instant.parse("2026-08-06T09:19:30Z")),
        idGenerator = SequenceIdGenerator(),
    )

    val chat = chatService.listChats().single()
    val turn = chatService.sendMessage(chat.id, "Hello from unsupported provider")

    check(turn.assistantMessage.kind == MessageKind.SYSTEM_EVENT)
    check(turn.assistantMessage.text.contains("Unsupported provider"))
    check(turn.assistantMessage.text.contains("Anthropic"))
    check(!turn.assistantMessage.text.contains("Preview"))
}

private fun groqGatewayParsesPlainAssistantReply() {
    val transport = RecordingTransport(
        """
        {
          "choices": [
            {
              "message": {
                "content": "Hello from Groq"
              }
            }
          ]
        }
        """.trimIndent(),
    )

    val outcome = GroqLlmGateway(transport = transport).respond(
        request = LlmRequest(
            configuration = LlmConfiguration.create("Groq", "llama-3.3-70b-versatile", "secret"),
            conversation = Chat.createUserStartedChat("chat-1", "2026-08-06 09:20", Instant.parse("2026-08-06T09:20:00Z")),
            latestUserMessage = "Hello",
            availableTools = emptyList(),
            toolResults = emptyList(),
            executedToolCalls = emptyList(),
        ),
    )

    check(outcome is AssistantReply)
    check(outcome.text == "Hello from Groq")
    check(transport.lastBody!!.contains("\"parallel_tool_calls\":false"))
}

private fun groqGatewayParsesToolCallResponse() {
    val transport = RecordingTransport(
        """
        {
          "choices": [
            {
              "message": {
                "tool_calls": [
                  {
                    "id": "call_123",
                    "type": "function",
                    "function": {
                      "name": "create_note",
                      "arguments": "{\"text\":\"Buy milk\",\"tags\":\"shopping errands\",\"confirmationRequired\":true}"
                    }
                  }
                ]
              }
            }
          ]
        }
        """.trimIndent(),
    )

    val outcome = GroqLlmGateway(transport = transport).respond(
        request = LlmRequest(
            configuration = LlmConfiguration.create("Groq", "llama-3.3-70b-versatile", "secret"),
            conversation = Chat.createUserStartedChat("chat-1", "2026-08-06 09:21", Instant.parse("2026-08-06T09:21:00Z")),
            latestUserMessage = "Remember milk",
            availableTools = emptyList(),
            toolResults = emptyList(),
            executedToolCalls = emptyList(),
        ),
    )

    check(outcome is ToolCallRequest)
    check(outcome.toolName == "create_note")
    check(outcome.toolCallId == "call_123")
    check(outcome.arguments["text"] == "Buy milk")
    check(outcome.arguments["tags"] == "shopping errands")
    check(outcome.arguments["confirmationRequired"] == "true")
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

private class RecordingLogger : AppLogger {
    val entries = mutableListOf<LogEntry>()

    override fun log(level: LogLevel, event: String, metadata: Map<String, String>, error: Throwable?) {
        entries += LogEntry(level, event, metadata, error)
    }

    fun hasEvent(event: String): Boolean {
        return entries.any { it.event == event }
    }
}

private data class LogEntry(
    val level: LogLevel,
    val event: String,
    val metadata: Map<String, String>,
    val error: Throwable?,
)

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

private class ReminderToolGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        if (request.toolResults.isEmpty()) {
            return ToolCallRequest(
                toolName = "create_reminder",
                arguments = mapOf(
                    "text" to "Stretch",
                    "tags" to "health",
                    "reminderTime" to "2026-08-07T09:00:00Z",
                ),
            )
        }

        check(request.toolResults.single().toolName == "create_reminder")
        return AssistantReply("Saved the reminder. ${request.toolResults.single().summary}")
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

private class UpdateReminderGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        if (request.toolResults.isEmpty()) {
            return ToolCallRequest(
                toolName = "update_note",
                arguments = mapOf(
                    "query" to "rent",
                    "text" to "Pay rent tomorrow morning",
                    "tags" to "finance reminder",
                    "reminderTime" to "2026-08-07T09:00:00Z",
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

private class RelevantRecallGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        if (request.toolResults.isEmpty()) {
            return ToolCallRequest(
                toolName = "search_notes",
                arguments = mapOf("query" to "travel"),
            )
        }

        return AssistantReply("I'll look for aisle-seat options.")
    }
}

private class ConstraintRecallGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        if (request.toolResults.isEmpty()) {
            return ToolCallRequest(
                toolName = "search_notes",
                arguments = mapOf("query" to "recipes"),
            )
        }

        return AssistantReply("Since you have a nut allergy, try a berry sorbet.")
    }
}

private class IrrelevantRecallGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        if (request.toolResults.isEmpty()) {
            return ToolCallRequest(
                toolName = "search_notes",
                arguments = mapOf("query" to "travel"),
            )
        }

        return AssistantReply("Hello.")
    }
}

private class ReminderDeliveryGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        return AssistantReply("Reminder: ${request.latestUserMessage}")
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

private class RecordingTransport(
    private val responseBody: String,
) : JsonHttpTransport {
    var lastBody: String? = null
        private set

    override fun postJson(url: String, apiKey: String, body: String): String {
        lastBody = body
        check(url.contains("groq.com"))
        check(apiKey == "secret")
        return responseBody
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
