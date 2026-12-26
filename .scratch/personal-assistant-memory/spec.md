# Personal Assistant Memory V1

Status: ready-for-agent

## Subsequent requirements — 2026-12-26

The [final Assistant behavior specification](../assistant-behavior/spec.md) supersedes older requirements below where explicitly stated: Q6 allows explicitly authorized important-fact updates, Q21 allows proactive conversations grounded in saved plans and commitments, and Q22 allows inferred reminders for clearly stated upcoming obligations. Q24–Q28 constrain initiative to existing reminders with a new Chat per occurrence and no frequency caps or quiet hours. Q23 allows immediate single-note deletion only when undo exists; current irreversible deletion still requires confirmation. Q29–Q30 allow useful personal information to be saved autonomously and require reminders to begin with concrete assistance. After preparing the documentation, the user authorized connecting those texts to the three existing runtime scenarios. The runtime now selects packaged instructions by LlmRequest.purpose; tools and product capabilities are unchanged, and no agent tests are added. Older broader proactivity restrictions do not exclude initiative through the existing reminder mechanism. These were instruction-level changes, not evidence of full implementation at that stage. Tasks 14–16 were subsequently implemented and closed in the scope described below.

## Accepted memory scope — 2026-12-26

[Q1–Q3](memory-recall-design.md) establish assistant-managed memory with all current tags, broad text/tag recall, ranked pages and several attempts. Semantic associations, canonical wording and translations are supplied by the Assistant; embeddings and a separate fact schema are not required. Current runtime tools and limitations are recorded in [status](../../docs/status.md). The Assistant's comma-separated tool tag lists support multiword tags; the existing manual editor still uses space-separated input. Tasks 14–16 are done in this agreed scope; real-model quality remains unverified.

## Problem Statement

The user needs a local-first personal assistant that stays useful across chats without turning into a generic note database. A plain chat assistant forgets stable facts, plans, and commitments, while a plain notes app cannot actively use stored knowledge during conversation or proactively raise reminders in the same conversational surface.

## Solution

Build an assistant-first application with Chat as the main surface, Notes as shared memory across chats, and a separate Notes list and Settings screen. The Assistant treats Notes as its external long-term memory, stores semantically useful facts instead of raw chat events, recalls relevant Notes during a Chat, saves or updates Notes from the conversation, asks for confirmation when a save, update, or delete action is uncertain or destructive, and starts a new reminder-origin Chat when a Note with Reminder Time becomes due.

## User Stories

