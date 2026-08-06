package application

import domain.AppSettings
import domain.Chat
import domain.LlmConfiguration
import domain.Note
import java.time.Instant

interface ChatRepository {
    fun list(): List<Chat>
    fun save(chat: Chat)
}

interface NoteRepository {
    fun list(): List<Note>
    fun save(note: Note)
    fun delete(noteId: String)
}

interface SettingsRepository {
    fun load(): AppSettings
    fun save(settings: AppSettings)
}

interface LlmGateway {
    fun respond(configuration: LlmConfiguration, conversation: Chat, userMessage: String): String
}

interface Clock {
    fun now(): Instant
}

interface IdGenerator {
    fun newId(): String
}
