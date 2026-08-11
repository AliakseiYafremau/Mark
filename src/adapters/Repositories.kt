package adapters

import application.ChatRepository
import application.Clock
import application.IdGenerator
import application.AppLogger
import application.LogLevel
import application.NoteRepository
import application.NoOpAppLogger
import application.SettingsRepository
import domain.AppSettings
import domain.Chat
import domain.Note
import java.nio.file.Path
import java.time.Instant
import java.util.UUID

class FileBackedChatRepository(
    private val store: ObjectFileStore,
    private val logger: AppLogger = NoOpAppLogger,
) : ChatRepository {
    override fun list(): List<Chat> {
        val chats = store.load(CHATS_FILE, emptyList<Chat>())
        logger.debug("repository.chat.list.completed", mapOf("chat_count" to chats.size.toString()))
        return chats
    }

    override fun save(chat: Chat) {
        val chats = list().filterNot { it.id == chat.id } + chat
        store.save(CHATS_FILE, chats.sortedBy { it.createdAt })
        logger.info("repository.chat.save.completed", mapOf("chat_id" to chat.id, "chat_count" to chats.size.toString()))
    }

    private companion object {
        const val CHATS_FILE = "chats.bin"
    }
}

class FileBackedNoteRepository(
    private val store: ObjectFileStore,
    private val logger: AppLogger = NoOpAppLogger,
) : NoteRepository {
    override fun list(): List<Note> {
        val notes = store.load(NOTES_FILE, emptyList<Note>())
        logger.debug("repository.note.list.completed", mapOf("note_count" to notes.size.toString()))
        return notes
    }

    override fun save(note: Note) {
        val notes = list().filterNot { it.id == note.id } + note
        store.save(NOTES_FILE, notes.sortedBy { it.createdAt })
        logger.info("repository.note.save.completed", mapOf("note_id" to note.id, "note_count" to notes.size.toString()))
    }

    override fun delete(noteId: String) {
        store.save(NOTES_FILE, list().filterNot { it.id == noteId })
        logger.info("repository.note.delete.completed", mapOf("note_id" to noteId))
    }

    private companion object {
        const val NOTES_FILE = "notes.bin"
    }
}

class FileBackedSettingsRepository(
    private val store: ObjectFileStore,
    private val logger: AppLogger = NoOpAppLogger,
) : SettingsRepository {
    override fun load(): AppSettings {
        val settings = store.load(SETTINGS_FILE, AppSettings.defaults())
        logger.debug("repository.settings.load.completed", mapOf("provider" to settings.llmConfiguration.provider))
        return settings
    }

    override fun save(settings: AppSettings) {
        store.save(SETTINGS_FILE, settings)
        logger.info("repository.settings.save.completed", mapOf("provider" to settings.llmConfiguration.provider))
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

fun defaultDataDirectory(): Path {
    val home = System.getProperty("user.home")
    return Path.of(home, ".mark-personal-assistant")
}
