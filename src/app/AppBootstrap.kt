package app

import adapters.FileBackedChatRepository
import adapters.FileBackedNoteRepository
import adapters.FileBackedSettingsRepository
import adapters.GroqLlmGateway
import adapters.LocalPreviewLlmGateway
import adapters.ObjectFileStore
import adapters.ProviderRoutingLlmGateway
import adapters.SystemClock
import adapters.UuidGenerator
import adapters.defaultDataDirectory
import application.AssistantChatService
import application.AssistantToolBus
import application.NotesService
import application.SettingsService
import java.nio.file.Path

class AppBootstrap(private val dataDirectory: Path = defaultDataDirectory()) {
    fun createContainer(): AppContainer {
        val store = ObjectFileStore(dataDirectory)
        val settingsRepository = FileBackedSettingsRepository(store)
        val noteRepository = FileBackedNoteRepository(store)
        val clock = SystemClock()
        val idGenerator = UuidGenerator()

        return AppContainer(
            assistantChatService = AssistantChatService(
                chatRepository = FileBackedChatRepository(store),
                settingsRepository = settingsRepository,
                llmGateway = ProviderRoutingLlmGateway(
                    providers = listOf(
                        GroqLlmGateway(),
                        LocalPreviewLlmGateway(),
                    ),
                ),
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
}

data class AppContainer(
    val assistantChatService: AssistantChatService,
    val notesService: NotesService,
    val settingsService: SettingsService,
)
