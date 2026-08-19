# 16 — Recall-Oriented Retrieval and End-to-End Hardening

**What to build:** the Assistant recalls relevant Notes through a retrieval tool designed for answering user messages, using note text, tags, and normalized fact phrasing so saved memory can be found from different wording, with end-to-end coverage that protects recall quality and trust.

**Blocked by:** 15 — Semantic Memory Creation and Safe Updates

**Status:** ready-for-agent

- [ ] Chat recall uses a dedicated retrieval-oriented note tool instead of a generic free-text note search.
- [ ] Retrieval finds relevant Notes by note text, normalized tags, and different phrasings of the same saved fact.
- [ ] End-to-end tests cover fact recall, silent non-relevant memory behavior, and safe visible behavior around note-backed answers.
