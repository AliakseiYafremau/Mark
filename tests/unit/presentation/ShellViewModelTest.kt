package tests.unit.presentation

import app.AppContainer
import application.AppLogger
import application.AssistantChatService
import application.AssistantReply
import application.AssistantToolBus
import application.ChatRepository
import application.Clock
import application.ExecutedToolCall
import application.IdGenerator
import application.LlmGateway
import application.LlmRequest
import application.NotesService
import application.SettingsService
import application.SettingsRepository
import domain.AppSettings
import domain.Chat
import domain.LlmConfiguration
import domain.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import presentation.MainSurface
import presentation.ShellViewModel
import java.time.Instant

class ShellViewModelTest {
    @Test
    fun shellStateCoversDrawerNotesBackAndSettingsFlow() {
        val viewModel = ShellViewModel(buildContainer())

        assertEquals(MainSurface.CHAT, viewModel.uiState.value.selectedSurface)
        assertFalse(viewModel.uiState.value.isDrawerOpen)
        assertFalse(viewModel.uiState.value.isSettingsOpen)
        assertTrue(viewModel.chats.isNotEmpty())

        viewModel.openDrawer()
        assertTrue(viewModel.uiState.value.isDrawerOpen)

        viewModel.openNotes()
        assertEquals(MainSurface.NOTES, viewModel.uiState.value.selectedSurface)
        assertFalse(viewModel.uiState.value.isDrawerOpen)

        viewModel.returnToChat()
        assertEquals(MainSurface.CHAT, viewModel.uiState.value.selectedSurface)

        viewModel.openSettings()
        assertTrue(viewModel.uiState.value.isSettingsOpen)
        assertEquals(MainSurface.CHAT, viewModel.uiState.value.selectedSurface)

        viewModel.closeSettings()
        assertFalse(viewModel.uiState.value.isSettingsOpen)
    }

    private fun buildContainer(): AppContainer {
        val clock = FixedClock(Instant.parse("2026-08-12T09:00:00Z"))
        val chatRepository = InMemoryChatRepository()
        val settingsRepository = InMemorySettingsRepository()
        val idGenerator = IncrementingIdGenerator()
        val logger = NoOpLogger()
        val assistantChatService = AssistantChatService(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            llmGateway = StaticReplyGateway(),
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

private class InMemoryChatRepository : ChatRepository {
    private val chats = linkedMapOf<String, Chat>()

    override fun list(): List<Chat> = chats.values.toList()

    override fun save(chat: Chat) {
        chats[chat.id] = chat
    }
}

private class InMemoryNoteRepository : application.NoteRepository {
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
        theme = domain.AppTheme.SYSTEM,
        locale = domain.AppLocale.ENGLISH,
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

private class FixedClock(
    private val now: Instant,
) : Clock {
    override fun now(): Instant = now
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
