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
        val viewModel = ShellViewModel()

        assertEquals(MainSurface.CHAT, viewModel.uiState.value.selectedSurface)
        assertFalse(viewModel.uiState.value.isDrawerOpen)
        assertFalse(viewModel.uiState.value.isSettingsOpen)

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
}
