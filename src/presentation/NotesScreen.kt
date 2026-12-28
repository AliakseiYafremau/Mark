package presentation

import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ButtonDefaults
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.text.style.TextOverflow

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.AppContainer
import domain.Note
import domain.NoteSource
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class NoteListItemUi(
    val id: String,
    val text: String,
    val tagsSummary: String,
    val sourceLabel: String,
)

data class NoteEditorUiState(
    val noteId: String? = null,
    val text: String = "",
    val tagsText: String = "",
    val sourceLabel: String = "",
    val isExistingNote: Boolean = false,
)

data class NotesUiState(
    val notes: List<NoteListItemUi> = emptyList(),
    val isEditing: Boolean = false,
    val editor: NoteEditorUiState = NoteEditorUiState(),
    val statusMessage: String? = null,
    val pendingDeleteNoteId: String? = null,
)

class NotesViewModel(
    private val container: AppContainer,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ViewModel() {
    private var locale = domain.AppLocale.ENGLISH
    private var strings = Strings(locale)
    private var editingSource: NoteSource? = null
    private val _uiState = MutableStateFlow(buildListState(statusMessage = null))
    val uiState: StateFlow<NotesUiState> = _uiState.asStateFlow()

    fun startCreatingNote() {
        editingSource = NoteSource.USER
        _uiState.value = _uiState.value.copy(
            isEditing = true,
            editor = NoteEditorUiState(
                sourceLabel = sourceLabel(NoteSource.USER),
                isExistingNote = false,
            ),
            statusMessage = null,
            pendingDeleteNoteId = null,
        )
    }

    fun selectNote(noteId: String) {
        val note = try { container.notesService.loadNote(noteId) } catch (_: NoSuchElementException) { return }
        editingSource = note.source
        _uiState.value = _uiState.value.copy(
            isEditing = true,
            editor = note.toEditorUi(),
            statusMessage = null,
            pendingDeleteNoteId = null,
        )
    }

    fun updateText(text: String) {
        _uiState.value = _uiState.value.copy(
            editor = _uiState.value.editor.copy(text = text),
            statusMessage = null,
        )
    }

    fun updateTagsText(tagsText: String) {
        _uiState.value = _uiState.value.copy(
            editor = _uiState.value.editor.copy(tagsText = tagsText),
            statusMessage = null,
        )
    }

    fun cancelEditing() {
        editingSource = null
        _uiState.value = buildListState(statusMessage = _uiState.value.statusMessage)
    }

    fun requestDelete() {
        val noteId = _uiState.value.editor.noteId ?: return
        _uiState.value = _uiState.value.copy(pendingDeleteNoteId = noteId, statusMessage = null)
    }

    fun dismissDeleteRequest() {
        _uiState.value = _uiState.value.copy(pendingDeleteNoteId = null)
    }

    fun updateLocale(locale: domain.AppLocale) {
        if (this.locale == locale) {
            return
        }
        this.locale = locale
        this.strings = Strings(locale)
        _uiState.value = if (_uiState.value.isEditing) {
            _uiState.value.copy(
                editor = _uiState.value.editor.copy(
                    sourceLabel = sourceLabel(editingSource ?: NoteSource.USER),
                ),
            )
        } else {
            buildListState(statusMessage = _uiState.value.statusMessage)
        }
    }

    fun saveNote() {
        val editor = _uiState.value.editor
        val trimmedText = editor.text.trim()
        if (trimmedText.isBlank()) {
            _uiState.value = _uiState.value.copy(statusMessage = "Note text must not be blank.")
            return
        }

        viewModelScope.launch(dispatcher) {
            try {
                if (editor.isExistingNote && editor.noteId != null) {
                    container.notesService.updateManualNote(
                        noteId = editor.noteId,
                        text = trimmedText,
                        tagsText = editor.tagsText,
                    )
                } else {
                    container.notesService.createManualNote(
                        text = trimmedText,
                        tagsText = editor.tagsText,
                    )
                }
                _uiState.value = buildListState(statusMessage = strings.text("status.saved"))
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    statusMessage = error.message ?: "Unable to save note.",
                )
            }
        }
    }

    fun confirmDelete() {
        val noteId = _uiState.value.pendingDeleteNoteId ?: return
        viewModelScope.launch(dispatcher) {
            try {
                container.notesService.deleteNote(noteId)
                editingSource = null
                _uiState.value = buildListState(statusMessage = strings.text("status.saved"))
            } catch (error: Exception) {
                _uiState.value = _uiState.value.copy(
                    pendingDeleteNoteId = null,
                    statusMessage = error.message ?: "Unable to delete note.",
                )
            }
        }
    }

    private fun buildListState(statusMessage: String?): NotesUiState {
        return NotesUiState(
            notes = container.notesService.listNotes().map { it.toListItemUi() },
            isEditing = false,
            editor = NoteEditorUiState(),
            statusMessage = statusMessage,
            pendingDeleteNoteId = null,
        )
    }

    private fun Note.toListItemUi(): NoteListItemUi {
        return NoteListItemUi(
            id = id,
            text = text,
            tagsSummary = tags.joinToString(" "),
            sourceLabel = sourceLabel(source),
        )
    }

    private fun Note.toEditorUi(): NoteEditorUiState {
        return NoteEditorUiState(
            noteId = id,
            text = text,
            tagsText = tags.joinToString(" "),
            sourceLabel = sourceLabel(source),
            isExistingNote = true,
        )
    }

    private fun sourceLabel(source: NoteSource): String {
        return when (source) {
            NoteSource.USER -> strings.text("notes.source.user")
            NoteSource.ASSISTANT -> strings.text("notes.source.assistant")
        }
    }
}

