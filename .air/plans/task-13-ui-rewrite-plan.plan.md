## 1. Goal

Implement task 13 as a substantial Android UI rewrite that gives Chat, Notes, and Settings one coherent mobile-first visual system and interaction model while preserving the existing application/domain boundaries.

## 2. Approach

The current UI is concentrated in one imperative activity with hand-built `View` trees, ad hoc layout assembly, and a recursive color pass in `applyTheme()` in `src/presentation/MainActivity.kt:101-166`, `src/presentation/MainActivity.kt:169-237`, and `src/presentation/MainActivity.kt:545-588`. A real task-13 rewrite should not keep adding styling conditionals inside that file. Instead, split presentation into a small design system plus per-screen builders, keep `MainActivity` as orchestration only, and preserve the current service wiring from `src/app/AppBootstrap.kt:23-77` so application behavior stays stable.

This approach is preferable to a cosmetic pass because the issue explicitly asks for shared app-shell hierarchy, shared design tokens, and common interaction patterns across all three surfaces (`.scratch/personal-assistant-memory/issues/13-ui-design-implementation.md:1-12`). It is also preferable to a full architecture rewrite because the repo already codifies that presentation should call services and not repositories directly (`.scratch/personal-assistant-memory/spec.md:64-95`, `docs/adr/0002-chat-and-notes-service-boundaries.md`).

## 3. File Changes

- Modify `build.gradle.kts:1-64`
  - Add the Android UI dependencies required by the chosen rewrite path and test support for presentation verification. Today the module has Room plus unit-test libs only.
- Modify `src/presentation/MainActivity.kt:32-641`
  - Reduce the activity from a monolithic screen builder to a coordinator that owns lifecycle, state refresh, navigation selection, and service calls.
- Modify `src/presentation/Strings.kt:5-106`
  - Add new labels needed by the rewritten shell, screen sections, empty states, helper text, and error/status copy.
- Modify `src/presentation/NotePresentation.kt:10-42`
  - Keep reminder formatting logic but adapt any UI-facing metadata helpers needed by the new Notes presentation.
- Create `src/presentation/UiTheme.kt`
  - Centralize semantic theme tokens for colors, spacing, typography intent, component radii, and state colors instead of the current hard-coded values in `applyTheme()`.
- Create `src/presentation/UiComponents.kt`
  - Shared builders/helpers for section headers, primary/secondary buttons, labeled fields, status banners, list rows, chips, and shell containers.
- Create `src/presentation/AppShell.kt`
  - Encapsulate the top-level app shell and screen switching structure now embedded in `MainActivity.buildRootView()` and `buildBottomNavigation()`.
- Create `src/presentation/ChatScreenView.kt`
  - Own the Chat surface layout now built in `MainActivity.buildChatScreen()` and rendered through `refreshChats()` / `renderChat()`.
- Create `src/presentation/NotesScreenView.kt`
  - Own the Notes list + editor surface now built in `MainActivity.buildNotesScreen()` and populated via `refreshNotes()`, `loadNote()`, and `clearNoteEditor()`.
- Create `src/presentation/SettingsScreenView.kt`
  - Own the Settings layout now built in `MainActivity.buildSettingsScreen()` and refreshed via `refreshSettings()`.
- Create `tests/unit/presentation/UiThemeTest.kt`
  - Lock semantic theme token behavior for light/dark/system mapping and critical component-state colors.
- Create `tests/unit/presentation/MainActivityUiTest.kt` or `tests/unit/presentation/AppShellTest.kt`
  - Add Robolectric-level presentation tests for shell navigation, screen visibility, and rewritten UI invariants.
- Modify `.scratch/personal-assistant-memory/issues/13-ui-design-implementation.md:1-12`
  - After implementation and verification, mark the task done, check completed items, and append closure notes per repo tracker convention.

## 4. Implementation Steps

### Task 1: Define the rewrite boundary and presentation primitives

1. In `build.gradle.kts:1-64`, add only the UI dependencies actually needed for the rewrite and corresponding test support. Keep the dependency set tight and aligned with the selected Android UI path.
2. Create `src/presentation/UiTheme.kt` with semantic tokens that replace the current raw color selection in `src/presentation/MainActivity.kt:545-554`. Include app background, surface, foreground, muted text, input surface, active nav state, destructive state, and success/info state.
3. Create `src/presentation/UiComponents.kt` with reusable builders for labeled inputs, section titles, shell containers, pill/tab buttons, status banners, list rows, metadata rows, and action rows. Keep them presentation-only and free of service logic.
4. Extend `src/presentation/Strings.kt:23-104` with the missing strings for section headers, helper copy, empty states, and interaction hints introduced by the rewrite.

