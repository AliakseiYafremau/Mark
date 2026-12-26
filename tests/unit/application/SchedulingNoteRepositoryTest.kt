package tests.unit.application

import adapters.SchedulingNoteRepository
import application.NoteRepository
import application.ReminderSchedule
import domain.Note
import io.mockk.*
import org.junit.Test
import org.junit.Assert.*
import java.time.Instant

class SchedulingNoteRepositoryTest {
    private val storage = mockk<NoteRepository>(relaxed = true)
    private val schedule = mockk<ReminderSchedule>(relaxed = true)
    private val notes = SchedulingNoteRepository(storage, schedule)
    private val note = Note.createUserNote("one", "Pasta", emptyList(), Instant.now().plusSeconds(60), Instant.now())

    @Test fun savesBeforeSchedulingAndDeletesBeforeCancellation() {
        notes.save(note)
        notes.delete(note.id)
        verifyOrder { storage.save(note); schedule.update(note); storage.delete(note.id); schedule.cancel(note.id) }
    }

    @Test fun failedPersistenceDoesNotScheduleOrCancel() {
        every { storage.save(note) } throws IllegalStateException("write failed")
        every { storage.delete(note.id) } throws IllegalStateException("delete failed")
        assertThrows(IllegalStateException::class.java) { notes.save(note) }
        assertThrows(IllegalStateException::class.java) { notes.delete(note.id) }
        verify(exactly = 0) { schedule.update(any()); schedule.cancel(any()) }
    }

    @Test fun targetedReadsAndBatchesDelegateWithoutScheduling() {
        val cutoff = Instant.parse("2026-12-26T10:00:00Z")
        val cursor = application.ReminderCursor(Instant.EPOCH, "old")
        every { storage.get("one") } returns note
        every { storage.dueReminders(cutoff, 5, cursor) } returns listOf(note)
        assertSame(note, notes.get("one"))
        assertEquals(listOf(note), notes.dueReminders(cutoff, 5, cursor))
        verify(exactly = 1) { storage.get("one"); storage.dueReminders(cutoff, 5, cursor) }
        verify(exactly = 0) { storage.list(); schedule.update(any()); schedule.cancel(any()) }
    }
}
