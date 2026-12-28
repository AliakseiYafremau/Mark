package tests.unit.presentation

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import application.AppLogger
import application.AssistantChatService
import application.AssistantReply
import application.AssistantToolBus
import application.ChatRepository
import application.Clock
import application.IdGenerator
import application.LlmGateway
import application.LlmRequest
import application.NotesService
import application.SettingsRepository
import application.SettingsService
import app.AppContainer
import domain.AppLocale
import domain.AppSettings
import domain.AppTheme
import domain.Chat
import domain.ChatOrigin
import domain.LlmConfiguration
import domain.MessageKind
import domain.SpeakerRole
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import presentation.ChatSurface
import presentation.ChatTranscriptEntryUi
import presentation.ChatUiState
import presentation.ChatViewModel
import presentation.Strings
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class ChatPresentationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun suggestedRepliesAreButtonsInsideAssistantMessageAndSendTheirText() {
        var selected = ""
        composeRule.setContent {
            MaterialTheme {
                ChatSurface(
                    uiState = ChatUiState(transcript = listOf(
                        ChatTranscriptEntryUi("question", SpeakerRole.ASSISTANT, MessageKind.PLAIN_TEXT,
                            "Удалить заметку?", listOf("Удалить", "Оставить")),
                    )),
                    strings = Strings(AppLocale.ENGLISH), onComposerTextChange = {}, onSendMessage = {},
                    onSuggestedReply = { id, reply -> selected = "$id:$reply" },
                )
            }
        }
        composeRule.onNodeWithTag("suggested-reply-question-0").assertIsDisplayed().performClick()
        assertEquals("question:Удалить", selected)
        composeRule.onNodeWithTag("chat-composer-input").assertIsDisplayed()
    }

    @Test
    fun historicalAndSendingReplyButtonsAreDisabled() {
        composeRule.setContent {
            MaterialTheme {
                ChatSurface(
                    uiState = ChatUiState(isSending = true, transcript = listOf(
                        ChatTranscriptEntryUi("old", SpeakerRole.ASSISTANT, MessageKind.PLAIN_TEXT, "Old?", listOf("Old answer")),
                        ChatTranscriptEntryUi("latest", SpeakerRole.ASSISTANT, MessageKind.PLAIN_TEXT, "New?", listOf("New answer")),
                    )),
                    strings = Strings(AppLocale.ENGLISH), onComposerTextChange = {}, onSendMessage = {},
                )
            }
        }
        composeRule.onNodeWithTag("suggested-reply-old-0").assertIsNotEnabled()
        composeRule.onNodeWithTag("suggested-reply-latest-0").assertIsNotEnabled()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun replyButtonUsesTheNormalSendPathAndIgnoresDoubleClicksOrUnknownOptions() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        kotlinx.coroutines.Dispatchers.setMain(dispatcher)
        try {
            val container = buildContainer(SequenceClock())
            val chat = container.assistantChatService.createChat()
            chat.addMessage(domain.Message.assistantPlainText("question", "Save?", Instant.EPOCH, listOf("Save", "Skip")))
            // The in-memory repository retains this Chat instance.
            val viewModel = ChatViewModel(container, dispatcher)
            viewModel.selectChat(chat.id)
            viewModel.updateComposer("A different draft")
            viewModel.sendSuggestedReply("question", "Unknown")
            assertFalse(viewModel.uiState.value.isSending)
            viewModel.sendSuggestedReply("question", "Save")
            assertTrue(viewModel.uiState.value.isSending)
            viewModel.sendSuggestedReply("question", "Save")
            advanceUntilIdle()
            assertEquals(1, viewModel.uiState.value.transcript.count { it.role == SpeakerRole.USER && it.text == "Save" })
            assertEquals("stub", viewModel.uiState.value.transcript.last().text)
            viewModel.sendSuggestedReply("question", "Skip")
            assertFalse(viewModel.uiState.value.isSending)
        } finally { kotlinx.coroutines.Dispatchers.resetMain() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun chatViewModelCreatesSelectsAndSendsThroughExistingServices() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        kotlinx.coroutines.Dispatchers.setMain(dispatcher)
        try {
            val container = buildContainer(clock = SequenceClock())
            val service = container.assistantChatService
            val firstChat = service.listChats().items.single()
            service.sendMessage(firstChat.id, "Earlier chat")
            val secondChat = service.createChat()
            service.sendMessage(secondChat.id, "Latest chat")

            val viewModel = ChatViewModel(container, dispatcher)

            assertEquals(secondChat.id, viewModel.uiState.value.selectedChatId)
            assertEquals(2, viewModel.uiState.value.transcript.size)
            assertEquals("Latest chat", viewModel.uiState.value.transcript.first().text)

            viewModel.selectChat(firstChat.id)
            assertEquals(firstChat.id, viewModel.uiState.value.selectedChatId)
            assertEquals(2, viewModel.uiState.value.transcript.size)
            assertEquals("Earlier chat", viewModel.uiState.value.transcript.first().text)

            viewModel.createChat()
            val createdChatId = viewModel.uiState.value.selectedChatId
            assertTrue(viewModel.uiState.value.transcript.isEmpty())
            assertEquals("", viewModel.uiState.value.composerText)

            viewModel.updateComposer("Hello from compose")
            viewModel.sendMessage()
            assertTrue(viewModel.uiState.value.isSending)
            advanceUntilIdle()

            assertFalse(viewModel.uiState.value.isSending)
            assertEquals("", viewModel.uiState.value.composerText)
            assertEquals(createdChatId, viewModel.uiState.value.selectedChatId)
            assertEquals(2, viewModel.uiState.value.transcript.size)
            assertEquals(SpeakerRole.USER, viewModel.uiState.value.transcript.first().role)
            assertEquals(SpeakerRole.ASSISTANT, viewModel.uiState.value.transcript.last().role)
        } finally {
            kotlinx.coroutines.Dispatchers.resetMain()
        }
    }

    @Test
    fun chatSurfaceShowsDistinctTranscriptRowsAndComposerStates() {
        composeRule.setContent {
            MaterialTheme {
                ChatSurface(
                    uiState = ChatUiState(
                        chats = listOf(),
                        selectedChatId = "chat-1",
                        selectedChatTitle = "Chat 1",
                        selectedChatOrigin = ChatOrigin.USER,
                        transcript = listOf(
                            ChatTranscriptEntryUi(
                                id = "user-1",
                                role = SpeakerRole.USER,
                                kind = MessageKind.PLAIN_TEXT,
                                text = "User text",
                            ),
                            ChatTranscriptEntryUi(
                                id = "assistant-1",
                                role = SpeakerRole.ASSISTANT,
                                kind = MessageKind.PLAIN_TEXT,
                                text = "Please confirm",
                            ),
                            ChatTranscriptEntryUi(
                                id = "system-1",
                                role = SpeakerRole.SYSTEM,
                                kind = MessageKind.SYSTEM_EVENT,
                                text = "Saved note",
                            ),
                        ),
                        composerText = "",
                        isSending = false,
                    ),
                    strings = Strings(AppLocale.ENGLISH),
                    onComposerTextChange = {},
                    onSendMessage = {},
                )
            }
        }

        composeRule.onNodeWithTag("message-user-user-1").assertIsDisplayed()
        composeRule.onNodeWithTag("message-kind-plain_text-assistant-1").assertIsDisplayed()
        composeRule.onNodeWithTag("message-system-system-1").assertIsDisplayed()
        composeRule.onNodeWithText("Please confirm").assertIsDisplayed()
        composeRule.onNodeWithTag("chat-send-button").assertIsNotEnabled()
    }

    @Test
    fun chatSurfaceDisablesComposerWhileSending() {
        composeRule.setContent {
            MaterialTheme {
                ChatSurface(
                    uiState = ChatUiState(
                        selectedChatId = "chat-2",
                        selectedChatTitle = "Chat 2",
                        selectedChatOrigin = ChatOrigin.REMINDER,
                        composerText = "Sending",
                        isSending = true,
                    ),
                    strings = Strings(AppLocale.ENGLISH),
                    onComposerTextChange = {},
                    onSendMessage = {},
                )
            }
        }

        composeRule.onNodeWithTag("chat-composer-input").assertIsNotEnabled()
        composeRule.onNodeWithTag("chat-send-button").assertIsNotEnabled()
        composeRule.onNodeWithTag("chat-empty-state").assertIsDisplayed()
    }

    @Test
    fun reminderChatsCanBeMarkedInTheUi() {
        composeRule.setContent {
            MaterialTheme {
                presentation.ChatTitle(
                    title = "Reminder thread",
                    origin = ChatOrigin.REMINDER,
                    strings = Strings(AppLocale.ENGLISH),
                )
            }
        }

        composeRule.onNodeWithTag("reminder-chat-icon").assertIsDisplayed()
        composeRule.onNodeWithText("Reminder thread").assertIsDisplayed()
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun chatPagesRetryWithoutLosingSelectionAndOpenOldChatsById() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        kotlinx.coroutines.Dispatchers.setMain(dispatcher)
        try {
            val stored = InMemoryChatRepository()
            val base = Instant.parse("2026-08-12T09:00:00Z")
            repeat(61) { index ->
                stored.save(Chat.createUserStartedChat("seed-$index", "Chat $index", base.plusSeconds(index.toLong())).apply {
                    addMessage(domain.Message.userPlainText("message-$index", "History $index", base.plusSeconds(index.toLong())))
                })
            }
            var failNextPage = true
            var detailReads = 0
            val repository = object : ChatRepository by stored {
                override fun get(chatId: String): Chat? { detailReads++; return stored.get(chatId) }
                override fun listPage(limit: Int, after: application.ChatCursor?): application.ChatPage {
                    if (after != null && failNextPage) { failNextPage = false; error("disk unavailable") }
                    return stored.listPage(limit, after)
                }
            }
            val viewModel = ChatViewModel(buildContainer(SequenceClock(), repository), dispatcher)
            assertEquals(30, viewModel.uiState.value.chats.size)
            assertEquals(1, detailReads)
            viewModel.selectChat("seed-0")
            assertEquals("History 0", viewModel.uiState.value.transcript.single().text)
            assertEquals("seed-0", viewModel.uiState.value.selectedChatId)
            val cursor = viewModel.uiState.value.nextChatCursor
            viewModel.loadMoreChats()
            assertTrue(viewModel.uiState.value.isLoadingMoreChats)
            advanceUntilIdle()
            assertTrue(viewModel.uiState.value.chatListLoadFailed)
            assertEquals(cursor, viewModel.uiState.value.nextChatCursor)
            viewModel.loadMoreChats()
            viewModel.loadMoreChats() // Ignore duplicate requests while loading.
            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.chatListLoadFailed)
            assertEquals(61, viewModel.uiState.value.chats.size)
            viewModel.loadMoreChats()
            advanceUntilIdle()
            assertEquals(null, viewModel.uiState.value.nextChatCursor)
            assertEquals(61, viewModel.uiState.value.chats.map { it.id }.distinct().size)
            assertEquals(2, detailReads)
            assertEquals("seed-0", viewModel.uiState.value.selectedChatId)
            viewModel.selectChat("missing")
            assertEquals("seed-0", viewModel.uiState.value.selectedChatId)
        } finally { kotlinx.coroutines.Dispatchers.resetMain() }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun oldPageResponseCannotReplaceTheListRefreshedByANewChat() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        kotlinx.coroutines.Dispatchers.setMain(dispatcher)
        try {
            val container = buildContainer(SequenceClock())
            repeat(61) { container.assistantChatService.createChat() }
            val viewModel = ChatViewModel(container, dispatcher)
            viewModel.loadMoreChats()
            viewModel.createChat()
            val refreshed = viewModel.uiState.value
            advanceUntilIdle()
            assertEquals(refreshed, viewModel.uiState.value)
            assertEquals(30, viewModel.uiState.value.chats.size)
            assertFalse(viewModel.uiState.value.isLoadingMoreChats)
        } finally { kotlinx.coroutines.Dispatchers.resetMain() }
    }

    @Test
    @OptIn(ExperimentalCoroutinesApi::class)
    fun creatingAnotherChatKeepsDeletionBlockedUntilTheReplyFinishes() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        kotlinx.coroutines.Dispatchers.setMain(dispatcher)
        try {
            val stored = InMemoryChatRepository()
            val viewModel = ChatViewModel(buildContainer(SequenceClock(), stored), dispatcher)
            val sendingChatId = requireNotNull(viewModel.uiState.value.selectedChatId)
            viewModel.sendMessage("Question")

            viewModel.createChat()
            assertTrue(viewModel.uiState.value.isSending)
            viewModel.deleteChat(sendingChatId)
            assertTrue(stored.get(sendingChatId) != null)

            advanceUntilIdle()
            assertFalse(viewModel.uiState.value.isSending)
            viewModel.deleteChat(sendingChatId)
            assertEquals(null, stored.get(sendingChatId))
            assertFalse(viewModel.uiState.value.chats.any { it.id == sendingChatId })
        } finally {
            kotlinx.coroutines.Dispatchers.resetMain()
        }
    }

    @Test
    fun deletingAnotherChatKeepsTheDraftAndAllowsRetryAfterStorageFailure() {
        val stored = InMemoryChatRepository()
        var failDelete = true
        val repository = object : ChatRepository by stored {
            override fun delete(chatId: String): Boolean {
                check(!failDelete) { "Disk unavailable" }
                return stored.delete(chatId)
            }
        }
        val container = buildContainer(SequenceClock(), repository)
        val other = container.assistantChatService.createChat()
        val selected = container.assistantChatService.createChat()
        val viewModel = ChatViewModel(container)
        viewModel.updateComposer("Unsent draft")

        viewModel.deleteChat(other.id)

        assertTrue(viewModel.uiState.value.chatDeleteFailed)
        assertTrue(viewModel.uiState.value.chats.any { it.id == other.id })
        assertEquals("Unsent draft", viewModel.uiState.value.composerText)

        failDelete = false
        viewModel.deleteChat(other.id)

        assertFalse(viewModel.uiState.value.chatDeleteFailed)
        assertEquals(listOf(selected.id), viewModel.uiState.value.chats.map { it.id })
        assertEquals(selected.id, viewModel.uiState.value.selectedChatId)
        assertEquals("Unsent draft", viewModel.uiState.value.composerText)
        assertEquals(null, stored.get(other.id))
    }

    private fun buildContainer(clock: Clock, chatRepository: ChatRepository = InMemoryChatRepository()): AppContainer {
        val settingsRepository = InMemorySettingsRepository()
        val idGenerator = IncrementingIdGenerator()
        val logger = NoOpLogger()
        val assistantChatService = AssistantChatService(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            llmGateway = StaticReplyGateway(),
            titleGenerator = application.LlmChatTitleGenerator(StaticReplyGateway()),
            toolBus = AssistantToolBus(
                noteRepository = InMemoryNoteRepository(),
                clock = clock,
                idGenerator = idGenerator,
                logger = logger,
            ),
            clock = clock,
            idGenerator = idGenerator,
            logger = logger,
        )

        return AppContainer(
            assistantChatService = assistantChatService,
            notesService = NotesService(
                noteRepository = InMemoryNoteRepository(),
                clock = clock,
                idGenerator = idGenerator,
                logger = logger,
            ),
            settingsService = SettingsService(
                settingsRepository = settingsRepository,
                logger = logger,
            ),
        )
    }
}

