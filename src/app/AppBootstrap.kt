package app

import adapters.*
import android.content.Context
import application.*
import presentation.ReminderChatNavigation

/** Owns one database connection scope. UI and each worker obtain independent scopes. */
class AppBootstrap(
    context: Context,
    private val logger: AppLogger = NoOpAppLogger,
) {
    private val context = context.applicationContext

    fun createContainer(): AppContainer {
        logger.info("app.bootstrap.started")
        val scope = openScope()
        logger.info("app.bootstrap.completed")
        return scope.container
    }

    fun openScope(): AppScope {
        val database = MarkDatabase.create(context)
        try {
            val settings = RoomBackedSettingsRepository(database.settingsDao(), logger)
            val notes = SchedulingNoteRepository(
                RoomBackedNoteRepository(database.noteDao(), logger), ReminderAlarms(context),
            )
            val chats = RoomBackedChatRepository(database.chatDao(), logger)
            val clock = SystemClock()
            val ids = UuidGenerator()
            val catalog = LlmModelCatalog.groq
            val gateway = ProviderRoutingLlmGateway(listOf(
                GroqLlmGateway(logger = logger, modelCatalog = catalog), LocalPreviewLlmGateway(logger),
            ), logger)
            val titles: ChatTitleGenerator = LlmChatTitleGenerator(gateway, logger)
            val notifications: AppNotifications = AndroidAppNotifications(
                context, { ReminderChatNavigation.pendingIntent(context, it) }, logger,
            )
            val publisher = ReminderNotificationPublisher(RoomNotificationQueue(database.chatDao()), notifications, logger)
            val reminders = ReminderService(RoomReminderDeliveryRepository(database), notes, settings, gateway, clock, ids, titles, logger)
            val container = AppContainer(
                assistantChatService = AssistantChatService(chats, settings, gateway,
                    AssistantToolBus(notes, clock, ids, logger), clock, ids, titles, logger),
                notesService = NotesService(notes, clock, ids, logger),
                settingsService = SettingsService(settings, logger, catalog),
                closeResources = database::close,
            )
            return AppScope(container, reminders, publisher)
        } catch (error: Exception) {
            database.close()
            throw error
        }
    }
}

class AppScope(
    val container: AppContainer,
    val reminders: ReminderService,
    val notificationPublisher: ReminderNotificationPublisher,
) : AutoCloseable {
    override fun close() = container.close()
}

fun defaultAppLogger(minLevel: LogLevel): AppLogger = LogcatAppLogger(minLevel = minLevel)

data class AppContainer(
    val assistantChatService: AssistantChatService,
    val notesService: NotesService,
    val settingsService: SettingsService,
    private val closeResources: () -> Unit = {},
) : AutoCloseable {
    override fun close() = closeResources()
}
