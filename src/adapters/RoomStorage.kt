package adapters

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Index
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import application.AppLogger
import application.ChatRepository
import application.ChatCursor
import application.ChatPage
import application.ChatSummary
import application.ReminderCursor
import application.NoOpAppLogger
import application.NoteRepository
import application.SettingsRepository
import domain.AppSettings
import domain.Chat
import domain.Note
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.nio.file.Path
import java.time.Instant

@Entity(tableName = "chats", indices = [
    Index(value = ["updated_at_seconds", "updated_at_nanos", "id"], orders = [Index.Order.DESC, Index.Order.DESC, Index.Order.DESC], name = "index_chats_recent"),
    Index(value = ["title"], name = "index_chats_title"),
])
data class StoredChat(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "created_at_epoch_seconds") val createdAtEpochSeconds: Long,
    @ColumnInfo(name = "payload") val payload: ByteArray,
    @ColumnInfo(defaultValue = "''") val title: String,
    @ColumnInfo(defaultValue = "'USER'") val origin: String,
    @ColumnInfo(name = "updated_at_seconds", defaultValue = "0") val updatedAtSeconds: Long,
    @ColumnInfo(name = "updated_at_nanos", defaultValue = "0") val updatedAtNanos: Int,
)

data class StoredChatSummary(
    val id: String,
    val title: String,
    val origin: String,
    @ColumnInfo(name = "updated_at_seconds") val updatedAtSeconds: Long,
    @ColumnInfo(name = "updated_at_nanos") val updatedAtNanos: Int,
)

@Entity(tableName = "reminder_notifications")
data class PendingReminderNotification(@PrimaryKey val chatId: String)

@Entity(tableName = "reminder_deliveries", primaryKeys = ["noteId", "reminderTime"])
data class CompletedReminderDelivery(val noteId: String, val reminderTime: String, val chatId: String)

@Dao
interface ReminderDeliveryDao {
    @Query("SELECT EXISTS(SELECT 1 FROM reminder_deliveries WHERE noteId = :noteId AND reminderTime = :reminderTime)")
    fun exists(noteId: String, reminderTime: String): Boolean

    @Insert
    fun save(delivery: CompletedReminderDelivery)
}

@Entity(tableName = "notes", indices = [
    Index(value = ["reminder_state", "reminder_at_seconds", "reminder_at_nanos", "id"], name = "index_notes_reminder_due"),
])
data class StoredNote(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "created_at_epoch_seconds") val createdAtEpochSeconds: Long,
    @ColumnInfo(name = "payload") val payload: ByteArray,
    @ColumnInfo(name = "reminder_state", defaultValue = "'DONE'") val reminderState: String,
    @ColumnInfo(name = "reminder_at_seconds") val reminderAtSeconds: Long?,
    @ColumnInfo(name = "reminder_at_nanos") val reminderAtNanos: Int?,
)

@Entity(tableName = "settings")
data class StoredSettings(
    @PrimaryKey val id: String = SINGLE_SETTINGS_ID,
    @ColumnInfo(name = "payload") val payload: ByteArray,
)

@Dao
interface ChatDao {
    @Query("SELECT * FROM chats WHERE id = :chatId")
    fun findById(chatId: String): StoredChat?

    @Query(RECENT_QUERY)
    fun recent(limit: Int): List<StoredChatSummary>

    @Query(OLDER_QUERY)
    fun older(seconds: Long, nanos: Int, id: String, limit: Int): List<StoredChatSummary>

    @Query(TITLES_QUERY)
    fun titlesStartingWith(pattern: String): List<String>
    @Query("SELECT * FROM chats ORDER BY created_at_epoch_seconds ASC")
    fun list(): List<StoredChat>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(chat: StoredChat)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    fun enqueueNotification(notification: PendingReminderNotification)

    @Query("SELECT chats.* FROM chats INNER JOIN reminder_notifications ON chats.id = reminder_notifications.chatId ORDER BY created_at_epoch_seconds ASC")
    fun pendingNotifications(): List<StoredChat>

