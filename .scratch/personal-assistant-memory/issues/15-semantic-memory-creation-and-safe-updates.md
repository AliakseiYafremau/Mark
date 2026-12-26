# 15 — Semantic Memory Creation and Safe Updates

**What to build:** the Assistant stores durable facts in Notes instead of chat noise, writes assistant-created Notes in canonical fact form, adds normalized tags that improve future retrieval, updates existing Notes for ordinary contradictions, and distinguishes explicitly authorized important-fact updates from ambiguous changes that need clarification.

**Blocked by:** None — can start immediately

**Status:** done

- [x] The Assistant saves durable, reusable facts instead of literal greetings or low-value conversational events.
- [x] Assistant-created Notes use short canonical fact wording and normalized retrieval-helpful tags.
- [x] Ordinary contradictions update an existing Note instead of creating a duplicate.
- [x] An explicit user instruction to change a specific fact authorizes that update, including important facts. Implied or ambiguous changes require clarification. A clearly requested single-note deletion is immediate and undoable; ambiguous targets require clarification, and bulk or irreversible deletion requires confirmation.

## Requirements clarification — 2026-12-26

User-approved Q6 and Q23 in the [Assistant behavior specification](../../assistant-behavior/spec.md) refine the original blanket important-fact and deletion confirmation rules. This is a requirements change, not a delivered implementation.

The documentation phase prepared the instruction texts. A subsequent [connection task](../../assistant-behavior/issues/01-connect-instructions.md) packages them as application resources and selects them for the existing runtime scenarios, without new product capabilities or agent tests. Immediate deletion is conditional on undo being available; the current irreversible delete still requires confirmation. Connecting these instructions does not close this issue or demonstrate its acceptance criteria.

## Closure — 2026-12-26

Implemented in the [accepted memory design](../memory-recall-design.md). The runtime instruction requires short durable facts written for future recall, existing-memory checks before creation, reuse of current tags and updates of existing facts instead of semantic duplicates. `NoteTags` normalizes Unicode, case and whitespace and removes empty/duplicate tags; multiword tags remain intact in comma-separated tool arguments.

Update/delete accept a known `noteId`; legacy query ambiguity still asks for a choice. Omitted update tags are preserved, explicit empty tags clear them, reminder time is preserved when omitted. `expectedUpdatedAt` rejects an already stale call. New pending update/delete/choice actions capture Note contents and reject changed or missing targets, including after Room is reopened. Exact normalized copies of ordinary Notes are not created sequentially. Useful explicit changes require no additional confirmation; irreversible deletion retains confirmation because undo is absent.

Tests at AssistantChatService/AssistantToolBus cover recall→fact creation, contradiction update with different query wording and tag selection, tag preservation/replacement/clearing, missing/conflicting/stale targets, invalid arguments, ambiguous choice and deletion consent/refusal. Real Room covers persistence of a guarded pending action across reopen. These are scripted tool-loop tests, not evidence that a real model always selects useful facts or avoids semantic duplicates. Whole-text preservation of unrelated facts remains a model obligation; checks are not a transactional compare-and-set between processes. Old pending actions without a snapshot keep their legacy behavior.

Verification: 105 debug and 105 release tests passed with no failures/errors/skips; `./gradlew --offline --no-daemon testDebugUnitTest testReleaseUnitTest`. No APK build or real model calls. Current limitations are in [status](../../../docs/status.md).
