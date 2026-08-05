## Agent skills

### Architecture defaults

The project is written in Kotlin.

Unless explicitly stated otherwise, adapters and the presentation layer are kept clearly separated from services and interfaces.

High-level services must be covered by tests: one positive test for each supported behavior and negative tests for all expected failure cases.

### Issue tracker

Issues and specs are tracked as local markdown files under `.scratch/`. See `docs/agents/issue-tracker.md`.

### Triage labels

The repo uses the default canonical triage labels. See `docs/agents/triage-labels.md`.

### Domain docs

This repo is configured as a single-context repo with `CONTEXT.md` at the root and ADRs under `docs/adr/`. See `docs/agents/domain.md`.
