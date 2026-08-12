package tests.unit.presentation

import domain.AppLocale
import domain.Note
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import presentation.NotePresentation
import presentation.Strings
import java.time.Instant

class NotePresentationTest {
    @Test
    fun reminderMetadataUsesHumanFriendlyTimeAndLocalizedState() {
        val note = Note.createAssistantNote(
            id = "note-1",
            text = "Pay rent",
            tags = listOf("finance"),
            reminderTime = Instant.parse("2026-08-10T08:30:00Z"),
            now = Instant.parse("2026-08-06T09:00:00Z"),
        )

        val englishMetadata = NotePresentation.reminderMetadata(note, Strings(AppLocale.ENGLISH))
        assertNotNull(englishMetadata)
        assertEquals("Reminder: 2026-08-10 08:30 UTC", englishMetadata!!.timeLabel)
        assertEquals("Reminder state: Active", englishMetadata.stateLabel)

        note.markReminderDone(Instant.parse("2026-08-10T08:31:00Z"))
        val spanishMetadata = NotePresentation.reminderMetadata(note, Strings(AppLocale.SPANISH))
        assertNotNull(spanishMetadata)
        assertEquals("Recordatorio: 2026-08-10 08:30 UTC", spanishMetadata!!.timeLabel)
        assertEquals("Estado del recordatorio: Hecho", spanishMetadata.stateLabel)
    }

    @Test
    fun reminderMetadataIsAbsentForPlainNotes() {
        val note = Note.createUserNote(
            id = "note-2",
            text = "Buy milk",
            tags = listOf("shopping"),
            reminderTime = null,
            now = Instant.parse("2026-08-06T09:00:00Z"),
        )

        assertNull(NotePresentation.reminderMetadata(note, Strings(AppLocale.ENGLISH)))
    }
}
