package domain

import java.time.Instant

/** A pending change applies only to the Note the user actually saw. */
data class CheckedNoteAction(
    val action: ProposedAction,
    val noteId: String,
    val expectedText: String,
    val expectedTags: List<String>,
    val expectedReminderTime: Instant?,
    val expectedReminderState: ReminderState,
    val expectedUpdatedAt: Instant,
) : ProposedAction
