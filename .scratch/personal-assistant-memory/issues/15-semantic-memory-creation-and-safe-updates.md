# 15 — Semantic Memory Creation and Safe Updates

**What to build:** the Assistant stores durable facts in Notes instead of chat noise, writes assistant-created Notes in canonical fact form, adds normalized tags that improve future retrieval, updates existing Notes for ordinary contradictions, and distinguishes explicitly authorized important-fact updates from ambiguous changes that need clarification.

**Blocked by:** None — can start immediately

**Status:** ready-for-agent

- [ ] The Assistant saves durable, reusable facts instead of literal greetings or low-value conversational events.
- [ ] Assistant-created Notes use short canonical fact wording and normalized retrieval-helpful tags.
- [ ] Ordinary contradictions update an existing Note instead of creating a duplicate.
- [ ] An explicit user instruction to change a specific fact authorizes that update, including important facts. Implied or ambiguous changes require clarification. A clearly requested single-note deletion is immediate and undoable; ambiguous targets require clarification, and bulk or irreversible deletion requires confirmation.

## Requirements clarification — 2026-12-26

User-approved Q6 and Q23 in the [Assistant behavior specification](../../assistant-behavior/spec.md) refine the original blanket important-fact and deletion confirmation rules. This is a requirements change, not a delivered implementation.

The documentation phase prepared the instruction texts. A subsequent [connection task](../../assistant-behavior/issues/01-connect-instructions.md) packages them as application resources and selects them for the existing runtime scenarios, without new product capabilities or agent tests. Immediate deletion is conditional on undo being available; the current irreversible delete still requires confirmation. Connecting these instructions does not close this issue or demonstrate its acceptance criteria.

