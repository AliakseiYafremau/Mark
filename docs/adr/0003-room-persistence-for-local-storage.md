# Room Persistence for Local Storage

We are replacing the file-backed local storage adapters with `Room` as the production persistence layer for `Chat`, `Note`, and `AppSettings`.

## Context

The first implementation used JVM object serialization into local `.bin` files. That was enough to get the application moving, but it left the runtime persistence path disconnected from the kind of storage boundary we want to harden through application-level integration tests. Task 12 requires trust-critical behavior to be exercised against the real persistence used by the app runtime, not only against in-memory doubles.

At the same time, the application and domain layers already depend on aggregate-shaped models (`Chat`, `Note`, `AppSettings`) and repository ports. Reworking those models into Room-annotated storage records would be a much larger refactor than the task requires.

## Decision

Use `Room` as the production local persistence layer and keep repository ports unchanged.

`Room` stores serialized aggregate payloads for `Chat`, `Note`, and `AppSettings` in separate tables. The adapters remain responsible for turning those payloads into domain/application objects, so `src/domain/` and `src/application/` do not take any Room dependency.

The runtime bootstrap switches directly to the Room-backed repositories. The previous file-backed adapters are removed in the same change. Migration of old `.bin` files is out of scope for this step.

## Consequences

- The app runtime and the task-12 integration tests use the same persistence technology.
- Application and domain seams stay unchanged; the storage swap remains adapter-local.
- We accept serialized BLOB payloads as the first Room schema because they keep the migration small and preserve the existing aggregate model.
- Old file-backed local data is not carried forward automatically.