    @Query("DELETE FROM reminder_notifications WHERE chatId = :chatId")
    fun notificationPosted(chatId: String)
    companion object {
        const val TITLES_QUERY = "SELECT title FROM chats WHERE title GLOB :pattern"
        const val RECENT_QUERY = "SELECT id, title, origin, updated_at_seconds, updated_at_nanos FROM chats ORDER BY updated_at_seconds DESC, updated_at_nanos DESC, id DESC LIMIT :limit"
        const val OLDER_QUERY = "SELECT id, title, origin, updated_at_seconds, updated_at_nanos FROM chats WHERE (updated_at_seconds, updated_at_nanos, id) < (:seconds, :nanos, :id) ORDER BY updated_at_seconds DESC, updated_at_nanos DESC, id DESC LIMIT :limit"
    }
}

@Dao
interface NoteDao {
    @Query(DUE_QUERY)
    fun due(seconds: Long, nanos: Int, limit: Int): List<StoredNote>

    @Query(DUE_AFTER_QUERY)
    fun dueAfter(seconds: Long, nanos: Int, afterSeconds: Long, afterNanos: Int, id: String, limit: Int): List<StoredNote>
    @Query("SELECT * FROM notes WHERE id = :noteId")
    fun findById(noteId: String): StoredNote?

    @Query("SELECT * FROM notes ORDER BY created_at_epoch_seconds ASC")
    fun list(): List<StoredNote>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(note: StoredNote)

    @Query("DELETE FROM notes WHERE id = :noteId")
    fun delete(noteId: String)

    companion object {
        const val DUE_QUERY = "SELECT * FROM notes WHERE reminder_state = 'ACTIVE' AND (reminder_at_seconds, reminder_at_nanos) <= (:seconds, :nanos) ORDER BY reminder_at_seconds ASC, reminder_at_nanos ASC, id ASC LIMIT :limit"
        const val DUE_AFTER_QUERY = "SELECT * FROM notes WHERE reminder_state = 'ACTIVE' AND (reminder_at_seconds, reminder_at_nanos) <= (:seconds, :nanos) AND (reminder_at_seconds, reminder_at_nanos, id) > (:afterSeconds, :afterNanos, :id) ORDER BY reminder_at_seconds ASC, reminder_at_nanos ASC, id ASC LIMIT :limit"
    }
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM settings WHERE id = :id")
    fun load(id: String = SINGLE_SETTINGS_ID): StoredSettings?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(settings: StoredSettings)
}

@Database(
    entities = [StoredChat::class, StoredNote::class, StoredSettings::class, PendingReminderNotification::class, CompletedReminderDelivery::class],
    version = 4,
    exportSchema = false,
)
abstract class MarkDatabase : RoomDatabase() {
    abstract fun deliveryDao(): ReminderDeliveryDao
    abstract fun chatDao(): ChatDao
    abstract fun noteDao(): NoteDao
    abstract fun settingsDao(): SettingsDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS reminder_notifications (chatId TEXT NOT NULL, PRIMARY KEY(chatId))")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS reminder_deliveries (noteId TEXT NOT NULL, reminderTime TEXT NOT NULL, chatId TEXT NOT NULL, PRIMARY KEY(noteId, reminderTime))")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chats ADD COLUMN title TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE chats ADD COLUMN origin TEXT NOT NULL DEFAULT 'USER'")
                db.execSQL("ALTER TABLE chats ADD COLUMN updated_at_seconds INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE chats ADD COLUMN updated_at_nanos INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE notes ADD COLUMN reminder_state TEXT NOT NULL DEFAULT 'DONE'")
                db.execSQL("ALTER TABLE notes ADD COLUMN reminder_at_seconds INTEGER")
                db.execSQL("ALTER TABLE notes ADD COLUMN reminder_at_nanos INTEGER")
                db.query("SELECT id, payload FROM chats").use { rows ->
                    while (rows.moveToNext()) {
                        val chat = deserialize<Chat>(rows.getBlob(1))
                        db.execSQL("UPDATE chats SET title = ?, origin = ?, updated_at_seconds = ?, updated_at_nanos = ? WHERE id = ?",
                            arrayOf(chat.title, chat.origin.name, chat.updatedAt.epochSecond, chat.updatedAt.nano, rows.getString(0)))
                    }
                }
                db.query("SELECT id, payload FROM notes").use { rows ->
                    while (rows.moveToNext()) {
                        val note = deserialize<Note>(rows.getBlob(1))
                        db.execSQL("UPDATE notes SET reminder_state = ?, reminder_at_seconds = ?, reminder_at_nanos = ? WHERE id = ?",
                            arrayOf(note.reminderState.name, note.reminderTime?.epochSecond, note.reminderTime?.nano, rows.getString(0)))
                    }
                }
                db.execSQL("CREATE INDEX index_chats_recent ON chats(updated_at_seconds DESC, updated_at_nanos DESC, id DESC)")
                db.execSQL("CREATE INDEX index_chats_title ON chats(title)")
                db.execSQL("CREATE INDEX index_notes_reminder_due ON notes(reminder_state, reminder_at_seconds, reminder_at_nanos, id)")
            }
        }

        fun create(
            context: Context,
            databaseName: String = DEFAULT_DATABASE_NAME,
        ): MarkDatabase {
            return Room.databaseBuilder(
                context,
                MarkDatabase::class.java,
                databaseName,
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).allowMainThreadQueries().build()
        }

        fun createAtPath(
            context: Context,
            databasePath: Path,
        ): MarkDatabase {
            return Room.databaseBuilder(
                context,
                MarkDatabase::class.java,
                databasePath.toAbsolutePath().toString(),
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4).allowMainThreadQueries().build()
        }
    }
}

