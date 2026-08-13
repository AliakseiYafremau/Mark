package application

import domain.AppSettings
import domain.Chat
import domain.Message
import domain.PendingChoice
import domain.PendingConfirmation
import domain.PendingInteraction
import domain.PendingChoiceOption
import domain.ProposedAction
import domain.LlmConfiguration
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class AssistantChatService(
    private val chatRepository: ChatRepository,
    private val settingsRepository: SettingsRepository,
    private val llmGateway: LlmGateway,
    private val toolBus: AssistantToolBus,
    private val clock: Clock,
    private val idGenerator: IdGenerator,
    private val logger: AppLogger = NoOpAppLogger,
) {
    private val titleGenerationBaseTitle = "Title generation"
    private val chatTitleFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun listChats(): List<Chat> {
        val existingChats = chatRepository.list().sortedByDescending { it.updatedAt }
        logger.debug(
            event = "chat.list.completed",
            metadata = mapOf("chat_count" to existingChats.size.toString()),
        )
        return if (existingChats.isNotEmpty()) existingChats else listOf(createChat())
    }

    fun loadChat(chatId: String): Chat {
        val chat = chatRepository.list().firstOrNull { it.id == chatId }
        if (chat == null) {
            logger.warn(event = "chat.load.failed", metadata = mapOf("chat_id" to chatId))
            throw NoSuchElementException("Chat $chatId was not found.")
        }
        logger.debug(event = "chat.load.completed", metadata = mapOf("chat_id" to chatId))
        return chat
    }

    fun createChat(): Chat {
        val now = clock.now()
        val existingChats = chatRepository.list()
        val baseTitle = chatTitleFormatter.format(now.atZone(ZoneOffset.UTC))
        val chat = Chat.createUserStartedChat(
            id = idGenerator.newId(),
            title = nextChatTitle(existingChats, baseTitle),
            now = now,
        )
        chatRepository.save(chat)
        logger.info(
            event = "chat.create.completed",
            metadata = mapOf(
                "chat_id" to chat.id,
                "title_suffix_applied" to chat.title.contains(" (").toString(),
            ),
        )
        return chat
    }

    fun sendMessage(chatId: String, text: String): ChatTurnResult {
        logger.info(
            event = "chat.send.started",
            metadata = mapOf(
                "chat_id" to chatId,
                "message_present" to text.isNotBlank().toString(),
            ),
        )
        val existingChat = loadChat(chatId)
        val now = clock.now()
        val shouldGenerateTitle = existingChat.origin == domain.ChatOrigin.USER && existingChat.messages.isEmpty()
        val userMessage = Message.userPlainText(
            id = idGenerator.newId(),
            text = text,
            createdAt = now,
        )
        existingChat.addMessage(userMessage)
        val settings = settingsRepository.load()
        maybeRenameFromFirstUserMessage(existingChat, userMessage.text, settings, now, shouldGenerateTitle)
        val assistantMessage = resolveTurn(settings, existingChat, userMessage.text)
        existingChat.addMessage(assistantMessage)

        chatRepository.save(existingChat)
        logger.info(
            event = "chat.send.completed",
            metadata = mapOf(
                "chat_id" to chatId,
                "assistant_role" to assistantMessage.role.name,
                "assistant_kind" to assistantMessage.kind.name,
                "message_count" to existingChat.messages.size.toString(),
            ),
        )
        return ChatTurnResult(existingChat, assistantMessage)
    }

    private fun maybeRenameFromFirstUserMessage(
        chat: Chat,
        userMessage: String,
        settings: AppSettings,
        now: java.time.Instant,
        shouldGenerateTitle: Boolean,
    ) {
        if (!shouldGenerateTitle || !settings.llmConfiguration.isComplete()) {
            return
        }
        when (
            val outcome = generateTitleOutcome(settings.llmConfiguration, userMessage, now)
        ) {
            is AssistantReply -> {
                val normalizedTitle = outcome.text.trim()
                if (normalizedTitle.isNotBlank()) {
                    chat.rename(normalizedTitle, now)
                    logger.info(event = "chat.rename.completed", metadata = mapOf("chat_id" to chat.id))
                }
            }
            is LlmError -> {
                logger.warn(event = "chat.rename.failed", metadata = mapOf("chat_id" to chat.id))
            }
            is ToolCallRequest -> {
                logger.warn(
                    event = "chat.rename.tool_call_ignored",
                    metadata = mapOf("chat_id" to chat.id, "tool_name" to outcome.toolName),
                )
            }
        }
    }

    private fun generateTitleOutcome(
        configuration: LlmConfiguration,
        userMessage: String,
        now: java.time.Instant,
    ): LlmOutcome {
        if (configuration.provider.equals("preview", ignoreCase = true) ||
            configuration.provider.equals("local-preview", ignoreCase = true)
        ) {
            return AssistantReply(fallbackTitleFor(userMessage))
        }
        val titlePrompt =
            "Write a short chat title for this first user request. " +
                "Use 2 to 5 words. No quotes. No punctuation unless required. " +
                "User request: $userMessage"
        val titleConversation = Chat.createUserStartedChat(
            id = "title-generation",
            title = titleGenerationBaseTitle,
            now = now,
        ).apply {
            addMessage(
                Message.userPlainText(
                    id = "title-generation-message",
                    text = titlePrompt,
                    createdAt = now,
                ),
            )
        }
        return llmGateway.respond(
            LlmRequest(
                configuration = configuration,
                conversation = titleConversation,
                latestUserMessage = titlePrompt,
                availableTools = emptyList(),
                toolResults = emptyList(),
                executedToolCalls = emptyList(),
            ),
        )
    }

    private fun fallbackTitleFor(userMessage: String): String {
        val words = userMessage
            .trim()
            .split(Regex("\\s+"))
            .map { it.trim(',', '.', '!', '?', ':', ';', '"', '\'', '(', ')', '[', ']') }
            .filter { it.isNotBlank() }
        return words.take(5).joinToString(" ").ifBlank { "New chat" }
    }

    private fun resolveTurn(settings: AppSettings, conversation: Chat, userMessage: String): Message {
        val pendingInteraction = conversation.pendingInteraction
        if (pendingInteraction != null) {
            logger.debug(
                event = "chat.pending_interaction.resolved",
                metadata = mapOf("pending_type" to pendingInteraction::class.simpleName.orEmpty()),
            )
            return resolvePendingInteraction(conversation, pendingInteraction, userMessage)
        }
        return createAssistantMessage(settings, conversation, userMessage)
    }

    private fun createAssistantMessage(settings: AppSettings, conversation: Chat, userMessage: String): Message {
        val configuration = settings.llmConfiguration
        if (!configuration.isComplete()) {
            logger.warn(
                event = "chat.configuration.incomplete",
                metadata = mapOf("provider" to configuration.provider),
            )
            return Message.systemEvent(
                id = idGenerator.newId(),
                text = "Save a provider and complete its required settings before assistant interactions.",
                createdAt = clock.now(),
            )
        }

        val toolResults = mutableListOf<ToolResult>()
        val executedToolCalls = mutableListOf<ExecutedToolCall>()
        repeat(MAX_TOOL_CALLS) {
            logger.debug(
                event = "chat.llm.turn_iteration.started",
                metadata = mapOf(
                    "iteration" to (it + 1).toString(),
                    "tool_result_count" to toolResults.size.toString(),
                    "executed_tool_call_count" to executedToolCalls.size.toString(),
                ),
            )
            when (
                val outcome = llmGateway.respond(
                    LlmRequest(
                        configuration = configuration,
                        conversation = conversation,
                        latestUserMessage = userMessage,
                        availableTools = toolBus.availableTools(),
                        toolResults = toolResults.toList(),
                        executedToolCalls = executedToolCalls.toList(),
                    ),
                )
            ) {
                is AssistantReply -> {
                    logger.info(
                        event = "chat.llm.reply.completed",
                        metadata = mapOf("iteration" to (it + 1).toString()),
                    )
                    return Message.assistantPlainText(
                        id = idGenerator.newId(),
                        text = outcome.text,
                        createdAt = clock.now(),
                    )
                }
                is LlmError -> {
                    logger.warn(
                        event = "chat.llm.reply.failed",
                        metadata = mapOf("iteration" to (it + 1).toString()),
                    )
                    return Message.systemEvent(
                        id = idGenerator.newId(),
                        text = outcome.message,
                        createdAt = clock.now(),
                    )
                }
                is ToolCallRequest -> {
                    logger.info(
                        event = "chat.tool_call.received",
                        metadata = mapOf(
                            "iteration" to (it + 1).toString(),
                            "tool_name" to outcome.toolName,
                        ),
                    )
                    when (val result = toolBus.execute(outcome)) {
                        is ToolExecutionCompleted -> {
                            toolResults += result.result
                            executedToolCalls += ExecutedToolCall(
                                toolCallId = outcome.toolCallId ?: idGenerator.newId(),
                                toolName = outcome.toolName,
                                arguments = outcome.arguments,
                                result = result.result,
                            )
                            if (result.result.visibleToUser) {
                                conversation.addMessage(
                                    Message.systemEvent(
                                        id = idGenerator.newId(),
                                        text = result.result.summary,
                                        createdAt = clock.now(),
                                    ),
                                )
                            }
                            logger.info(
                                event = "chat.tool_call.completed",
                                metadata = mapOf("tool_name" to outcome.toolName),
                            )
                        }
                        is ToolExecutionConfirmationRequired -> {
                            logger.info(
                                event = "chat.tool_call.confirmation_required",
                                metadata = mapOf("tool_name" to outcome.toolName),
                            )
                            conversation.awaitConfirmation(result.action, result.prompt)
                            return Message.assistantConfirmation(
                                id = idGenerator.newId(),
                                text = result.prompt,
                                createdAt = clock.now(),
                            )
                        }
                        is ToolExecutionChoiceRequired -> {
                            logger.info(
                                event = "chat.tool_call.choice_required",
                                metadata = mapOf(
                                    "tool_name" to outcome.toolName,
                                    "option_count" to result.options.size.toString(),
                                ),
                            )
                            conversation.awaitChoice(result.prompt, result.options)
                            return Message.assistantChoiceRequest(
                                id = idGenerator.newId(),
                                text = formatChoicePrompt(result.prompt, result.options),
                                createdAt = clock.now(),
                            )
                        }
                        is ToolExecutionFailed -> {
                            logger.warn(
                                event = "chat.tool_call.failed",
                                metadata = mapOf("tool_name" to outcome.toolName),
                            )
                            return Message.systemEvent(
                                id = idGenerator.newId(),
                                text = result.message,
                                createdAt = clock.now(),
                            )
                        }
                    }
                }
            }
        }

        logger.warn(event = "chat.tool_call.limit_reached", metadata = mapOf("limit" to MAX_TOOL_CALLS.toString()))
        return Message.systemEvent(
            id = idGenerator.newId(),
            text = "Assistant reached the tool call limit for this turn.",
            createdAt = clock.now(),
        )
    }

    private fun resolvePendingInteraction(
        conversation: Chat,
        pendingInteraction: PendingInteraction,
        userMessage: String,
    ): Message {
        return when (pendingInteraction) {
            is PendingConfirmation -> resolveConfirmation(conversation, pendingInteraction, userMessage)
            is PendingChoice -> resolveChoice(conversation, pendingInteraction, userMessage)
        }
    }

    private fun resolveConfirmation(
        conversation: Chat,
        pendingConfirmation: PendingConfirmation,
        userMessage: String,
    ): Message {
        return when {
            isAffirmative(userMessage) -> {
                conversation.clearPendingInteraction()
                val result = toolBus.execute(pendingConfirmation.action)
                logger.info(event = "chat.confirmation.accepted")
                Message.systemEvent(
                    id = idGenerator.newId(),
                    text = result.summary,
                    createdAt = clock.now(),
                )
            }
            isNegative(userMessage) -> {
                conversation.clearPendingInteraction()
                logger.info(event = "chat.confirmation.rejected")
                Message.systemEvent(
                    id = idGenerator.newId(),
                    text = "Assistant action canceled.",
                    createdAt = clock.now(),
                )
            }
            else -> {
                logger.warn(event = "chat.confirmation.invalid_reply")
                Message.assistantConfirmation(
                    id = idGenerator.newId(),
                    text = "${pendingConfirmation.prompt}\nReply yes or no.",
                    createdAt = clock.now(),
                )
            }
        }
    }

    private fun resolveChoice(
        conversation: Chat,
        pendingChoice: PendingChoice,
        userMessage: String,
    ): Message {
        val selected = selectChoice(pendingChoice.options, userMessage)
        if (selected == null) {
            logger.warn(
                event = "chat.choice.invalid_reply",
                metadata = mapOf("option_count" to pendingChoice.options.size.toString()),
            )
            return Message.assistantChoiceRequest(
                id = idGenerator.newId(),
                text = "${formatChoicePrompt(pendingChoice.prompt, pendingChoice.options)}\nReply with a number or note id.",
                createdAt = clock.now(),
            )
        }

        conversation.clearPendingInteraction()
        val confirmationPrompt = selected.confirmationPrompt
        if (confirmationPrompt != null) {
            logger.info(event = "chat.choice.selected_requires_confirmation", metadata = mapOf("selected_id" to selected.id))
            conversation.awaitConfirmation(selected.action, confirmationPrompt)
            return Message.assistantConfirmation(
                id = idGenerator.newId(),
                text = confirmationPrompt,
                createdAt = clock.now(),
            )
        }

        val result = toolBus.execute(selected.action)
        logger.info(event = "chat.choice.selected_completed", metadata = mapOf("selected_id" to selected.id))
        return Message.systemEvent(
            id = idGenerator.newId(),
            text = result.summary,
            createdAt = clock.now(),
        )
    }

    private fun formatChoicePrompt(prompt: String, options: List<PendingChoiceOption>): String {
        return buildString {
            append(prompt)
            options.forEachIndexed { index, option ->
                append("\n")
                append(index + 1)
                append(". ")
                append(option.label)
            }
        }
    }

    private fun selectChoice(options: List<PendingChoiceOption>, userMessage: String): PendingChoiceOption? {
        val normalized = userMessage.trim()
        if (normalized.isBlank()) {
            return null
        }

        normalized.toIntOrNull()?.let { choiceNumber ->
            return options.getOrNull(choiceNumber - 1)
        }

        return options.firstOrNull { option ->
            option.id.equals(normalized, ignoreCase = true)
        }
    }

    private fun isAffirmative(userMessage: String): Boolean {
        return userMessage.trim().lowercase() in setOf("y", "yes", "ok", "okay", "confirm")
    }

    private fun isNegative(userMessage: String): Boolean {
        return userMessage.trim().lowercase() in setOf("n", "no", "cancel", "stop")
    }

    private fun nextChatTitle(existingChats: List<Chat>, baseTitle: String): String {
        val sameBaseTitleCount = existingChats.count { chat ->
            chat.title == baseTitle || chat.title.startsWith("$baseTitle (")
        }
        return if (sameBaseTitleCount == 0) baseTitle else "$baseTitle (${sameBaseTitleCount + 1})"
    }
}

private const val MAX_TOOL_CALLS = 3

data class ChatTurnResult(
    val chat: Chat,
    val assistantMessage: Message,
)
