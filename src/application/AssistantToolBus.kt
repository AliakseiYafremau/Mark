package application

import domain.Note
import java.time.Instant

class AssistantToolBus(
    private val noteRepository: NoteRepository,
    private val clock: Clock,
    private val idGenerator: IdGenerator,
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

    fun execute(call: ToolCallRequest): ToolResult {
        return when (call.toolName) {
            "search_notes" -> searchNotes(requiredArgument(call.arguments, "query"))
            "create_note" -> createNote(
                text = requiredArgument(call.arguments, "text"),
                tags = parseTags(call.arguments["tags"]),
            )
            "create_reminder" -> createReminder(
                text = requiredArgument(call.arguments, "text"),
                tags = parseTags(call.arguments["tags"]),
                reminderTime = Instant.parse(requiredArgument(call.arguments, "reminderTime")),
            )
            "close_reminder" -> closeReminder(requiredArgument(call.arguments, "noteId"))
            else -> throw IllegalArgumentException("Unsupported assistant tool: ${call.toolName}")
        }
    }

    private fun searchNotes(query: String): ToolResult {
        val normalizedQuery = query.trim().lowercase()
        require(normalizedQuery.isNotBlank()) { "Tool argument query must not be blank." }

        val matches = noteRepository.list().filter { note ->
            note.text.lowercase().contains(normalizedQuery) ||
                note.tags.any { tag -> tag.lowercase().contains(normalizedQuery) }
        }

        val summary = if (matches.isEmpty()) {
            "search_notes found no notes for \"$query\"."
        } else {
            matches.joinToString(
                prefix = "search_notes found ${matches.size} note(s): ",
                separator = "; ",
            ) { note ->
                "${note.id}=${note.text}"
            }
        }
        return ToolResult(toolName = "search_notes", summary = summary)
    }

    private fun createNote(text: String, tags: List<String>): ToolResult {
        val note = Note.createAssistantNote(
            id = idGenerator.newId(),
            text = text,
            tags = tags,
            reminderTime = null,
            now = clock.now(),
        )
        noteRepository.save(note)
        return ToolResult(
            toolName = "create_note",
            summary = "create_note saved note ${note.id}: ${note.text}",
        )
    }

    private fun createReminder(text: String, tags: List<String>, reminderTime: Instant): ToolResult {
        val note = Note.createAssistantNote(
            id = idGenerator.newId(),
            text = text,
            tags = tags,
            reminderTime = reminderTime,
            now = clock.now(),
        )
        noteRepository.save(note)
        return ToolResult(
            toolName = "create_reminder",
            summary = "create_reminder saved reminder ${note.id} for $reminderTime",
        )
    }

    private fun closeReminder(noteId: String): ToolResult {
        val existingNote = noteRepository.list().firstOrNull { it.id == noteId }
            ?: throw NoSuchElementException("Reminder note $noteId was not found.")
        existingNote.edit(
            text = existingNote.text,
            tags = existingNote.tags,
            reminderTime = null,
            now = clock.now(),
        )
        noteRepository.save(existingNote)
        return ToolResult(
            toolName = "close_reminder",
            summary = "close_reminder marked $noteId done.",
        )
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
)