class RoomBackedChatRepository(
    private val chatDao: ChatDao,
    private val logger: AppLogger = NoOpAppLogger,
) : ChatRepository {
    override fun get(chatId: String): Chat? {
        val chat = chatDao.findById(chatId)?.let { deserialize<Chat>(it.payload) }
        logger.debug("repository.chat.load.completed", mapOf("chat_id" to chatId, "found" to (chat != null).toString()))
        return chat
    }

    override fun listPage(limit: Int, after: ChatCursor?): ChatPage {
        require(limit in 1..100) { "Chat page size must be between 1 and 100." }
        val rows = if (after == null) chatDao.recent(limit + 1)
        else chatDao.older(after.updatedAt.epochSecond, after.updatedAt.nano, after.id, limit + 1)
        val items = rows.take(limit).map { ChatSummary(it.id, it.title, domain.ChatOrigin.valueOf(it.origin), Instant.ofEpochSecond(it.updatedAtSeconds, it.updatedAtNanos.toLong())) }
        logger.debug("repository.chat.page.completed", mapOf("chat_count" to items.size.toString(), "has_more" to (rows.size > limit).toString()))
        return ChatPage(items, if (rows.size > limit) items.last().let { ChatCursor(it.updatedAt, it.id) } else null)
    }

    override fun titlesStartingWith(prefix: String): List<String> {
        val pattern = prefix.replace("[", "[[]").replace("*", "[*]").replace("?", "[?]") + "*"
        return chatDao.titlesStartingWith(pattern)
    }
    override fun list(): List<Chat> {
        val chats = chatDao.list().map { deserialize<Chat>(it.payload) }
        logger.debug("repository.chat.list.completed", mapOf("chat_count" to chats.size.toString()))
        return chats
    }

    override fun save(chat: Chat) {
        chatDao.save(
            StoredChat(
                id = chat.id,
                createdAtEpochSeconds = chat.createdAt.epochSecond,
                payload = serialize(chat),
                title = chat.title,
                origin = chat.origin.name,
                updatedAtSeconds = chat.updatedAt.epochSecond,
                updatedAtNanos = chat.updatedAt.nano,
            ),
        )
        logger.info("repository.chat.save.completed", mapOf("chat_id" to chat.id))
    }


}