### Task 2: Extract the app shell and navigation hierarchy

1. Create `src/presentation/AppShell.kt` to own the root layout currently assembled in `src/presentation/MainActivity.kt:101-121` and `src/presentation/MainActivity.kt:239-249`.
2. Move bottom navigation selection visuals and screen-level hierarchy into the shell so Chat, Notes, and Settings all render inside one consistent surface/frame.
3. Refactor `src/presentation/MainActivity.kt:82-94` and `src/presentation/MainActivity.kt:495-499` so the activity creates the shell, binds callbacks, and toggles selected screen state rather than manually hiding unrelated views.
4. Ensure the app shell exposes a stable place for localized title/state messaging currently spread across `refreshAll()` and `refreshLocalizedText()` in `src/presentation/MainActivity.kt:252-281`.

### Task 3: Rewrite the Chat surface around chat-first mobile UX

1. Create `src/presentation/ChatScreenView.kt` to replace `src/presentation/MainActivity.kt:124-167` and isolate Chat layout concerns from the activity.
2. Rebuild the Chat surface with an explicit hierarchy: assistant status/banner, chat list picker, transcript surface, and anchored composer row. This satisfies the chat-centered product direction from `CONTEXT.md` and `.scratch/personal-assistant-memory/spec.md:39-45`.
3. Replace raw transcript `TextView` rendering from `src/presentation/MainActivity.kt:341-346` and `src/presentation/MainActivity.kt:509-510` with a clearer message presentation model that visually distinguishes roles and message kinds already explicit in `domain.MessageKind`.
4. Preserve current service calls in `sendChatMessage()` and `createChat()` but route UI enabling/disabled state through the new Chat view contract instead of direct widget mutation across the activity.

### Task 4: Rewrite the Notes surface around one coherent editor workflow

1. Create `src/presentation/NotesScreenView.kt` to replace `src/presentation/MainActivity.kt:169-205` and own the Notes list/editor hierarchy.
2. Keep the existing task-02 product rules from `.scratch/personal-assistant-memory/spec.md:82-89`: one shared editor, manual edit limited to text and tags, space-separated tags, and no reminder editing controls.
3. Remove reminder metadata from the primary Notes editing flow if task-13 is meant to preserve task-02 scope; if reminder provenance must remain visible, confine it to passive metadata presentation rather than editable controls.
4. Refactor `refreshNotes()`, `loadNote()`, `clearNoteEditor()`, `saveNote()`, and `deleteNote()` in `src/presentation/MainActivity.kt:349-452` so the activity pushes state into the Notes screen component instead of directly mutating raw fields.
5. Reuse `NotePresentation.reminderMetadata()` from `src/presentation/NotePresentation.kt:15-33` only where reminder metadata is still product-valid after the rewrite.

### Task 5: Rewrite the Settings surface around grouped configuration sections

1. Create `src/presentation/SettingsScreenView.kt` to replace `src/presentation/MainActivity.kt:208-237`.
2. Group provider settings separately from global appearance settings, because the spec defines provider-specific LLM configuration and global theme/locale as different concerns (`.scratch/personal-assistant-memory/spec.md:91-95`).
3. Preserve provider-selection logic from `refreshSettings()`, `saveSettings()`, `onProviderSelected()`, and `syncProviderFields()` in `src/presentation/MainActivity.kt:283-323` and `src/presentation/MainActivity.kt:454-493`, but move conditional field visibility and field labeling into the Settings screen component.
4. Keep the Preview-provider special case intact: no model input when Preview is selected.

### Task 6: Simplify MainActivity into orchestration-only presentation logic

1. Refactor `src/presentation/MainActivity.kt:32-641` so it keeps only: service container setup, current screen selection, current settings/chats/notes state, background-thread service execution, and callbacks from the extracted UI components.
2. Delete or collapse helper methods that become redundant after extraction, especially generic builders like `verticalLayout()`, `horizontalLayout()`, `label()`, `button()`, and the recursive `styleView()` pass in `src/presentation/MainActivity.kt:556-588` if a new presentation theme layer replaces them.
3. Keep `AppBootstrap` untouched except for any presentation bootstrap changes genuinely required by the new UI path; service wiring in `src/app/AppBootstrap.kt:43-75` should remain stable.

### Task 7: Lock behavior with focused presentation tests

