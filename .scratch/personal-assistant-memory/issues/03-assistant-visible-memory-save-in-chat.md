# 03 — Assistant Note Actions in Chat

**What to build:** during a Chat, the Assistant can create or update a Note, explicitly show the action in the conversation, ask for confirmation when a save or update is uncertain, ask for clarification when several Notes match a requested change, and require confirmation before deleting a Note.

**Blocked by:** 01 — Foundation for Chat, Notes, and Settings

**Status:** done

- [x] The Assistant can create a Note from a Chat interaction.
- [x] The Assistant can update a Note from Chat when the target Note is clear.
- [x] When save confidence is low, the Assistant asks before saving.
- [x] The Assistant asks for clarification when several Notes match an update or delete request.
- [x] Every successful create or update is surfaced as a visible Assistant action in Chat.
- [x] The Assistant requires confirmation before deleting a Note from Chat.

## Problem Statement

The user needs the Assistant to manage Notes from within a Chat without turning memory behavior into opaque automation. Today the chat runtime can emit plain assistant text and perform simple tool calls, but it does not have a durable model for pending confirmation or pending choice. That makes uncertain note saves, ambiguous note updates, and destructive note deletion too brittle to trust. The user also wants this task to establish the base interaction model for future LLM-driven tooling, where the Assistant may write plain text, ask for confirmation, ask the user to choose between options, and operate on different storages such as Notes.

## Solution

Extend the chat-centered runtime so the Assistant can manage Notes through structured LLM-driven actions rather than ad hoc text handling. A Chat turn may end in plain assistant text, a visible assistant action, a confirmation request, or a choice request. The first implementation slice covers Note create, Note update, ambiguous target clarification, and delete confirmation. Successful write actions remain visible in the Chat history as system events. Pending confirmation and pending choice state become part of the Chat model so the next user message can resolve the interaction safely. The Notes list remains a separate manual CRUD surface owned by `NotesService`, while `AssistantChatService` remains the main orchestration boundary for chat-driven memory behavior.

## User Stories

1. As a user, I want the Assistant to create a Note from a Chat message, so that useful facts and commitments can be saved without leaving the conversation.
2. As a user, I want the Assistant to update a Note from a Chat message, so that I can refine saved memory conversationally.
3. As a user, I want the Assistant to update a Note only when the target Note is clear, so that the wrong Note is not changed silently.
4. As a user, I want the Assistant to ask for confirmation when a new save is uncertain, so that weak or noisy memory is not stored automatically.
5. As a user, I want the Assistant to ask for confirmation when an update is uncertain, so that I stay in control when the intended change is not obvious.
6. As a user, I want the Assistant to ask which Note I mean when several Notes match an update request, so that ambiguity is resolved before any change happens.
7. As a user, I want the Assistant to ask which Note I mean when several Notes match a delete request, so that destructive actions do not guess.
8. As a user, I want the Assistant to require explicit confirmation before deleting a Note, so that memory removal stays deliberate.
9. As a user, I want every successful chat-driven Note write to be shown in the Chat history, so that memory behavior remains transparent.
10. As a user, I want the Assistant to resolve the next Chat turn against a pending confirmation request before doing new work, so that my follow-up answer is interpreted correctly.
11. As a user, I want the Assistant to resolve the next Chat turn against a pending choice request before doing new work, so that my selection applies to the correct pending action.
12. As a user, I want confirmation and choice behavior to be modeled generically inside the Assistant runtime, so that the same interaction pattern can support future tools beyond Notes.
13. As a user, I want the Assistant to keep manual Notes CRUD separate from chat-driven memory actions, so that the Notes screen and Chat runtime do not blur responsibilities.
14. As a user, I want the Assistant to keep using the local-first Note model, so that chat-driven memory changes persist the same Notes I can later inspect manually.
15. As a user, I want the Assistant to search Notes by text and tags when trying to find a target Note, so that conversational edit and delete requests can work naturally.
16. As a user, I want a chat-driven save, update, or delete to stay represented as a visible Assistant action rather than hidden repository behavior, so that trust comes from the conversation itself.
17. As a user, I want the first implementation to establish a durable runtime shape for future tooling, so that later features like more storages and richer interaction steps do not require rewriting the chat core.

## Implementation Decisions

