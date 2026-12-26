package application

import domain.Note

/** Platform schedule for the first attempt; periodic retries are independent. */
interface ReminderSchedule {
    fun update(note: Note)
    fun cancel(noteId: String)
}