1. Add `tests/unit/presentation/UiThemeTest.kt` to verify light/dark/system token mapping and critical color/state choices from `UiTheme.kt`.
2. Add Robolectric coverage in `tests/unit/presentation/MainActivityUiTest.kt` or `tests/unit/presentation/AppShellTest.kt` to verify:
   - app starts on Chat;
   - navigation switches between Chat, Notes, and Settings;
   - Preview provider hides the model field;
   - localized labels update when locale changes;
   - Notes screen still exposes one shared editor and not separate create/edit surfaces.
3. Keep existing `tests/unit/presentation/NotePresentationTest.kt:1-36` and extend only if the rewritten Notes/reminder presentation changes observable metadata formatting.

### Task 8: Close the tracker item after verification

1. Re-open `.scratch/personal-assistant-memory/issues/13-ui-design-implementation.md:1-12` after implementation.
2. Mark `Status: done`, check all completed checklist items, and append a short closure note describing the rewrite shipped and how it was verified.
3. Reconfirm downstream tracker consistency if any scope wording or dependencies changed during implementation.

## 5. Acceptance Criteria

- The app no longer builds all three primary screens inline inside `src/presentation/MainActivity.kt`; Chat, Notes, and Settings each have a dedicated presentation module under `src/presentation/`.
- A shared presentation theme/token layer exists and replaces the current direct hard-coded color switching in `src/presentation/MainActivity.kt:545-554`.
- Chat, Notes, and Settings render inside one consistent app shell with a single navigation pattern and a stable selected-screen state.
- Chat remains the default first-visible screen on app launch, matching the current behavior in `src/presentation/MainActivity.kt:92-93`.
- The Notes surface still supports one shared manual editor for create and edit, with text and space-separated tags, and does not introduce manual reminder editing controls.
- The Settings surface still supports provider selection, Preview-specific model hiding, global theme selection, and global locale selection.
- The rewrite does not change service-layer wiring or make presentation call repositories directly; presentation continues to operate through `AssistantChatService`, `NotesService`, and `SettingsService`.
- Localization remains functional for all newly introduced UI labels in both English and Spanish catalogs in `src/presentation/Strings.kt`.
- Presentation tests verify screen switching and at least the key UI invariants for Chat-first startup, Notes editor unification, and Preview provider field behavior.
- The task file `.scratch/personal-assistant-memory/issues/13-ui-design-implementation.md` is updated to done only after verification.

## 6. Verification Steps

1. Run the repo test path for this project after implementation: `bash ./run-tests.sh`.
2. Run the most relevant focused unit tests if needed during iteration, especially the presentation/Robolectric suite covering `MainActivity` or the new shell components.
3. Manually verify on the Android app/emulator:
   - launch opens on Chat;
   - bottom navigation switches correctly among Chat, Notes, Settings;
   - theme switch changes the visual system consistently across all screens;
   - locale switch updates shell and screen labels;
   - Preview hides model input and Groq shows it;
   - Notes create/edit/delete still work through one editor;
   - Chat send/create flows still work and disabled state is visible while sending.
4. Check edge cases:
   - empty chats render a deliberate empty state, not a blank surface;
   - empty notes state keeps editor usable;
   - long note text and tag lists remain readable in the rewritten layout;
   - reminder-origin or system messages remain visually distinguishable if present in chat history.

## 7. Risks & Mitigations

- Risk: a large rewrite inside `MainActivity` can break existing behavior because state refresh, localization, and async send logic are tightly coupled there (`src/presentation/MainActivity.kt:252-493`).
  - Mitigation: extract screen components behind small contracts first, then move layout code screen by screen while keeping service callbacks unchanged.
- Risk: the task-13 rewrite could accidentally violate task-02 Notes scope by reintroducing reminder editing or extra note concepts.
  - Mitigation: keep `.scratch/personal-assistant-memory/spec.md:82-89` as the Notes-screen contract and treat reminder data as read-only metadata at most.
- Risk: introducing a richer Android UI path may require new dependencies or different test support beyond the current minimal setup in `build.gradle.kts:55-63`.
  - Mitigation: add only the smallest dependency set required and verify Robolectric/unit coverage remains green before broadening scope.
- Risk: localization gaps will appear because the current string catalog is small and inline labels are being expanded (`src/presentation/Strings.kt:23-104`).
  - Mitigation: add strings as part of each screen extraction and verify English/Spanish on every new surface before closing the task.
- Risk: a strong visual rewrite can drift into architecture churn.
  - Mitigation: leave `src/app/AppBootstrap.kt:23-77` and the application/domain services untouched unless the new presentation contract forces a minimal integration change.
