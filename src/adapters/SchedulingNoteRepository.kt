package adapters

import application.NoteRepository
import application.ReminderSchedule
import domain.Note

/** Persist first, so an alarm can never deliver an unsaved occurrence. */
class SchedulingNoteRepository(
    private val storage: NoteRepository,
    private val schedule: ReminderSchedule,
) : NoteRepository {
    override fun list() = storage.list()
    override fun get(noteId: String) = storage.get(noteId)
    override fun dueReminders(now: java.time.Instant, limit: Int, after: application.ReminderCursor?) =
        storage.dueReminders(now, limit, after)

    override fun save(note: Note) {
        storage.save(note)
        schedule.update(note)
    }

    override fun delete(noteId: String) {
        storage.delete(noteId)
        schedule.cancel(noteId)
    }
}