class RoomBackedNoteRepository(
    private val noteDao: NoteDao,
    private val logger: AppLogger = NoOpAppLogger,
) : NoteRepository {
    override fun get(noteId: String): Note? {
        val note = noteDao.findById(noteId)?.let { deserialize<Note>(it.payload) }
        logger.debug("repository.note.load.completed", mapOf("note_id" to noteId, "found" to (note != null).toString()))
        return note
    }

    override fun dueReminders(now: Instant, limit: Int, after: ReminderCursor?): List<Note> {
        require(limit in 1..100) { "Reminder batch size must be between 1 and 100." }
        val rows = if (after == null) noteDao.due(now.epochSecond, now.nano, limit)
        else noteDao.dueAfter(now.epochSecond, now.nano, after.reminderTime.epochSecond, after.reminderTime.nano, after.id, limit)
        logger.debug("repository.note.due.completed", mapOf("note_count" to rows.size.toString()))
        return rows.map { deserialize<Note>(it.payload) }
    }
    override fun list(): List<Note> {
        val notes = noteDao.list().map { deserialize<Note>(it.payload) }
        logger.debug("repository.note.list.completed", mapOf("note_count" to notes.size.toString()))
        return notes
    }

    override fun save(note: Note) {
        noteDao.save(
            StoredNote(
                id = note.id,
                createdAtEpochSeconds = note.createdAt.epochSecond,
                payload = serialize(note),
                reminderState = note.reminderState.name,
                reminderAtSeconds = note.reminderTime?.epochSecond,
                reminderAtNanos = note.reminderTime?.nano,
            ),
        )
        logger.info("repository.note.save.completed", mapOf("note_id" to note.id))
    }

    override fun delete(noteId: String) {
        noteDao.delete(noteId)
        logger.info("repository.note.delete.completed", mapOf("note_id" to noteId))
    }
}

class RoomBackedSettingsRepository(
    private val settingsDao: SettingsDao,
    private val logger: AppLogger = NoOpAppLogger,
) : SettingsRepository {
    override fun load(): AppSettings {
        val settings = settingsDao.load()?.let { deserialize<AppSettings>(it.payload) } ?: AppSettings.defaults()
        logger.debug("repository.settings.load.completed", mapOf("provider" to settings.llmConfiguration.provider))
        return settings
    }

    override fun save(settings: AppSettings) {
        settingsDao.save(
            StoredSettings(
                payload = serialize(settings),
            ),
        )
        logger.info("repository.settings.save.completed", mapOf("provider" to settings.llmConfiguration.provider))
    }
}

class RoomReminderDeliveryRepository(private val database: MarkDatabase) : application.ReminderDeliveryRepository {
    override fun completeDelivery(noteId: String, reminderTime: java.time.Instant, chat: Chat, completedAt: java.time.Instant): Boolean {
        require(chat.origin == domain.ChatOrigin.REMINDER && chat.triggerNoteId == noteId)
        return database.runInTransaction(java.util.concurrent.Callable {
            val stored = database.noteDao().findById(noteId) ?: return@Callable false
            val note = deserialize<Note>(stored.payload)
            if (note.reminderState != domain.ReminderState.ACTIVE || note.reminderTime != reminderTime || reminderTime > completedAt) return@Callable false
            note.markReminderDone(completedAt)
            if (database.deliveryDao().exists(noteId, reminderTime.toString())) {
                RoomBackedNoteRepository(database.noteDao()).save(note)
                return@Callable false
            }
            RoomBackedChatRepository(database.chatDao()).save(chat)
            RoomBackedNoteRepository(database.noteDao()).save(note)
            database.chatDao().enqueueNotification(PendingReminderNotification(chat.id))
            database.deliveryDao().save(CompletedReminderDelivery(noteId, reminderTime.toString(), chat.id))
            true
        })
    }
}

class RoomNotificationQueue(private val chatDao: ChatDao) : application.NotificationQueue {
    override fun pending(): List<application.AppNotification> = chatDao.pendingNotifications().map { stored ->
        val chat = deserialize<Chat>(stored.payload)
        val message = chat.messages.first { it.role == domain.SpeakerRole.ASSISTANT }
        application.AppNotification(chat.id, chat.title, message.text, chat.id)
    }

    override fun acknowledge(notificationId: String) = chatDao.notificationPosted(notificationId)
}

private fun serialize(value: Any): ByteArray {
    val output = ByteArrayOutputStream()
    ObjectOutputStream(output).use { stream ->
        stream.writeObject(value)
    }
    return output.toByteArray()
}

private inline fun <reified T> deserialize(bytes: ByteArray): T {
    ObjectInputStream(ByteArrayInputStream(bytes)).use { stream ->
        return stream.readObject() as T
    }
}

private const val SINGLE_SETTINGS_ID = "app-settings"
private const val DEFAULT_DATABASE_NAME = "mark.db"
