package tests.unit.presentation

import domain.AppLocale
import domain.Note
import presentation.NotePresentation
import presentation.Strings
import java.time.Instant

fun runNotePresentationTests() {
    reminderMetadataUsesHumanFriendlyTimeAndLocalizedState()
    reminderMetadataIsAbsentForPlainNotes()
}

private fun reminderMetadataUsesHumanFriendlyTimeAndLocalizedState() {
    val note = Note.createAssistantNote(
        id = "note-1",
        text = "Pay rent",
        tags = listOf("finance"),
        reminderTime = Instant.parse("2026-08-10T08:30:00Z"),
        now = Instant.parse("2026-08-06T09:00:00Z"),
    )

    val englishMetadata = NotePresentation.reminderMetadata(note, Strings(AppLocale.ENGLISH))
    check(englishMetadata != null)
    check(englishMetadata.timeLabel == "Reminder: 2026-08-10 08:30 UTC")
    check(englishMetadata.stateLabel == "Reminder state: Active")

    note.markReminderDone(Instant.parse("2026-08-10T08:31:00Z"))
    val spanishMetadata = NotePresentation.reminderMetadata(note, Strings(AppLocale.SPANISH))
    check(spanishMetadata != null)
    check(spanishMetadata.timeLabel == "Recordatorio: 2026-08-10 08:30 UTC")
    check(spanishMetadata.stateLabel == "Estado del recordatorio: Hecho")
}

private fun reminderMetadataIsAbsentForPlainNotes() {
    val note = Note.createUserNote(
        id = "note-2",
        text = "Buy milk",
        tags = listOf("shopping"),
        reminderTime = null,
        now = Instant.parse("2026-08-06T09:00:00Z"),
    )

    check(NotePresentation.reminderMetadata(note, Strings(AppLocale.ENGLISH)) == null)
}
