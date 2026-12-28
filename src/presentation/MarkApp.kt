package presentation

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class MainSurface {
    CHAT,
    NOTES,
}

data class ShellUiState(
    val selectedSurface: MainSurface = MainSurface.CHAT,
    val isDrawerOpen: Boolean = false,
    val isSettingsOpen: Boolean = false,
)

class ShellViewModel(
) : ViewModel() {
    private val _uiState = MutableStateFlow(
        ShellUiState(
            selectedSurface = MainSurface.CHAT,
            isDrawerOpen = false,
            isSettingsOpen = false,
        ),
    )
    val uiState: StateFlow<ShellUiState> = _uiState.asStateFlow()

    fun openDrawer() = update { copy(isDrawerOpen = true) }

    fun closeDrawer() = update { copy(isDrawerOpen = false) }

    fun openNotes() = update { copy(selectedSurface = MainSurface.NOTES, isDrawerOpen = false) }

    fun returnToChat() = update { copy(selectedSurface = MainSurface.CHAT, isDrawerOpen = false) }

    fun openSettings() = update { copy(isSettingsOpen = true, isDrawerOpen = false) }

    fun closeSettings() = update { copy(isSettingsOpen = false) }

    private fun update(transform: ShellUiState.() -> ShellUiState) {
        _uiState.value = _uiState.value.transform()
    }
}

