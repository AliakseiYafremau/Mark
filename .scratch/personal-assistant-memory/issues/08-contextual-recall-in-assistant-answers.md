# 08 — Contextual Note Recall in Chat Answers

**What to build:** the Assistant uses relevant Notes in Chat answers through the existing `search_notes` tool, usually silently, but explicitly highlights important constraints, plans, and reminders when they materially affect the reply.

**Blocked by:** 02 — Manual Note CRUD in Notes List, 03 — Assistant Note Actions in Chat

**Status:** done

- [x] The Assistant can retrieve relevant saved Notes when answering a user message.
- [x] Important remembered constraints, plans, or reminders are surfaced explicitly when relevant.
- [x] Irrelevant Notes are not noisily exposed in ordinary responses.
- [x] `search_notes` remains the only Note recall tool in Chat and is invoked only when the Assistant decides it needs memory context.
- [x] `search_notes` searches by Note text and tags, and returns the full matching Note data to the LLM.
- [x] The Assistant does not mention the fact that it searched Notes unless the remembered content itself materially changes the reply.
- [x] When several Notes match, the Assistant may consider all returned matches and use only the materially relevant ones in the answer.

## Implementation Decisions

- Contextual Note recall stays tool-driven in V1. `AssistantChatService` does not prefetch Notes before the LLM decides whether memory is needed.
- The existing `search_notes` tool remains the only recall path for Notes in Chat. Do not introduce a separate recall-only tool in this task.
- `search_notes` matches on Note text and tags and returns all current matches to the LLM.
- Returned Notes are internal LLM context, not user-visible system events. Recall stays silent by default.
- The Assistant may explicitly mention remembered constraints, plans, or reminders only when they materially change the answer.

## Testing Decisions

- Verify the behavior at the `AssistantChatService` seam.
- Cover one case where the Assistant uses a relevant recalled Note in the reply.
- Cover one case where a materially important constraint or reminder is surfaced explicitly in the reply content.
- Cover one case where irrelevant Notes do not produce noisy memory callouts in an ordinary answer.

## Closure

- Implemented in `AssistantChatService`, `AssistantToolBus`, and the LLM prompt contract without introducing a separate recall tool.
- Verified by the application-service recall tests on 2026-08-11.
