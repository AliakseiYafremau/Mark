package tests.unit.presentation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import domain.AppLocale
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import presentation.*

@RunWith(RobolectricTestRunner::class)
class MarkDesignTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun spanishChatAnnouncesSendingWhileInputIsDisabled() {
        compose.setContent {
            MarkTheme(darkTheme = true) {
                ChatSurface(
                    uiState = ChatUiState(isSending = true, composerText = "Hola"),
                    strings = Strings(AppLocale.SPANISH),
                    onComposerTextChange = {},
                    onSendMessage = {},
                )
            }
        }
        compose.onNodeWithTag("chat-composer-input").assertIsNotEnabled()
        compose.onNodeWithTag("chat-send-button").assertIsNotEnabled()
            .assertContentDescriptionEquals("Enviando mensaje")
    }

    @Test
    @Config(qualifiers = "w320dp-h480dp")
    fun smallDarkSpanishSettingsKeepsApiKeyAndCloseAccessible() {
        var editedKey = ""
        var closed = false
        compose.setContent {
            MarkTheme(darkTheme = true) {
                SettingsDialog(
                    uiState = SettingsUiState(
                        selectedProviderId = "Groq", selectedModelId = "custom/model",
                        providerOptions = listOf(SettingsOption("Groq", "Groq")),
                        showModelSelector = true, showApiKeyField = true,
                    ),
                    strings = Strings(AppLocale.SPANISH), onDismiss = { closed = true },
                    onThemeSelected = {}, onLocaleSelected = {}, onProviderSelected = {},
                    onModelSelected = {}, onApiKeyChanged = { editedKey = it },
                )
            }
        }
        compose.onNodeWithTag("settings-api-key-input").performScrollTo().assertIsDisplayed()
            .performTextReplacement("new-key")
        assertEquals("new-key", editedKey)
        compose.onNodeWithTag("close-settings").assertIsDisplayed().performClick()
        assertEquals(true, closed)
    }

    @Test
    @Config(qualifiers = "w1000dp-h800dp")
    fun tabletContentIsCenteredAndBounded() {
        compose.setContent {
            MarkTheme(darkTheme = false) {
                MarkContent { Box(Modifier.fillMaxSize().testTag("reading-area")) }
            }
        }
        compose.onNodeWithTag("reading-area").assertWidthIsEqualTo(720.dp)
        val bounds = compose.onNodeWithTag("reading-area").fetchSemanticsNode().boundsInRoot
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertEquals(root.center.x, bounds.center.x, 1f)
    }
}
