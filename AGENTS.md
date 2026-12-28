## Agent skills

### Architecture defaults

The project is written in Kotlin.

Unless explicitly stated otherwise, adapters and the presentation layer are kept clearly separated from services and interfaces.

High-level services must be covered by tests: one positive test for each supported behavior and negative tests for all expected failure cases.

### Project structure

The repository is primarily the product project. Agent assets support development of the project, but they are not part of the application itself.

- `.agents/` contains agent tooling and development-time configuration only. It is not part of the application architecture.
- `.scratch/` is the working area for local specs, issues, and temporary planning artifacts.
- `src/` contains application code only.
- `tests/` contains automated tests only.

Application code under `src/` is organized by layer:

- `src/app/` for application assembly, configuration, and wiring
- `src/domain/` for the domain model
- `src/application/` for use cases and application ports/interfaces
- `src/adapters/` for implementations of application ports
- `src/presentation/` for UI and presentation concerns

Do not introduce `shared/` or `common/` directories by default. Add cross-cutting structure only after repetition proves it is necessary.

Inside `src/domain/` and `src/application/`, start simple. Introduce subdirectories for subject areas only when the codebase has grown enough that the areas are stable and worth separating.

Tests are organized separately from source code:

- `tests/unit/domain/` for unit tests of the domain layer
- `tests/unit/application/` for unit tests of the application layer
- `tests/integration/` for integration tests against real infrastructure, including a real database when relevant

### Issue tracker

Issues and specs are tracked as local markdown files under `.scratch/`. See `docs/agents/issue-tracker.md`.

### Triage labels

The repo uses the default canonical triage labels. See `docs/agents/triage-labels.md`.

### Domain docs

This repo is configured as a single-context repo with `CONTEXT.md` at the root and ADRs under `docs/adr/`. See `docs/agents/domain.md`.

### Database schema before the first release

Keep only the current Room schema until the first release. Do not add database migrations, legacy schema fixtures, or migration tests. Test persistence against the current schema. Use a fresh development database when the schema or serialized data format becomes incompatible.

### Engineering docs

- Logging guidance lives in `docs/agents/logging.md`.
- Project status lives in `docs/status.md`. After completing implementation changes, update it to reflect delivered behavior, remaining limitations, open work, and verification results, with links to the relevant issues. Update the review date and distinguish recorded task completion from checks actually run. Do not describe planned or partially implemented behavior as delivered; update current-state documentation and architecture diagrams only after implementation is complete.
