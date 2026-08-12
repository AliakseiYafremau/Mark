# 03 — Notes screen on Compose

**What to build:** make the user able to open a dedicated Notes surface in the new Compose shell, inspect the unified Notes list, and create, update, or delete Notes through one shared editor while keeping Note Source visible but not editable.

**Blocked by:** 01 — Compose app shell and host

**Status:** done

- [x] The Notes surface is rendered through Compose as a dedicated surface separate from Chat.
- [x] The Notes list shows both user-created and assistant-created Notes in one unified list.
- [x] The shared Notes editor supports manual create and edit for text and tags while showing Note Source as read-only information.
- [x] Reminder controls and reminder metadata are not shown in the manual Notes screen.

## Closure notes

- Implemented a dedicated Compose `NotesSurface` plus `NotesViewModel` wired into the existing shell and `NotesService`.
- Added presentation tests for unified note listing, shared editor behavior, read-only Note Source, delete confirmation, and absence of reminder controls.
- Verified with `ANDROID_HOME=/home/aliaksei/Android/Sdk JAVA_HOME=/opt/android-studio/jbr bash ./run-tests.sh`.
