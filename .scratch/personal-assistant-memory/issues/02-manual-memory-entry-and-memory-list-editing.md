# 02 — Manual Note CRUD in Notes List

**What to build:** the user can manually create, view, edit, and delete Notes in the Notes list, with one shared editor for create and edit, editable text and tags, and no reminder controls or reminder metadata shown in this UI slice.

**Blocked by:** 01 — Foundation for Chat, Notes, and Settings, 13 — UI Design Implementation

**Status:** done

- [x] The user can create a Note without going through assistant actions in Chat.
- [x] The Notes list shows user-created and assistant-created Notes in one place.
- [x] The user can edit saved Note text and tags from the Notes list through the same editor used for creation.
- [x] Tags are entered as one space-separated string because V1 tags are single-word tags.
- [x] The Note Source remains visible while assistant-created Notes stay fully editable.
- [x] Reminder Time is not manually editable in this task.
- [x] Reminder data is not shown in the Notes list UI in this task, even when a Note already carries it.
- [x] The user can delete a Note from the Notes list.

## Comments

- Scope fixed on 2026-08-07 through `/grill-with-docs` and published via `/to-spec`.
- This task intentionally excludes both manual reminder editing and reminder visibility even though the domain model already contains `Reminder Time` and `Reminder State`.
- Closed on 2026-08-07 after implementation, cleanup to keep only the shared `updateNote` flow in `NotesService`, and a passing local test run via `bash run-tests.sh`.
