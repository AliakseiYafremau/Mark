package presentation

import domain.AppLocale
import domain.Note
import domain.ReminderState
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

data class ReminderMetadata(
    val timeLabel: String,
    val stateLabel: String,
)

object NotePresentation {
    fun reminderMetadata(note: Note, strings: Strings): ReminderMetadata? {
        val reminderTime = note.reminderTime ?: return null
        return ReminderMetadata(
            timeLabel = strings.text("notes.reminder.time.value", formatReminderTime(reminderTime, strings.locale())),
            stateLabel = strings.text("notes.reminder.state.value", reminderStateLabel(note.reminderState, strings)),
        )
    }

    private fun formatReminderTime(reminderTime: java.time.Instant, locale: AppLocale): String {
        val formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'", locale.toJavaLocale())
        return formatter.format(reminderTime.atZone(ZoneOffset.UTC))
    }

    private fun reminderStateLabel(reminderState: ReminderState, strings: Strings): String {
        return when (reminderState) {
            ReminderState.ACTIVE -> strings.text("notes.reminder.state.active")
            ReminderState.DONE -> strings.text("notes.reminder.state.done")
        }
    }

    private fun AppLocale.toJavaLocale(): Locale {
        return when (this) {
            AppLocale.ENGLISH -> Locale.ENGLISH
            AppLocale.SPANISH -> Locale.forLanguageTag("es")
        }
    }
}
