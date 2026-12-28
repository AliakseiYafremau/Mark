# Personal Assistant Memory

This context models a chat-centered personal assistant that uses user Notes during conversation and can proactively help with saved plans and commitments. The system exists to keep the assistant useful across conversations and in everyday life without turning the product into a generic note database.

## Language

**Assistant**:
The single conversational assistant the user chats with. The Assistant uses the current Chat and can recall the user's Notes as shared memory across Chats.
_Avoid_: Bot, model, LLM

**Proactive Message**:
A Message the Assistant initiates because a saved plan or commitment provides a concrete reason to help, without a new user request. A Proactive Message offers timely assistance and accounts for what the user has already completed or declined.
_Avoid_: Unsolicited tip, engagement message

**Chat**:
A conversation thread with its own message history. A user may have many Chats, and the Assistant only sees the history of the current Chat.
_Avoid_: Session, channel, dialog

**Chat Origin**:
The reason a Chat was started. A Chat Origin is either a user-started conversation or a reminder-started conversation.
_Avoid_: Trigger, source, type

**Message**:
A single entry in a Chat history. A Message has a speaker role and a message kind that distinguishes plain text from a system event. An Assistant Message can include optional Suggested Replies.
_Avoid_: Event, payload, record

**Suggested Reply**:
A short answer proposed by the Assistant and shown as a button inside its Message. Selecting it sends ordinary user text. The user can instead type any other response. Confirmations and choices use the same conversation flow without storing an executable pending action.
_Avoid_: Pending Action, confirmation state

**Note**:
A basic memory object stored in the note collection and visible across chats. A Note may be plain reference material or may carry a Reminder Time.
_Avoid_: Memory entry, item, record

**Note Recall**:
The Assistant's use of saved Notes while composing a Chat answer. Note Recall stays internal by default and is only surfaced in the reply when the remembered content materially changes the answer.
_Avoid_: Memory dump, visible retrieval, note listing

**Note Tag**:
A reusable subject label attached to a Note that helps the Assistant find related saved information. Note Tags arise from the current collection of Notes rather than a fixed vocabulary.
_Avoid_: Category, predefined label

**Tag Catalog**:
The set of all distinct Note Tags present in the current collection of Notes. It is the Assistant's vocabulary for choosing tags during Note Recall.
_Avoid_: Fixed taxonomy, preset tag list

**Note Source**:
The origin of a Note. A Note Source tells whether the Note was created by the user or by the Assistant.
_Avoid_: Author, owner, origin

**Reminder**:
A Note whose Reminder Time is set. A Reminder is not a separate entity from a Note.
_Avoid_: Alarm, task

**Reminder Time**:
The time attached to a Note that makes it a Reminder. A zero or empty reminder time means the Note is not due as a Reminder.
_Avoid_: Schedule, trigger

**Reminder State**:
The lifecycle marker for a Reminder. In V1 a Reminder State is either active or done.
_Avoid_: Status, phase, mode

**Tool Bus**:
The internal typed tool surface the Assistant uses to search notes, create notes, create reminders, and close reminders.
_Avoid_: MCP server, plugin system

**Reminder Queue**:
The background task queue that watches due Reminders and starts a new Chat turn for reminder delivery.
_Avoid_: Cron, poller
