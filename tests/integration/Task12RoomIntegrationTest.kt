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
import org.junit.Assert.assertThrows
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
    fun suggestedRepliesPersistAndAgreementReturnsToAssistantThroughRoom() {
        val clock = FixedClock(Instant.parse("2026-08-06T09:14:00Z"))
        val ids = SequenceIdGenerator()
        val gateway = QueueGateway(
            AssistantReply("Aisle seats"),
            AssistantReply("Remember aisle seats?", listOf("Remember", "No thanks")),
            ToolCallRequest("create_note", mapOf("text" to "Prefers aisle seats", "tags" to "travel, preference")),
            AssistantReply("Remembered"),
        )
        val service = AssistantChatService(chatRepository, settingsRepository, gateway,
            AssistantToolBus(noteRepository, clock, ids), clock, ids, application.LlmChatTitleGenerator(gateway))
        val id = service.createChat().id
        service.sendMessage(id, "Maybe remember I prefer aisle seats")
        assertTrue(noteRepository.list().isEmpty())
        database.close()
        database = MarkDatabase.createAtPath(context, databasePath)
        chatRepository = RoomBackedChatRepository(database.chatDao())
        noteRepository = RoomBackedNoteRepository(database.noteDao())
        settingsRepository = RoomBackedSettingsRepository(database.settingsDao())
        assertEquals(listOf("Remember", "No thanks"), chatRepository.get(id)!!.messages.last().suggestedReplies)
        val reopened = AssistantChatService(chatRepository, settingsRepository, gateway,
            AssistantToolBus(noteRepository, clock, ids), clock, ids, application.LlmChatTitleGenerator(gateway))
        val result = reopened.sendMessage(id, "Remember")
        assertEquals("Remembered", result.assistantMessage.text)
        assertEquals("Prefers aisle seats", noteRepository.list().single().text)
    }

    @Test
    fun replyCannotRecreateChatDeletedDuringGeneration() {
        val clock = FixedClock(Instant.parse("2026-08-06T09:14:00Z"))
        val ids = SequenceIdGenerator()
        val gateway = object : LlmGateway {
            override fun respond(request: LlmRequest): LlmOutcome {
                if (request.purpose == application.LlmRequestPurpose.CHAT_TITLE) {
                    return AssistantReply("Title")
                }
                assertTrue(chatRepository.delete(request.conversation.id))
                return AssistantReply("Late reply")
            }
        }
        val service = AssistantChatService(chatRepository, settingsRepository, gateway,
            AssistantToolBus(noteRepository, clock, ids), clock, ids, application.LlmChatTitleGenerator(gateway))
        val deletedChat = service.createChat()
        val otherChat = service.createChat()

        assertThrows(NoSuchElementException::class.java) {
            service.sendMessage(deletedChat.id, "Question")
        }

        assertNull(chatRepository.get(deletedChat.id))
        assertEquals(listOf(otherChat.id), chatRepository.listPage(30).items.map { it.id })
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
                AssistantReply("Which note?", listOf("Call mom", "Call mom about tickets")),
                AssistantReply("Delete tickets note?", listOf("Delete", "Keep")),
                ToolCallRequest("delete_note", mapOf("noteId" to "note-2")),
                AssistantReply("Deleted tickets note"),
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
        assertEquals(listOf("Call mom", "Call mom about tickets"), firstTurn.assistantMessage.suggestedReplies)

        val secondTurn = service.sendMessage(chat.id, "Call mom about tickets")
        assertEquals(listOf("Delete", "Keep"), secondTurn.assistantMessage.suggestedReplies)
        assertEquals(2, noteRepository.list().size)

        val thirdTurn = service.sendMessage(chat.id, "Delete")
        assertEquals(MessageKind.PLAIN_TEXT, thirdTurn.assistantMessage.kind)
        assertEquals("Deleted tickets note", thirdTurn.assistantMessage.text)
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
