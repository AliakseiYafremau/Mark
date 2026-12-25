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
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import application.AppLogger
import application.ChatRepository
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

@Entity(tableName = "chats")
data class StoredChat(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "created_at_epoch_seconds") val createdAtEpochSeconds: Long,
    @ColumnInfo(name = "payload") val payload: ByteArray,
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

@Entity(tableName = "notes")
data class StoredNote(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "created_at_epoch_seconds") val createdAtEpochSeconds: Long,
    @ColumnInfo(name = "payload") val payload: ByteArray,
)

@Entity(tableName = "settings")
data class StoredSettings(
    @PrimaryKey val id: String = SINGLE_SETTINGS_ID,
    @ColumnInfo(name = "payload") val payload: ByteArray,
)

@Dao
interface ChatDao {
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


}

@Dao
interface NoteDao {
    @Query("SELECT * FROM notes WHERE id = :noteId")
    fun findById(noteId: String): StoredNote?

    @Query("SELECT * FROM notes ORDER BY created_at_epoch_seconds ASC")
    fun list(): List<StoredNote>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun save(note: StoredNote)

    @Query("DELETE FROM notes WHERE id = :noteId")
    fun delete(noteId: String)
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
    version = 3,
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

        fun create(
            context: Context,
            databaseName: String = DEFAULT_DATABASE_NAME,
        ): MarkDatabase {
            return Room.databaseBuilder(
                context,
                MarkDatabase::class.java,
                databaseName,
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).allowMainThreadQueries().build()
        }

        fun createAtPath(
            context: Context,
            databasePath: Path,
        ): MarkDatabase {
            return Room.databaseBuilder(
                context,
                MarkDatabase::class.java,
                databasePath.toAbsolutePath().toString(),
            ).addMigrations(MIGRATION_1_2, MIGRATION_2_3).allowMainThreadQueries().build()
        }
    }
}

class RoomBackedChatRepository(
    private val chatDao: ChatDao,
    private val logger: AppLogger = NoOpAppLogger,
) : ChatRepository {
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
            ),
        )
        logger.info("repository.chat.save.completed", mapOf("chat_id" to chat.id))
    }


}

class RoomBackedNoteRepository(
    private val noteDao: NoteDao,
    private val logger: AppLogger = NoOpAppLogger,
) : NoteRepository {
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
