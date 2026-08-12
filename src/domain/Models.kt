package domain

import java.io.Serializable
import java.time.Instant

enum class NoteSource : Serializable {
    USER,
    ASSISTANT,
}

enum class ReminderState : Serializable {
    ACTIVE,
    DONE,
}

enum class ChatOrigin : Serializable {
    USER,
    REMINDER,
}

enum class SpeakerRole : Serializable {
    USER,
    ASSISTANT,
    SYSTEM,
}

enum class MessageKind : Serializable {
    PLAIN_TEXT,
    CONFIRMATION,
    CHOICE_REQUEST,
    SYSTEM_EVENT,
}

enum class AppTheme : Serializable {
    SYSTEM,
    LIGHT,
    DARK,
}

enum class AppLocale : Serializable {
    ENGLISH,
    SPANISH,
}

class Note private constructor(
    val id: String,
    text: String,
    tags: List<String>,
    val source: NoteSource,
    reminderTime: Instant?,
    reminderState: ReminderState,
    val createdAt: Instant,
    updatedAt: Instant,
) : Serializable {
    var text: String = text
        private set
    private var storedTags: List<String> = tags
    val tags: List<String>
        get() = storedTags
    var reminderTime: Instant? = reminderTime
        private set
    var reminderState: ReminderState = reminderState
        private set
    var updatedAt: Instant = updatedAt
        private set

    fun edit(text: String, tags: List<String>, reminderTime: Instant?, now: Instant) {
        val previousReminderTime = this.reminderTime
        val previousReminderState = reminderState
        this.text = normalizeText(text)
        this.storedTags = normalizeTags(tags)
        this.reminderTime = reminderTime
        this.reminderState = reminderStateForEdit(
            previousReminderTime = previousReminderTime,
            previousReminderState = previousReminderState,
            reminderTime = reminderTime,
        )
        this.updatedAt = now
    }

    fun markReminderDone(now: Instant) {
        require(reminderTime != null) { "Only notes with reminder time can be marked done." }
        reminderState = ReminderState.DONE
        updatedAt = now
    }

    companion object {
        fun createUserNote(id: String, text: String, tags: List<String>, reminderTime: Instant?, now: Instant): Note {
            return Note(
                id = id,
                text = normalizeText(text),
                tags = normalizeTags(tags),
                source = NoteSource.USER,
                reminderTime = reminderTime,
                reminderState = reminderStateFor(reminderTime),
                createdAt = now,
                updatedAt = now,
            )
        }

        fun createAssistantNote(id: String, text: String, tags: List<String>, reminderTime: Instant?, now: Instant): Note {
            return Note(
                id = id,
                text = normalizeText(text),
                tags = normalizeTags(tags),
                source = NoteSource.ASSISTANT,
                reminderTime = reminderTime,
                reminderState = reminderStateFor(reminderTime),
                createdAt = now,
                updatedAt = now,
            )
        }

        private fun normalizeText(text: String): String {
            return text.trim().also {
                require(it.isNotBlank()) { "Note text must not be blank." }
            }
        }

        private fun normalizeTags(tags: List<String>): List<String> {
            return tags
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
        }

        private fun reminderStateFor(reminderTime: Instant?): ReminderState {
            return if (reminderTime != null) ReminderState.ACTIVE else ReminderState.DONE
        }

        private fun reminderStateForEdit(
            previousReminderTime: Instant?,
            previousReminderState: ReminderState,
            reminderTime: Instant?,
        ): ReminderState {
            if (reminderTime == null) {
                return ReminderState.DONE
            }
            if (previousReminderState == ReminderState.DONE && previousReminderTime == reminderTime) {
                return ReminderState.DONE
            }
            return ReminderState.ACTIVE
        }
    }
}

class Message private constructor(
    val id: String,
    val role: SpeakerRole,
    val kind: MessageKind,
    val text: String,
    val createdAt: Instant,
) : Serializable {
    companion object {
        fun userPlainText(id: String, text: String, createdAt: Instant): Message {
            return Message(
                id = id,
                role = SpeakerRole.USER,
                kind = MessageKind.PLAIN_TEXT,
                text = normalizeText(text, "Message text must not be blank."),
                createdAt = createdAt,
            )
        }

        fun assistantPlainText(id: String, text: String, createdAt: Instant): Message {
            return Message(
                id = id,
                role = SpeakerRole.ASSISTANT,
                kind = MessageKind.PLAIN_TEXT,
                text = normalizeText(text, "Assistant message text must not be blank."),
                createdAt = createdAt,
            )
        }

        fun assistantConfirmation(id: String, text: String, createdAt: Instant): Message {
            return Message(
                id = id,
                role = SpeakerRole.ASSISTANT,
                kind = MessageKind.CONFIRMATION,
                text = normalizeText(text, "Confirmation message text must not be blank."),
                createdAt = createdAt,
            )
        }

        fun assistantChoiceRequest(id: String, text: String, createdAt: Instant): Message {
            return Message(
                id = id,
                role = SpeakerRole.ASSISTANT,
                kind = MessageKind.CHOICE_REQUEST,
                text = normalizeText(text, "Choice request text must not be blank."),
                createdAt = createdAt,
            )
        }

        fun systemEvent(id: String, text: String, createdAt: Instant): Message {
            return Message(
                id = id,
                role = SpeakerRole.SYSTEM,
                kind = MessageKind.SYSTEM_EVENT,
                text = normalizeText(text, "System message text must not be blank."),
                createdAt = createdAt,
            )
        }

        private fun normalizeText(text: String, errorMessage: String): String {
            return text.trim().also {
                require(it.isNotBlank()) { errorMessage }
            }
        }
    }
}

