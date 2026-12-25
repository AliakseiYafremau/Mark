package tests.unit.presentation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import presentation.MainSurface
import presentation.ShellViewModel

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