- `AssistantChatService` remains the main orchestration boundary for user-driven Chat turns. Chat-driven Note create, update, clarification, and delete confirmation all belong there rather than in `NotesService`.
- `NotesService` continues to own the manual Notes list CRUD surface only. This task does not move chat logic into the Notes list application boundary.
- The Chat model is extended with durable pending interaction state so the runtime can remember whether the Assistant is waiting for confirmation or for a choice from the user.
- Pending interaction is modeled generically rather than as Note-specific booleans. The first runtime variants are confirmation and choice because future LLM-driven tools will need the same interaction structure.
- The message model keeps plain assistant text and visible assistant actions separate. Successful storage writes remain visible in Chat as system events. Confirmation messages are modeled explicitly rather than being overloaded as ordinary assistant text.
- The LLM interaction contract is widened conceptually from "assistant text or raw tool call" to "assistant text, tool action, confirmation step, or choice step". The first code change may stage this through structured tool results even if the LLM gateway still returns a limited outcome set initially.
- Tool execution results become structured application data rather than summary-only strings. A tool result may indicate success, a needed confirmation step, a needed choice step, or a failure that should be surfaced safely in Chat.
- Proposed actions are modeled explicitly so pending confirmation or pending choice can refer to a concrete action to execute later. The first proposed actions cover create Note, update Note, and delete Note.
- Note matching for chat-driven update and delete uses Note text and tags. A single clear match may proceed; multiple plausible matches must produce a choice request before any change is applied.
- Delete from Chat is a two-step action even when the target Note is clear. The runtime first stores a pending confirmation, then performs the deletion only after the user confirms.
- Uncertain create and uncertain update also go through pending confirmation. This establishes one common interaction pattern for "Assistant has a proposed write action but needs user approval first."
- The tooling architecture is kept extensible by separating "chat runtime orchestration" from "storage-specific tool behavior." The first implementation may keep one tool bus but should shape it so Note behavior can later move behind dedicated handlers without changing the Chat contract.
- The Chat runtime remains LLM-centered. The Assistant may produce plain text, ask for confirmation, ask the user to choose between options, or operate on storage, and those outcomes are treated as first-class runtime states rather than incidental text conventions.
- The implementation stays within application and domain seams. Adapters continue to persist Chats and Notes, and presentation remains a consumer of application services rather than a holder of orchestration logic.

## Testing Decisions

- Good tests verify external behavior at the highest useful seam rather than prompt wording, repository call order, or incidental internal helper structure.
- The main seam for this task remains the application boundary around `AssistantChatService`. Tests should drive user messages into a Chat and assert on observable Chat history, pending interaction resolution, and final Note state.
- `NotesService` remains covered only for manual CRUD behavior and is not the primary seam for this task.
- High-value tests for this task cover:
  - creating a Note from Chat when the save is clear;
  - updating a Note from Chat when the target Note is clear;
  - producing a confirmation step for uncertain create;
  - producing a confirmation step for uncertain update;
  - producing a choice step when several Notes match an update request;
  - producing a choice step when several Notes match a delete request;
  - requiring confirmation before deleting a Note even when the target is clear;
  - writing a visible system event after successful create, update, and delete;
  - resolving the next user message against the pending interaction before running new assistant work.
- Tests should assert on externally visible artifacts: Chat messages, message kinds, persisted Notes, and pending interaction behavior. They should not assert on private parsing helpers, raw prompt text, or exact tool-summary wording beyond what is deliberately visible to the user.
- Existing application-service tests in the repository are the prior art for this feature, especially the current `AssistantChatService` tests that already verify chat turns and visible tool-driven note creation at the application boundary.

## Out of Scope

- Full presentation implementation for confirmation or choice UI
- Reworking the Notes list manual CRUD flows
- Repeating reminders or reminder delivery changes
- Generic plugin loading or dynamic external tool registration
- Support for storages other than Notes in this task
- Rich ranking or semantic retrieval for ambiguous Note matching
- Cross-chat autonomous background memory edits outside the active Chat turn

## Further Notes

- This task is the first runtime slice that treats confirmation and choice as first-class Assistant interactions rather than plain assistant prose.
- The most important architectural outcome is not only Note update and delete support, but a durable Chat interaction model that can later support more tools and more storages without changing the core user-facing contract.
- `08 — Contextual Note Recall in Chat Answers` depends on this task, so the interaction model here should stay clean and reusable for later note-recall behavior.

## Closure

- Implemented generic pending confirmation and pending choice state on `Chat`, plus explicit confirmation and choice message kinds.
- Extended `AssistantToolBus` with chat-driven `update_note` and `delete_note` actions and structured outcomes for completed actions, confirmation requests, choice requests, and failures.
- Verified with `bash ./run-tests.sh` on 2026-08-10.
