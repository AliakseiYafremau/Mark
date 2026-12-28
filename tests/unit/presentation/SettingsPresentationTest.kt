package tests.unit.presentation

import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performScrollTo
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
import application.LlmModelCatalog
import application.LlmModelDefinition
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
        viewModel.selectModel(LlmModelCatalog.groq.defaultModel.id)
        viewModel.updateApiKey("groq-secret")
        advanceUntilIdle()

        assertEquals(AppTheme.DARK, repository.settings.theme)
        assertEquals(AppLocale.SPANISH, repository.settings.locale)
        assertEquals("Groq", repository.settings.llmConfiguration.provider)
        assertEquals(LlmModelCatalog.groq.defaultModel.id, repository.settings.llmConfiguration.model)
        assertEquals("groq-secret", repository.settings.llmConfiguration.apiKey)
        assertEquals(
            LlmModelCatalog.groq.models.map { it.id },
            viewModel.uiState.value.modelOptions.map { option -> option.id },
        )
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun settingsViewModelSavesCustomModelName() = runTest {
        val repository = RecordingSettingsRepository(
            AppSettings.create(
                llmConfiguration = LlmConfiguration.create("Groq", LlmModelCatalog.groq.defaultModel.id, "groq-secret"),
                theme = AppTheme.SYSTEM,
                locale = AppLocale.ENGLISH,
            ),
        )
        val dispatcher = StandardTestDispatcher(testScheduler)
        val viewModel = SettingsViewModel(
            container = buildSettingsContainer(repository),
            dispatcher = dispatcher,
        )

        viewModel.selectModel("custom/model")
        advanceUntilIdle()

        assertEquals("Groq", repository.settings.llmConfiguration.provider)
        assertEquals("custom/model", repository.settings.llmConfiguration.model)
        assertEquals("groq-secret", repository.settings.llmConfiguration.apiKey)
    }

    @Test
    fun settingsViewModelKeepsSavedCustomModelName() {
        val repository = RecordingSettingsRepository(
            AppSettings.create(
                llmConfiguration = LlmConfiguration.create("Groq", "custom/model", "groq-secret"),
                theme = AppTheme.SYSTEM,
                locale = AppLocale.ENGLISH,
            ),
        )

        val viewModel = SettingsViewModel(
            container = buildSettingsContainer(repository),
        )

        assertEquals("custom/model", viewModel.uiState.value.selectedModelId)
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun settingsViewModelUsesReplacementCatalogForOptionsAndDefault() = runTest {
        val catalog = LlmModelCatalog(listOf(LlmModelDefinition("replacement/model", 8192)))
        val repository = RecordingSettingsRepository(AppSettings.defaults())
        val viewModel = SettingsViewModel(
            container = buildSettingsContainer(repository, catalog),
            dispatcher = StandardTestDispatcher(testScheduler),
        )

        viewModel.selectProvider("Groq")
        viewModel.updateApiKey("secret")
        advanceUntilIdle()

        assertEquals("replacement/model", viewModel.uiState.value.selectedModelId)
        assertEquals(listOf("replacement/model"), viewModel.uiState.value.modelOptions.map { it.id })
        assertEquals("replacement/model", repository.settings.llmConfiguration.model)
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
        composeRule.onNodeWithTag("settings-provider-selector").performScrollTo().assertIsDisplayed()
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
                        selectedModelId = LlmModelCatalog.groq.defaultModel.id,
                        apiKey = "secret",
                        providerOptions = listOf(
                            SettingsOption("Preview", "Preview"),
                            SettingsOption("Groq", "Groq"),
                        ),
                        modelOptions = listOf(
                            SettingsOption(LlmModelCatalog.groq.defaultModel.id, LlmModelCatalog.groq.defaultModel.id),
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
                        selectedModelId = LlmModelCatalog.groq.defaultModel.id,
                        apiKey = "secret",
                        providerOptions = listOf(
                            SettingsOption("Preview", "Preview"),
                            SettingsOption("Groq", "Groq"),
                        ),
                        modelOptions = listOf(
                            SettingsOption(LlmModelCatalog.groq.defaultModel.id, LlmModelCatalog.groq.defaultModel.id),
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

        composeRule.onNodeWithTag("settings-model-selector").performScrollTo().performTextReplacement("custom/model")

        assertEquals("custom/model", selectedModel)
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

        composeRule.onNodeWithTag("settings-provider-selector").performScrollTo().performClick()

        composeRule.onNodeWithText("Groq").assertIsDisplayed()
    }
}

private fun buildSettingsContainer(
    settingsRepository: SettingsRepository,
    modelCatalog: LlmModelCatalog = LlmModelCatalog.groq,
): AppContainer {
    val noteRepository = SettingsInMemoryNoteRepository()
    val chatRepository = SettingsInMemoryChatRepository()
    val clock = SettingsFixedClock()
    val idGenerator = SettingsIncrementingIdGenerator()
    return AppContainer(
        assistantChatService = AssistantChatService(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            llmGateway = SettingsStaticReplyGateway(),
            titleGenerator = application.LlmChatTitleGenerator(SettingsStaticReplyGateway()),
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
        settingsService = SettingsService(settingsRepository, modelCatalog = modelCatalog),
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

private class SettingsInMemoryNoteRepository : tests.support.ListBackedNoteRepository() {
    private val notes = linkedMapOf<String, Note>()

    override fun list(): List<Note> = notes.values.toList()

    override fun save(note: Note) {
        notes[note.id] = note
    }

    override fun delete(noteId: String) {
        notes.remove(noteId)
    }
}

private class SettingsInMemoryChatRepository : tests.support.ListBackedChatRepository() {
    private val chats = linkedMapOf<String, Chat>()

    override fun list(): List<Chat> = chats.values.toList()

    override fun delete(chatId: String): Boolean = chats.remove(chatId) != null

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
