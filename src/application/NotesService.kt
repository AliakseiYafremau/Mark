package application

import domain.Note
import java.time.Instant

class NotesService(
    private val noteRepository: NoteRepository,
    private val clock: Clock,
    private val idGenerator: IdGenerator,
    private val logger: AppLogger = NoOpAppLogger,
) {
    fun listNotes(): List<Note> {
        val notes = noteRepository.list().sortedByDescending { it.updatedAt }
        logger.debug(
            event = "notes.list.completed",
            metadata = mapOf("note_count" to notes.size.toString()),
        )
        return notes
    }

    fun createNote(text: String, tags: List<String>, reminderTime: Instant?): Note {
        val now = clock.now()
        val note = Note.createUserNote(
            id = idGenerator.newId(),
            text = text,
            tags = tags,
            reminderTime = reminderTime,
            now = now,
        )
        noteRepository.save(note)
        logger.info(
            event = "notes.create.completed",
            metadata = mapOf(
                "note_id" to note.id,
                "tag_count" to note.tags.size.toString(),
                "has_reminder" to (note.reminderTime != null).toString(),
                "source" to note.source.name,
            ),
        )
        return note
    }

    fun createManualNote(text: String, tagsText: String): Note {
        return createNote(text, manualTags(tagsText), reminderTime = null)
    }

    fun updateNote(noteId: String, text: String, tags: List<String>, reminderTime: Instant?): Note {
        val existingNote = noteRepository.list().firstOrNull { it.id == noteId }
            ?: throw NoSuchElementException("Note $noteId was not found.")
        existingNote.edit(
            text = text,
            tags = tags,
            reminderTime = reminderTime,
            now = clock.now(),
        )
        noteRepository.save(existingNote)
        logger.info(
            event = "notes.update.completed",
            metadata = mapOf(
                "note_id" to existingNote.id,
                "tag_count" to existingNote.tags.size.toString(),
                "has_reminder" to (existingNote.reminderTime != null).toString(),
                "source" to existingNote.source.name,
            ),
        )
        return existingNote
    }

    fun updateManualNote(noteId: String, text: String, tagsText: String): Note {
        val existingNote = noteRepository.list().firstOrNull { it.id == noteId }
            ?: throw NoSuchElementException("Note $noteId was not found.")
        return updateNote(existingNote.id, text, manualTags(tagsText), existingNote.reminderTime)
    }

    fun deleteNote(noteId: String) {
        val existingNote = noteRepository.list().firstOrNull { it.id == noteId }
            ?: throw NoSuchElementException("Note $noteId was not found.")
        noteRepository.delete(existingNote.id)
        logger.info(
            event = "notes.delete.completed",
            metadata = mapOf(
                "note_id" to existingNote.id,
                "source" to existingNote.source.name,
            ),
        )
    }

    private fun manualTags(tagsText: String): List<String> {
        return tagsText.split(Regex("\\s+")).filter { it.isNotBlank() }
    }
}
