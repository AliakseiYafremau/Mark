# 02 — Chat screen on Compose

**What to build:** make the user able to open Chat in the new Compose shell, switch Chats through the shell drawer, see a transcript that reads like chat, create a Chat, and send a message through the new Compose UI.

**Blocked by:** 01 — Compose app shell and host

**Status:** done

- [x] The Chat surface is rendered through Compose and works as the principal surface inside the new shell.
- [x] The Chat drawer shows available Chats, allows selecting one, and keeps the selected Chat reflected in the active transcript.
- [x] The Chat transcript visually distinguishes user messages, assistant messages, and visible assistant or system events.
- [x] Sending a message through the Compose Chat surface drives the existing assistant behavior and updates the visible Chat state.

## Comments

- Scope settled on 2026-08-12 through `/grill-with-docs`: dedicated `ChatViewModel`, immediate chat selection and creation, text-based confirmation and choice replies, disabled composer during in-flight sends, and reminder-origin marking in both the drawer and the active Chat header.
- Closed on 2026-08-12 after wiring the Compose Chat surface into the shell, moving chat state out of `ShellViewModel`, adding focused `ChatPresentationTest` coverage, and passing `bash run-tests.sh`.
