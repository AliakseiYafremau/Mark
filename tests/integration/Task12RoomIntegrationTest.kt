package tests.integration

import adapters.MarkDatabase
import adapters.RoomBackedChatRepository
import adapters.RoomBackedNoteRepository
import adapters.RoomBackedSettingsRepository
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import application.AssistantChatService
import application.AssistantReply
import application.AssistantToolBus
import application.Clock
import application.IdGenerator
import application.LlmGateway
import application.LlmOutcome
import application.LlmRequest
import application.ReminderService
import application.ToolCallRequest
import domain.AppLocale
import domain.AppSettings
import domain.AppTheme
import domain.Chat
import domain.ChatOrigin
import domain.LlmConfiguration
import domain.MessageKind
import domain.Note
import domain.ReminderState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.nio.file.Files
import java.nio.file.Path
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class Task12RoomIntegrationTest {
    private lateinit var context: Context
    private lateinit var databasePath: Path
    private lateinit var database: MarkDatabase
    private lateinit var chatRepository: RoomBackedChatRepository
    private lateinit var noteRepository: RoomBackedNoteRepository
    private lateinit var settingsRepository: RoomBackedSettingsRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        databasePath = Files.createTempDirectory("mark-room-test").resolve("mark-test.db")
        database = MarkDatabase.createAtPath(context, databasePath)
        chatRepository = RoomBackedChatRepository(database.chatDao())
        noteRepository = RoomBackedNoteRepository(database.noteDao())
        settingsRepository = RoomBackedSettingsRepository(database.settingsDao())
        settingsRepository.save(
            AppSettings.create(
                llmConfiguration = LlmConfiguration.create("OpenAI", "gpt-test", "secret"),
                theme = AppTheme.DARK,
                locale = AppLocale.ENGLISH,
            ),
        )
    }

    @After
    fun tearDown() {
        database.close()
        Files.deleteIfExists(databasePath)
        Files.deleteIfExists(databasePath.parent)
    }

    @Test
    fun visibleSaveActionAndConfirmationFlowPersistThroughRoom() {
        val clock = FixedClock(Instant.parse("2026-08-06T09:14:00Z"))
        val idGenerator = SequenceIdGenerator()
        val llmGateway = QueueGateway(
            AssistantReply("Aisle seats"),
            ToolCallRequest(
                toolName = "create_note",
                arguments = mapOf(
                    "text" to "Prefers aisle seats",
                    "tags" to "travel, preference",
                    "confirmationRequired" to "true",
                ),
            ),
        )
        val service = AssistantChatService(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            llmGateway = llmGateway,
            titleGenerator = application.LlmChatTitleGenerator(llmGateway),
            toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
            clock = clock,
            idGenerator = idGenerator,
        )

        val chat = service.listChats().items.single()
        val firstTurn = service.sendMessage(chat.id, "Maybe remember I prefer aisle seats")
        assertEquals(MessageKind.CONFIRMATION, firstTurn.assistantMessage.kind)
        assertTrue(noteRepository.list().isEmpty())

        val secondTurn = service.sendMessage(chat.id, "yes")
        assertEquals(MessageKind.SYSTEM_EVENT, secondTurn.assistantMessage.kind)
        assertTrue(secondTurn.assistantMessage.text.contains("create_note saved note"))
        assertNull(secondTurn.chat.pendingInteraction)
        val savedNote = noteRepository.list().single()
        assertEquals("Prefers aisle seats", savedNote.text)
        assertEquals(listOf("travel", "preference"), savedNote.tags)
    }

    @Test
    fun ambiguousDeleteFlowPersistsThroughRoom() {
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
        val clock = FixedClock(Instant.parse("2026-08-06T09:17:00Z"))
        val titleAndReplyGateway = QueueGateway(
                AssistantReply("Call mom"),
                ToolCallRequest(
                    toolName = "delete_note",
                    arguments = mapOf("query" to "call mom"),
                ),
            )
        val service = AssistantChatService(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            llmGateway = titleAndReplyGateway,
            titleGenerator = application.LlmChatTitleGenerator(titleAndReplyGateway),
            toolBus = AssistantToolBus(noteRepository, clock, SequenceIdGenerator()),
            clock = clock,
            idGenerator = SequenceIdGenerator(),
        )

        val chat = service.listChats().items.single()
        val firstTurn = service.sendMessage(chat.id, "Delete the call mom note")
        assertEquals(MessageKind.CHOICE_REQUEST, firstTurn.assistantMessage.kind)

        val secondTurn = service.sendMessage(chat.id, "note-2")
        assertEquals(MessageKind.CONFIRMATION, secondTurn.assistantMessage.kind)
        assertEquals(2, noteRepository.list().size)

        val thirdTurn = service.sendMessage(chat.id, "yes")
        assertEquals(MessageKind.SYSTEM_EVENT, thirdTurn.assistantMessage.kind)
        assertTrue(thirdTurn.assistantMessage.text.contains("delete_note removed note note-2"))
        assertEquals(listOf("note-1"), noteRepository.list().map { it.id })
    }

    @Test
    fun materiallyRelevantRecallUsesPersistedRoomNotes() {
        noteRepository.save(
            Note.createAssistantNote(
                id = "note-1",
                text = "У пользователя аллергия на орехи",
                tags = listOf("питание", "здоровье"),
                reminderTime = Instant.parse("2026-08-07T09:00:00Z"),
                now = Instant.parse("2026-08-06T09:00:00Z"),
            ),
        )
        val clock = FixedClock(Instant.parse("2026-08-06T09:18:50Z"))
        val service = AssistantChatService(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            llmGateway = object : LlmGateway {
                override fun respond(request: LlmRequest): LlmOutcome {
                    return if (request.toolResults.isEmpty()) {
                        ToolCallRequest(
                            toolName = "recall_notes",
                            arguments = mapOf("query" to "dessert breakfast", "tags" to "питание"),
                        )
                    } else {
                        assertEquals(listOf("здоровье", "питание"), request.currentNoteTags)
                        assertTrue(request.toolResults.single().summary.contains("У пользователя аллергия на орехи"))
                        AssistantReply("Since you have a nut allergy, try a berry sorbet.")
                    }
                }
            },
            titleGenerator = application.LlmChatTitleGenerator(object : LlmGateway {
                override fun respond(request: LlmRequest): LlmOutcome {
                    return if (request.toolResults.isEmpty()) {
                        ToolCallRequest(
                            toolName = "search_notes",
                            arguments = mapOf("query" to "recipes"),
                        )
                    } else {
                        AssistantReply("Since you have a nut allergy, try a berry sorbet.")
                    }
                }
            }),
            toolBus = AssistantToolBus(noteRepository, clock, SequenceIdGenerator()),
            clock = clock,
            idGenerator = SequenceIdGenerator(),
        )

        val chat = service.listChats().items.single()
        val turn = service.sendMessage(chat.id, "Suggest a dessert recipe")

        assertEquals(MessageKind.PLAIN_TEXT, turn.assistantMessage.kind)
        assertTrue(turn.assistantMessage.text.contains("nut allergy"))
        assertFalse(turn.assistantMessage.text.contains("I found a note"))
        assertEquals(2, turn.chat.messages.size)
    }

    @Test
    fun persistedPendingUpdateRejectsAChangedNoteAfterDatabaseReopen() {
        val now = Instant.parse("2026-12-26T10:00:00Z")
        noteRepository.save(Note.createUserNote("fact", "Lives in Madrid", listOf("home"), null, now))
        val clock = FixedClock(now.plusSeconds(60))
        val ids = SequenceIdGenerator()
        val gateway = QueueGateway(
            AssistantReply("City update"),
            ToolCallRequest("update_note", mapOf("noteId" to "fact", "text" to "Lives in Rome", "confirmationRequired" to "true")),
        )
        fun service() = AssistantChatService(
            chatRepository, settingsRepository, gateway, AssistantToolBus(noteRepository, clock, ids),
            clock, ids, application.LlmChatTitleGenerator(gateway),
        )
        val initial = service()
        val chatId = initial.createChat().id
        assertEquals(MessageKind.CONFIRMATION, initial.sendMessage(chatId, "Maybe change city").assistantMessage.kind)
        database.close()
        database = MarkDatabase.createAtPath(context, databasePath)
        chatRepository = RoomBackedChatRepository(database.chatDao())
        noteRepository = RoomBackedNoteRepository(database.noteDao())
        settingsRepository = RoomBackedSettingsRepository(database.settingsDao())
        val changed = noteRepository.list().single()
        changed.edit("Lives in Paris", listOf("home", "updated"), null, now.plusSeconds(30))
        noteRepository.save(changed)

        val turn = service().sendMessage(chatId, "yes")

        assertTrue(turn.assistantMessage.text.contains("No pending action was executed"))
        assertNull(chatRepository.list().single().pendingInteraction)
        assertEquals("Lives in Paris", noteRepository.list().single().text)
        assertEquals(listOf("home", "updated"), noteRepository.list().single().tags)
    }

    @Test
    fun reminderOriginChatAndClosurePersistThroughRoom() {
        noteRepository.save(
            Note.createAssistantNote(
                id = "note-1",
                text = "Call the dentist",
                tags = listOf("health"),
                reminderTime = Instant.parse("2026-08-12T08:30:00Z"),
                now = Instant.parse("2026-08-11T09:00:00Z"),
            ),
        )
        val service = ReminderService(
            deliveryRepository = adapters.RoomReminderDeliveryRepository(database),
            noteRepository = noteRepository,
            settingsRepository = settingsRepository,
            llmGateway = object : LlmGateway {
                override fun respond(request: LlmRequest): LlmOutcome {
                    return if (request.conversation.title == "Title generation") AssistantReply("Dentist reminder")
                    else AssistantReply("Reminder: Call the dentist")
                }
            },
            titleGenerator = application.LlmChatTitleGenerator(object : LlmGateway {
                override fun respond(request: LlmRequest): LlmOutcome {
                    return if (request.conversation.title == "Title generation") AssistantReply("Dentist reminder")
                    else AssistantReply("Reminder: Call the dentist")
                }
            }),
            clock = FixedClock(Instant.parse("2026-08-12T09:19:20Z")),
            idGenerator = SequenceIdGenerator(),
        )

        val result = service.deliverDueReminders()

        assertEquals(1, result.deliveredChatIds.size)
        val deliveredChat = chatRepository.list().single()
        assertEquals("Dentist reminder", deliveredChat.title)
        assertEquals(ChatOrigin.REMINDER, deliveredChat.origin)
        assertEquals("note-1", deliveredChat.triggerNoteId)
        assertEquals(1, deliveredChat.messages.size)
        assertEquals(MessageKind.PLAIN_TEXT, deliveredChat.messages.single().kind)
        assertTrue(deliveredChat.messages.single().text.contains("Call the dentist"))
        val savedReminder = noteRepository.list().single()
        assertEquals(ReminderState.DONE, savedReminder.reminderState)
        assertEquals(Instant.parse("2026-08-12T08:30:00Z"), savedReminder.reminderTime)
    }

    @Test
    fun firstUserMessageRenamesFreshChatThroughRoom() {
        val clock = FixedClock(Instant.parse("2026-08-06T09:14:00Z"))
        val idGenerator = SequenceIdGenerator()
        val llmGateway = QueueGateway(
            AssistantReply("Travel checklist"),
            AssistantReply("Start with passport and tickets."),
            AssistantReply("Also check your charger."),
        )
        val service = AssistantChatService(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            llmGateway = llmGateway,
            titleGenerator = application.LlmChatTitleGenerator(llmGateway),
            toolBus = AssistantToolBus(noteRepository, clock, idGenerator),
            clock = clock,
            idGenerator = idGenerator,
        )

        val chat = service.listChats().items.single()
        val firstTurn = service.sendMessage(chat.id, "Help me prepare for travel")
        val secondTurn = service.sendMessage(chat.id, "What else?")

        assertEquals("Travel checklist", firstTurn.chat.title)
        assertEquals("Travel checklist", secondTurn.chat.title)
        assertEquals("Travel checklist", chatRepository.list().single().title)
    }
}

private class FixedClock(private val instant: Instant) : Clock {
    override fun now(): Instant = instant
}

private class SequenceIdGenerator : IdGenerator {
    private var next = 1

    override fun newId(): String = "id-${next++}"
}

private class QueueGateway(
    private vararg val outcomes: LlmOutcome,
) : LlmGateway {
    private var nextIndex = 0

    override fun respond(request: LlmRequest): LlmOutcome {
        check(nextIndex < outcomes.size) { "Unexpected extra LLM call." }
        return outcomes[nextIndex++]
    }
}
