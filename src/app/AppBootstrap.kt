package app

import adapters.FileBackedChatRepository
import adapters.FileBackedNoteRepository
import adapters.FileBackedSettingsRepository
import adapters.GroqLlmGateway
import adapters.LocalPreviewLlmGateway
import adapters.LogcatAppLogger
import adapters.ObjectFileStore
import adapters.ProviderRoutingLlmGateway
import adapters.SystemClock
import adapters.UuidGenerator
import adapters.defaultDataDirectory
import application.AppLogger
import application.AssistantChatService
import application.AssistantToolBus
import application.LogLevel
import application.NotesService
import application.NoOpAppLogger
import application.ReminderService
import application.SettingsService
import java.nio.file.Path

class AppBootstrap(
    private val dataDirectory: Path = defaultDataDirectory(),
    private val logger: AppLogger = NoOpAppLogger,
) {
    fun createContainer(): AppContainer {
        logger.info("app.bootstrap.started", mapOf("data_directory" to dataDirectory.toString()))
        val store = ObjectFileStore(dataDirectory)
        val settingsRepository = FileBackedSettingsRepository(store, logger)
        val noteRepository = FileBackedNoteRepository(store, logger)
        val chatRepository = FileBackedChatRepository(store, logger)
        val clock = SystemClock()
        val idGenerator = UuidGenerator()
        val llmGateway = ProviderRoutingLlmGateway(
            providers = listOf(
                GroqLlmGateway(logger = logger),
                LocalPreviewLlmGateway(logger),
            ),
            logger = logger,
        )

        val container = AppContainer(
            assistantChatService = AssistantChatService(
                chatRepository = chatRepository,
                settingsRepository = settingsRepository,
                llmGateway = llmGateway,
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
            settingsService = SettingsService(settingsRepository, logger),
        )
        ReminderService(
            chatRepository = chatRepository,
            noteRepository = noteRepository,
            settingsRepository = settingsRepository,
            llmGateway = llmGateway,
            clock = clock,
            idGenerator = idGenerator,
            logger = logger,
        ).deliverDueReminders()
        logger.info("app.bootstrap.completed")
        return container
    }
}

fun defaultAppLogger(minLevel: LogLevel): AppLogger {
    return LogcatAppLogger(minLevel = minLevel)
}

data class AppContainer(
    val assistantChatService: AssistantChatService,
    val notesService: NotesService,
    val settingsService: SettingsService,
)
