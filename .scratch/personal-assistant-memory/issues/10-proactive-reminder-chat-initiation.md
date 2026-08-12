# 10 — Reminder-Origin Chat Delivery

**What to build:** when a Reminder becomes due, `ReminderService` starts a new reminder-origin Chat, posts the first Assistant reminder message there, and transitions the Reminder to done after delivery.

**Blocked by:** 09 — Reminder Notes with Structured Time

**Status:** ready-for-agent

- [ ] A due Reminder causes a new reminder-origin Chat to start inside the app.
- [ ] The reminder content is visible as the first Assistant message in that Chat.
- [ ] After delivery in the reminder-origin Chat, the Reminder is transitioned to the done state.
