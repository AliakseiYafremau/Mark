package tests.unit.presentation

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextReplacement
import app.AppContainer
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
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import presentation.SettingsDialog
import presentation.SettingsOption
import presentation.SettingsUiState
import presentation.SettingsViewModel
import presentation.Strings
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class SettingsPresentationTest {
    @get:Rule
    val composeRule = createComposeRule()

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun settingsViewModelAppliesImmediateThemeLocaleAndProviderSettings() = runTest {
        val repository = RecordingSettingsRepository(
            AppSettings.create(
                llmConfiguration = LlmConfiguration.create("Preview", "", ""),
                theme = AppTheme.SYSTEM,
                locale = AppLocale.ENGLISH,
            ),
        )
        val dispatcher = StandardTestDispatcher(testScheduler)
        val viewModel = SettingsViewModel(
            container = buildSettingsContainer(repository),
            dispatcher = dispatcher,
        )

        viewModel.selectTheme(AppTheme.DARK)
        viewModel.selectLocale(AppLocale.SPANISH)
        viewModel.selectProvider("Groq")
        viewModel.selectModel("llama-3.3-70b-versatile")
        viewModel.updateApiKey("groq-secret")
        advanceUntilIdle()

        assertEquals(AppTheme.DARK, repository.settings.theme)
        assertEquals(AppLocale.SPANISH, repository.settings.locale)
        assertEquals("Groq", repository.settings.llmConfiguration.provider)
        assertEquals("llama-3.3-70b-versatile", repository.settings.llmConfiguration.model)
        assertEquals("groq-secret", repository.settings.llmConfiguration.apiKey)
        assertEquals(
            listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant", "openai/gpt-oss-120b"),
            viewModel.uiState.value.modelOptions.map { option -> option.id },
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun settingsViewModelSavesCustomModelName() = runTest {
        val repository = RecordingSettingsRepository(
            AppSettings.create(
                llmConfiguration = LlmConfiguration.create("Groq", "llama-3.3-70b-versatile", "groq-secret"),
                theme = AppTheme.SYSTEM,
                locale = AppLocale.ENGLISH,
            ),
        )
        val dispatcher = StandardTestDispatcher(testScheduler)
        val viewModel = SettingsViewModel(
            container = buildSettingsContainer(repository),
            dispatcher = dispatcher,
        )

        viewModel.selectModel("openai/gpt-oss-120b")
        advanceUntilIdle()

        assertEquals("Groq", repository.settings.llmConfiguration.provider)
        assertEquals("openai/gpt-oss-120b", repository.settings.llmConfiguration.model)
        assertEquals("groq-secret", repository.settings.llmConfiguration.apiKey)
    }

    @Test
    fun settingsViewModelKeepsSavedCustomModelName() {
        val repository = RecordingSettingsRepository(
            AppSettings.create(
                llmConfiguration = LlmConfiguration.create("Groq", "openai/gpt-oss-120b", "groq-secret"),
                theme = AppTheme.SYSTEM,
                locale = AppLocale.ENGLISH,
            ),
        )

        val viewModel = SettingsViewModel(
            container = buildSettingsContainer(repository),
        )

        assertEquals("openai/gpt-oss-120b", viewModel.uiState.value.selectedModelId)
    }

    @Test
    fun settingsDialogHidesIrrelevantProviderFields() {
        composeRule.setContent {
            MaterialTheme {
                SettingsDialog(
                    uiState = SettingsUiState(
                        theme = AppTheme.SYSTEM,
                        locale = AppLocale.ENGLISH,
                        selectedProviderId = "Preview",
                        providerOptions = listOf(
                            SettingsOption("Preview", "Preview"),
                            SettingsOption("Groq", "Groq"),
                        ),
                        modelOptions = emptyList(),
                        showModelSelector = false,
                        showApiKeyField = false,
                    ),
                    strings = Strings(AppLocale.ENGLISH),
                    onDismiss = {},
                    onThemeSelected = {},
                    onLocaleSelected = {},
                    onProviderSelected = {},
                    onModelSelected = {},
                    onApiKeyChanged = {},
                )
            }
        }

        composeRule.onNodeWithTag("settings-dialog").assertIsDisplayed()
        composeRule.onNodeWithTag("settings-provider-selector").assertIsDisplayed()
        composeRule.onAllNodesWithTag("settings-model-selector").assertCountEquals(0)
        composeRule.onAllNodesWithTag("settings-api-key-input").assertCountEquals(0)
    }

    @Test
    fun settingsDialogShowsProviderSpecificFieldsWhenRequired() {
        composeRule.setContent {
            MaterialTheme {
                SettingsDialog(
                    uiState = SettingsUiState(
                        theme = AppTheme.SYSTEM,
                        locale = AppLocale.ENGLISH,
                        selectedProviderId = "Groq",
                        selectedModelId = "llama-3.3-70b-versatile",
                        apiKey = "secret",
                        providerOptions = listOf(
                            SettingsOption("Preview", "Preview"),
                            SettingsOption("Groq", "Groq"),
                        ),
                        modelOptions = listOf(
                            SettingsOption("llama-3.3-70b-versatile", "llama-3.3-70b-versatile"),
                        ),
                        showModelSelector = true,
                        showApiKeyField = true,
                    ),
                    strings = Strings(AppLocale.ENGLISH),
                    onDismiss = {},
                    onThemeSelected = {},
                    onLocaleSelected = {},
                    onProviderSelected = {},
                    onModelSelected = {},
                    onApiKeyChanged = {},
                )
            }
        }

        composeRule.onAllNodesWithTag("settings-model-selector").assertCountEquals(1)
        composeRule.onAllNodesWithText("API key").assertCountEquals(1)
    }

    @Test
    fun settingsDialogAcceptsCustomModelText() {
        var selectedModel = ""
        composeRule.setContent {
            MaterialTheme {
                SettingsDialog(
                    uiState = SettingsUiState(
                        theme = AppTheme.SYSTEM,
                        locale = AppLocale.ENGLISH,
                        selectedProviderId = "Groq",
                        selectedModelId = "llama-3.3-70b-versatile",
                        apiKey = "secret",
                        providerOptions = listOf(
                            SettingsOption("Preview", "Preview"),
                            SettingsOption("Groq", "Groq"),
                        ),
                        modelOptions = listOf(
                            SettingsOption("llama-3.3-70b-versatile", "llama-3.3-70b-versatile"),
                        ),
                        showModelSelector = true,
                        showApiKeyField = true,
                    ),
                    strings = Strings(AppLocale.ENGLISH),
                    onDismiss = {},
                    onThemeSelected = {},
                    onLocaleSelected = {},
                    onProviderSelected = {},
                    onModelSelected = { model -> selectedModel = model },
                    onApiKeyChanged = {},
                )
            }
        }

        composeRule.onNodeWithTag("settings-model-selector").performTextReplacement("openai/gpt-oss-120b")

        assertEquals("openai/gpt-oss-120b", selectedModel)
    }

    @Test
    fun settingsDialogOpensProviderDropdownOptions() {
        composeRule.setContent {
            MaterialTheme {
                SettingsDialog(
                    uiState = SettingsUiState(
                        theme = AppTheme.SYSTEM,
                        locale = AppLocale.ENGLISH,
                        selectedProviderId = "Preview",
                        providerOptions = listOf(
                            SettingsOption("Preview", "Preview"),
                            SettingsOption("Groq", "Groq"),
                        ),
                        modelOptions = emptyList(),
                        showModelSelector = false,
                        showApiKeyField = false,
                    ),
                    strings = Strings(AppLocale.ENGLISH),
                    onDismiss = {},
                    onThemeSelected = {},
                    onLocaleSelected = {},
                    onProviderSelected = {},
                    onModelSelected = {},
                    onApiKeyChanged = {},
                )
            }
        }

        composeRule.onNodeWithTag("settings-provider-selector").performClick()

        composeRule.onNodeWithText("Groq").assertIsDisplayed()
    }
}

private fun buildSettingsContainer(settingsRepository: SettingsRepository): AppContainer {
    val noteRepository = SettingsInMemoryNoteRepository()
    val chatRepository = SettingsInMemoryChatRepository()
    val clock = SettingsFixedClock()
    val idGenerator = SettingsIncrementingIdGenerator()
    return AppContainer(
        assistantChatService = AssistantChatService(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            llmGateway = SettingsStaticReplyGateway(),
            toolBus = AssistantToolBus(
                noteRepository = noteRepository,
                clock = clock,
                idGenerator = idGenerator,
            ),
            clock = clock,
            idGenerator = idGenerator,
        ),
        notesService = NotesService(
            noteRepository = noteRepository,
            clock = clock,
            idGenerator = idGenerator,
        ),
        settingsService = SettingsService(settingsRepository),
    )
}

private class RecordingSettingsRepository(
    initial: AppSettings,
) : SettingsRepository {
    var settings: AppSettings = initial

    override fun load(): AppSettings = settings

    override fun save(settings: AppSettings) {
        this.settings = settings
    }
}

private class SettingsInMemoryNoteRepository : NoteRepository {
    private val notes = linkedMapOf<String, Note>()

    override fun list(): List<Note> = notes.values.toList()

    override fun save(note: Note) {
        notes[note.id] = note
    }

    override fun delete(noteId: String) {
        notes.remove(noteId)
    }
}

private class SettingsInMemoryChatRepository : ChatRepository {
    private val chats = linkedMapOf<String, Chat>()

    override fun list(): List<Chat> = chats.values.toList()

    override fun save(chat: Chat) {
        chats[chat.id] = chat
    }
}

private class SettingsStaticReplyGateway : LlmGateway {
    override fun respond(request: LlmRequest): application.LlmOutcome {
        return AssistantReply("stub")
    }
}

private class SettingsIncrementingIdGenerator : IdGenerator {
    private var next = 0

    override fun newId(): String {
        next += 1
        return "id-$next"
    }
}

private class SettingsFixedClock : Clock {
    override fun now(): Instant = Instant.parse("2026-08-12T10:00:00Z")
}