1. As a user, I want Chat to be the primary surface, so that the product feels like an assistant instead of a form-based notes app.
2. As a user, I want Notes to be available across chats, so that I do not have to repeat stable context in every new conversation.
3. As a user, I want the Assistant to recall relevant Notes while answering, so that replies reflect my stored context.
4. As a user, I want the Assistant to stay quiet about recalled Notes when they are not materially relevant, so that replies do not become noisy.
5. As a user, I want the Assistant to mention recalled constraints when they materially change the answer, so that I can trust the response.
6. As a user, I want the Assistant to save useful facts, commitments, and context from conversation, so that important details are available later.
7. As a user, I want the Assistant to show visible save or update actions in Chat, so that memory behavior stays transparent.
8. As a user, I want the Assistant to ask for confirmation when a save is uncertain, so that Notes do not fill with noise.
9. As a user, I want the Assistant to find the right Note by text or tags when I ask to change one in Chat, so that I can work naturally.
10. As a user, I want the Assistant to ask me to clarify when several Notes match a requested change, so that the wrong Note is not modified.
11. As a user, I want the Assistant to update a Note from Chat when my request is clear, so that I can manage memory conversationally.
12. As a user, I want the Assistant to delete a Note from Chat only after confirmation, so that destructive actions are controlled.
13. As a user, I want manually created Notes and assistant-created Notes to live in the same model, so that memory stays unified.
14. As a user, I want each Note to carry its origin, so that I can tell what I created and what the Assistant created.
15. As a user, I want Notes to support tags, so that the Assistant can retrieve them more reliably later.
16. As a user, I want the Assistant to create or suggest tags, so that I do not have to organize everything manually.
17. As a user, I want the Assistant to store the lasting fact from what I said instead of the literal chat wording, so that saved memory stays useful later.
18. As a user, I want the Assistant to ignore greetings and other chat noise when deciding what to save, so that Notes do not fill with useless events.
19. As a user, I want saved Notes to use a short canonical fact style, so that future recall and update behavior stays reliable.
20. As a user, I want the Assistant to prefer one small Note per fact unless several details naturally belong together, so that memory stays easy to recall and update.
21. As a user, I want the Assistant to merge ordinary contradictions by updating an existing Note, so that memory does not fork into duplicates.
22. As a user, I want the Assistant to ask before overwriting serious identity facts, hard constraints, or durable preferences, so that important memory changes stay safe.
23. As a user, I want tags to stay flexible instead of coming from one fixed catalog, so that the Assistant can cover many subjects.
24. As a user, I want tags to be normalized into short reusable forms, so that different phrasings still lead to the same memory later.
25. As a user, I want the Assistant to add a few helpful tags to most saved Notes, so that relevant memory can be found by topic as well as wording.
26. As a user, I want note recall to search by note text, tags, and normalized fact phrasing, so that relevant memory can still be found when I ask in different words.
27. As a user, I want the Assistant to use a recall-oriented note tool instead of a generic free-text search, so that memory retrieval is tuned for answering well.
28. As a user, I want to edit assistant-created tags in the Notes list, so that I stay in control of my memory.
29. As a user, I want a separate Notes list screen, so that I can inspect memory outside Chat.
30. As a user, I want to create a Note manually from the Notes list, so that I can store information without going through Chat.
31. As a user, I want to edit a Note manually from the Notes list, so that I can correct or refine stored information.
32. As a user, I want to edit text and tags through one shared Note editor, so that manual create and manual edit feel like one workflow instead of two separate tools.
33. As a user, I want tags in the Notes list to be simple single-word tags entered in one space-separated field, so that manual tagging stays lightweight in V1.
34. As a user, I want assistant-created Notes to remain manually editable from the Notes list, so that memory stays under my control after creation.
35. As a user, I want Note Source to stay visible while editing, so that I can still see whether a Note came from me or from the Assistant.
36. As a user, I want manual Notes CRUD to work without editing Reminder Time yet, so that the first Notes slice stays focused.
37. As a user, I want manual Notes CRUD to stay focused on text and tags without showing reminder data in the Notes screen, so that reminder behavior remains assistant-driven in V1.
38. As a user, I want to delete a Note manually from the Notes list, so that I can remove memory directly.
39. As a user, I want reminders to be represented as Notes with Reminder Time, so that the model stays simple.
40. As a user, I want Reminder Time to be structured, so that due reminders can be detected reliably.
41. As a user, I want reminder state to stay minimal, so that reminder behavior remains predictable in V1.
42. As a user, I want a reminder to become done after it fires, so that old reminders do not remain active forever.
43. As a user, I want a due reminder to start a new Chat, so that reminders feel assistant-driven rather than mixed into an unrelated conversation.
44. As a user, I want reminder-origin Chats to be distinguishable from normal Chats, so that the product can explain why the conversation appeared.
45. As a user, I want the Assistant to post the first reminder message in the new reminder-origin Chat, so that the reminder arrives in the same conversational style as normal use.
46. As a user, I want the app to persist my LLM credentials and model configuration, so that I can use my own provider setup.
47. As a user, I want global theme and locale settings, so that the UI can support different visual themes and languages over time.
48. As a user, I want the first version of Settings to stay small, so that setup remains clear and focused on the core assistant experience.
49. As a user, I want the app to remain local-first, so that my Notes and settings stay on my device.
50. As a user, I want immediate usefulness with a small number of Notes, so that I get value on day one.

## Implementation Decisions

