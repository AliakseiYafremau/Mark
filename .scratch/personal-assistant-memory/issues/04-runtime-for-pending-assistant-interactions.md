# 04 — Runtime for Pending Assistant Interactions

**What to build:** during a Chat, the Assistant can ask for confirmation before an uncertain Note save or update, remember that pending interaction across turns, and continue the action only after the user answers.

**Blocked by:** None — can start immediately.

**Status:** ready-for-agent

- [ ] An uncertain Note create from Chat produces a visible confirmation step instead of saving immediately.
- [ ] An uncertain Note update from Chat produces a visible confirmation step instead of updating immediately.
- [ ] The next user message resolves the pending confirmation before any new assistant work runs.
- [ ] After confirmation, the Note change is applied and surfaced as a visible system event in the Chat history.
