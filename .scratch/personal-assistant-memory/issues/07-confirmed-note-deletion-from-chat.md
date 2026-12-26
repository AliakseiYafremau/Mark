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

## Subsequent requirements — 2026-12-26

The completed checklist above records the original implementation. Q23 in the [Assistant behavior specification](../../assistant-behavior/spec.md) replaces blanket deletion confirmation with immediate undoable deletion for a clearly requested single Note, target clarification for ambiguous requests, and confirmation for bulk or irreversible deletion. The new behavior is not yet implemented; this issue remains a historical record of the delivered V1 behavior.
