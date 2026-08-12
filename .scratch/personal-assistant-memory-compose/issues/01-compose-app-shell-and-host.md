# 01 — Compose app shell and host

**What to build:** launch the Android app through a Compose-based shell so that Chat becomes the principal surface, the Chat list can be opened from an upper-left shell action, Notes can open as a full surface from an upper-right action, and Settings can open as a centered modal window from an upper-right action.

**Blocked by:** None — can start immediately

**Status:** done

- [x] The Android presentation entry point uses Compose as the primary rendering path instead of manually building the screen tree with Views.
- [x] A shell-level state owner controls the selected main surface, Chat drawer visibility, and Settings modal visibility without owning Chat, Notes, or Settings screen data.
- [x] The shell exposes Chat as the default principal surface, an upper-left action for the Chat list, visible upper-right actions for Notes and Settings on Chat, and a back-to-Chat action plus Settings action on Notes.
- [x] Settings opens as a centered modal window over Chat or Notes, with the shell behind it blurred and non-interactive.
- [x] Narrow presentation tests cover the default Chat shell, opening the Chat drawer, switching to Notes, returning from Notes to Chat, and opening and dismissing Settings.

Closure notes:
- Replaced the legacy view-built `MainActivity` rendering path with a `ComponentActivity` Compose host and a dedicated Compose shell.
- Added `ShellViewModel` and stub Chat, Notes, and Settings shell surfaces to establish the migration seam for follow-up tasks.
- Verified with `./gradlew --no-daemon testDebugUnitTest --tests tests.unit.presentation.ShellViewModelTest` and `bash ./run-tests.sh` on August 12, 2026.
