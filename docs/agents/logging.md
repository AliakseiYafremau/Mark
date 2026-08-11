# Logging

Project logging is a debugging and diagnostics aid, not an audit trail.

## Default policy

- Levels: `DEBUG`, `INFO`, `WARN`, `ERROR`
- Android debug runtime default: `DEBUG`
- Android release runtime default: `WARN`
- The logger only logs. It must not swallow, transform, or recover from failures.

## Layer boundaries

- `src/domain/`: no logging
- `src/application/`: log only through the `AppLogger` port
- `src/adapters/`, `src/app/`, `src/presentation/`: concrete logging implementations are allowed

## Data policy

- Log metadata only
- Never log note text, chat message text, prompts, model responses, or API keys
- Prefer ids, counts, provider names, booleans, outcomes, and branch markers

## Required event catalog

- App/bootstrap: startup and container creation
- Settings: load and save completion
- Chats: list, load, create, send start, send completion
- Pending interaction flow: confirmation accepted/rejected/invalid, choice invalid/completed
- LLM flow: provider routing, request start, reply success, tool call, empty response, transport failure
- Tool flow: tool request, confirmation required, choice required, no match, completion
- Repositories: list/load/save/delete completion
- Notes: list, create, update, delete completion

## Implementation note

The default concrete implementation is Logcat-backed and filtered by a minimum level set during application wiring.
