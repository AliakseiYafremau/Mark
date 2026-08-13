# 10 — Reminder-Origin Chat Delivery

**What to build:** when a Reminder becomes due, `ReminderService` starts a new reminder-origin Chat, posts the first Assistant reminder message there, and transitions the Reminder to done after delivery.

**Blocked by:** 09 — Reminder Notes with Structured Time

**Status:** done

- [x] A due Reminder causes a new reminder-origin Chat to start inside the app.
- [x] The reminder content is visible as the first Assistant message in that Chat.
- [x] After delivery in the reminder-origin Chat, the Reminder is transitioned to the done state.

## Closure

- Added `ReminderService` as the application boundary for due reminder delivery, reminder-origin chat creation, and reminder closure.
- Wired a startup delivery pass in `AppBootstrap`, reusing the existing LLM gateway; reminder-origin chats now title themselves from the triggering reminder note text.
- Chose the conservative V1 behavior where due reminders remain active when LLM configuration is incomplete, so delivery can happen later without losing the reminder.
- Verified with `bash ./run-tests.sh` on 2026-08-12.
