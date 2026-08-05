# Personal Assistant Memory

This context models a chat-centered personal assistant that uses shared user notes during conversation and can initiate reminder-driven chats. The system exists to keep the assistant useful across conversations without turning the product into a generic note database.

## Language

**Assistant**:
The conversational agent the user chats with. The Assistant sees the current chat history and the user's shared notes, and acts through typed tools.
_Avoid_: Bot, model, LLM

**Chat**:
A conversation thread with its own message history. A user may have many Chats, and the Assistant only sees the history of the current Chat.
_Avoid_: Session, channel, dialog

**Note**:
A user memory entry stored in the shared note space. A Note may be plain reference material or may carry a reminder time.
_Avoid_: Memory entry, item, record

**Reminder**:
A Note whose reminder time is set. A Reminder is not a separate entity from a Note.
_Avoid_: Alarm, task

**Shared Notes**:
The note collection visible across chats. The Assistant combines Shared Notes with the current Chat history when answering.
_Avoid_: Knowledge base, vault, storage

**Reminder Time**:
The time attached to a Note that makes it a Reminder. A zero or empty reminder time means the Note is not due as a Reminder.
_Avoid_: Schedule, trigger

**Tool Bus**:
The internal typed tool surface the Assistant uses to search notes, create notes, create reminders, and close reminders.
_Avoid_: MCP server, plugin system

**Reminder Queue**:
The background task queue that watches due Reminders and starts a new Chat turn for reminder delivery.
_Avoid_: Cron, poller