@Composable
fun MarkApp(
    shellViewModelFactory: ViewModelProvider.Factory,
    chatViewModelFactory: ViewModelProvider.Factory,
    notesViewModelFactory: ViewModelProvider.Factory,
    settingsViewModelFactory: ViewModelProvider.Factory,
) {
    val shellViewModel: ShellViewModel = viewModel(factory = shellViewModelFactory)
    val chatViewModel: ChatViewModel = viewModel(factory = chatViewModelFactory)
    val notesViewModel: NotesViewModel = viewModel(factory = notesViewModelFactory)
    val settingsViewModel: SettingsViewModel = viewModel(factory = settingsViewModelFactory)
    val uiState by shellViewModel.uiState.collectAsState()
    val chatUiState by chatViewModel.uiState.collectAsState()
    val notesUiState by notesViewModel.uiState.collectAsState()
    val settingsUiState by settingsViewModel.uiState.collectAsState()
    val drawerState = rememberDrawerState(
        initialValue = if (uiState.isDrawerOpen) DrawerValue.Open else DrawerValue.Closed,
    )
    val scope = rememberCoroutineScope()
    val strings = remember(settingsUiState.locale) { Strings(settingsUiState.locale) }
    val useDarkTheme = when (settingsUiState.theme) {
        domain.AppTheme.SYSTEM -> isSystemInDarkTheme()
        domain.AppTheme.LIGHT -> false
        domain.AppTheme.DARK -> true
    }

    LaunchedEffect(settingsUiState.locale) {
        notesViewModel.updateLocale(settingsUiState.locale)
    }

    LaunchedEffect(uiState.isDrawerOpen) {
        if (uiState.isDrawerOpen) {
            drawerState.open()
        } else {
            drawerState.close()
        }
    }

    LaunchedEffect(drawerState.currentValue, drawerState.targetValue) {
        val drawerIsClosed = drawerState.currentValue == DrawerValue.Closed &&
            drawerState.targetValue == DrawerValue.Closed
        if (drawerIsClosed && uiState.isDrawerOpen) {
            shellViewModel.closeDrawer()
        }
    }

    MarkTheme(darkTheme = useDarkTheme) {
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = uiState.selectedSurface == MainSurface.CHAT && !uiState.isSettingsOpen,
            drawerContent = {
                ModalDrawerSheet(
                    modifier = Modifier
                        .widthIn(max = 320.dp)
                        .testTag("chat-drawer"),
                ) {
                    DrawerContent(
                        strings = strings,
                        chats = chatUiState.chats,
                        selectedChatId = chatUiState.selectedChatId,
                        hasMore = chatUiState.nextChatCursor != null,
                        isLoadingMore = chatUiState.isLoadingMoreChats,
                        loadFailed = chatUiState.chatListLoadFailed,
                        onLoadMore = chatViewModel::loadMoreChats,
                        deleteEnabled = !chatUiState.isSending && !chatUiState.isLoadingMoreChats,
                        deleteFailed = chatUiState.chatDeleteFailed,
                        onDeleteChat = chatViewModel::deleteChat,
                        onNewChat = {
                            chatViewModel.createChat()
                            shellViewModel.closeDrawer()
                        },
                        onChatSelected = { chatId ->
                            chatViewModel.selectChat(chatId)
                            shellViewModel.closeDrawer()
                        },
                    )
                }
            },
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                val shellModifier = if (uiState.isSettingsOpen) {
                    Modifier
                        .fillMaxSize()
                        .blur(18.dp)
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.10f))
                } else {
                    Modifier.fillMaxSize()
                }

                Box(
                    modifier = shellModifier.testTag("shell-content"),
                ) {
                    ShellScaffold(
                        uiState = uiState,
                        chatUiState = chatUiState,
                        onComposerTextChange = chatViewModel::updateComposer,
                        onSendMessage = { chatViewModel.sendMessage() },
                        onSuggestedReply = chatViewModel::sendSuggestedReply,
                        onOpenDrawer = {
                            scope.launch { shellViewModel.openDrawer() }
                        },
                        strings = strings,
                        onOpenNotes = shellViewModel::openNotes,
                        onReturnToChat = shellViewModel::returnToChat,
                        onOpenSettings = shellViewModel::openSettings,
                        notesUiState = notesUiState,
                        onCreateNote = notesViewModel::startCreatingNote,
                        onSelectNote = notesViewModel::selectNote,
                        onNoteTextChange = notesViewModel::updateText,
                        onNoteTagsTextChange = notesViewModel::updateTagsText,
                        onSaveNote = notesViewModel::saveNote,
                        onCancelNoteEdit = notesViewModel::cancelEditing,
                        onDeleteNote = notesViewModel::requestDelete,
                        onDismissDeleteNote = notesViewModel::dismissDeleteRequest,
                        onConfirmDeleteNote = notesViewModel::confirmDelete,
                    )
                }

                if (uiState.isSettingsOpen) {
                    SettingsDialog(
                        uiState = settingsUiState,
                        strings = strings,
                        onDismiss = shellViewModel::closeSettings,
                        onThemeSelected = settingsViewModel::selectTheme,
                        onLocaleSelected = settingsViewModel::selectLocale,
                        onProviderSelected = settingsViewModel::selectProvider,
                        onModelSelected = settingsViewModel::selectModel,
                        onApiKeyChanged = settingsViewModel::updateApiKey,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShellScaffold(
    uiState: ShellUiState,
    chatUiState: ChatUiState,
    notesUiState: NotesUiState,
    strings: Strings,
    onComposerTextChange: (String) -> Unit,
    onSendMessage: () -> Unit,
    onSuggestedReply: (String, String) -> Unit,
    onOpenDrawer: () -> Unit,
    onOpenNotes: () -> Unit,
    onReturnToChat: () -> Unit,
    onOpenSettings: () -> Unit,
    onCreateNote: () -> Unit,
    onSelectNote: (String) -> Unit,
    onNoteTextChange: (String) -> Unit,
    onNoteTagsTextChange: (String) -> Unit,
    onSaveNote: () -> Unit,
    onCancelNoteEdit: () -> Unit,
    onDeleteNote: () -> Unit,
    onDismissDeleteNote: () -> Unit,
    onConfirmDeleteNote: () -> Unit,
) {
    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    if (uiState.selectedSurface == MainSurface.CHAT) {
                        ChatTitle(
                            title = chatUiState.selectedChatTitle,
                            origin = chatUiState.selectedChatOrigin,
                            strings = strings,
                        )
                    } else {
                        Text(
                            text = strings.text("tab.notes"),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.testTag("top-bar-title"),
                        )
                    }
                },
                navigationIcon = {
                    if (uiState.selectedSurface == MainSurface.CHAT) {
                        IconButton(
                            onClick = onOpenDrawer,
                            modifier = Modifier.testTag("open-chat-drawer"),
                        ) {
                            Icon(Icons.Default.Menu, contentDescription = strings.text("chat.list"))
                        }
                    } else {
                        IconButton(
                            onClick = onReturnToChat,
                            modifier = Modifier.testTag("back-to-chat"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = strings.text("tab.chat"))
                        }
                    }
                },
                actions = {
                    if (uiState.selectedSurface == MainSurface.CHAT) {
                        IconButton(
                            onClick = onOpenNotes,
                            modifier = Modifier.testTag("open-notes"),
                        ) {
                            Icon(Icons.AutoMirrored.Filled.Notes, contentDescription = strings.text("tab.notes"))
                        }
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("open-settings"),
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = strings.text("tab.settings"))
                    }
                },
            )
        },
    ) { innerPadding ->
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            MarkContent {
                when (uiState.selectedSurface) {
                    MainSurface.CHAT -> ChatSurface(
                        uiState = chatUiState,
                        strings = strings,
                        onComposerTextChange = onComposerTextChange,
                        onSendMessage = onSendMessage,
                        onSuggestedReply = onSuggestedReply,
                    )
                    MainSurface.NOTES -> NotesSurface(
                        uiState = notesUiState,
                        strings = strings,
                        onCreateNote = onCreateNote,
                        onSelectNote = onSelectNote,
                        onTextChange = onNoteTextChange,
                        onTagsTextChange = onNoteTagsTextChange,
                        onSave = onSaveNote,
                        onCancel = onCancelNoteEdit,
                        onDelete = onDeleteNote,
                        onDismissDelete = onDismissDeleteNote,
                        onConfirmDelete = onConfirmDeleteNote,
                    )
                }
            }
        }
    }
}

