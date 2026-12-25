# 05 — Remove View UI and verify Compose migration

**What to build:** complete the migration by removing the old View-based presentation path so that the app runs only through the new Compose shell and screens, and verify that the migrated presentation still preserves the approved Personal Assistant Memory behavior.

**Blocked by:** 02 — Chat screen on Compose, 03 — Notes screen on Compose, 04 — Settings screen on Compose

**Status:** done

- [x] The old View-based Android presentation path is removed once Chat, Notes, and Settings are covered by Compose.
- [x] The app uses only the Compose presentation path for the approved shell and surface behavior.
- [x] The final migrated UI is verified against the expected Chat, Notes, and Settings behavior without introducing presentation regressions in the approved V1 flow.

## Closure

Completed on 2026-12-25.

- The View-built Activity had already been replaced in Compose 01 (`9e93dc8`). Audited the current source, manifest and dependencies: the sole launcher is `MainActivity`, which calls `setContent { MarkApp(...) }`; Chat, Notes and Settings use Compose. There are no source XML layouts, View-built screens or View interop paths to remove.
- Removed the unused legacy `NotePresentation` reminder formatter and its metadata type, reminder labels, old manual-save/status labels and unused formatting helpers from `Strings`. Removed tests for that obsolete formatter; current Notes UI tests still protect the unified editor, read-only source and absence of reminder controls. Removed unused imports left in the shell test.
- Added `tests/integration/ComposeMigrationTest.kt`: actual launcher Activity, runtime dependency assembly and real Room storage, with the local Preview provider. It covers drawer/new-chat/thread switching, message sending, Chat/Notes/Settings navigation, global theme and locale, note create/edit/delete including cancellation, and data/state across Activity recreation. Drawer actions use accessibility semantics with animation synchronization in Robolectric.
- These checks exposed inaccessible delete controls in the Notes editor on the default small test display (320 × 470). Added vertical scrolling to the editor and verified the save/delete actions through scrolling.
- Application and domain behavior were kept at the existing service interfaces. Reminder-origin chat, tool confirmation, recall and persistence remain covered by the existing presentation/application/Room tests.

## Verification

Passed 45 debug tests and 45 release tests, with zero failures, errors or skipped tests. Both debug and unsigned release APKs built successfully, including `lintVitalRelease`.

Command: `JAVA_HOME=/home/aliaksei/.jdks/jbr-21.0.11 GRADLE_USER_HOME=/home/aliaksei/.gradle ./gradlew --no-daemon testDebugUnitTest testReleaseUnitTest assembleDebug assembleRelease`.

The initial offline release build lacked `com.android.tools.lint:lint-gradle:31.5.2`; the successful run downloaded the dependency and kept lint enabled. Source audit, documentation links and `git diff --check` passed. Tests run under Robolectric, not on a physical device or emulator; no live Groq requests or visual pixel comparison were performed. The separate design task 13 remains open.

