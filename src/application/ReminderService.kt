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
        val skippedReminderIds = mutableListOf<String>()
        dueReminders(now).forEach { reminder ->
            val chat = createReminderChat(reminder, now)
            val assistantMessage = createReminderMessage(settings.llmConfiguration, chat, reminder, now)
            if (assistantMessage == null) {
                skippedReminderIds += reminder.id
                logger.warn("reminder.delivery.failed", mapOf("note_id" to reminder.id))
                return@forEach
            }
            chat.addMessage(assistantMessage)
            chat.rename(generateTitle(settings.llmConfiguration, assistantMessage.text, now), now)
            chatRepository.save(chat)
            reminder.markReminderDone(now)
            noteRepository.save(reminder)
            deliveredChatIds += chat.id
            logger.info("reminder.delivery.completed", mapOf("chat_id" to chat.id, "note_id" to reminder.id))
        }
        return ReminderDeliveryResult(deliveredChatIds, skippedReminderIds)
    }

    private fun generateTitle(configuration: domain.LlmConfiguration, text: String, now: java.time.Instant): String {
        val prompt = "Write a short chat title for this reminder message sent by the assistant. " +
            "Use 2 to 5 words. No quotes. Message: $text"
        val conversation = Chat.createUserStartedChat(idGenerator.newId(), "Title generation", now).apply {
            addMessage(Message.userPlainText(idGenerator.newId(), prompt, now))
        }
        val outcome = respond(LlmRequest(configuration, conversation, prompt, emptyList(), emptyList(), emptyList()))
        return (outcome as? AssistantReply)?.text?.trim()?.takeIf { it.isNotBlank() }
            ?: text.trim().split(Regex("\\s+")).take(5).joinToString(" ")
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
                ),
            )
        ) {
            is AssistantReply -> if (outcome.text.isBlank()) null else Message.assistantPlainText(
                id = idGenerator.newId(),
                text = outcome.text,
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

    private fun dueReminders(now: java.time.Instant): List<Note> {
        return noteRepository.list().filter { note ->
            note.reminderTime != null &&
                note.reminderTime!! <= now &&
                note.reminderState == ReminderState.ACTIVE
        }
    }
}
