package application

import domain.Chat
import domain.Message
import domain.Note

class ReminderService(
    private val deliveryRepository: ReminderDeliveryRepository,
    private val noteRepository: NoteRepository,
    private val settingsRepository: SettingsRepository,
    private val llmGateway: LlmGateway,
    private val clock: Clock,
    private val idGenerator: IdGenerator,
    private val titleGenerator: ChatTitleGenerator,
    private val logger: AppLogger = NoOpAppLogger,
) {
    fun deliverDueReminders(): ReminderDeliveryResult {
        val now = clock.now()
        val settings = settingsRepository.load()
        val configured = settings.llmConfiguration.isComplete()
        if (!configured) {
            logger.warn(
                event = "reminder.delivery.skipped_incomplete_configuration",
                metadata = mapOf("provider" to settings.llmConfiguration.provider),
            )
        }

        val deliveredChatIds = mutableListOf<String>()
        val skippedReminderIds = mutableListOf<String>()
        var after: ReminderCursor? = null
        do {
            val batch = noteRepository.dueReminders(now, REMINDER_BATCH_SIZE, after)
            batch.forEach { reminder ->
                if (!configured) {
                    skippedReminderIds += reminder.id
                    return@forEach
                }
                val chat = createReminderChat(reminder, now)
                val assistantMessage = createReminderMessage(settings.llmConfiguration, chat, reminder, now)
                if (assistantMessage == null) {
                    skippedReminderIds += reminder.id
                    logger.warn("reminder.delivery.failed", mapOf("note_id" to reminder.id))
                    return@forEach
                }
                chat.addMessage(assistantMessage)
                chat.rename(titleGenerator.generateTitle(assistantMessage.text, settings.llmConfiguration, now), now)
                if (!deliveryRepository.completeDelivery(reminder.id, reminder.reminderTime!!, chat, clock.now())) {
                    logger.info("reminder.delivery.already_completed_or_changed", mapOf("note_id" to reminder.id))
                    return@forEach
                }
                deliveredChatIds += chat.id
                logger.info("reminder.delivery.completed", mapOf("chat_id" to chat.id, "note_id" to reminder.id))
            }
            val last = batch.lastOrNull() ?: break
            after = ReminderCursor(last.reminderTime!!, last.id)
        } while (batch.size == REMINDER_BATCH_SIZE)
        return ReminderDeliveryResult(deliveredChatIds, skippedReminderIds)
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
    ): Message? {
        return when (
            val outcome = respond(
                LlmRequest(
                    configuration = configuration,
                    conversation = chat,
                    latestUserMessage = "Deliver this due reminder to the user now: ${reminder.text}",
                    availableTools = emptyList(),
                    toolResults = emptyList(),
                    executedToolCalls = emptyList(),
                    purpose = LlmRequestPurpose.REMINDER,
                ),
            )
        ) {
            is AssistantReply -> if (outcome.text.isBlank()) null else Message.assistantPlainText(
                id = idGenerator.newId(),
                text = outcome.text,
                suggestedReplies = outcome.suggestedReplies,
                createdAt = now,
            )
            is LlmError -> null
            is ToolCallRequest -> null
        }
    }

    private fun respond(request: LlmRequest): LlmOutcome {
        return try {
            llmGateway.respond(request)
        } catch (error: Exception) {
            logger.warn("reminder.llm.failed", error = error)
            LlmError("Reminder request failed.")
        }
    }

}

private const val REMINDER_BATCH_SIZE = 50
