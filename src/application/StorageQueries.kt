package application

import domain.Chat
import domain.ChatOrigin
import java.time.Instant

data class ChatSummary(val id: String, val title: String, val origin: ChatOrigin, val updatedAt: Instant) {
    companion object {
        fun from(chat: Chat) = ChatSummary(chat.id, chat.title, chat.origin, chat.updatedAt)
    }
}

data class ChatCursor(val updatedAt: Instant, val id: String)
data class ChatPage(val items: List<ChatSummary>, val nextCursor: ChatCursor?)
data class ReminderCursor(val reminderTime: Instant, val id: String)