- The product is assistant-first and chat-centered, not notes-first.
- The primary application surfaces are `Chat`, `Notes list`, and `Settings`.
- The base memory object is `Note`. Do not introduce a separate `Memory Entry` concept in V1.
- A `Reminder` is a `Note` with `Reminder Time`; it is not a separate entity.
- `Note` includes `id`, `text`, `tags`, `source`, `reminderTime`, `reminderState`, `createdAt`, and `updatedAt`.
- `Note` is the Assistant's external long-term memory in V1. The Assistant should store semantically useful, durable facts there rather than raw conversational events.
- Memory-worthy content includes identity facts, preferred naming, durable preferences, hard constraints, recurring plans or goals, commitments, and other personal context that is likely to change future answers.
- Chat noise such as greetings, one-off phrasing, and low-value conversational events should not be stored as Notes.
- The stored `Note.text` should use a short canonical fact style that is easy to recall and update later, for example a concise fact label plus value rather than a raw quote from chat.
- The default memory granularity is one small fact per Note. Closely related details may share one Note only when they naturally belong together and improve later retrieval.
- `Note Source` distinguishes whether a `Note` was created by the user or by the Assistant.
- Tags remain free-form in domain scope, but they should be normalized into short reusable terms. There is no single global tag catalog in V1.
- Assistant-created Notes should usually include a small number of helpful tags when tags improve future retrieval. Tags support retrieval but do not replace a well-written `Note.text`.
- `Reminder State` is minimal in V1: `active` or `done`.
- `Chat` stores its message history, a `Chat Origin`, and a reference to the triggering `Note` when the Chat was created by a Reminder.
- `Chat Origin` distinguishes user-started Chats from reminder-started Chats.
- A new user-started `Chat` is created with the existing time-based placeholder title, then renamed once after the first user message using a short title derived from that message.
- A reminder-started `Chat` uses the triggering reminder note text as its title.
- `Message` includes both speaker role and message kind.
- `Message` kind is modeled explicitly so that plain text, confirmation steps, and system-visible events can appear in the Chat history without overloading plain assistant text.
- `AssistantChatService` is the main user-driven orchestration service. It handles Chat turns, Note recall, LLM interaction, assistant-created Note changes, clarification on ambiguous matches, and confirmation flows for destructive actions.
- Contextual Note recall in Chat stays tool-driven in V1. The LLM decides when to call the note-recall tool, and `AssistantChatService` does not prefetch Notes before that decision.
- `NotesService` is the application boundary for the Notes list screen. It owns manual `list`, `get`, `create`, `update`, and `delete` behavior for Notes.
- `ReminderService` is separate from `AssistantChatService`. It handles due reminders, starts a new reminder-origin Chat, posts the initial reminder message, and closes the triggering Reminder.
- The UI must not use repositories directly. Presentation calls application services, and repositories remain behind application ports.
- Ports are introduced only at external boundaries in V1.
- The external ports are `ChatRepository`, `NoteRepository`, `SettingsRepository`, `LlmGateway`, `Clock`, `IdGenerator`, and a reminder scheduling or due-reminder port.
- Internal ports between application collaborators are intentionally deferred. The first version keeps orchestration logic inside `AssistantChatService` rather than splitting it into many internal interfaces.
- Note lookup for chat-driven edits and deletes uses text and tags first. If multiple Notes match, the Assistant asks the user to clarify before changing anything.
- Contextual Note recall in Chat uses a dedicated recall-oriented note tool instead of a generic search API. The recall tool searches note text, tags, and normalized fact phrasing and returns ranked matching Note data to the LLM as internal context.
- The recall tool contract should support at least a main query plus optional extracted keywords, optional tag hints, and a result limit so the Assistant can retrieve relevant Notes without dumping the whole note store.
- Contextual Note recall is silent by default. The Assistant should not mention the fact that it searched Notes unless the remembered content materially changes the answer.
- Ordinary contradictions should be resolved by updating an existing Note rather than creating a duplicate. Overwrites of serious identity facts, hard constraints, and durable preferences should require explicit user confirmation.
- The Assistant may update a Note from Chat when the target Note is clear.
- The Assistant may delete a Note from Chat only after explicit confirmation.
- Manual Note creation, editing, and deletion happen in the Notes list screen.
- Task 02 uses one shared Note editor for manual create and manual edit rather than separate flows.
- In task 02, manual Note editing is limited to `text` and `tags`.
- In task 02, tags are entered as one space-separated field because V1 tags are single-word tags.
- Assistant-created Notes remain manually editable in the Notes list; `Note Source` is visible provenance, not an editing restriction.
- In task 02, `Reminder Time` is not manually editable from the Notes list.
- In task 02, reminder data is not exposed in the Notes list UI; reminder creation and reminder visibility stay outside this manual Notes slice.
- Assistant-generated tags are allowed; the user can edit those tags later in the Notes list.
- Reminder-driven behavior is limited to creating a new Chat and posting the reminder there. Additional delivery controls are out of scope for this slice.
- Settings in V1 cover LLM/provider configuration plus global theme and locale. Reminder delivery controls and configurable memory-behavior controls are not included in this first slice.
- V1 Settings support only the fixed provider catalog needed by the current app runtime. Provider-specific model and API key values are remembered per provider, while theme and locale remain global.
- The `Preview` provider stays lightweight in V1: it does not require stored model or API key values, and the Settings UI does not expose a model input for it.
- Theme and locale changes always save immediately. If a non-Preview provider is incomplete, the app keeps the previous valid LLM configuration for that provider and reports that the LLM portion was not saved.
- The first UI foundation includes an app shell, semantic theme tokens, localized string catalogs, a global locale switcher, and a global theme switcher.

