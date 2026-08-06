package app

import adapters.FileBackedChatRepository
import adapters.FileBackedNoteRepository
import adapters.FileBackedSettingsRepository
import adapters.LocalPreviewLlmGateway
import adapters.ObjectFileStore
import adapters.SystemClock
import adapters.UuidGenerator
import adapters.defaultDataDirectory
import application.AssistantChatService
import application.NotesService
import application.SettingsService
import java.nio.file.Path

class AppBootstrap(private val dataDirectory: Path = defaultDataDirectory()) {
    fun createContainer(): AppContainer {
        val store = ObjectFileStore(dataDirectory)
        val settingsRepository = FileBackedSettingsRepository(store)

        return AppContainer(
            assistantChatService = AssistantChatService(
                chatRepository = FileBackedChatRepository(store),
                settingsRepository = settingsRepository,
                llmGateway = LocalPreviewLlmGateway(),
                clock = SystemClock(),
                idGenerator = UuidGenerator(),
            ),
            notesService = NotesService(
                noteRepository = FileBackedNoteRepository(store),
                clock = SystemClock(),
                idGenerator = UuidGenerator(),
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
