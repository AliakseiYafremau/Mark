# Personal Assistant Memory V1

Status: ready-for-agent

## Problem Statement

The user needs a personal AI assistant for everyday life, not just a note store. A plain chat assistant forgets important context and commitments, while a plain note app cannot actively use saved knowledge during conversation or remind the user at the right time. The user needs an assistant that maintains editable memory, saves useful information from conversation, recalls that information in context, and proactively raises one-time reminders inside the app.

## Solution

Build a `task-first` personal AI assistant with chat as the primary interface, a shared memory model for notes/facts/reminders, and a separate memory list screen. The assistant can save useful memory on its own, ask for confirmation when uncertain, explicitly tell the user what it saved, use saved memory while answering, and start a new in-app chat when a timed reminder becomes due.

## User Stories

1. As a user, I want to chat with a personal assistant, so that the product feels conversational rather than form-driven.
2. As a user, I want the assistant to remember useful facts about me, so that I do not have to repeat stable context.
3. As a user, I want the assistant to remember commitments and plans, so that I can rely on it not to forget important things.
4. As a user, I want the assistant to save useful context from a conversation, so that relevant details are available later.
5. As a user, I want the assistant to ask before saving uncertain information, so that memory does not fill with noise.
6. As a user, I want the assistant to explicitly tell me when it saved something, so that memory behavior is transparent.
7. As a user, I want to add my own notes into the same memory system, so that manual notes and assistant-saved facts live together.
8. As a user, I want saved entries to be editable, so that I can correct or refine what is stored.
9. As a user, I want assistant-generated tags on saved entries, so that the assistant can reliably retrieve them later.
10. As a user, I want to edit those tags, so that I can correct bad indexing.
11. As a user, I want the assistant to use memory during chat, so that answers reflect my known context.
12. As a user, I want the assistant to mention remembered constraints when they materially affect the answer, so that I can trust why it answered that way.
13. As a user, I want the assistant to stay quiet about memory when it is not important, so that replies are not cluttered.
14. As a user, I want to ask what I have today, so that the assistant can recall relevant reminders.
15. As a user, I want to ask for advice like a recipe, so that the assistant can adapt the answer to saved facts like allergies.
16. As a user, I want reminders to be represented as ordinary memory entries with time, so that the system stays simple and unified.
17. As a user, I want reminder time to be structured, so that reminders fire reliably.
18. As a user, I want reminders to be one-time events, so that the first version stays predictable.
19. As a user, I want the assistant to proactively start a new chat when a reminder is due, so that reminders feel assistant-driven.
20. As a user, I want proactivity to be limited to timed reminders, so that the assistant does not interrupt me based on vague relevance.
21. As a user, I want the assistant to close a reminder after it fires, so that old reminders do not stay active forever.
22. As a user, I want to see all saved memory entries in a separate list, so that memory is inspectable outside chat.
23. As a user, I want the memory list to show reminder state, so that I can tell what is active and what is already closed.
24. As a user, I want to edit assistant-saved entries after the fact, so that I stay in control of my memory.
25. As a user, I want settings for my LLM credentials and assistant behavior, so that I can configure the assistant to work for me.
26. As a user, I want to provide my own API key, so that the app does not depend on a bundled paid service.
27. As a user, I want the app to remain local-first, so that my stored memory lives on my device.
28. As a user, I want day-one usefulness with a small number of entries, so that I get value immediately.
29. As a user, I want natural-language interaction instead of browsing manually, so that recall feels easier than searching notes.
30. As a user, I want one shared memory model instead of separate fact/note/reminder silos, so that the assistant behavior stays coherent.

## Implementation Decisions

- The product is `assistant-first` and `task-first`, not `knowledge-base-first`.
- The primary interface is chat; `memory list` and `settings` are secondary screens.
- There is one base memory entity for user notes, assistant-saved facts, and reminders.
- Every memory entry has required `text`.
- Entries may have assistant-generated tags used as retrieval hints rather than as the primary user-facing organization system.
- Tags are created by the assistant first; the user may edit them.
- A reminder is not a separate domain object. It is a memory entry with structured reminder time.
- Reminder time must be stored in a structured field, not inferred only from free text.
- Reminder behavior in V1 is single-shot only.
- After firing, a reminder is automatically closed by the assistant.
- The reminder state model in V1 should stay minimal; `active` and `done` are sufficient unless dismissal is explicitly required by UI.
- The assistant may auto-save `profile + commitments + useful context`.
- If the assistant is not confident a memory is worth storing, it asks for confirmation before saving.
- Every successful save is explicitly surfaced in chat as a visible assistant action.
- Recall behavior is mixed: usually silent, but important constraints, plans, and reminders are surfaced explicitly when materially relevant.
- Proactive behavior is restricted to timed reminders only.
- Proactive behavior appears as a new chat initiated by the assistant inside the app.
- Push delivery may be added as a transport for the proactive reminder, but the product behavior is defined by the in-app new-chat reminder, not by push itself.
- The memory list is a projection of the same memory store used by chat and reminders; it should not fork into a separate model.
- Settings should at minimum cover user LLM configuration and assistant controls relevant to memory/reminder behavior.
- Seams should be introduced at the highest level possible around assistant turn handling rather than around low-level storage or UI details.

## Testing Decisions

- Good tests should verify external behavior at the assistant boundary, not implementation details like prompt wording or storage internals.
- The highest-value seam to test is the conversation boundary:
  - user message in
  - assistant response out
  - memory save side effects
  - reminder scheduling side effects
  - proactive reminder chat creation
- Memory tests should verify:
  - explicit save visibility in chat
  - confirmation when save confidence is low
  - correct retrieval use in later answers
  - user edits remain reflected in later recall
- Reminder tests should verify:
  - structured time creation
  - reminder fires at the due moment
  - proactive reminder appears as a new assistant chat
  - reminder is closed after firing
- Memory list tests should verify:
  - entries from both user and assistant appear in one unified list
  - reminder status is visible
  - edits from the list affect later assistant behavior
- Settings tests should verify:
  - missing or invalid API key behavior
  - model/provider configuration is respected
  - notification/reminder configuration affects proactive delivery behavior
- Because this workspace is greenfield, test style should start at high-level behavior and only then add narrower module tests where the seam needs protection.

## Out of Scope

- Photos as first-class input
- PDF or document ingestion
- Audio ingestion
- Calendar integration
- External service integrations beyond future experimentation
- Sync across devices or services
- General-purpose second-brain features
- Rich long-form document editing
- Broad proactive assistant interventions based on vague relevance
- Repeating reminders
- Complex taxonomy or controlled tag systems
- Separate fact/note/reminder domain models

## Further Notes

- The product promise is immediate usefulness with a small memory corpus.
- The key UX tension is trust: the assistant must feel helpful without feeling intrusive or opaque.
- The main product risk in V1 is noisy memory. The combination of explicit save visibility, ask-when-unsure behavior, and constrained proactivity is the chosen control.
- The strongest simplification is the unified memory-entry model. It should be preserved unless real usage proves it inadequate.
