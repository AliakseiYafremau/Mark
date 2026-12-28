package tests.support

import application.*
import domain.*
import io.mockk.*
import java.time.Instant

// Small list-backed fixtures only. Production adapters implement indexed queries directly.
fun chatPage(chats: List<Chat>, limit: Int, after: ChatCursor?): ChatPage {
    require(limit in 1..100)
    val ordered = chats.map(ChatSummary::from)
        .sortedWith(compareByDescending<ChatSummary> { it.updatedAt }.thenByDescending { it.id })
        .filter { after == null || it.updatedAt < after.updatedAt || it.updatedAt == after.updatedAt && it.id < after.id }
    val items = ordered.take(limit)
    return ChatPage(items, if (ordered.size > limit) items.last().let { ChatCursor(it.updatedAt, it.id) } else null)
}

fun dueNotes(notes: List<Note>, now: Instant, limit: Int, after: ReminderCursor?): List<Note> {
    require(limit in 1..100)
    return notes.filter { it.reminderState == ReminderState.ACTIVE && it.reminderTime != null && it.reminderTime!! <= now }
        .filter { after == null || it.reminderTime!! > after.reminderTime || it.reminderTime == after.reminderTime && it.id > after.id }
        .sortedWith(compareBy<Note> { it.reminderTime }.thenBy { it.id }).take(limit)
}

abstract class ListBackedChatRepository : ChatRepository {
    override fun get(chatId: String) = list().find { it.id == chatId }
    override fun updateExisting(chat: Chat): Boolean {
        if (get(chat.id) == null) return false
        save(chat)
        return true
    }
    override fun listPage(limit: Int, after: ChatCursor?) = chatPage(list(), limit, after)
    override fun titlesStartingWith(prefix: String) = list().map { it.title }.filter { it.startsWith(prefix) }
}

abstract class ListBackedNoteRepository : NoteRepository {
    override fun get(noteId: String) = list().find { it.id == noteId }
    override fun dueReminders(now: Instant, limit: Int, after: ReminderCursor?) = dueNotes(list(), now, limit, after)
}

fun stubChatQueries(repository: ChatRepository) {
    every { repository.get(any()) } answers { repository.list().find { it.id == firstArg<String>() } }
    every { repository.updateExisting(any()) } answers {
        val chat = firstArg<Chat>()
        if (repository.get(chat.id) == null) false else {
            repository.save(chat)
            true
        }
    }
    every { repository.listPage(any(), any()) } answers { chatPage(repository.list(), firstArg(), arg(1)) }
    every { repository.titlesStartingWith(any()) } answers { repository.list().map { it.title }.filter { it.startsWith(firstArg<String>()) } }
}

fun stubNoteQueries(repository: NoteRepository) {
    every { repository.get(any()) } answers { repository.list().find { it.id == firstArg<String>() } }
    every { repository.dueReminders(any(), any(), any()) } answers { dueNotes(repository.list(), firstArg(), arg(1), arg(2)) }
}
