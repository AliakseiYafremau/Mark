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
}

@Dao
interface NoteDao {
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
    entities = [StoredChat::class, StoredNote::class, StoredSettings::class],
    version = 1,
    exportSchema = false,
)
abstract class MarkDatabase : RoomDatabase() {
    abstract fun chatDao(): ChatDao
    abstract fun noteDao(): NoteDao
    abstract fun settingsDao(): SettingsDao

    companion object {
        fun create(
            context: Context,
            databaseName: String = DEFAULT_DATABASE_NAME,
        ): MarkDatabase {
            return Room.databaseBuilder(
                context,
                MarkDatabase::class.java,
                databaseName,
            ).allowMainThreadQueries().build()
        }

        fun createAtPath(
            context: Context,
            databasePath: Path,
        ): MarkDatabase {
            return Room.databaseBuilder(
                context,
                MarkDatabase::class.java,
                databasePath.toAbsolutePath().toString(),
            ).allowMainThreadQueries().build()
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
