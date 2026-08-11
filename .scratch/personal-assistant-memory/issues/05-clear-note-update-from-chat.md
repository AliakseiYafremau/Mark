# 05 — Clear Note Update from Chat

**What to build:** during a Chat, the Assistant can update an existing Note when the target Note and intended change are clear, then show the successful update as a visible Assistant action in the conversation.

**Blocked by:** 04 — Runtime for Pending Assistant Interactions

**Status:** done

- [x] The Assistant can update a Note from Chat when a single target Note is clearly identified from the request and note search.
- [x] A successful chat-driven Note update persists to the shared Note collection without going through the manual Notes list flow.
- [x] Every successful chat-driven Note update is surfaced as a visible system event in the Chat history.

## Closure

- Implemented inside the issue `03` chat-action slice instead of landing as a separate code change.
- Verified by the clear-update application test on 2026-08-10.
