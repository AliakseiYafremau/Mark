# 12 — End-to-End Trust and Reminder Hardening

**What to build:** the V1 Assistant behavior is stabilized with end-to-end verification of visible Note actions, ambiguous match clarification, delete confirmation, contextual recall, and reminder-origin Chat delivery.

**Blocked by:** 08 — Contextual Note Recall in Chat Answers, 10 — Reminder-Origin Chat Delivery, 11 — Settings for LLM, Theme, and Locale

**Status:** done

- [x] End-to-end tests cover visible Assistant Note actions and save confirmation behavior.
- [x] End-to-end tests cover ambiguous Note match clarification and delete confirmation.
- [x] End-to-end tests cover contextual recall with materially important Notes.
- [x] End-to-end tests cover reminder-origin Chat creation and Reminder closure.

## Closure

- Replaced the file-backed local persistence path with Room-backed repositories for `Chat`, `Note`, and `AppSettings`, and switched runtime bootstrap to the new database adapters.
- Added an ADR for the Room persistence move while keeping application and domain seams unchanged.
- Split tests into unit tests on mocks and Room-backed integration coverage for the four task-12 trust-critical flows.
- Verified with `bash ./run-tests.sh` on 2026-08-12.
