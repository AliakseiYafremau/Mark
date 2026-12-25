package tests.integration

import adapters.MarkDatabase
import adapters.RoomBackedChatRepository
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import domain.Chat
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.ObjectOutputStream
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class ReminderNotificationMigrationTest {
    @Test
    fun upgradesVersionOneWithoutLosingChatsOrNotifyingOldReminders() = checkMigration(1)

    @Test
    fun upgradesVersionTwoPreservingPendingNotifications() = checkMigration(2)

    private fun checkMigration(version: Int) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "notification-migration-$version.db"
        context.deleteDatabase(name)
        val now = Instant.parse("2026-12-26T09:00:00Z")
        val oldChat = Chat.createReminderStartedChat("old", "Existing reminder", "note", now)
        oldChat.addMessage(domain.Message.assistantPlainText("old-message", "Existing reminder message", now))
        val payload = ByteArrayOutputStream().apply {
            ObjectOutputStream(this).use { it.writeObject(oldChat) }
        }.toByteArray()
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { old ->
            old.execSQL("CREATE TABLE chats (id TEXT NOT NULL PRIMARY KEY, created_at_epoch_seconds INTEGER NOT NULL, payload BLOB NOT NULL)")
            old.execSQL("CREATE TABLE notes (id TEXT NOT NULL PRIMARY KEY, created_at_epoch_seconds INTEGER NOT NULL, payload BLOB NOT NULL)")
            old.execSQL("CREATE TABLE settings (id TEXT NOT NULL PRIMARY KEY, payload BLOB NOT NULL)")
            old.insertOrThrow("chats", null, ContentValues().apply {
                put("id", oldChat.id)
                put("created_at_epoch_seconds", now.epochSecond)
                put("payload", payload)
            })
            if (version == 2) {
                old.execSQL("CREATE TABLE reminder_notifications (chatId TEXT NOT NULL PRIMARY KEY)")
                old.execSQL("INSERT INTO reminder_notifications(chatId) VALUES ('old')")
            }
            old.version = version
        }
        try {
            val database = MarkDatabase.create(context, name)
            try {
                val chats = RoomBackedChatRepository(database.chatDao())
                assertEquals("Existing reminder", chats.list().single().title)
                val queue = adapters.RoomNotificationQueue(database.chatDao())
                if (version == 1) assertTrue(queue.pending().isEmpty())
                else {
                    assertEquals("old", queue.pending().single().id)
                    queue.acknowledge("old")
                }
                assertFalse(database.deliveryDao().exists("note", now.toString()))
                chats.save(Chat.createReminderStartedChat("new", "New reminder", "new-note", now).apply {
                    addMessage(domain.Message.assistantPlainText("message", "New reminder message", now))
                })
                database.chatDao().enqueueNotification(adapters.PendingReminderNotification("new"))
                assertEquals("new", adapters.RoomNotificationQueue(database.chatDao()).pending().single().id)
                chats.save(oldChat)
                assertEquals("new", adapters.RoomNotificationQueue(database.chatDao()).pending().single().id)
            } finally {
                database.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
