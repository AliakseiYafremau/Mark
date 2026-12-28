package presentation

import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.material3.CircularProgressIndicator

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.AppContainer
import domain.Chat
import domain.ChatOrigin
import domain.Message
import domain.MessageKind
import domain.SpeakerRole
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class ChatListItemUi(
    val id: String,
    val title: String,
    val origin: ChatOrigin,
)

data class ChatTranscriptEntryUi(
    val id: String,
    val role: SpeakerRole,
    val kind: MessageKind,
    val text: String,
    val suggestedReplies: List<String> = emptyList(),
)

data class ChatUiState(
    val chats: List<ChatListItemUi> = emptyList(),
    val selectedChatId: String? = null,
    val selectedChatTitle: String = "",
    val selectedChatOrigin: ChatOrigin? = null,
    val transcript: List<ChatTranscriptEntryUi> = emptyList(),
    val composerText: String = "",
    val isSending: Boolean = false,
    val nextChatCursor: application.ChatCursor? = null,
    val isLoadingMoreChats: Boolean = false,
    val chatListLoadFailed: Boolean = false,
    val chatDeleteFailed: Boolean = false,
)

class ChatViewModel(
    private val container: AppContainer,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private var localEventIndex = 0
    private var listRevision = 0

    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    fun updateComposer(text: String) {
        _uiState.value = _uiState.value.copy(composerText = text)
    }

    fun selectChat(chatId: String): Boolean {
        val selected = try { container.assistantChatService.loadChat(chatId) } catch (_: NoSuchElementException) { return false }
        val current = _uiState.value
        val item = ChatListItemUi(selected.id, selected.title, selected.origin)
        val items = if (current.chats.any { it.id == chatId }) current.chats.map { if (it.id == chatId) item else it }
            else current.chats + item
        _uiState.value = current.copy(
            chats = items, selectedChatId = selected.id, selectedChatTitle = selected.title,
            selectedChatOrigin = selected.origin, transcript = selected.messages.map { it.toUi() }, composerText = "",
        )
        return true
    }

    fun createChat() {
        val created = container.assistantChatService.createChat()
        val page = container.assistantChatService.listChats()
        listRevision++
        _uiState.value = stateFor(page, created).copy(isSending = _uiState.value.isSending)
    }

    fun deleteChat(chatId: String) {
        val current = _uiState.value
        if (current.isSending || current.isLoadingMoreChats || current.chats.none { it.id == chatId }) return

        try {
            container.assistantChatService.deleteChat(chatId)
        } catch (_: Exception) {
            _uiState.value = current.copy(chatDeleteFailed = true)
            return
        }

        val remaining = current.chats.filterNot { it.id == chatId }
        val updated = current.copy(chats = remaining, chatDeleteFailed = false)
        if (current.selectedChatId != chatId) {
            _uiState.value = updated
            return
        }

        _uiState.value = updated.copy(
            selectedChatId = null, selectedChatTitle = "", selectedChatOrigin = null,
            transcript = emptyList(), composerText = "",
        )
        try {
            if (remaining.firstOrNull()?.let { selectChat(it.id) } != true) {
                _uiState.value = buildInitialState()
            }
        } catch (_: Exception) {
            _uiState.value = _uiState.value.copy(chatListLoadFailed = true)
        }
    }

    fun loadMoreChats() {
        val current = _uiState.value
        val cursor = current.nextChatCursor ?: return
        if (current.isLoadingMoreChats || current.isSending) return
        val revision = listRevision
        _uiState.value = current.copy(isLoadingMoreChats = true, chatListLoadFailed = false)
        viewModelScope.launch {
            try {
                val page = withContext(dispatcher) { container.assistantChatService.listChats(after = cursor) }
                if (revision == listRevision) {
                    _uiState.value = _uiState.value.copy(
                        chats = (_uiState.value.chats + page.items.map { ChatListItemUi(it.id, it.title, it.origin) }).distinctBy { it.id },
                        nextChatCursor = page.nextCursor, isLoadingMoreChats = false,
                    )
                }
            } catch (_: Exception) {
                if (revision == listRevision) _uiState.value = _uiState.value.copy(isLoadingMoreChats = false, chatListLoadFailed = true)
            }
        }
    }

    fun sendSuggestedReply(messageId: String, reply: String) {
        val state = _uiState.value
        if (state.isSending || state.transcript.lastOrNull()?.id != messageId) return
        val message = state.transcript.last()
        if (message.role != SpeakerRole.ASSISTANT || reply !in message.suggestedReplies) return
        sendMessage(reply)
    }

    fun sendMessage(textOverride: String? = null) {
        val currentState = _uiState.value
        val chatId = currentState.selectedChatId ?: return
        val text = (textOverride ?: currentState.composerText).trim()
        if (text.isBlank() || currentState.isSending) return
        _uiState.value = currentState.copy(isSending = true)
        viewModelScope.launch {
            try {
                val (page, chat) = withContext(dispatcher) {
                    val service = container.assistantChatService
                    val result = service.sendMessage(chatId, text)
                    service.listChats() to result.chat
                }
                listRevision++
                _uiState.value = stateFor(page, chat)
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    isSending = false,
                    transcript = currentState.transcript + ChatTranscriptEntryUi(
                        id = "local-system-${++localEventIndex}", role = SpeakerRole.SYSTEM,
                        kind = MessageKind.SYSTEM_EVENT, text = error.message ?: "Unable to send message.",
                    ),
                )
            }
        }
    }

    private fun buildInitialState(): ChatUiState {
        val page = container.assistantChatService.listChats()
        return stateFor(page, container.assistantChatService.loadChat(page.items.first().id))
    }

    private fun stateFor(page: application.ChatPage, selectedChat: Chat): ChatUiState {
        val summaries = if (page.items.any { it.id == selectedChat.id }) page.items
            else page.items + application.ChatSummary.from(selectedChat)
        return ChatUiState(
            chats = summaries.map { ChatListItemUi(it.id, it.title, it.origin) },
            selectedChatId = selectedChat.id, selectedChatTitle = selectedChat.title,
            selectedChatOrigin = selectedChat.origin, transcript = selectedChat.messages.map { it.toUi() },
            nextChatCursor = page.nextCursor,
        )
    }

}

