# Personal Assistant Memory Compose Migration

Status: done

## Problem Statement

Before this migration, the Android presentation layer was implemented as a single view-built Activity that manually assembled the app shell, Chat, Notes list, and Settings screens. That structure made the new mobile-first UI direction expensive to implement and kept screen state tightly coupled to one class. The migration replaces that path with Compose while preserving the existing application and domain behavior behind the presentation layer.

## Completion

All five migration issues are `done`. [Compose 05](issues/05-remove-view-ui-and-verify-compose-migration.md) records the source audit, removal of obsolete presentation helpers, the small-screen editor fix, Activity/Room integration coverage and final debug/release tests and APK builds. This completes the presentation migration; the separate main-project design task 13 remains open. Verification uses Robolectric and does not claim a manual device/emulator or pixel-level visual review.

## Solution

Rebuild the Android presentation layer on Jetpack Compose with Material 3 as the base UI library, using the new assistant-first shell and screen behavior already discussed. Chat remains the principal surface. The Chat list opens from an upper-left action into a drawer. Notes opens from an upper-right action as a full surface, while Settings opens from an upper-right action as a centered modal window over the current surface. Screen state is split across dedicated ViewModels for Chat, Notes, and Settings, while a lightweight shell ViewModel owns only main-surface selection and shell-level UI state. Existing application services remain the behavioral seam behind the new UI.

## User Stories

1. As a user, I want the Android UI to feel like a modern assistant app, so that the product matches the intended chat-first experience.
2. As a user, I want Chat to remain the principal window, so that the product feels assistant-first rather than notes-first.
3. As a user, I want to open the Chat list from the upper-left action, so that switching chats feels like a focused navigation action instead of a persistent secondary panel.
4. As a user, I want to open Notes and Settings from visible upper-right actions, so that secondary surfaces do not compete with the active Chat.
5. As a user, I want the transcript to look and behave like a real chat, so that assistant interaction does not feel like a stack of generic cards.
6. As a user, I want assistant actions in Chat to remain visible in the conversation, so that memory behavior stays transparent.
7. As a user, I want reminder-origin Chats to remain distinguishable, so that I understand why a new Chat appeared.
8. As a user, I want the Compose UI to keep the same assistant behavior already defined by the product spec, so that the migration changes presentation rather than rewriting product rules.
9. As a user, I want the Notes screen to remain a full separate surface, so that I can inspect and edit memory outside the Chat.
10. As a user, I want manual and assistant-created Notes to remain unified in one list, so that memory stays in one place.
11. As a user, I want Note Source to stay visible while editing, so that provenance remains clear.
12. As a user, I do not want Note Source to be editable, so that provenance remains informational rather than mutable.
13. As a user, I want the Notes editor to keep focus on text and tags, so that reminder behavior stays outside the manual Notes workflow in V1.
14. As a user, I do not want reminder fields shown in the Notes screen, so that the manual memory surface stays narrow and predictable.
15. As a user, I want Settings to open as a centered modal window over the current surface, so that configuration feels lightweight and available from anywhere.
16. As a user, I want theme and locale controls to apply immediately, so that appearance changes feel direct and global.
17. As a user, I want provider configuration to save immediately as I change supported provider settings, so that the Settings modal behaves like a live control surface rather than a draft form.
18. As a user, I want light and dark themes to use the same layout and interaction model, so that theme choice does not change how the app works.
19. As a user, I want the dark theme to remain readable with high-contrast controls, so that important actions and selectors are visible on dark surfaces.
20. As a user, I want background shell content to become non-interactive while Settings is open, so that the modal state is unambiguous.
21. As a developer, I want the presentation layer to be easier to evolve after this migration, so that later UI tasks do not require large rewrites of one Activity.
22. As a developer, I want Compose screens to be split by responsibility, so that Chat, Notes, Settings, and shell concerns can evolve without colliding in one file.
23. As a developer, I want screen state to live in dedicated ViewModels, so that Compose rendering stays driven by explicit UI state rather than Activity fields.
24. As a developer, I want shell navigation state to stay separate from screen data state, so that drawer visibility and surface switching do not become entangled with Notes or Chat behavior.
25. As a developer, I want to keep application services as the highest useful behavior seam, so that the UI migration does not force unnecessary changes into domain or application layers.
26. As a developer, I want to rely on Material 3 as the base UI library, so that standard Android UI structure can be assembled without inventing a custom design system first.

## Implementation Decisions

