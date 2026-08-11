# 07 — Confirmed Note Deletion from Chat

**What to build:** during a Chat, the Assistant can delete a Note only after explicit confirmation from the user, and if the target Note is ambiguous it first asks the user to clarify which Note should be deleted.

**Blocked by:** 04 — Runtime for Pending Assistant Interactions, 06 — Clarification for Ambiguous Note Targets

**Status:** done

- [x] A clear delete request from Chat creates a visible confirmation step before any Note is removed.
- [x] An ambiguous delete request from Chat first goes through target clarification and only then asks for delete confirmation.
- [x] The Assistant deletes the Note only after explicit user confirmation.
- [x] A successful chat-driven Note deletion is surfaced as a visible system event in the Chat history.

## Closure

- Implemented inside the issue `03` chat-action runtime together with pending choice and confirmation handling.
- Verified by the delete-confirmation application tests on 2026-08-10.