private class InMemoryChatRepository : tests.support.ListBackedChatRepository() {
    private val chats = linkedMapOf<String, Chat>()

    override fun list(): List<Chat> = chats.values.toList()

    override fun delete(chatId: String): Boolean = chats.remove(chatId) != null

    override fun save(chat: Chat) {
        chats[chat.id] = chat
    }
}

private class InMemoryNoteRepository : tests.support.ListBackedNoteRepository() {
    private val notes = linkedMapOf<String, domain.Note>()

    override fun list(): List<domain.Note> = notes.values.toList()

    override fun save(note: domain.Note) {
        notes[note.id] = note
    }

    override fun delete(noteId: String) {
        notes.remove(noteId)
    }
}

private class InMemorySettingsRepository : SettingsRepository {
    private var settings = AppSettings.create(
        llmConfiguration = LlmConfiguration.create("Preview", "", ""),
        theme = AppTheme.SYSTEM,
        locale = AppLocale.ENGLISH,
    )

    override fun load(): AppSettings = settings

    override fun save(settings: AppSettings) {
        this.settings = settings
    }
}

private class StaticReplyGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        return AssistantReply("stub")
    }
}

private class SequenceClock : Clock {
    private var next = Instant.parse("2026-08-12T09:00:00Z")

    override fun now(): Instant {
        val current = next
        next = next.plusSeconds(60)
        return current
    }
}

private class IncrementingIdGenerator : IdGenerator {
    private var next = 0

    override fun newId(): String {
        next += 1
        return "id-$next"
    }
}

private class NoOpLogger : AppLogger {
    override fun log(
        level: application.LogLevel,
        event: String,
        metadata: Map<String, String>,
        error: Throwable?,
    ) = Unit
}
