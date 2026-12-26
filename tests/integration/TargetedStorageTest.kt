package tests.integration

import adapters.*
import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import application.*
import domain.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.ObjectOutputStream
import java.time.Instant

@RunWith(RobolectricTestRunner::class)
class TargetedStorageTest {
    private lateinit var context: Context
    private lateinit var database: MarkDatabase
    private lateinit var chats: RoomBackedChatRepository
    private lateinit var notes: RoomBackedNoteRepository
    private val now = Instant.parse("2026-12-26T10:00:00.123456789Z")
    private val name = "targeted-storage.db"

    @Before fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(name)
        database = MarkDatabase.create(context, name)
        chats = RoomBackedChatRepository(database.chatDao())
        notes = RoomBackedNoteRepository(database.noteDao())
    }

    @After fun tearDown() { database.close(); context.deleteDatabase(name) }

    @Test fun getLoadsOnlyTheRequestedAggregateAndMissingIdsReturnNull() {
        chats.save(chat("good"))
        chats.save(chat("bad"))
        notes.save(note("good", now))
        notes.save(note("bad", now.plusSeconds(60)))
        corruptPayload("chats", "bad")
        corruptPayload("notes", "bad")

        assertEquals("good", chats.get("good")!!.id)
        assertEquals("good", notes.get("good")!!.id)
        assertNull(chats.get("missing"))
        assertNull(notes.get("missing"))
        // All-row deserialization would fail on the unrelated payloads above.
        assertEquals(listOf("good"), notes.dueReminders(now, 10).map { it.id })
        assertThrows(Exception::class.java) { chats.get("bad") }
        assertThrows(Exception::class.java) { notes.get("bad") }
    }

    @Test fun summariesAreOrderedAndPagedWithoutReadingPayloads() {
        chats.save(chat("old", now.minusSeconds(1)))
        chats.save(chat("a"))
        chats.save(chat("b"))
        chats.save(chat("new", now.plusNanos(1), true))
        listOf("old", "a", "b", "new").forEach { corruptPayload("chats", it) }

        val first = chats.listPage(2)
        assertEquals(listOf("new", "b"), first.items.map { it.id })
        assertEquals(ChatOrigin.REMINDER, first.items.first().origin)
        assertEquals("Title new", first.items.first().title)
        assertEquals(now.plusNanos(1), first.items.first().updatedAt)
        val second = chats.listPage(2, first.nextCursor)
        assertEquals(listOf("a", "old"), second.items.map { it.id })
        assertNull(second.nextCursor)
        assertTrue(chats.listPage(2, ChatCursor(now.minusSeconds(100), "past")).items.isEmpty())
        assertEquals(listOf("Title new"), chats.titlesStartingWith("Title n"))
    }

    @Test fun savingChatKeepsSummaryFieldsAndOrderingSynchronized() {
        val earlier = chat("earlier", now.minusSeconds(1))
        chats.save(earlier)
        chats.save(chat("latest"))
        earlier.rename("Updated title", now.plusNanos(1))
        earlier.addMessage(Message.userPlainText("message", "History stays in payload", now.plusNanos(2)))
        chats.save(earlier)
        val first = chats.listPage(1)
        assertEquals("earlier", first.items.single().id)
        assertEquals("Updated title", first.items.single().title)
        assertEquals(now.plusNanos(2), first.items.single().updatedAt)
        assertEquals("History stays in payload", chats.get("earlier")!!.messages.single().text)
        assertEquals(listOf("latest"), chats.listPage(1, first.nextCursor).items.map { it.id })
    }

    @Test fun titlePrefixIsLiteralEvenWhenItContainsGlobCharacters() {
        chats.save(chat("literal").apply { rename("A[*?] 🙂", now) })
        chats.save(chat("other").apply { rename("Anything", now) })
        assertEquals(listOf("A[*?] 🙂"), chats.titlesStartingWith("A[*?]"))
        assertTrue(chats.titlesStartingWith("missing").isEmpty())
    }

    @Test fun dueQueryRespectsExactTimeStateOrderingAndBatchBoundaries() {
        notes.save(note("ordinary", null))
        notes.save(note("future", now.plusNanos(1)))
        notes.save(note("done", now).apply { markReminderDone(now) })
        notes.save(note("older", now.minusNanos(1)))
        notes.save(note("a", now))
        notes.save(note("b", now))

        val first = notes.dueReminders(now, 2)
        assertEquals(listOf("older", "a"), first.map { it.id })
        val cursor = ReminderCursor(first.last().reminderTime!!, first.last().id)
        assertEquals(listOf("b"), notes.dueReminders(now, 2, cursor).map { it.id })
        assertTrue(notes.dueReminders(now.minusSeconds(100), 2).isEmpty())
        assertTrue(notes.dueReminders(now, 2, ReminderCursor(now, "z")).isEmpty())
    }

    @Test fun noteEditsCompletionAndReschedulingKeepIndexedColumnsSynchronized() {
        val reminder = note("one", now)
        notes.save(reminder)
        reminder.markReminderDone(now)
        notes.save(reminder)
        assertTrue(notes.dueReminders(now, 10).isEmpty())
        reminder.edit("Moved", listOf("changed"), now.plusNanos(1), now)
        notes.save(reminder)
        assertTrue(notes.dueReminders(now, 10).isEmpty())
        assertEquals(listOf("one"), notes.dueReminders(now.plusNanos(1), 10).map { it.id })
        reminder.edit("No reminder", emptyList(), null, now)
        notes.save(reminder)
        assertTrue(notes.dueReminders(Instant.MAX, 10).isEmpty())
        assertNull(notes.get("one")!!.reminderTime)
    }

    @Test fun pageAndBatchSizesAreValidatedAndEmptyQueriesStayEmpty() {
        assertEquals(ChatPage(emptyList(), null), chats.listPage(10))
        assertTrue(notes.dueReminders(now, 10).isEmpty())
        listOf(-1, 0, 101).forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) { chats.listPage(invalid) }
            assertThrows(IllegalArgumentException::class.java) { notes.dueReminders(now, invalid) }
        }
        repeat(100) { notes.save(note("n-$it", now)) }
        assertEquals(100, notes.dueReminders(now, 100).size)
    }

    @Test fun queryPlansUseTheDeclaredIndicesWithoutTemporarySorting() {
        repeat(5) { notes.save(note("n$it", now)); chats.save(chat("c$it")) }
        fun plan(sql: String, vararg args: Any) = database.openHelper.writableDatabase
            .query("EXPLAIN QUERY PLAN $sql", args).use { rows ->
                buildString { while (rows.moveToNext()) appendLine(rows.getString(3)) }
            }
        listOf(
            plan(NoteDao.DUE_QUERY, now.epochSecond, now.nano, 2) to "index_notes_reminder_due",
            plan(NoteDao.DUE_AFTER_QUERY, now.epochSecond, now.nano, now.minusSeconds(1).epochSecond, now.nano, "n0", 2) to "index_notes_reminder_due",
            plan(ChatDao.RECENT_QUERY, 2) to "index_chats_recent",
            plan(ChatDao.OLDER_QUERY, now.epochSecond, now.nano, "c3", 2) to "index_chats_recent",
            plan(ChatDao.TITLES_QUERY, "Title*") to "index_chats_title",
        ).forEach { (plan, index) ->
            assertTrue(plan, plan.contains(index))
            assertFalse(plan, plan.contains("TEMP B-TREE"))
        }
        assertTrue(plan("SELECT * FROM notes WHERE id = ?", "n0").contains("SEARCH notes USING INDEX"))
        assertTrue(plan("SELECT * FROM chats WHERE id = ?", "c0").contains("SEARCH chats USING INDEX"))
    }

    @Test fun deliveryTraversesMultipleBatchesEvenWhenTheOldestReminderFails() {
        repeat(51) { notes.save(note("r%03d".format(it), now)) }
        notes.save(note("future-corrupt", now.plusSeconds(1)))
        corruptPayload("notes", "future-corrupt")
        val settings = RoomBackedSettingsRepository(database.settingsDao())
        settings.save(AppSettings.create(LlmConfiguration.create("preview", "", ""), AppTheme.SYSTEM, AppLocale.ENGLISH))
        var failFirst = true
        var generated = 0
        val service = ReminderService(
            RoomReminderDeliveryRepository(database), notes, settings,
            object : LlmGateway {
                override fun respond(request: LlmRequest): LlmOutcome {
                    generated++
                    return if (failFirst && request.latestUserMessage.endsWith("Task r000")) LlmError("offline") else AssistantReply("Ready")
                }
            },
            object : Clock { override fun now() = now },
            object : IdGenerator { private var id = 0; override fun newId() = "generated-${++id}" },
            object : ChatTitleGenerator { override fun generateTitle(text: String, configuration: LlmConfiguration, now: Instant) = "Reminder" },
        )
        val first = service.deliverDueReminders()
        assertEquals(50, first.deliveredChatIds.size)
        assertEquals(listOf("r000"), first.skippedReminderIds)
        assertEquals(51, generated)
        assertEquals(ReminderState.ACTIVE, notes.get("r000")!!.reminderState)
        failFirst = false
        assertEquals(1, service.deliverDueReminders().deliveredChatIds.size)
        assertEquals(52, generated)
        assertTrue(service.deliverDueReminders().deliveredChatIds.isEmpty())
    }

    @Test fun applicationLoadsAndCreatesChatsWithoutListingHistories() {
        val storage = object : ChatRepository by chats {
            override fun list(): List<Chat> = error("Full chat list must not be used")
        }
        val service = AssistantChatService(storage, RoomBackedSettingsRepository(database.settingsDao()),
            object : LlmGateway { override fun respond(request: LlmRequest) = AssistantReply("ok") },
            AssistantToolBus(notes, object : Clock { override fun now() = now }, object : IdGenerator { override fun newId() = "note" }),
            object : Clock { override fun now() = now },
            object : IdGenerator { private var id = 0; override fun newId() = "new-${++id}" },
            object : ChatTitleGenerator { override fun generateTitle(text: String, configuration: LlmConfiguration, now: Instant) = "Title" })
        val first = service.listChats().items.single()
        assertEquals(first.id, service.loadChat(first.id).id)
        assertThrows(IllegalArgumentException::class.java) { service.listChats(0) }
        assertThrows(NoSuchElementException::class.java) { service.loadChat("absent") }
        val second = service.createChat()
        assertEquals("2026-12-26 10:00 (2)", second.title)
        assertTrue(service.listChats(after = ChatCursor(Instant.MIN, "end")).items.isEmpty())
        assertEquals(2, chats.listPage(100).items.size)
        val noListNotes = object : NoteRepository by notes { override fun list(): List<Note> = error("No full note scan") }
        notes.save(note("single", null))
        val noteService = NotesService(noListNotes, object : Clock { override fun now() = now }, object : IdGenerator { override fun newId() = "new" })
        assertEquals("single", noteService.loadNote("single").id)
        noteService.updateManualNote("single", "Updated", "tag")
        assertEquals("Updated", notes.get("single")!!.text)
        val bus = AssistantToolBus(noListNotes, object : Clock { override fun now() = now }, object : IdGenerator { override fun newId() = "new" })
        assertTrue(bus.execute(ToolCallRequest("update_note", mapOf("noteId" to "single", "text" to "Updated by Assistant"))) is ToolExecutionCompleted)
        assertEquals("Updated by Assistant", notes.get("single")!!.text)
        noteService.deleteNote("single")
        assertNull(notes.get("single"))
        assertThrows(NoSuchElementException::class.java) { noteService.loadNote("missing") }
    }

    @Test fun migrationsFromEverySupportedVersionBackfillMetadataAndPreserveAllPayloads() {
        (1..3).forEach { version -> verifyMigration(version) }
    }

    @Test fun invalidLegacyPayloadAbortsMigrationWithoutDroppingData() {
        val oldName = "invalid-migration.db"
        context.deleteDatabase(oldName)
        createLegacy(oldName, 3).use { old ->
            old.execSQL("INSERT INTO notes VALUES ('broken', 0, X'010203')")
        }
        val failed = MarkDatabase.create(context, oldName)
        try { assertThrows(Exception::class.java) { failed.openHelper.writableDatabase } } finally { failed.close() }
        SQLiteDatabase.openDatabase(context.getDatabasePath(oldName).path, null, SQLiteDatabase.OPEN_READONLY).use { old ->
            assertEquals(3, old.version)
            old.rawQuery("SELECT payload FROM notes WHERE id='broken'", null).use { row -> row.moveToFirst(); assertArrayEquals(byteArrayOf(1,2,3), row.getBlob(0)) }
            old.rawQuery("PRAGMA table_info(notes)", null).use { columns ->
                val names = mutableListOf<String>()
                while (columns.moveToNext()) names += columns.getString(1)
                assertFalse(names.contains("reminder_state"))
            }
        }
        context.deleteDatabase(oldName)
    }

    private fun verifyMigration(version: Int) {
        val oldName = "targeted-migration-$version.db"
        context.deleteDatabase(oldName)
        val oldChat = chat("old", now, true).apply {
            addMessage(Message.assistantPlainText("message", "Already delivered", now))
            awaitConfirmation(DeleteNoteAction("due"), "Delete?")
        }
        val oldNote = note("due", now)
        val done = note("done", now).apply { markReminderDone(now) }
        val settings = AppSettings.create(LlmConfiguration.create("preview", "", ""), AppTheme.DARK, AppLocale.SPANISH)
        val payloads = listOf("chats" to (oldChat.id to bytes(oldChat)), "notes" to (oldNote.id to bytes(oldNote)),
            "notes" to (done.id to bytes(done)), "settings" to ("app-settings" to bytes(settings)))
        createLegacy(oldName, version).use { old ->
            payloads.forEach { (table, record) ->
                old.insertOrThrow(table, null, ContentValues().apply {
                    put("id", record.first); put("payload", record.second)
                    if (table != "settings") put("created_at_epoch_seconds", now.epochSecond)
                })
            }
            if (version >= 2) old.execSQL("INSERT INTO reminder_notifications VALUES ('old')")
            if (version == 3) old.execSQL("INSERT INTO reminder_deliveries VALUES ('done', '${now}', 'old')")
        }
        val migrated = MarkDatabase.create(context, oldName)
        try {
            val chatRepo = RoomBackedChatRepository(migrated.chatDao())
            val noteRepo = RoomBackedNoteRepository(migrated.noteDao())
            assertEquals(ChatSummary.from(oldChat), chatRepo.listPage(1).items.single())
            assertTrue(chatRepo.get("old")!!.pendingInteraction is PendingConfirmation)
            assertEquals(listOf("due"), noteRepo.dueReminders(now, 10).map { it.id })
            assertEquals(ReminderState.DONE, noteRepo.get("done")!!.reminderState)
            assertEquals(AppLocale.SPANISH, RoomBackedSettingsRepository(migrated.settingsDao()).load().locale)
            assertEquals(if (version >= 2) 1 else 0, RoomNotificationQueue(migrated.chatDao()).pending().size)
            assertEquals(version == 3, migrated.deliveryDao().exists("done", now.toString()))
            assertEquals(4, migrated.openHelper.writableDatabase.version)
            payloads.forEach { (table, record) ->
                migrated.openHelper.writableDatabase.query("SELECT payload FROM $table WHERE id = ?", arrayOf(record.first)).use { row ->
                    row.moveToFirst(); assertArrayEquals(record.second, row.getBlob(0))
                }
            }
        } finally { migrated.close() }
        context.deleteDatabase(oldName)
    }

    private fun createLegacy(name: String, version: Int): SQLiteDatabase = SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).apply {
        execSQL("CREATE TABLE chats (id TEXT NOT NULL PRIMARY KEY, created_at_epoch_seconds INTEGER NOT NULL, payload BLOB NOT NULL)")
        execSQL("CREATE TABLE notes (id TEXT NOT NULL PRIMARY KEY, created_at_epoch_seconds INTEGER NOT NULL, payload BLOB NOT NULL)")
        execSQL("CREATE TABLE settings (id TEXT NOT NULL PRIMARY KEY, payload BLOB NOT NULL)")
        if (version >= 2) execSQL("CREATE TABLE reminder_notifications (chatId TEXT NOT NULL PRIMARY KEY)")
        if (version == 3) execSQL("CREATE TABLE reminder_deliveries (noteId TEXT NOT NULL, reminderTime TEXT NOT NULL, chatId TEXT NOT NULL, PRIMARY KEY(noteId, reminderTime))")
        this.version = version
    }

    private fun corruptPayload(table: String, id: String) = database.openHelper.writableDatabase
        .execSQL("UPDATE $table SET payload = X'010203' WHERE id = ?", arrayOf(id))
    private fun note(id: String, time: Instant?) = Note.createUserNote(id, "Task $id", listOf("tag"), time, now.minusSeconds(60))
    private fun chat(id: String, time: Instant = now, reminder: Boolean = false) =
        if (reminder) Chat.createReminderStartedChat(id, "Title $id", "trigger", time)
        else Chat.createUserStartedChat(id, "Title $id", time)
    private fun bytes(value: Any) = ByteArrayOutputStream().apply { ObjectOutputStream(this).use { it.writeObject(value) } }.toByteArray()
}