- The Android presentation layer is rebuilt on Jetpack Compose.
- Material 3 is the base UI library for scaffolds, drawers, app bars, fields, dialogs, and standard controls.
- The migration targets the new UI behavior directly rather than first reproducing the current View-based UI one-to-one.
- The migration is presentation-led. Existing application and domain behavior remain the source of truth unless a stated Settings behavior change requires a presentation-facing adjustment.
- The app shell is modeled explicitly in Compose rather than assembled from ad hoc view trees.
- `Chat` and `Notes list` remain the two primary main-body application surfaces.
- `Settings` remains a global application surface presented as a modal window over the current main-body surface.
- Chat remains the principal surface in the shell.
- The Chat list is opened from an upper-left shell action and presented through a drawer-based interaction.
- Notes and Settings are opened from visible upper-right shell actions.
- Notes is shown as a separate full-screen surface rather than a peer control embedded in Chat.
- Settings is shown as a centered modal window over the current main surface, with blur and a light dim overlay on the background.
- `MainActivity` becomes a thin Android host that creates dependencies and calls `setContent`.
- A shell-level ViewModel owns only shell state such as the selected main surface, drawer visibility, and whether the Settings modal is open. It does not own Notes, Chat transcript, or Settings form data.
- Separate screen ViewModels are introduced for Chat, Notes, and Settings.
- The Chat screen ViewModel owns chat list data, selected Chat, transcript state, composer state, send-message state, and related user actions.
- The Notes screen ViewModel owns note listing, selected Note, editor state, create/update/delete flows, and manual Notes screen status messages.
- The Settings screen ViewModel owns provider configuration fields, provider-specific model options, and global appearance controls.
- Presentation state is grouped by screen rather than kept as mutable fields directly on the Activity.
- Compose routes or top-level screen functions are introduced for Chat, Notes, and Settings, with smaller composables beneath them for shell and local composition.
- The shell is implemented without Navigation Compose in the first iteration. Main-surface switching and modal visibility are handled by explicit shell state rather than a navigation graph.
- The Chat drawer is built with the standard Compose drawer pattern rather than a custom drawer framework.
- The transcript is rendered as message-oriented chat UI rather than a flat text block.
- Assistant messages, user messages, and visible assistant/system events remain visually distinct in the transcript.
- The Notes surface uses one shared editor for create and edit flows, consistent with the existing product spec.
- Note Source remains visible in the Notes editor as a read-only presentation field.
- Reminder metadata and reminder editing controls are not displayed in the manual Notes screen.
- Theme and locale controls save and apply immediately from the Settings surface.
- Provider selection, provider-specific model selection, and provider API key changes save immediately from the Settings surface.
- The Settings surface exposes supported providers and provider-specific model suggestions. As implemented in the later model-catalog task 17, the model ID also remains manually editable.
- Provider-specific fields that are not required for the selected provider are hidden rather than shown as disabled placeholders.
- The Settings modal can be opened from both Chat and Notes without changing the selected main surface.
- While the Settings modal is open, all shell content behind it, including the top bar, is blurred and non-interactive.
- Light and dark themes share the same shell structure, control placement, and interaction model.
- The first Compose migration uses Material 3 defaults plus local styling decisions. It does not introduce a custom token system as a prerequisite.
- The migration order is shell first, then Chat, then Notes, then Settings modal content, then removal of the old View-built presentation path.
- The old View-based presentation code is deleted only after the Compose path covers the full user-facing flow.

## Testing Decisions

- Good tests verify observable behavior through the highest useful seam and avoid asserting Compose implementation details such as exact composable structure, internal state wiring, or recomposition patterns.
- Existing application service boundaries remain the highest-value behavior seam for product logic:
  - `AssistantChatService` for Chat behavior;
  - `NotesService` for manual Notes behavior;
  - `SettingsService` for configuration behavior;
  - `ReminderService` for reminder-driven Chat creation.
- The Compose migration should add presentation-focused tests only where screen behavior is user-visible and not already protected at the application boundary.
- The shell should be tested for observable navigation behavior: Chat as default principal surface, drawer opening behavior, switching to Notes, returning from Notes to Chat, and opening and dismissing the Settings modal.
- Chat presentation tests should focus on observable transcript rendering states, composer enabled/disabled states, and selection-driven chat switching behavior.
- Notes presentation tests should focus on observable list/editor behavior, read-only Note Source, and absence of reminder controls.
- Settings presentation tests should focus on observable modal behavior, immediate theme/locale behavior, provider-specific supported-option behavior, and hidden irrelevant provider fields.
- Application-level tests remain the primary protection for business rules; the migration should not duplicate those rules in lower-level UI tests unless a presentation-only behavior needs explicit protection.
- Because the current repository already tests behavior around application services, new tests for this migration should stay narrow and target shell and screen presentation behavior that did not exist in the old View-based UI.

## Out of Scope

- Rewriting domain models for Chat, Note, Reminder, or Settings
- Introducing Navigation Compose in the first migration slice
- Introducing a custom design token system before the Compose shell is working
- Reworking reminder semantics beyond the already-approved V1 behavior
- Changing the note model or assistant tool-calling model
- Adding new product surfaces beyond Chat, Notes list, and Settings
- Cross-device sync
- Additional reminder delivery channels
- Per-screen or per-chat theme or locale settings
- Rich text editing for Notes
- Manual reminder editing in the Notes screen
- Splitting application services into new internal ports solely for the UI migration

## Further Notes

- This spec is a presentation migration spec, not a replacement for the main Personal Assistant Memory V1 product spec.
- The migration is intentionally structured so that the presentation layer can change significantly while the application and domain layers remain stable.
- Compose is being adopted to support the new shell and interaction model, not as an end in itself.
- The main architectural payoff of this migration is not just a different widget toolkit; it is the separation of shell state from screen state and the breakup of a single oversized Activity into stable presentation responsibilities.
