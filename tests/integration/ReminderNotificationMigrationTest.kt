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
    fun upgradesVersionOneWithoutLosingChatsOrNotifyingOldReminders() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "notification-migration.db"
        context.deleteDatabase(name)
        val now = Instant.parse("2026-12-26T09:00:00Z")
        val oldChat = Chat.createReminderStartedChat("old", "Existing reminder", "note", now)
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
            old.version = 1
        }
        try {
            val database = MarkDatabase.create(context, name)
            try {
                val chats = RoomBackedChatRepository(database.chatDao())
                assertEquals("Existing reminder", chats.list().single().title)
                assertTrue(chats.pendingNotifications().isEmpty())
                chats.save(Chat.createReminderStartedChat("new", "New reminder", "new-note", now))
                assertEquals("new", chats.pendingNotifications().single().id)
                chats.save(oldChat)
                assertEquals("new", chats.pendingNotifications().single().id)
            } finally {
                database.close()
            }
        } finally {
            context.deleteDatabase(name)
        }
    }
}
