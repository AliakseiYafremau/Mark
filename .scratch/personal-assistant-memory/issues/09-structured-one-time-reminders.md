# 09 — Reminder Notes with Structured Time

**What to build:** the Assistant can create or update Reminders as Notes with structured Reminder Time, minimal Reminder State, and one-time behavior, while the Notes screen shows reminder metadata read-only.

**Blocked by:** 02 — Manual Note CRUD in Notes List, 03 — Assistant Note Actions in Chat

**Status:** done

- [x] A Reminder is represented as a Note with structured Reminder Time.
- [x] The Assistant can create a new Reminder Note or turn an existing Note into a Reminder from Chat.
- [x] The Notes screen shows Reminder Time and Reminder State as read-only metadata using a human-friendly time format.
- [x] Reminder State is visible and supports the single-shot V1 lifecycle for manual or assistant-driven completion only; due-time delivery and automatic closure move to 10.

## Closure

- Implemented reminder-aware `Note` lifecycle rules, assistant-side reminder create/update flows, and read-only reminder metadata in the Notes screen.
- Verified by the application-service and presentation-helper test suite on 2026-08-12.
