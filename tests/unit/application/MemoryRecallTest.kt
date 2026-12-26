package tests.unit.application

import application.*
import domain.*
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class MemoryRecallTest {
    private val now = Instant.parse("2026-12-26T12:00:00Z")
    private val storedNotes = linkedMapOf<String, Note>()
    private val notes = object : tests.support.ListBackedNoteRepository() {
        override fun list() = storedNotes.values.toList()
        override fun save(note: Note) { storedNotes[note.id] = note }
        override fun delete(noteId: String) { storedNotes.remove(noteId) }
    }
    private var nextId = 0
    private val ids = object : IdGenerator { override fun newId() = "generated-${++nextId}" }
    private val clock = object : Clock { override fun now() = now }
    private val tools = AssistantToolBus(notes, clock, ids)

    @Test
    fun broadRecallCombinesTagsKeywordsAndUntaggedNotesWithRanking() {
        add("diet", "Не употребляю молочные продукты", listOf(" Питание ", "Здоровье"))
        add("legacy", "Предпочитает овсянку на завтрак")
        add("other", "Учится играть на гитаре", listOf("музыка"))

        val result = recall("query" to "что приготовить на завтрак", "tags" to "питание", "keywords" to "овсянку")

        assertTrue(result.summary.contains("total=2"))
        assertTrue(result.summary.indexOf("id=diet") < result.summary.indexOf("id=legacy"))
        assertFalse(result.summary.contains("id=other"))
        assertFalse(result.visibleToUser)
    }

    @Test
    fun explicitTagFiltersCanBeWidenedWithoutLosingUntaggedMemory() {
        add("both", "Avoid milk", listOf("food", "health"))
        add("one", "Likes rice", listOf("food"))
        add("none", "Milk causes discomfort")

        assertTrue(recall("tags" to "food,health", "tagMode" to "all").summary.contains("total=1"))
        assertTrue(recall("tags" to "food,health", "tagMode" to "any").summary.contains("total=2"))
        assertTrue(recall("tags" to "unknown", "tagMode" to "any").summary.contains("total=0"))
        assertTrue(recall("tags" to "unknown", "query" to "milk").summary.contains("id=none"))
    }

    @Test
    fun recallPagesHaveStableOrderingCountsAndExplicitContinuation() {
        add("c", "Likes rice", listOf("food"))
        add("a", "Likes oats", listOf("food"))
        add("b", "Likes apples", listOf("food"))

        val first = recall("tags" to "food", "limit" to "2")
        assertTrue(first.summary.contains("total=3, returned=2, nextOffset=2, completeForQuery=false"))
        assertTrue(first.summary.indexOf("id=a") < first.summary.indexOf("id=b"))
        assertFalse(first.summary.contains("id=c"))
        val last = recall("tags" to "food", "limit" to "2", "offset" to "2")
        assertTrue(last.summary.contains("returned=1, nextOffset=null, completeForQuery=true"))
        assertTrue(last.summary.contains("id=c"))
        assertTrue(recall("tags" to "food", "offset" to "100").summary.contains("returned=0"))
    }

    @Test
    fun invalidSearchArgumentsAreFailuresRatherThanUnfilteredSearch() {
        add("private", "Private fact", listOf("personal"))
        val invalid = listOf(
            emptyMap(), mapOf("query" to "  "), mapOf("query" to "x", "limit" to "0"),
            mapOf("query" to "x", "limit" to "51"), mapOf("query" to "x", "limit" to "ten"),
            mapOf("query" to "x", "offset" to "-1"), mapOf("query" to "x", "tagMode" to "bad"),
            mapOf("query" to "x", "tagMode" to "all"),
        )
        invalid.forEach { args -> assertTrue("$args", tools.execute(ToolCallRequest("recall_notes", args)) is ToolExecutionFailed) }
        assertEquals("Private fact", notes.list().single().text)
    }

    @Test
    fun catalogUsesAllCurrentNotesAndRefreshesAfterCreateUpdateAndDelete() {
        add("manual", "Reference", listOf(" Work ", "work", "  Long   TERM ", ""))
        assertEquals(listOf("long term", "work"), tools.currentNoteTags())
        completed("create_note", "text" to "Prefers tea", "tags" to "FOOD, food, long   term")
        assertEquals(listOf("food", "long term", "work"), tools.currentNoteTags())
        completed("update_note", "noteId" to "manual", "text" to "Reference", "tags" to "books")
        assertEquals(listOf("books", "food", "long term"), tools.currentNoteTags())
        notes.delete("manual")
        assertEquals(listOf("food", "long term"), tools.currentNoteTags())
        val tags = completed("list_note_tags")
        assertTrue(tags.summary.contains("long term"))
        assertFalse(tags.visibleToUser)
    }

    @Test
    fun severalRecallAttemptsFindDifferentWordingAndUpdateTheSameFactWithoutConfirmation() {
        add("home", "Живёт в Казани; предпочитает тихий район", listOf("жильё", "предпочтения"), now.plusSeconds(300))
        add("other", "Любит путешествовать", listOf("поездки"))
        val service = service { request ->
            when (request.toolResults.size) {
                0 -> {
                    assertEquals(listOf("жильё", "поездки", "предпочтения"), request.currentNoteTags)
                    call("recall_notes", "query" to "home residence")
                }
                1 -> {
                    assertTrue(request.toolResults.last().summary.contains("total=0"))
                    call("recall_notes", "query" to "место проживания", "tags" to "жильё")
                }
                2 -> {
                    assertTrue(request.toolResults.last().summary.contains("Живёт в Казани"))
                    call("update_note", "noteId" to "home", "text" to "Живёт в Мадриде; предпочитает тихий район",
                        "expectedUpdatedAt" to now.minusSeconds(60).toString())
                }
                else -> {
                    assertTrue(request.toolResults.last().summary.contains("updated note home"))
                    AssistantReply("Запомнил: теперь живёшь в Мадриде.")
                }
            }
        }
        val turn = service.sendMessage(service.createChat().id, "Я переехал в Мадрид, обнови мой город")
        assertEquals(MessageKind.PLAIN_TEXT, turn.assistantMessage.kind)
        assertNull(turn.chat.pendingInteraction)
        assertEquals(2, notes.list().size)
        val updated = storedNotes.getValue("home")
        assertEquals("Живёт в Мадриде; предпочитает тихий район", updated.text)
        assertEquals(listOf("жильё", "предпочтения"), updated.tags)
        assertEquals(now.plusSeconds(300), updated.reminderTime)
        assertEquals("Любит путешествовать", storedNotes.getValue("other").text)
    }

    @Test
    fun saveFactAfterRecallNormalizesTagsAndRefreshesCatalogWithinTheTurn() {
        val service = service { request ->
            when (request.toolResults.size) {
                0 -> call("recall_notes", "query" to "питание молочные")
                1 -> call("create_note", "text" to "Не употребляет молочные продукты", "tags" to " ПИТАНИЕ, питание, ограничения ")
                else -> {
                    assertEquals(listOf("ограничения", "питание"), request.currentNoteTags)
                    AssistantReply("Учту это при подборе еды.")
                }
            }
        }
        val turn = service.sendMessage(service.createChat().id, "Я не употребляю молочные продукты")
        assertEquals("Не употребляет молочные продукты", notes.list().single().text)
        assertEquals(listOf("питание", "ограничения"), notes.list().single().tags)
        assertEquals(NoteSource.ASSISTANT, notes.list().single().source)
        assertEquals(MessageKind.PLAIN_TEXT, turn.assistantMessage.kind)
    }

    @Test
    fun exactDuplicateDoesNotCreateAnotherNoteOrOverwriteItsMetadata() {
        add("original", "Предпочитает чай", listOf("напитки"))
        val result = completed("create_note", "text" to "  ПРЕДПОЧИТАЕТ   чай ", "tags" to "другое")
        assertEquals(1, notes.list().size)
        assertEquals(listOf("напитки"), notes.list().single().tags)
        assertTrue(result.summary.contains("No duplicate created"))
    }

    @Test
    fun updateByIdPreservesTagsWhenOmittedAndCanExplicitlyReplaceOrClearThem() {
        add("fact", "Lives in Madrid", listOf("home", "personal"))
        completed("update_note", "noteId" to "fact", "text" to "Lives in Barcelona")
        assertEquals(listOf("home", "personal"), storedNotes.getValue("fact").tags)
        completed("update_note", "noteId" to "fact", "text" to "Lives in Barcelona", "tags" to " Housing , housing")
        assertEquals(listOf("housing"), storedNotes.getValue("fact").tags)
        completed("update_note", "noteId" to "fact", "text" to "Lives in Barcelona", "tags" to "")
        assertTrue(storedNotes.getValue("fact").tags.isEmpty())
    }

    @Test
    fun missingConflictingOrStaleTargetNeverChangesAnotherNote() {
        add("fact", "Lives in Madrid", listOf("home"))
        listOf(
            mapOf("noteId" to "missing", "text" to "Wrong"),
            mapOf("noteId" to "fact", "query" to "Madrid", "text" to "Wrong"),
            mapOf("query" to "", "text" to "Wrong"),
            mapOf("text" to "Wrong"),
            mapOf("noteId" to "fact", "text" to "Wrong", "expectedUpdatedAt" to Instant.EPOCH.toString()),
            mapOf("noteId" to "fact", "text" to " "),
        ).forEach { assertTrue(tools.execute(ToolCallRequest("update_note", it)) is ToolExecutionFailed) }
        assertEquals("Lives in Madrid", notes.list().single().text)
        assertEquals(listOf("home"), notes.list().single().tags)
    }

    @Test
    fun invalidMutationArgumentsAreReportedWithoutSavingAnything() {
        listOf(
            call("create_note", "text" to " "),
            call("create_note", "text" to "Fact", "confirmationRequired" to "maybe"),
            call("create_reminder", "text" to "Fact", "reminderTime" to "tomorrow"),
            call("update_note", "noteId" to "missing", "text" to "Fact", "expectedUpdatedAt" to "yesterday"),
            call("delete_note", "query" to "missing"),
            call("unsupported"),
        ).forEach { assertTrue(it.toolName, tools.execute(it) is ToolExecutionFailed) }
        assertTrue(notes.list().isEmpty())
    }

    @Test
    fun pendingUpdateCannotOverwriteChangesMadeWhileWaitingForConfirmation() {
        add("fact", "Lives in Madrid", listOf("home"))
        val service = service { call("update_note", "noteId" to "fact", "text" to "Lives in Rome", "confirmationRequired" to "true") }
        val chatId = service.createChat().id
        service.sendMessage(chatId, "Maybe change my city to Rome")
        // Even a same-timestamp edit must invalidate the captured contents.
        storedNotes.getValue("fact").edit("Lives in Paris", listOf("home", "new"), null, now.minusSeconds(60))
        val turn = service.sendMessage(chatId, "yes")
        assertTrue(turn.assistantMessage.text.contains("No pending action was executed"))
        assertNull(turn.chat.pendingInteraction)
        assertEquals("Lives in Paris", notes.list().single().text)
        assertEquals(listOf("home", "new"), notes.list().single().tags)
    }

    @Test
    fun pendingDeleteOfARemovedNoteDoesNotDeleteAnythingElseOrCrash() {
        add("fact", "Lives in Madrid", listOf("home"))
        add("other", "Likes tea")
        val service = service { call("delete_note", "noteId" to "fact") }
        val chatId = service.createChat().id
        service.sendMessage(chatId, "Forget where I live")
        notes.delete("fact")
        val turn = service.sendMessage(chatId, "yes")
        assertTrue(turn.assistantMessage.text.contains("No pending action was executed"))
        assertNull(turn.chat.pendingInteraction)
        assertEquals("other", notes.list().single().id)
    }

    @Test
    fun staleChoiceCannotOverwriteTheSelectedNote() {
        add("a", "Prefers tea")
        add("b", "Prefers coffee")
        val service = service { call("update_note", "query" to "Prefers", "text" to "Prefers water") }
        val chatId = service.createChat().id
        assertEquals(MessageKind.CHOICE_REQUEST, service.sendMessage(chatId, "Change one preference").assistantMessage.kind)
        storedNotes.getValue("a").edit("Prefers juice", emptyList(), null, now)
        val turn = service.sendMessage(chatId, "1")
        assertTrue(turn.assistantMessage.text.contains("No pending action was executed"))
        assertEquals("Prefers juice", storedNotes.getValue("a").text)
        assertEquals("Prefers coffee", storedNotes.getValue("b").text)
    }

    @Test
    fun ambiguousLegacyUpdateAsksInsteadOfPickingTopRecallCandidate() {
        add("a", "Prefers tea", listOf("food"))
        add("b", "Prefers coffee", listOf("food"))
        val result = tools.execute(call("update_note", "query" to "Prefers", "text" to "Prefers water"))
        assertTrue(result is ToolExecutionChoiceRequired)
        assertEquals(listOf("Prefers tea", "Prefers coffee"), notes.list().map { it.text })
    }

    @Test
    fun irreversibleDeleteStillRequiresConfirmationAndRefusalKeepsTheNote() {
        add("fact", "Lives in Madrid", listOf("home"))
        val service = service { call("delete_note", "noteId" to "fact") }
        val chatId = service.createChat().id
        val pending = service.sendMessage(chatId, "Forget where I live")
        assertEquals(MessageKind.CONFIRMATION, pending.assistantMessage.kind)
        assertEquals(1, notes.list().size)
        val refused = service.sendMessage(chatId, "no")
        assertNull(refused.chat.pendingInteraction)
        assertEquals(1, notes.list().size)
        service.sendMessage(chatId, "Forget where I live")
        service.sendMessage(chatId, "yes")
        assertTrue(notes.list().isEmpty())
    }

    @Test
    fun errorIsReturnedToAssistantSoItCanCorrectTheCallWithoutClaimingSuccess() {
        add("fact", "Lives in Madrid", listOf("home"))
        val service = service { request ->
            when (request.toolResults.size) {
                0 -> call("update_note", "noteId" to "missing", "text" to "Wrong")
                1 -> {
                    assertTrue(request.executedToolCalls.last().result.summary.contains("Tool failed"))
                    call("recall_notes", "tags" to "home")
                }
                else -> AssistantReply("Не изменил данные: нужно уточнить цель.")
            }
        }
        val turn = service.sendMessage(service.createChat().id, "Обнови факт")
        assertEquals("Lives in Madrid", notes.list().single().text)
        assertEquals(2, turn.chat.messages.size)
    }

    @Test
    fun exhaustedSearchBudgetReservesFinalAnswerWithToolsDisabled() {
        var calls = 0
        val service = service { request ->
            calls++
            if (request.remainingToolCalls == 0) {
                assertTrue(request.availableTools.isEmpty())
                assertEquals(8, request.executedToolCalls.size)
                AssistantReply("Не удалось закончить поиск, поэтому не могу уверенно учесть всю память.")
            } else call("recall_notes", "query" to "variant-$calls")
        }
        val turn = service.sendMessage(service.createChat().id, "Что ты знаешь обо мне?")
        assertEquals(9, calls)
        assertEquals(MessageKind.PLAIN_TEXT, turn.assistantMessage.kind)
        assertEquals(2, turn.chat.messages.size)
    }

    @Test
    fun assistantIgnoringFinalAnswerBoundaryCannotExecuteNinthTool() {
        var calls = 0
        val service = service { calls++; call("create_note", "text" to "Fact $calls") }
        val turn = service.sendMessage(service.createChat().id, "Save facts")
        assertEquals(9, calls)
        assertEquals(8, notes.list().size)
        assertEquals(MessageKind.SYSTEM_EVENT, turn.assistantMessage.kind)
        assertTrue(turn.assistantMessage.text.contains("incomplete"))
    }

    @Test
    fun repeatedSuccessfulMutationIsNotExecutedOrShownTwice() {
        var calls = 0
        val service = service { request ->
            calls++
            if (calls <= 2) call("create_note", "text" to "Prefers tea", "tags" to "food")
            else {
                assertTrue(request.toolResults.last().summary.contains("Already executed"))
                AssistantReply("Запомнил.")
            }
        }
        val turn = service.sendMessage(service.createChat().id, "I prefer tea")
        assertEquals(1, notes.list().size)
        assertEquals(1, turn.chat.messages.count { it.kind == MessageKind.SYSTEM_EVENT })
    }

    @Test
    fun unrelatedMemoryIsNotInjectedIntoAnIndependentAnswerOrModified() {
        add("fact", "Lives in Madrid", listOf("home"))
        val service = service { request ->
            assertTrue(request.toolResults.isEmpty())
            assertEquals(listOf("home"), request.currentNoteTags)
            AssistantReply("2 + 2 = 4.")
        }
        val turn = service.sendMessage(service.createChat().id, "Сколько будет 2 + 2?")
        assertEquals(2, turn.chat.messages.size)
        assertEquals("2 + 2 = 4.", turn.assistantMessage.text)
        assertEquals("Lives in Madrid", notes.list().single().text)
    }

    private fun add(id: String, text: String, tags: List<String> = emptyList(), reminder: Instant? = null) {
        notes.save(Note.createUserNote(id, text, tags, reminder, now.minusSeconds(60)))
    }

    private fun call(name: String, vararg args: Pair<String, String>) = ToolCallRequest(name, mapOf(*args))

    private fun completed(name: String, vararg args: Pair<String, String>): ToolResult {
        val outcome = tools.execute(call(name, *args))
        assertTrue(outcome.toString(), outcome is ToolExecutionCompleted)
        return (outcome as ToolExecutionCompleted).result
    }

    private fun recall(vararg args: Pair<String, String>) = completed("recall_notes", *args)

    private fun service(respond: (LlmRequest) -> LlmOutcome): AssistantChatService {
        val chats = linkedMapOf<String, Chat>()
        val chatRepo = object : tests.support.ListBackedChatRepository() {
            override fun list() = chats.values.toList()
            override fun save(chat: Chat) { chats[chat.id] = chat }
        }
        val settings = object : SettingsRepository {
            override fun load() = AppSettings.create(LlmConfiguration.create("preview", "", ""), AppTheme.SYSTEM, AppLocale.ENGLISH)
            override fun save(settings: AppSettings) = Unit
        }
        return AssistantChatService(chatRepo, settings, object : LlmGateway {
            override fun respond(request: LlmRequest) = respond(request)
        }, tools, clock, ids, object : ChatTitleGenerator {
            override fun generateTitle(text: String, configuration: LlmConfiguration, now: Instant) = "Memory"
        })
    }
}
