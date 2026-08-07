package application

import domain.Note
import java.time.Instant

class NotesService(
    private val noteRepository: NoteRepository,
    private val clock: Clock,
    private val idGenerator: IdGenerator,
) {
    fun listNotes(): List<Note> {
        return noteRepository.list().sortedByDescending { it.updatedAt }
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
    }

    private fun manualTags(tagsText: String): List<String> {
        return tagsText.split(Regex("\\s+")).filter { it.isNotBlank() }
    }
}
