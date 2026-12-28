package application

import domain.AppSettings
import domain.Chat
import domain.LlmConfiguration
import domain.Note
import java.time.Instant

interface ChatRepository {
    fun list(): List<Chat>
    fun get(chatId: String): Chat?
    fun listPage(limit: Int, after: ChatCursor? = null): ChatPage
    fun titlesStartingWith(prefix: String): List<String>
    fun save(chat: Chat)
    /** Updates an existing chat atomically. Returns false if the chat was deleted. */
    fun updateExisting(chat: Chat): Boolean
    fun delete(chatId: String): Boolean
}

interface NoteRepository {
    fun list(): List<Note>
    fun get(noteId: String): Note?
    fun dueReminders(now: Instant, limit: Int, after: ReminderCursor? = null): List<Note>
    fun save(note: Note)
    fun delete(noteId: String)
}

interface SettingsRepository {
    fun load(): AppSettings
    fun save(settings: AppSettings)
}

interface LlmGateway {
    fun respond(request: LlmRequest): LlmOutcome
}

interface Clock {
    fun now(): Instant
}

interface IdGenerator {
    fun newId(): String
}

enum class LogLevel {
    DEBUG,
    INFO,
    WARN,
    ERROR,
}

interface AppLogger {
    fun log(level: LogLevel, event: String, metadata: Map<String, String> = emptyMap(), error: Throwable? = null)

    fun debug(event: String, metadata: Map<String, String> = emptyMap()) {
        log(LogLevel.DEBUG, event, metadata)
    }

    fun info(event: String, metadata: Map<String, String> = emptyMap()) {
        log(LogLevel.INFO, event, metadata)
    }

    fun warn(event: String, metadata: Map<String, String> = emptyMap(), error: Throwable? = null) {
        log(LogLevel.WARN, event, metadata, error)
    }

    fun error(event: String, metadata: Map<String, String> = emptyMap(), error: Throwable? = null) {
        log(LogLevel.ERROR, event, metadata, error)
    }
}

object NoOpAppLogger : AppLogger {
    override fun log(level: LogLevel, event: String, metadata: Map<String, String>, error: Throwable?) = Unit
}

enum class LlmRequestPurpose {
    CHAT,
    REMINDER,
    CHAT_TITLE,
}

data class LlmRequest(
    val configuration: LlmConfiguration,
    val conversation: Chat,
    val latestUserMessage: String,
    val availableTools: List<LlmToolSpecification>,
    val toolResults: List<ToolResult>,
    val executedToolCalls: List<ExecutedToolCall>,
    val purpose: LlmRequestPurpose = LlmRequestPurpose.CHAT,
    val currentNoteTags: List<String>? = null,
    val remainingToolCalls: Int? = null,
)

data class LlmToolSpecification(
    val name: String,
    val description: String,
    val arguments: List<LlmToolArgument>,
)

data class LlmToolArgument(
    val name: String,
    val description: String,
    val required: Boolean,
)

sealed interface LlmOutcome

data class AssistantReply(val text: String, val suggestedReplies: List<String> = emptyList()) : LlmOutcome

data class LlmError(val message: String) : LlmOutcome

data class ToolCallRequest(
    val toolName: String,
    val arguments: Map<String, String>,
    val toolCallId: String? = null,
) : LlmOutcome

data class ExecutedToolCall(
    val toolCallId: String,
    val toolName: String,
    val arguments: Map<String, String>,
    val result: ToolResult,
)

data class ReminderDeliveryResult(
    val deliveredChatIds: List<String>,
    val skippedReminderIds: List<String>,
)
