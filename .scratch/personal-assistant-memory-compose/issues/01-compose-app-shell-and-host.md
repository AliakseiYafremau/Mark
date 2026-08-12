# 01 — Compose app shell and host

**What to build:** launch the Android app through a Compose-based shell so that Chat becomes the principal surface, the Chat list can be opened from an upper-left shell action, and Notes and Settings can be opened from an upper-right shell action.

**Blocked by:** None — can start immediately

**Status:** ready-for-agent

- [ ] The Android presentation entry point uses Compose as the primary rendering path instead of manually building the screen tree with Views.
- [ ] A shell-level state owner controls the selected surface and Chat drawer visibility without owning Chat, Notes, or Settings screen data.
- [ ] The shell exposes Chat as the default principal surface, an upper-left action for the Chat list, and an upper-right action for Notes and Settings.

