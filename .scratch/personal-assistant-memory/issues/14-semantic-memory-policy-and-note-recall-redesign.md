# 14 — Semantic Memory Policy and Note Recall Redesign

**What to build:** strengthen the Assistant's use of Notes as long-term memory by saving semantic facts instead of raw chat events, normalizing useful tags, and replacing generic note search with a recall-oriented retrieval tool for answering user messages.

**Blocked by:** 03 — Assistant-visible Memory Save in Chat, 08 — Contextual Recall in Assistant Answers, 12 — End-to-End Trust and Behavior Hardening

**Status:** done

- [x] The Assistant saves durable, reusable facts instead of literal conversational events or greetings.
- [x] Saved assistant Notes use short canonical fact wording that is easier to recall and update later.
- [x] Assistant-created tags remain free-form in subject matter but are normalized into short reusable forms.
- [x] The Assistant usually adds a few retrieval-helpful tags when saving a Note.
- [x] Ordinary contradictions update an existing Note instead of creating a duplicate.
- [x] An explicit user instruction to change a specific fact authorizes that update, including important facts. Implied or ambiguous changes require clarification. A clearly requested single-note deletion is immediate and undoable; ambiguous targets require clarification, and bulk or irreversible deletion requires confirmation.
- [x] Chat recall uses a dedicated recall-oriented tool contract rather than a generic free-text note search.
- [x] Recall searches note text, tags, and normalized fact phrasing and returns ranked results relevant to the current answer.

## Implementation Decisions

- Keep the V1 memory model as `Note.text + tags`; do not add a separate structured fact schema in this task.
- Treat `Note` as the Assistant's external long-term memory and encode that expectation in the LLM contract and application behavior.
- Use canonical fact-style note text for assistant-created Notes so future retrieval can succeed even when the user's later wording changes.
- Keep tags flexible by topic while normalizing case, spacing, and reusable wording.
- Introduce or redesign a recall-only tool contract for answer-time memory retrieval with at least query text, optional keyword or tag hints, and a result limit.
- Preserve the existing high-level seams: `AssistantChatService` remains the main behavioral seam, `AssistantToolBus` owns note recall and note mutation tools, and `NotesService` remains the manual Notes list boundary.

## Testing Decisions

- Verify the behavior at the `AssistantChatService` seam with real tool-call loops rather than testing prompt strings or internal helper details.
- Add coverage for semantic fact saving, tag normalization, contradiction update behavior, explicitly authorized important-fact updates, clarification of ambiguous changes, and recall when the later query wording differs from the saved wording.
- Keep retrieval behavior tests focused on externally visible answer quality and visible chat-side effects, not on internal scoring implementation.

## Requirements clarification — 2026-12-26

User-approved Q6 and Q23 in the [Assistant behavior specification](../../assistant-behavior/spec.md) refine the original blanket important-fact and deletion confirmation rules. This is a requirements change, not a delivered implementation.

The documentation phase prepared the instruction texts. A subsequent [connection task](../../assistant-behavior/issues/01-connect-instructions.md) packages them as application resources and selects them for the existing runtime scenarios, without new product capabilities or agent tests. Immediate deletion is conditional on undo being available; the current irreversible delete still requires confirmation. Connecting these instructions does not close this issue or demonstrate the recall criteria.

## Closure — 2026-12-26

Closed in the scope accepted in [Q1–Q3](../memory-recall-design.md), implemented by tasks 15–16. Notes remain `text + tags`; the Assistant manages memory through conversation, receives the live tag catalog and selects semantic associations and query variants. `recall_notes` supplies ranked broad text/tag candidates and pages. This replaces any implied requirement for a separate semantic index or embeddings.

Canonical fact selection, appropriate tag reuse, ambiguity handling and semantic deduplication are model instructions; the application enforces tag normalization, preservation of omitted tags, ID-based targets, exact-copy avoidance and validation of new pending snapshots. Irreversible deletion retains confirmation under the previously accepted clarification; undo is outside this scope. Actual-model quality is not established by scripted tests.

Verification: 105 debug and 105 release tests passed, zero failures/errors/skips, via `./gradlew --offline --no-daemon testDebugUnitTest testReleaseUnitTest` with the configured JBR 21 and Gradle cache. No assemble/APK or live model calls. See [status](../../../docs/status.md), [architecture](../../../docs/architecture.md) and [ADR 0005](../../../docs/adr/0005-assistant-managed-memory-and-broad-recall.md).