class Chat private constructor(
    val id: String,
    val title: String,
    val origin: ChatOrigin,
    val triggerNoteId: String?,
    messages: List<Message>,
    pendingInteraction: PendingInteraction?,
    val createdAt: Instant,
    updatedAt: Instant,
) : Serializable {
    private val storedMessages = messages.toMutableList()
    val messages: List<Message>
        get() = storedMessages.toList()
    var pendingInteraction: PendingInteraction? = pendingInteraction
        private set
    var updatedAt: Instant = updatedAt
        private set

    fun addMessage(message: Message) {
        storedMessages += message
        updatedAt = message.createdAt
    }

    fun awaitConfirmation(action: ProposedAction, prompt: String) {
        pendingInteraction = PendingConfirmation(action = action, prompt = prompt)
    }

    fun awaitChoice(prompt: String, options: List<PendingChoiceOption>) {
        pendingInteraction = PendingChoice(prompt = prompt, options = options)
    }

    fun clearPendingInteraction() {
        pendingInteraction = null
    }

    companion object {
        fun createUserStartedChat(id: String, title: String, now: Instant): Chat {
            return Chat(
                id = id,
                title = normalizeTitle(title),
                origin = ChatOrigin.USER,
                triggerNoteId = null,
                messages = emptyList(),
                pendingInteraction = null,
                createdAt = now,
                updatedAt = now,
            )
        }

        fun createReminderStartedChat(id: String, title: String, triggerNoteId: String, now: Instant): Chat {
            return Chat(
                id = id,
                title = normalizeTitle(title),
                origin = ChatOrigin.REMINDER,
                triggerNoteId = triggerNoteId,
                messages = emptyList(),
                pendingInteraction = null,
                createdAt = now,
                updatedAt = now,
            )
        }

        private fun normalizeTitle(title: String): String {
            return title.trim().also {
                require(it.isNotBlank()) { "Chat title must not be blank." }
            }
        }
    }
}

sealed interface ProposedAction : Serializable

data class CreateNoteAction(
    val text: String,
    val tags: List<String>,
    val reminderTime: Instant?,
) : ProposedAction

data class UpdateNoteAction(
    val noteId: String,
    val text: String,
    val tags: List<String>,
    val reminderTime: Instant?,
) : ProposedAction

data class DeleteNoteAction(
    val noteId: String,
) : ProposedAction

sealed interface PendingInteraction : Serializable

data class PendingConfirmation(
    val action: ProposedAction,
    val prompt: String,
) : PendingInteraction

data class PendingChoice(
    val prompt: String,
    val options: List<PendingChoiceOption>,
) : PendingInteraction

data class PendingChoiceOption(
    val id: String,
    val label: String,
    val action: ProposedAction,
    val confirmationPrompt: String?,
) : Serializable

class LlmConfiguration private constructor(
    val provider: String,
    val model: String,
    val apiKey: String,
) : Serializable {
    fun isComplete(): Boolean {
        if (provider.isBlank()) {
            return false
        }
        if (provider.equals("preview", ignoreCase = true) || provider.equals("local-preview", ignoreCase = true)) {
            return true
        }
        return model.isNotBlank() && apiKey.isNotBlank()
    }

    companion object {
        fun create(provider: String, model: String, apiKey: String): LlmConfiguration {
            return LlmConfiguration(
                provider = provider.trim(),
                model = model.trim(),
                apiKey = apiKey.trim(),
            )
        }
    }
}

class AppSettings private constructor(
    val llmConfiguration: LlmConfiguration,
    val theme: AppTheme,
    val locale: AppLocale,
) : Serializable {
    companion object {
        fun create(llmConfiguration: LlmConfiguration, theme: AppTheme, locale: AppLocale): AppSettings {
            return AppSettings(
                llmConfiguration = llmConfiguration,
                theme = theme,
                locale = locale,
            )
        }

        fun defaults(): AppSettings {
            return create(
                llmConfiguration = LlmConfiguration.create(provider = "", model = "", apiKey = ""),
                theme = AppTheme.SYSTEM,
                locale = AppLocale.ENGLISH,
            )
        }
    }
}
