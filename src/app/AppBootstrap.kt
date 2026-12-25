package app

import adapters.GroqLlmGateway
import adapters.LocalPreviewLlmGateway
import adapters.LogcatAppLogger
import adapters.ProviderRoutingLlmGateway
import adapters.RoomBackedChatRepository
import adapters.RoomBackedNoteRepository
import adapters.RoomBackedSettingsRepository
import adapters.MarkDatabase
import adapters.SystemClock
import adapters.UuidGenerator
import application.AppLogger
import application.AssistantChatService
import application.AssistantToolBus
import application.LogLevel
import application.LlmModelCatalog
import application.NotesService
import application.NoOpAppLogger
import application.ReminderService
import application.SettingsService
import android.content.Context

class AppBootstrap(
    private val context: Context,
    private val logger: AppLogger = NoOpAppLogger,
) {
    fun createContainer(): AppContainer {
        logger.info("app.bootstrap.started")
        val database = MarkDatabase.create(context)
        val settingsRepository = RoomBackedSettingsRepository(database.settingsDao(), logger)
        val modelCatalog = LlmModelCatalog.groq
        val settingsService = SettingsService(settingsRepository, logger, modelCatalog)
        val noteRepository = RoomBackedNoteRepository(database.noteDao(), logger)
        val chatRepository = RoomBackedChatRepository(database.chatDao(), logger)
        val clock = SystemClock()
        val idGenerator = UuidGenerator()
        val llmGateway = ProviderRoutingLlmGateway(
            providers = listOf(
                GroqLlmGateway(logger = logger, modelCatalog = modelCatalog),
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
            settingsService = settingsService,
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