@Composable
fun ChatSurface(
    uiState: ChatUiState,
    strings: Strings,
    onComposerTextChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    modifier: Modifier = Modifier,
    onSuggestedReply: (String, String) -> Unit = { _, _ -> },
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding().padding(MarkSpacing.page)
            .testTag("chat-surface"),
    ) {
        if (uiState.transcript.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                MarkEmptyState(strings.text("chat.empty"), strings.text("chat.empty.help"), Modifier.testTag("chat-empty-state"))
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("chat-transcript"),
                verticalArrangement = Arrangement.spacedBy(MarkSpacing.medium),
            ) {
                items(uiState.transcript, key = { entry -> entry.id }) { entry ->
                    ChatMessageBubble(entry = entry, strings = strings,
                        repliesEnabled = !uiState.isSending && entry.id == uiState.transcript.lastOrNull()?.id,
                        onSuggestedReply = { onSuggestedReply(entry.id, it) })
                }
            }
        }

        Spacer(modifier = Modifier.height(MarkSpacing.medium))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarkSpacing.medium),
            verticalAlignment = Alignment.Bottom,
        ) {
            OutlinedTextField(
                value = uiState.composerText,
                onValueChange = onComposerTextChange,
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat-composer-input"),
                label = { Text(strings.text("chat.input")) },
                enabled = !uiState.isSending,
                maxLines = 5,
                shape = MaterialTheme.shapes.medium,
            )
            Button(
                onClick = onSendMessage,
                enabled = uiState.composerText.trim().isNotBlank() && !uiState.isSending,
                modifier = Modifier.testTag("chat-send-button").semantics {
                    if (uiState.isSending) contentDescription = strings.text("chat.sending")
                },
            ) {
                if (uiState.isSending) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(strings.text("chat.send"))
                }
            }
        }
    }
}

@Composable
fun ChatTitle(
    title: String,
    origin: ChatOrigin?,
    strings: Strings,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(MarkSpacing.small),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.testTag("chat-title-row"),
    ) {
        if (origin == ChatOrigin.REMINDER) {
            ReminderChatIcon()
        }
        Text(
            text = title.ifBlank { strings.text("tab.chat") },
            modifier = Modifier.testTag("top-bar-title"),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMedium,
        )
    }
}

@Composable
fun ReminderChatIcon(modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Default.Alarm,
        contentDescription = "Reminder chat",
        modifier = modifier
            .size(18.dp)
            .testTag("reminder-chat-icon"),
    )
}

@Composable
private fun ChatMessageBubble(
    entry: ChatTranscriptEntryUi, strings: Strings,
    repliesEnabled: Boolean, onSuggestedReply: (String) -> Unit,
) {
    val bubbleColor = when (entry.role) {
        SpeakerRole.USER -> MaterialTheme.colorScheme.primaryContainer
        SpeakerRole.ASSISTANT -> MaterialTheme.colorScheme.surfaceVariant
        SpeakerRole.SYSTEM -> MaterialTheme.colorScheme.surfaceVariant
    }
    val alignment = when (entry.role) {
        SpeakerRole.USER -> Alignment.CenterEnd
        SpeakerRole.ASSISTANT -> Alignment.CenterStart
        SpeakerRole.SYSTEM -> Alignment.Center
    }
    val kindLabel = when (entry.kind) {
        MessageKind.PLAIN_TEXT -> null
        MessageKind.SYSTEM_EVENT -> strings.text("chat.system")
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("message-${entry.role.name.lowercase()}-${entry.id}"),
        contentAlignment = alignment,
    ) {
        Surface(
            color = bubbleColor,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .testTag("message-kind-${entry.kind.name.lowercase()}-${entry.id}"),
        ) {
            Column(
                modifier = Modifier.padding(MarkSpacing.medium),
                verticalArrangement = Arrangement.spacedBy(MarkSpacing.small),
            ) {
                if (kindLabel != null) {
                    Text(
                        text = kindLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                SelectionContainer {
                    Text(text = entry.text)
                }
                if (entry.role == SpeakerRole.ASSISTANT) {
                    entry.suggestedReplies.forEachIndexed { index, reply ->
                        androidx.compose.material3.OutlinedButton(
                            onClick = { onSuggestedReply(reply) },
                            enabled = repliesEnabled,
                            modifier = Modifier.fillMaxWidth().testTag("suggested-reply-${entry.id}-$index"),
                        ) { Text(reply) }
                    }
                }
            }
        }
    }
}

private fun Message.toUi(): ChatTranscriptEntryUi {
    return ChatTranscriptEntryUi(
        id = id,
        role = role,
        kind = kind,
        text = text,
        suggestedReplies = suggestedReplies,
    )
}

class ChatViewModelFactory(
    private val container: AppContainer,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        check(modelClass == ChatViewModel::class.java) {
            "Unsupported ViewModel class: ${modelClass.name}"
        }
        return ChatViewModel(container, dispatcher) as T
    }
}
