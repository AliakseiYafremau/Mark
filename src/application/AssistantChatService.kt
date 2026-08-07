package application

import domain.AppSettings
import domain.Chat
import domain.Message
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
        val assistantMessage = createAssistantMessage(settings, existingChat, userMessage.text)
        existingChat.addMessage(assistantMessage)

        chatRepository.save(existingChat)
        return ChatTurnResult(existingChat, assistantMessage)
    }

    private fun createAssistantMessage(settings: AppSettings, conversation: Chat, userMessage: String): Message {
        val configuration = settings.llmConfiguration
        if (!configuration.isComplete()) {
            return Message.systemEvent(
                id = idGenerator.newId(),
                text = "Save provider, model, and API key in Settings before assistant interactions.",
                createdAt = clock.now(),
            )
        }

        val toolResults = mutableListOf<ToolResult>()
        repeat(MAX_TOOL_CALLS) {
            when (
                val outcome = llmGateway.respond(
                    LlmRequest(
                        configuration = configuration,
                        conversation = conversation,
                        latestUserMessage = userMessage,
                        availableTools = toolBus.availableTools(),
                        toolResults = toolResults.toList(),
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
                is ToolCallRequest -> {
                    val result = toolBus.execute(outcome)
                    toolResults += result
                    conversation.addMessage(
                        Message.systemEvent(
                            id = idGenerator.newId(),
                            text = result.summary,
                            createdAt = clock.now(),
                        ),
                    )
                }
            }
        }

        return Message.systemEvent(
            id = idGenerator.newId(),
            text = "Assistant reached the tool call limit for this turn.",
            createdAt = clock.now(),
        )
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
