package tests.unit.presentation

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import app.AppContainer
import application.AppLogger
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
import domain.AppLocale
import domain.AppSettings
import domain.AppTheme
import domain.Chat
import domain.LlmConfiguration
import domain.Note
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import presentation.NoteEditorUiState
import presentation.NotePresentation
import presentation.NotesSurface
import presentation.NotesUiState
import presentation.NotesViewModel
import presentation.Strings
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class NotePresentationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun reminderMetadataUsesHumanFriendlyTimeAndLocalizedState() {
        val note = Note.createAssistantNote(
            id = "note-1",
            text = "Pay rent",
            tags = listOf("finance"),
            reminderTime = Instant.parse("2026-08-10T08:30:00Z"),
            now = Instant.parse("2026-08-06T09:00:00Z"),
        )

        val englishMetadata = NotePresentation.reminderMetadata(note, Strings(AppLocale.ENGLISH))
        assertNotNull(englishMetadata)
        assertEquals("Reminder: 2026-08-10 08:30 UTC", englishMetadata!!.timeLabel)
        assertEquals("Reminder state: Active", englishMetadata.stateLabel)

        note.markReminderDone(Instant.parse("2026-08-10T08:31:00Z"))
        val spanishMetadata = NotePresentation.reminderMetadata(note, Strings(AppLocale.SPANISH))
        assertNotNull(spanishMetadata)
        assertEquals("Recordatorio: 2026-08-10 08:30 UTC", spanishMetadata!!.timeLabel)
        assertEquals("Estado del recordatorio: Hecho", spanishMetadata.stateLabel)
    }

    @Test
    fun reminderMetadataIsAbsentForPlainNotes() {
        val note = Note.createUserNote(
            id = "note-2",
            text = "Buy milk",
            tags = listOf("shopping"),
            reminderTime = null,
            now = Instant.parse("2026-08-06T09:00:00Z"),
        )

        assertNull(NotePresentation.reminderMetadata(note, Strings(AppLocale.ENGLISH)))
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun notesViewModelListsCreatesEditsAndDeletesUnifiedNotes() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        kotlinx.coroutines.Dispatchers.setMain(dispatcher)
        try {
            val context = buildTestContext(clock = NotesSequenceClock())
            val container = context.container
            val assistantNote = Note.createAssistantNote(
                id = "assistant-note",
                text = "Assistant note",
                tags = listOf("memory"),
                reminderTime = null,
                now = Instant.parse("2026-08-12T09:00:00Z"),
            )
            context.noteRepository.save(assistantNote)
            container.notesService.createManualNote(
                text = "User note",
                tagsText = "home urgent",
            )

            val viewModel = NotesViewModel(container, dispatcher)
            assertEquals(2, viewModel.uiState.value.notes.size)
            assertEquals("Assistant", viewModel.uiState.value.notes.first().sourceLabel)

            viewModel.startCreatingNote()
            assertEquals("User", viewModel.uiState.value.editor.sourceLabel)
            viewModel.updateText("Fresh note")
            viewModel.updateTagsText("tag-a tag-b")
            viewModel.saveNote()
            advanceUntilIdle()

            assertEquals(false, viewModel.uiState.value.isEditing)
            assertEquals("Saved.", viewModel.uiState.value.statusMessage)
            assertEquals(3, viewModel.uiState.value.notes.size)

            viewModel.selectNote(assistantNote.id)
            assertEquals(true, viewModel.uiState.value.isEditing)
            assertEquals("Assistant", viewModel.uiState.value.editor.sourceLabel)
            assertEquals("Assistant note", viewModel.uiState.value.editor.text)

            viewModel.updateText("Updated assistant note")
            viewModel.saveNote()
            advanceUntilIdle()

            assertEquals("Updated assistant note", viewModel.uiState.value.notes.first().text)

            viewModel.selectNote(assistantNote.id)
            viewModel.requestDelete()
            assertEquals(assistantNote.id, viewModel.uiState.value.pendingDeleteNoteId)
            viewModel.confirmDelete()
            advanceUntilIdle()

            assertEquals(2, viewModel.uiState.value.notes.size)
            assertNull(viewModel.uiState.value.pendingDeleteNoteId)
        } finally {
            kotlinx.coroutines.Dispatchers.resetMain()
        }
    }

    @Test
    fun notesSurfaceShowsUnifiedListAndReadOnlySourceWithoutReminderControls() {
        composeRule.setContent {
            MaterialTheme {
                NotesSurface(
                    uiState = NotesUiState(
                        notes = listOf(
                            presentation.NoteListItemUi(
                                id = "note-1",
                                text = "Assistant note",
                                tagsSummary = "memory",
                                sourceLabel = "Assistant",
                            ),
                            presentation.NoteListItemUi(
                                id = "note-2",
                                text = "User note",
                                tagsSummary = "home urgent",
                                sourceLabel = "User",
                            ),
                        ),
                    ),
                    strings = Strings(AppLocale.ENGLISH),
                    onCreateNote = {},
                    onSelectNote = {},
                    onTextChange = {},
                    onTagsTextChange = {},
                    onSave = {},
                    onCancel = {},
                    onDelete = {},
                    onDismissDelete = {},
                    onConfirmDelete = {},
                )
            }
        }

        composeRule.onNodeWithTag("notes-list").assertIsDisplayed()
        composeRule.onNodeWithTag("note-item-note-1").assertIsDisplayed()
        composeRule.onNodeWithTag("note-item-note-2").assertIsDisplayed()
        composeRule.onNodeWithText("Source: Assistant").assertIsDisplayed()
        composeRule.onNodeWithText("Source: User").assertIsDisplayed()
        composeRule.onAllNodesWithText("Reminder").assertCountEquals(0)
    }

    @Test
    fun notesSurfaceShowsSharedEditorReadOnlySourceAndDeleteOnlyForExistingNotes() {
        composeRule.setContent {
            MaterialTheme {
                NotesSurface(
                    uiState = NotesUiState(
                        isEditing = true,
                        editor = NoteEditorUiState(
                            noteId = "note-1",
                            text = "Assistant note",
                            tagsText = "memory",
                            sourceLabel = "Assistant",
                            isExistingNote = true,
                        ),
                    ),
                    strings = Strings(AppLocale.ENGLISH),
                    onCreateNote = {},
                    onSelectNote = {},
                    onTextChange = {},
                    onTagsTextChange = {},
                    onSave = {},
                    onCancel = {},
                    onDelete = {},
                    onDismissDelete = {},
                    onConfirmDelete = {},
                )
            }
        }

        composeRule.onNodeWithTag("notes-text-input").assertIsDisplayed()
        composeRule.onNodeWithTag("notes-tags-input").assertIsDisplayed()
        composeRule.onNodeWithTag("notes-source-field").assertIsDisplayed()
        composeRule.onNodeWithText("Assistant").assertIsDisplayed()
        composeRule.onNodeWithTag("notes-delete-action").assertIsDisplayed()
        composeRule.onAllNodesWithText("Reminder").assertCountEquals(0)
    }

    @Test
    fun notesEditorDisablesSaveForBlankText() {
        composeRule.setContent {
            MaterialTheme {
                NotesSurface(
                    uiState = NotesUiState(
                        isEditing = true,
                        editor = NoteEditorUiState(
                            text = "   ",
                            tagsText = "",
                            sourceLabel = "User",
                            isExistingNote = false,
                        ),
                    ),
                    strings = Strings(AppLocale.ENGLISH),
                    onCreateNote = {},
                    onSelectNote = {},
                    onTextChange = {},
                    onTagsTextChange = {},
                    onSave = {},
                    onCancel = {},
                    onDelete = {},
                    onDismissDelete = {},
                    onConfirmDelete = {},
                )
            }
        }

        composeRule.onNodeWithTag("notes-save-action").assertIsNotEnabled()
        composeRule.onAllNodesWithText("Delete").assertCountEquals(0)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun notesViewModelRelocalizesVisibleState() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        kotlinx.coroutines.Dispatchers.setMain(dispatcher)
        try {
            val context = buildTestContext(clock = NotesSequenceClock())
            context.container.notesService.createManualNote(
                text = "User note",
                tagsText = "home",
            )

            val viewModel = NotesViewModel(context.container, dispatcher)
            assertEquals("User", viewModel.uiState.value.notes.first().sourceLabel)

            viewModel.updateLocale(AppLocale.SPANISH)
            assertEquals("Usuario", viewModel.uiState.value.notes.first().sourceLabel)
        } finally {
            kotlinx.coroutines.Dispatchers.resetMain()
        }
    }
}

