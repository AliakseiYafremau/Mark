package application

import domain.Chat
import domain.Message
import domain.Note
import domain.ReminderState

class ReminderService(
    private val chatRepository: ChatRepository,
    private val noteRepository: NoteRepository,
    private val settingsRepository: SettingsRepository,
    private val llmGateway: LlmGateway,
    private val clock: Clock,
    private val idGenerator: IdGenerator,
    private val logger: AppLogger = NoOpAppLogger,
) {
    fun deliverDueReminders(): ReminderDeliveryResult {
        val now = clock.now()
        val settings = settingsRepository.load()
        if (!settings.llmConfiguration.isComplete()) {
            logger.warn(
                event = "reminder.delivery.skipped_incomplete_configuration",
                metadata = mapOf("provider" to settings.llmConfiguration.provider),
            )
            return ReminderDeliveryResult(
                deliveredChatIds = emptyList(),
                skippedReminderIds = dueReminders(now).map { it.id },
            )
        }

        val deliveredChatIds = mutableListOf<String>()
        dueReminders(now).forEach { reminder ->
            val chat = createReminderChat(reminder, now)
            val assistantMessage = createReminderMessage(settings.llmConfiguration, chat, reminder, now)
            chat.addMessage(assistantMessage)
            reminder.markReminderDone(now)
            chatRepository.save(chat)
            noteRepository.save(reminder)
            deliveredChatIds += chat.id
            logger.info(
                event = "reminder.delivery.completed",
                metadata = mapOf(
                    "chat_id" to chat.id,
                    "note_id" to reminder.id,
                ),
            )
        }
        return ReminderDeliveryResult(deliveredChatIds = deliveredChatIds, skippedReminderIds = emptyList())
    }

    private fun createReminderChat(reminder: Note, now: java.time.Instant): Chat {
        return Chat.createReminderStartedChat(
            id = idGenerator.newId(),
            title = reminder.text,
            triggerNoteId = reminder.id,
            now = now,
        )
    }

    private fun createReminderMessage(
        configuration: domain.LlmConfiguration,
        chat: Chat,
        reminder: Note,
        now: java.time.Instant,
    ): Message {
        return when (
            val outcome = llmGateway.respond(
                LlmRequest(
                    configuration = configuration,
                    conversation = chat,
                    latestUserMessage = reminder.text,
                    availableTools = emptyList(),
                    toolResults = emptyList(),
                    executedToolCalls = emptyList(),
                ),
            )
        ) {
            is AssistantReply -> Message.assistantPlainText(
                id = idGenerator.newId(),
                text = outcome.text,
                createdAt = now,
            )
            is LlmError -> Message.systemEvent(
                id = idGenerator.newId(),
                text = outcome.message,
                createdAt = now,
            )
            is ToolCallRequest -> {
                logger.warn(
                    event = "reminder.delivery.tool_call_ignored",
                    metadata = mapOf("tool_name" to outcome.toolName),
                )
                Message.systemEvent(
                    id = idGenerator.newId(),
                    text = "Reminder delivery could not be completed.",
                    createdAt = now,
                )
            }
        }
    }

    private fun dueReminders(now: java.time.Instant): List<Note> {
        return noteRepository.list().filter { note ->
            note.reminderTime != null &&
                note.reminderTime!! <= now &&
                note.reminderState == ReminderState.ACTIVE
        }
    }
}
