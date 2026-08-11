package application

import domain.AppSettings
import domain.Chat
import domain.Message
import domain.PendingChoice
import domain.PendingConfirmation
import domain.PendingInteraction
import domain.PendingChoiceOption
import domain.ProposedAction
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

class AssistantChatService(
    private val chatRepository: ChatRepository,
    private val settingsRepository: SettingsRepository,
    private val llmGateway: LlmGateway,
    private val toolBus: AssistantToolBus,
    private val clock: Clock,
    private val idGenerator: IdGenerator,
) {
    private val chatTitleFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun listChats(): List<Chat> {
        val existingChats = chatRepository.list().sortedByDescending { it.updatedAt }
        return if (existingChats.isNotEmpty()) existingChats else listOf(createChat())
    }

    fun loadChat(chatId: String): Chat {
        return chatRepository.list().firstOrNull { it.id == chatId }
            ?: throw NoSuchElementException("Chat $chatId was not found.")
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
        return chat
    }

    fun sendMessage(chatId: String, text: String): ChatTurnResult {
        val existingChat = loadChat(chatId)
        val now = clock.now()
        val userMessage = Message.userPlainText(
            id = idGenerator.newId(),
            text = text,
            createdAt = now,
        )
        existingChat.addMessage(userMessage)
        val settings = settingsRepository.load()
        val assistantMessage = resolveTurn(settings, existingChat, userMessage.text)
        existingChat.addMessage(assistantMessage)

        chatRepository.save(existingChat)
        return ChatTurnResult(existingChat, assistantMessage)
    }

    private fun resolveTurn(settings: AppSettings, conversation: Chat, userMessage: String): Message {
        val pendingInteraction = conversation.pendingInteraction
        if (pendingInteraction != null) {
            return resolvePendingInteraction(conversation, pendingInteraction, userMessage)
        }
        return createAssistantMessage(settings, conversation, userMessage)
    }

    private fun createAssistantMessage(settings: AppSettings, conversation: Chat, userMessage: String): Message {
        val configuration = settings.llmConfiguration
        if (!configuration.isComplete()) {
            return Message.systemEvent(
                id = idGenerator.newId(),
                text = "Save a provider and complete its required settings before assistant interactions.",
                createdAt = clock.now(),
            )
        }

        val toolResults = mutableListOf<ToolResult>()
        val executedToolCalls = mutableListOf<ExecutedToolCall>()
        repeat(MAX_TOOL_CALLS) {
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
                    return Message.assistantPlainText(
                        id = idGenerator.newId(),
                        text = outcome.text,
                        createdAt = clock.now(),
                    )
                }
                is LlmError -> {
                    return Message.systemEvent(
                        id = idGenerator.newId(),
                        text = outcome.message,
                        createdAt = clock.now(),
                    )
                }
                is ToolCallRequest -> {
                    when (val result = toolBus.execute(outcome)) {
                        is ToolExecutionCompleted -> {
                            toolResults += result.result
                            executedToolCalls += ExecutedToolCall(
                                toolCallId = outcome.toolCallId ?: idGenerator.newId(),
                                toolName = outcome.toolName,
                                arguments = outcome.arguments,
                                result = result.result,
                            )
                            conversation.addMessage(
                                Message.systemEvent(
                                    id = idGenerator.newId(),
                                    text = result.result.summary,
                                    createdAt = clock.now(),
                                ),
                            )
                        }
                        is ToolExecutionConfirmationRequired -> {
                            conversation.awaitConfirmation(result.action, result.prompt)
                            return Message.assistantConfirmation(
                                id = idGenerator.newId(),
                                text = result.prompt,
                                createdAt = clock.now(),
                            )
                        }
                        is ToolExecutionChoiceRequired -> {
                            conversation.awaitChoice(result.prompt, result.options)
                            return Message.assistantChoiceRequest(
                                id = idGenerator.newId(),
                                text = formatChoicePrompt(result.prompt, result.options),
                                createdAt = clock.now(),
                            )
                        }
                        is ToolExecutionFailed -> {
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
                Message.systemEvent(
                    id = idGenerator.newId(),
                    text = result.summary,
                    createdAt = clock.now(),
                )
            }
            isNegative(userMessage) -> {
                conversation.clearPendingInteraction()
                Message.systemEvent(
                    id = idGenerator.newId(),
                    text = "Assistant action canceled.",
                    createdAt = clock.now(),
                )
            }
            else -> Message.assistantConfirmation(
                id = idGenerator.newId(),
                text = "${pendingConfirmation.prompt}\nReply yes or no.",
                createdAt = clock.now(),
            )
        }
    }

    private fun resolveChoice(
        conversation: Chat,
        pendingChoice: PendingChoice,
        userMessage: String,
    ): Message {
        val selected = selectChoice(pendingChoice.options, userMessage)
        if (selected == null) {
            return Message.assistantChoiceRequest(
                id = idGenerator.newId(),
                text = "${formatChoicePrompt(pendingChoice.prompt, pendingChoice.options)}\nReply with a number or note id.",
                createdAt = clock.now(),
            )
        }

        conversation.clearPendingInteraction()
        val confirmationPrompt = selected.confirmationPrompt
        if (confirmationPrompt != null) {
            conversation.awaitConfirmation(selected.action, confirmationPrompt)
            return Message.assistantConfirmation(
                id = idGenerator.newId(),
                text = confirmationPrompt,
                createdAt = clock.now(),
            )
        }

        val result = toolBus.execute(selected.action)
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