## Testing Decisions

- Good tests should verify external behavior at the highest useful seam, not internal method calls, prompt wording, or storage implementation details.
- The highest-value seam for assistant behavior is the application boundary around `AssistantChatService`: user message in, assistant response out, and visible side effects on Chats and Notes.
- The highest-value seam for reminder behavior is the application boundary around `ReminderService`: due reminder in, new reminder-origin Chat plus closed Reminder out.
- `NotesService` should be tested through observable CRUD behavior for the Notes list, not repository interaction details.
- The highest-value seam for task 02 stays at the application boundary around `NotesService`, with presentation tests focused only on observable Notes screen behavior such as the shared editor contract, space-separated tags, and absence of reminder controls.
- High-value Assistant Chat tests should cover:
  - recalling relevant Notes during a Chat;
  - saving a durable fact in canonical form instead of preserving raw chat wording;
  - refusing to save greetings or other low-value conversational noise as memory;
  - generating normalized tags that improve future retrieval without depending on one fixed vocabulary;
  - using recalled Notes as internal context rather than noisy visible retrieval steps;
  - explicitly surfacing a materially important remembered constraint or reminder in the reply;
  - staying silent about memory when it is not materially relevant;
  - recalling a Note when the user's later wording differs from the wording used when the Note was saved;
  - visible save or update actions in Chat;
  - updating an existing Note instead of duplicating a contradiction when the change is ordinary;
  - requiring confirmation before overwriting a serious identity fact, hard constraint, or durable preference;
  - confirmation when a save is uncertain;
  - clarification when multiple Notes match an edit request;
  - confirmation before deleting a Note from Chat.
- High-value Reminder tests should cover:
  - a Note with Reminder Time being treated as a Reminder;
  - a due Reminder starting a new reminder-origin Chat;
  - the initial assistant reminder message appearing in that Chat;
  - the Reminder being marked done after firing.
- High-value Notes list tests should cover:
  - unified listing of user-created and assistant-created Notes;
  - manual create, update, and delete flows through one shared editor;
  - tag editing from one space-separated field;
  - manual editing of assistant-created Notes;
  - absence of reminder controls or reminder metadata in the Notes screen.
- High-value Settings tests should cover:
  - saving and loading LLM/provider configuration;
  - saving and loading global theme and locale;
  - missing or invalid LLM configuration behavior at the application boundary.
- Because the repository is still greenfield, test design should begin with application-level behavior tests and add narrower unit tests only where a specific rule needs protection.

## Out of Scope

- Separate domain models for notes, facts, and reminders
- Repeating reminders
- Manual editing of Reminder Time from the Notes list in task 02
- Additional reminder delivery controls
- Push delivery channels
- Configurable memory-behavior settings
- A single fixed global tag vocabulary
- A separate structured fact schema beyond `Note.text + tags`
- Per-screen or per-chat theme settings
- Per-screen or per-chat locale settings
- Calendar integration
- External service integrations beyond LLM provider configuration
- Cross-device sync
- Rich document editing
- Photo, audio, PDF, or document ingestion
- Broad proactive assistant behavior beyond due reminders
- Complex taxonomy systems beyond simple Note tags

## Further Notes

- The core simplification of V1 is that `Note` remains the only memory object, and Reminder behavior is modeled through `Reminder Time` and `Reminder State`.
- The memory policy for V1 is semantic rather than event-based: preserve the durable user fact, not the literal chat action that revealed it.
- The main trust controls in V1 are visible Chat actions, clarification on ambiguous Note matches, and confirmation before destructive changes.
- The first architectural seam should stay high: orchestrate behavior through application services and keep both adapters and presentation thin.