@Composable
private fun DrawerContent(
    strings: Strings,
    chats: List<ChatListItemUi>,
    selectedChatId: String?,
    onNewChat: () -> Unit,
    onChatSelected: (String) -> Unit,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    loadFailed: Boolean,
    onLoadMore: () -> Unit,
    deleteEnabled: Boolean,
    deleteFailed: Boolean,
    onDeleteChat: (String) -> Unit,
) {
    var deleteTarget by remember { mutableStateOf<ChatListItemUi?>(null) }
    deleteTarget?.let { chat ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(strings.text("chat.delete.title")) },
            text = { Text(strings.text("chat.delete.description").format(chat.title)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteTarget = null
                        onDeleteChat(chat.id)
                    },
                    enabled = deleteEnabled,
                    modifier = Modifier.testTag("confirm-delete-chat"),
                ) {
                    Text(strings.text("chat.delete"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(strings.text("common.cancel")) }
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(MarkSpacing.page),
        verticalArrangement = Arrangement.spacedBy(MarkSpacing.medium),
    ) {
        Text(
            text = strings.text("chat.list"),
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold,
        )
        FilledTonalButton(
            onClick = onNewChat,
            modifier = Modifier.testTag("new-chat-action"),
        ) {
            Text(strings.text("chat.new"))
        }
        if (deleteFailed) MarkStatus(strings.text("chat.delete.failed"))
        LazyColumn(modifier = Modifier.weight(1f).testTag("chat-drawer-list")) {
            items(chats, key = { it.id }) { chat ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NavigationDrawerItem(
                        selected = chat.id == selectedChatId,
                        onClick = { onChatSelected(chat.id) },
                        modifier = Modifier.weight(1f).padding(vertical = MarkSpacing.tiny)
                            .testTag("chat-drawer-item-${chat.id}"),
                        icon = if (chat.origin == domain.ChatOrigin.REMINDER) { { ReminderChatIcon() } } else null,
                        label = { Text(chat.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
                    )
                    IconButton(
                        onClick = { deleteTarget = chat },
                        enabled = deleteEnabled,
                        modifier = Modifier.testTag("delete-chat-${chat.id}"),
                    ) {
                        Icon(Icons.Default.Delete, contentDescription = strings.text("chat.delete.title"))
                    }
                }
            }
            if (loadFailed) item { MarkStatus(strings.text("chat.loadFailed")) }
            if (hasMore) item {
                TextButton(onClick = onLoadMore, enabled = !isLoadingMore, modifier = Modifier.testTag("chat-load-more")) {
                    Text(strings.text(if (isLoadingMore) "chat.loading" else "chat.loadMore"))
                }
            }
        }
    }
}
