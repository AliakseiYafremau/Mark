package application

import domain.CreateNoteAction
import domain.DeleteNoteAction
import domain.Note
import domain.PendingChoiceOption
import domain.ProposedAction
import domain.UpdateNoteAction
import java.time.Instant

class AssistantToolBus(
    private val noteRepository: NoteRepository,
    private val clock: Clock,
    private val idGenerator: IdGenerator,
    private val logger: AppLogger = NoOpAppLogger,
) {
    fun availableTools(): List<LlmToolSpecification> {
        return listOf(
            LlmToolSpecification(
                name = "search_notes",
                description = "Search notes by free-text query across note text and tags.",
                arguments = listOf(
                    LlmToolArgument("query", "Free-text query to match against notes.", required = true),
                ),
            ),
            LlmToolSpecification(
                name = "create_note",
                description = "Create an assistant note without a reminder.",
                arguments = listOf(
                    LlmToolArgument("text", "The note body.", required = true),
                    LlmToolArgument("tags", "Space or comma separated tags.", required = false),
                    LlmToolArgument("confirmationRequired", "Whether this save needs user confirmation first.", required = false),
                ),
            ),
            LlmToolSpecification(
                name = "update_note",
                description = "Update one existing note matched by query.",
                arguments = listOf(
                    LlmToolArgument("query", "Free-text query to find the target note.", required = true),
                    LlmToolArgument("text", "The replacement note body.", required = true),
                    LlmToolArgument("tags", "Space or comma separated tags.", required = false),
                    LlmToolArgument("reminderTime", "Optional reminder timestamp in ISO-8601 format.", required = false),
                    LlmToolArgument("confirmationRequired", "Whether this update needs user confirmation first.", required = false),
                ),
            ),
            LlmToolSpecification(
                name = "delete_note",
                description = "Delete one existing note matched by query after confirmation.",
                arguments = listOf(
                    LlmToolArgument("query", "Free-text query to find the target note.", required = true),
                ),
            ),
            LlmToolSpecification(
                name = "create_reminder",
                description = "Create an assistant note with a reminder time in ISO-8601 format.",
                arguments = listOf(
                    LlmToolArgument("text", "The reminder note body.", required = true),
                    LlmToolArgument("tags", "Space or comma separated tags.", required = false),
                    LlmToolArgument("reminderTime", "Reminder timestamp in ISO-8601 format.", required = true),
                ),
            ),
            LlmToolSpecification(
                name = "close_reminder",
                description = "Close an existing reminder note by note id.",
                arguments = listOf(
                    LlmToolArgument("noteId", "The id of the reminder note to close.", required = true),
                ),
            ),
        )
    }

    fun execute(call: ToolCallRequest): ToolExecutionOutcome {
        logger.info(
            event = "tool.execute.requested",
            metadata = mapOf(
                "tool_name" to call.toolName,
                "argument_count" to call.arguments.size.toString(),
                "tool_call_id_present" to (call.toolCallId != null).toString(),
            ),
        )
        return when (call.toolName) {
            "search_notes" -> searchNotes(requiredArgument(call.arguments, "query"))
            "create_note" -> createNote(
                text = requiredArgument(call.arguments, "text"),
                tags = parseTags(call.arguments["tags"]),
                confirmationRequired = parseBoolean(call.arguments["confirmationRequired"]),
            )
            "update_note" -> updateNote(
                query = requiredArgument(call.arguments, "query"),
                text = requiredArgument(call.arguments, "text"),
                tags = parseTags(call.arguments["tags"]),
                reminderTime = parseInstant(call.arguments["reminderTime"]),
                confirmationRequired = parseBoolean(call.arguments["confirmationRequired"]),
            )
            "delete_note" -> deleteNote(requiredArgument(call.arguments, "query"))
            "create_reminder" -> createReminder(
                text = requiredArgument(call.arguments, "text"),
                tags = parseTags(call.arguments["tags"]),
                reminderTime = Instant.parse(requiredArgument(call.arguments, "reminderTime")),
            )
            "close_reminder" -> closeReminder(requiredArgument(call.arguments, "noteId"))
            else -> throw IllegalArgumentException("Unsupported assistant tool: ${call.toolName}")
        }
    }

    fun execute(action: ProposedAction): ToolResult {
        logger.info(
            event = "tool.action.executed",
            metadata = mapOf("action_type" to action::class.simpleName.orEmpty()),
        )
        return when (action) {
            is CreateNoteAction -> saveCreatedNote(action.text, action.tags, action.reminderTime)
            is UpdateNoteAction -> saveUpdatedNote(action.noteId, action.text, action.tags, action.reminderTime)
            is DeleteNoteAction -> {
                loadNote(action.noteId)
                noteRepository.delete(action.noteId)
                ToolResult(
                    toolName = "delete_note",
                    summary = "delete_note removed note ${action.noteId}.",
                )
            }
        }
    }

    private fun searchNotes(query: String): ToolExecutionOutcome {
        val normalizedQuery = query.trim().lowercase()
        require(normalizedQuery.isNotBlank()) { "Tool argument query must not be blank." }

        val matches = findMatchingNotes(normalizedQuery)

        val summary = if (matches.isEmpty()) {
            "search_notes found no notes for \"$query\"."
        } else {
            buildString {
                append("search_notes found ${matches.size} note(s)")
                matches.forEach { note ->
                    appendLine()
                    append(formatSearchResult(note))
                }
            }
        }
        logger.debug(
            event = "tool.search_notes.completed",
            metadata = mapOf("match_count" to matches.size.toString()),
        )
        return ToolExecutionCompleted(
            ToolResult(
                toolName = "search_notes",
                summary = summary,
                visibleToUser = false,
            ),
        )
    }

    private fun createNote(text: String, tags: List<String>, confirmationRequired: Boolean): ToolExecutionOutcome {
        val action = CreateNoteAction(text = text, tags = tags, reminderTime = null)
        if (confirmationRequired) {
            logger.info(
                event = "tool.create_note.confirmation_required",
                metadata = mapOf("tag_count" to tags.size.toString()),
            )
            return ToolExecutionConfirmationRequired(
                action = action,
                prompt = "Save this note?\n$text",
            )
        }
        return ToolExecutionCompleted(saveCreatedNote(text = text, tags = tags, reminderTime = null))
    }

    private fun updateNote(
        query: String,
        text: String,
        tags: List<String>,
        reminderTime: Instant?,
        confirmationRequired: Boolean,
    ): ToolExecutionOutcome {
        val matches = findMatchingNotes(query.trim().lowercase())
        if (matches.isEmpty()) {
            logger.warn(
                event = "tool.update_note.no_match",
                metadata = mapOf("query_present" to query.isNotBlank().toString()),
            )
            return ToolExecutionFailed("update_note found no notes for \"$query\".")
        }

        if (matches.size > 1) {
            logger.info(
                event = "tool.update_note.choice_required",
                metadata = mapOf("match_count" to matches.size.toString()),
            )
            return ToolExecutionChoiceRequired(
                prompt = "Which note should I update?",
                options = matches.map { note ->
                    PendingChoiceOption(
                        id = note.id,
                        label = describeNote(note),
                        action = UpdateNoteAction(
                            noteId = note.id,
                            text = text,
                            tags = tags,
                            reminderTime = reminderTime ?: note.reminderTime,
                        ),
                        confirmationPrompt = if (confirmationRequired) {
                            "Update this note?\n${describeNote(note)}\nNew text: $text"
                        } else {
                            null
                        },
                    )
                },
            )
        }

        val note = matches.single()
        val action = UpdateNoteAction(
            noteId = note.id,
            text = text,
            tags = tags,
            reminderTime = reminderTime ?: note.reminderTime,
        )
        if (confirmationRequired) {
            logger.info(
                event = "tool.update_note.confirmation_required",
                metadata = mapOf("note_id" to note.id),
            )
            return ToolExecutionConfirmationRequired(
                action = action,
                prompt = "Update this note?\n${describeNote(note)}\nNew text: $text",
            )
        }
        return ToolExecutionCompleted(execute(action))
    }

    private fun deleteNote(query: String): ToolExecutionOutcome {
        val matches = findMatchingNotes(query.trim().lowercase())
        if (matches.isEmpty()) {
            logger.warn(
                event = "tool.delete_note.no_match",
                metadata = mapOf("query_present" to query.isNotBlank().toString()),
            )
            return ToolExecutionFailed("delete_note found no notes for \"$query\".")
        }

        if (matches.size > 1) {
            logger.info(
                event = "tool.delete_note.choice_required",
                metadata = mapOf("match_count" to matches.size.toString()),
            )
            return ToolExecutionChoiceRequired(
                prompt = "Which note should I delete?",
                options = matches.map { note ->
                    PendingChoiceOption(
                        id = note.id,
                        label = describeNote(note),
                        action = DeleteNoteAction(note.id),
                        confirmationPrompt = "Delete this note?\n${describeNote(note)}",
                    )
                },
            )
        }

        val note = matches.single()
        logger.info(
            event = "tool.delete_note.confirmation_required",
            metadata = mapOf("note_id" to note.id),
        )
        return ToolExecutionConfirmationRequired(
            action = DeleteNoteAction(note.id),
            prompt = "Delete this note?\n${describeNote(note)}",
        )
    }

    private fun saveCreatedNote(text: String, tags: List<String>, reminderTime: Instant?): ToolResult {
        val note = Note.createAssistantNote(
            id = idGenerator.newId(),
            text = text,
            tags = tags,
            reminderTime = reminderTime,
            now = clock.now(),
        )
        noteRepository.save(note)
        logger.info(
            event = if (reminderTime == null) "tool.create_note.completed" else "tool.create_reminder.completed",
            metadata = mapOf(
                "note_id" to note.id,
                "tag_count" to note.tags.size.toString(),
                "has_reminder" to (reminderTime != null).toString(),
            ),
        )
        return ToolResult(
            toolName = if (reminderTime == null) "create_note" else "create_reminder",
            summary = if (reminderTime == null) {
                "create_note saved note ${note.id}: ${note.text}"
            } else {
                "create_reminder saved reminder ${note.id} for $reminderTime"
            },
        )
    }

    private fun saveUpdatedNote(noteId: String, text: String, tags: List<String>, reminderTime: Instant?): ToolResult {
        val note = loadNote(noteId)
        note.edit(
            text = text,
            tags = tags,
            reminderTime = reminderTime,
            now = clock.now(),
        )
        noteRepository.save(note)
        logger.info(
            event = "tool.update_note.completed",
            metadata = mapOf(
                "note_id" to note.id,
                "tag_count" to note.tags.size.toString(),
                "has_reminder" to (note.reminderTime != null).toString(),
            ),
        )
        return ToolResult(
            toolName = "update_note",
            summary = "update_note updated note ${note.id}: ${note.text}",
        )
    }

    private fun createReminder(text: String, tags: List<String>, reminderTime: Instant): ToolExecutionOutcome {
        return ToolExecutionCompleted(saveCreatedNote(text = text, tags = tags, reminderTime = reminderTime))
    }

    private fun closeReminder(noteId: String): ToolExecutionOutcome {
        val existingNote = loadNote(noteId)
        existingNote.markReminderDone(clock.now())
        noteRepository.save(existingNote)
        logger.info(
            event = "tool.close_reminder.completed",
            metadata = mapOf("note_id" to noteId),
        )
        return ToolExecutionCompleted(
            ToolResult(
                toolName = "close_reminder",
                summary = "close_reminder marked $noteId done.",
            ),
        )
    }

    private fun findMatchingNotes(normalizedQuery: String): List<Note> {
        return noteRepository.list().filter { note ->
            note.text.lowercase().contains(normalizedQuery) ||
                note.tags.any { tag -> tag.lowercase().contains(normalizedQuery) }
        }
    }

    private fun loadNote(noteId: String): Note {
        return noteRepository.list().firstOrNull { it.id == noteId }
            ?: throw NoSuchElementException("Note $noteId was not found.")
    }

    private fun describeNote(note: Note): String {
        val tags = if (note.tags.isEmpty()) "" else " [${note.tags.joinToString(", ")}]"
        return "${note.id}: ${note.text}$tags"
    }

    private fun formatSearchResult(note: Note): String {
        return buildString {
            append("note{id=")
            append(note.id)
            append(", text=")
            append(note.text)
            append(", tags=")
            append(note.tags.joinToString(prefix = "[", postfix = "]"))
            append(", source=")
            append(note.source.name)
            append(", reminderTime=")
            append(note.reminderTime?.toString() ?: "null")
            append(", reminderState=")
            append(note.reminderState.name)
            append(", createdAt=")
            append(note.createdAt)
            append(", updatedAt=")
            append(note.updatedAt)
            append("}")
        }
    }

    private fun parseBoolean(rawValue: String?): Boolean {
        return rawValue?.trim()?.lowercase() == "true"
    }

    private fun parseInstant(rawValue: String?): Instant? {
        val normalizedValue = rawValue?.trim().orEmpty()
        if (normalizedValue.isEmpty()) {
            return null
        }
        return Instant.parse(normalizedValue)
    }

    private fun parseTags(rawTags: String?): List<String> {
        return rawTags
            ?.split(Regex("[,\\s]+"))
            ?.map { it.trim() }
            ?.filter { it.isNotBlank() }
            .orEmpty()
    }

    private fun requiredArgument(arguments: Map<String, String>, key: String): String {
        return arguments[key]?.trim()?.takeIf { it.isNotBlank() }
            ?: throw IllegalArgumentException("Tool argument $key must not be blank.")
    }
}

data class ToolResult(
    val toolName: String,
    val summary: String,
    val visibleToUser: Boolean = true,
)

sealed interface ToolExecutionOutcome

data class ToolExecutionCompleted(val result: ToolResult) : ToolExecutionOutcome

data class ToolExecutionConfirmationRequired(
    val action: ProposedAction,
    val prompt: String,
) : ToolExecutionOutcome

data class ToolExecutionChoiceRequired(
    val prompt: String,
    val options: List<PendingChoiceOption>,
) : ToolExecutionOutcome

data class ToolExecutionFailed(val message: String) : ToolExecutionOutcome
