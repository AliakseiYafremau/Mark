package application

import domain.Chat
import domain.LlmConfiguration
import domain.Message
import java.time.Instant

interface ChatTitleGenerator {
    fun generateTitle(text: String, configuration: LlmConfiguration, now: Instant): String
}

class LlmChatTitleGenerator(
    private val llmGateway: LlmGateway,
    private val logger: AppLogger = NoOpAppLogger,
) : ChatTitleGenerator {
    override fun generateTitle(text: String, configuration: LlmConfiguration, now: Instant): String {
        val fallback = text.trim().split(Regex("\\s+"))
            .map { it.trim(',', '.', '!', '?', ':', ';', '"', '\'', '(', ')', '[', ']') }
            .filter { it.isNotBlank() }.take(5).joinToString(" ").ifBlank { "New chat" }
        if (!configuration.isComplete() || configuration.provider.lowercase() in setOf("preview", "local-preview")) return fallback
        val prompt = "Write a short chat title for this message. Use 2 to 5 words. No quotes. Message: $text"
        val conversation = Chat.createUserStartedChat("title-generation", "Title generation", now).apply {
            addMessage(Message.userPlainText("title-generation-message", prompt, now))
        }
        return try {
            val outcome = llmGateway.respond(
                LlmRequest(
                    configuration, conversation, prompt, emptyList(), emptyList(), emptyList(),
                    purpose = LlmRequestPurpose.CHAT_TITLE,
                ),
            )
            (outcome as? AssistantReply)?.text?.trim()?.trim('"', '\'')?.trim()?.takeIf { it.isNotBlank() } ?: fallback
        } catch (error: Exception) {
            logger.warn("chat.title.failed", mapOf("error_type" to error.javaClass.simpleName))
            fallback
        }
    }
}
