# 07 — Confirmed Note Deletion from Chat

**What to build:** during a Chat, the Assistant can delete a Note only after explicit confirmation from the user, and if the target Note is ambiguous it first asks the user to clarify which Note should be deleted.

**Blocked by:** 04 — Runtime for Pending Assistant Interactions, 06 — Clarification for Ambiguous Note Targets

**Status:** ready-for-agent

- [ ] A clear delete request from Chat creates a visible confirmation step before any Note is removed.
- [ ] An ambiguous delete request from Chat first goes through target clarification and only then asks for delete confirmation.
- [ ] The Assistant deletes the Note only after explicit user confirmation.
- [ ] A successful chat-driven Note deletion is surfaced as a visible system event in the Chat history.
