# 16 — Recall-Oriented Retrieval and End-to-End Hardening

**What to build:** the Assistant recalls relevant Notes through a retrieval tool designed for answering user messages, using note text, tags, and normalized fact phrasing so saved memory can be found from different wording, with end-to-end coverage that protects recall quality and trust.

**Blocked by:** 15 — Semantic Memory Creation and Safe Updates

**Status:** done

- [x] Chat recall uses a dedicated retrieval-oriented note tool instead of a generic free-text note search.
- [x] Retrieval finds relevant Notes by note text, normalized tags, and different phrasings of the same saved fact.
- [x] End-to-end tests cover fact recall, silent non-relevant memory behavior, and safe visible behavior around note-backed answers.

## Closure — 2026-12-26

Implemented according to [accepted Q1–Q3](../memory-recall-design.md): wide recall, model-selected semantic associations rather than embeddings, and several attempts. `recall_notes` accepts query, alternative keywords/translations, selected current tags, broad/any/all mode, limit and offset. Results include full Note data, stable ranking for an unchanged collection, total, nextOffset and completeForQuery. Untagged Notes remain discoverable by text. Empty/invalid filters do not silently list all private Notes.

All current normalized tags are passed automatically on every CHAT request and refreshed after mutations; `list_note_tags` is also available. Eight tool calls plus a reserved final answer allow retries/pages and a subsequent mutation. Correctable tool errors return to the model. The final request disables tools and requires truthful treatment of incomplete search. Search/catalog results remain hidden; visible mutation events are retained. The old search_notes execution name remains compatible but is no longer advertised.

Tests cover ranking, broad union and strict filters, alternative queries, unrelated memory, page boundaries and ordering, invalid arguments, catalog changes, exhausted budgets, a model requesting a ninth action, and immediate repeated successful mutations. The Room recall scenario uses an English request with a Russian fact found through a selected catalog tag and verifies the returned fact before replying. Groq transport tests cover catalog/budget serialization and exclusion from reminder/title requests.

Verification: 105 debug and 105 release tests passed, no failures/errors/skips; `./gradlew --offline --no-daemon testDebugUnitTest testReleaseUnitTest`. No APK or live Groq evaluation. Local retrieval remains lexical and loads Notes through list(); large-store SQL work stays in task 21, pages are live rather than snapshots, and real-model recall quality is not guaranteed. See [status](../../../docs/status.md) and [architecture](../../../docs/architecture.md).