private data class NotesTestContext(
    val container: AppContainer,
    val noteRepository: NotesInMemoryNoteRepository,
)

private fun buildTestContext(clock: Clock): NotesTestContext {
    val noteRepository = NotesInMemoryNoteRepository()
    val chatRepository = NotesInMemoryChatRepository()
    val settingsRepository = NotesInMemorySettingsRepository()
    val idGenerator = NotesIncrementingIdGenerator()
    val logger = NotesNoOpLogger()
    val container = AppContainer(
        assistantChatService = AssistantChatService(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            llmGateway = NotesStaticReplyGateway(),
            toolBus = AssistantToolBus(
                noteRepository = noteRepository,
                clock = clock,
                idGenerator = idGenerator,
                logger = logger,
            ),
            clock = clock,
            idGenerator = idGenerator,
            logger = logger,
        ),
        notesService = NotesService(
            noteRepository = noteRepository,
            clock = clock,
            idGenerator = idGenerator,
            logger = logger,
        ),
        settingsService = SettingsService(
            settingsRepository = settingsRepository,
            logger = logger,
        ),
    )
    return NotesTestContext(
        container = container,
        noteRepository = noteRepository,
    )
}

private class NotesInMemoryNoteRepository : NoteRepository {
    private val notes = linkedMapOf<String, Note>()

    override fun list(): List<Note> = notes.values.toList()

    override fun save(note: Note) {
        notes[note.id] = note
    }

    override fun delete(noteId: String) {
        notes.remove(noteId)
    }
}

private class NotesInMemoryChatRepository : ChatRepository {
    private val chats = linkedMapOf<String, Chat>()

    override fun list(): List<Chat> = chats.values.toList()

    override fun save(chat: Chat) {
        chats[chat.id] = chat
    }
}

private class NotesInMemorySettingsRepository : SettingsRepository {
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

private class NotesStaticReplyGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        return AssistantReply("stub")
    }
}

private class NotesSequenceClock : Clock {
    private var next = Instant.parse("2026-08-12T09:00:00Z")

    override fun now(): Instant {
        val current = next
        next = next.plusSeconds(60)
        return current
    }
}

private class NotesIncrementingIdGenerator : IdGenerator {
    private var next = 0

    override fun newId(): String {
        next += 1
        return "id-$next"
    }
}

private class NotesNoOpLogger : AppLogger {
    override fun log(
        level: application.LogLevel,
        event: String,
        metadata: Map<String, String>,
        error: Throwable?,
    ) = Unit
}