class NotesViewModelFactory(
    private val container: AppContainer,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        check(modelClass == NotesViewModel::class.java) {
            "Unsupported ViewModel class: ${modelClass.name}"
        }
        return NotesViewModel(container) as T
    }
}

@Composable
fun NotesSurface(
    uiState: NotesUiState,
    strings: Strings,
    onCreateNote: () -> Unit,
    onSelectNote: (String) -> Unit,
    onTextChange: (String) -> Unit,
    onTagsTextChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onDismissDelete: () -> Unit,
    onConfirmDelete: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .testTag("notes-surface"),
    ) {
        if (uiState.isEditing) {
            NotesEditor(
                uiState = uiState,
                strings = strings,
                onTextChange = onTextChange,
                onTagsTextChange = onTagsTextChange,
                onSave = onSave,
                onCancel = onCancel,
                onDelete = onDelete,
            )
        } else {
            NotesList(
                uiState = uiState,
                strings = strings,
                onCreateNote = onCreateNote,
                onSelectNote = onSelectNote,
            )
        }

        if (uiState.pendingDeleteNoteId != null) {
            AlertDialog(
                modifier = Modifier.testTag("notes-delete-dialog"),
                onDismissRequest = onDismissDelete,
                title = { Text(strings.text("notes.delete.title")) },
                text = { Text(strings.text("notes.delete.description")) },
                confirmButton = {
                    TextButton(
                        onClick = onConfirmDelete,
                        modifier = Modifier.testTag("confirm-delete-note"),
                    ) {
                        Text(strings.text("notes.delete"))
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = onDismissDelete,
                        modifier = Modifier.testTag("dismiss-delete-note"),
                    ) {
                        Text(strings.text("common.cancel"))
                    }
                },
            )
        }
    }
}

@Composable
private fun NotesList(
    uiState: NotesUiState,
    strings: Strings,
    onCreateNote: () -> Unit,
    onSelectNote: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(MarkSpacing.page),
        verticalArrangement = Arrangement.spacedBy(MarkSpacing.medium),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = strings.text("notes.list"),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
            IconButton(
                onClick = onCreateNote,
                modifier = Modifier.testTag("notes-create-action"),
            ) {
                Icon(Icons.Default.Add, contentDescription = strings.text("notes.new"))
            }
        }

        uiState.statusMessage?.let { message ->
            MarkStatus(message, Modifier.testTag("notes-status-message"))
        }

        if (uiState.notes.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("notes-empty-state"),
                contentAlignment = Alignment.Center,
            ) {
                MarkEmptyState(strings.text("notes.empty"), strings.text("notes.empty.help"))
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(MarkSpacing.medium),
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("notes-list"),
            ) {
                items(uiState.notes, key = { note -> note.id }) { note ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectNote(note.id) }
                            .testTag("note-item-${note.id}"),
                    ) {
                        Column(
                            modifier = Modifier.padding(MarkSpacing.page),
                            verticalArrangement = Arrangement.spacedBy(MarkSpacing.small),
                        ) {
                            Text(text = note.text, style = MaterialTheme.typography.bodyLarge, maxLines = 4, overflow = TextOverflow.Ellipsis)
                            if (note.tagsSummary.isNotBlank()) {
                                Text(
                                    text = note.tagsSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = "${strings.text("notes.source")}: ${note.sourceLabel}",
                                style = MaterialTheme.typography.labelMedium,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotesEditor(
    uiState: NotesUiState,
    strings: Strings,
    onTextChange: (String) -> Unit,
    onTagsTextChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .imePadding().verticalScroll(rememberScrollState())
            .padding(MarkSpacing.page),
        verticalArrangement = Arrangement.spacedBy(MarkSpacing.medium),
    ) {
        Text(
            text = if (uiState.editor.isExistingNote) strings.text("notes.edit") else strings.text("notes.new"),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )

        uiState.statusMessage?.let { message ->
            MarkStatus(message, Modifier.testTag("notes-status-message"))
        }

        OutlinedTextField(
            value = uiState.editor.text,
            onValueChange = onTextChange,
            label = { Text(strings.text("notes.text")) },
            minLines = 4,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("notes-text-input"),
        )

        OutlinedTextField(
            value = uiState.editor.tagsText,
            onValueChange = onTagsTextChange,
            label = { Text(strings.text("notes.tags")) },
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("notes-tags-input"),
        )

        Surface(
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = MaterialTheme.shapes.medium,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("notes-source-field"),
        ) {
            Column(modifier = Modifier.padding(MarkSpacing.medium)) {
                Text(
                    text = strings.text("notes.source"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.height(MarkSpacing.tiny))
                Text(text = uiState.editor.sourceLabel)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(MarkSpacing.medium),
        ) {
            Button(
                onClick = onSave,
                modifier = Modifier
                    .weight(1f)
                    .testTag("notes-save-action"),
                enabled = uiState.editor.text.trim().isNotBlank(),
            ) {
                Text(strings.text("notes.save"))
            }
            TextButton(
                onClick = onCancel,
                modifier = Modifier
                    .weight(1f)
                    .testTag("notes-cancel-action"),
            ) {
                Text(strings.text("common.cancel"))
            }
        }

        if (uiState.editor.isExistingNote) {
            TextButton(
                onClick = onDelete,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("notes-delete-action"),
            ) {
                Icon(Icons.Default.Delete, contentDescription = null)
                Text(strings.text("notes.delete"))
            }
        }
    }
}
