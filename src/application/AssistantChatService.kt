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
        val chat = Chat.createUserStartedChat(
            id = idGenerator.newId(),
            title = chatTitleFormatter.format(now.atZone(ZoneOffset.UTC)),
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
        val now = clock.now()
        val configuration = settings.llmConfiguration
        val text = if (configuration.isComplete()) {
            llmGateway.respond(configuration, conversation, userMessage)
        } else {
            "Save provider, model, and API key in Settings before assistant interactions."
        }

        return if (configuration.isComplete()) {
            Message.assistantPlainText(
                id = idGenerator.newId(),
                text = text,
                createdAt = now,
            )
        } else {
            Message.systemEvent(
                id = idGenerator.newId(),
                text = text,
                createdAt = now,
            )
        }
    }
}

data class ChatTurnResult(
    val chat: Chat,
    val assistantMessage: Message,
)
