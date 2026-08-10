# 06 — Clarification for Ambiguous Note Targets

**What to build:** when several Notes plausibly match an Assistant request to update or delete memory from a Chat, the Assistant asks the user to choose the intended Note, waits for that answer, and only then continues the requested action.

**Blocked by:** 04 — Runtime for Pending Assistant Interactions

**Status:** ready-for-agent

- [ ] When several Notes match a requested update, the Assistant does not change anything and instead creates a visible choice step.
- [ ] When several Notes match a requested delete, the Assistant does not delete anything and instead creates a visible choice step.
- [ ] The next user message resolves the pending choice against the correct Note candidates before any new assistant work runs.
- [ ] After the user chooses a target Note, the Assistant resumes the original requested action against that chosen Note.
