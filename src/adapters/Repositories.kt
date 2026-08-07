package adapters

import application.ChatRepository
import application.Clock
import application.AssistantReply
import application.IdGenerator
import application.LlmGateway
import application.LlmRequest
import application.NoteRepository
import application.SettingsRepository
import domain.AppSettings
import domain.Chat
import domain.Note
import java.nio.file.Path
import java.time.Instant
import java.util.UUID

class FileBackedChatRepository(private val store: ObjectFileStore) : ChatRepository {
    override fun list(): List<Chat> {
        return store.load(CHATS_FILE, emptyList())
    }

    override fun save(chat: Chat) {
        val chats = list().filterNot { it.id == chat.id } + chat
        store.save(CHATS_FILE, chats.sortedBy { it.createdAt })
    }

    private companion object {
        const val CHATS_FILE = "chats.bin"
    }
}

class FileBackedNoteRepository(private val store: ObjectFileStore) : NoteRepository {
    override fun list(): List<Note> {
        return store.load(NOTES_FILE, emptyList())
    }

    override fun save(note: Note) {
        val notes = list().filterNot { it.id == note.id } + note
        store.save(NOTES_FILE, notes.sortedBy { it.createdAt })
    }

    override fun delete(noteId: String) {
        store.save(NOTES_FILE, list().filterNot { it.id == noteId })
    }

    private companion object {
        const val NOTES_FILE = "notes.bin"
    }
}

class FileBackedSettingsRepository(private val store: ObjectFileStore) : SettingsRepository {
    override fun load(): AppSettings {
        return store.load(SETTINGS_FILE, AppSettings.defaults())
    }

    override fun save(settings: AppSettings) {
        store.save(SETTINGS_FILE, settings)
    }

    private companion object {
        const val SETTINGS_FILE = "settings.bin"
    }
}

class SystemClock : Clock {
    override fun now(): Instant {
        return Instant.now()
    }
}

class UuidGenerator : IdGenerator {
    override fun newId(): String {
        return UUID.randomUUID().toString()
    }
}

class LocalPreviewLlmGateway : LlmGateway {
    override fun respond(request: LlmRequest): AssistantReply {
        val note = if (request.conversation.messages.size <= 1) "first turn" else "continuing chat"
        val summary = request.toolResults.lastOrNull()?.summary
        val text = if (summary != null) {
            "[tool result via ${request.configuration.provider}/${request.configuration.model}] $summary"
        } else {
            "[$note via ${request.configuration.provider}/${request.configuration.model}] You said: ${request.latestUserMessage}"
        }
        return AssistantReply(text)
    }
}

fun defaultDataDirectory(): Path {
    val home = System.getProperty("user.home")
    return Path.of(home, ".mark-personal-assistant")
}
