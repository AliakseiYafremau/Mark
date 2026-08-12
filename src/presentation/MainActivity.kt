package presentation

import android.app.Activity
import android.graphics.Color
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.AdapterView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.Spinner
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import app.AppBootstrap
import app.AppContainer
import app.defaultAppLogger
import application.LogLevel
import domain.AppLocale
import domain.AppSettings
import domain.AppTheme
import domain.Chat
import domain.Message
import domain.Note
import java.nio.file.Path

class MainActivity : Activity() {
    private lateinit var container: AppContainer
    private lateinit var settings: AppSettings
    private lateinit var strings: Strings
    private lateinit var rootView: LinearLayout
    private lateinit var contentFrame: FrameLayout
    private lateinit var chatScreen: LinearLayout
    private lateinit var notesScreen: LinearLayout
    private lateinit var settingsScreen: ScrollView

    private lateinit var chatTabButton: Button
    private lateinit var notesTabButton: Button
    private lateinit var settingsTabButton: Button

    private lateinit var chatStatusText: TextView
    private lateinit var chatListLabel: TextView
    private lateinit var chatListView: ListView
    private lateinit var chatCreateButton: Button
    private lateinit var chatTranscript: TextView
    private lateinit var chatMessageInput: EditText
    private lateinit var chatSendButton: Button

    private lateinit var notesListLabel: TextView
    private lateinit var notesListView: ListView
    private lateinit var noteTextInput: EditText
    private lateinit var noteTagsInput: EditText
    private lateinit var noteSourceValue: TextView
    private lateinit var noteReminderTimeValue: TextView
    private lateinit var noteReminderStateValue: TextView
    private lateinit var noteNewButton: Button
    private lateinit var noteSaveButton: Button
    private lateinit var noteDeleteButton: Button
    private lateinit var noteStatusText: TextView

    private lateinit var providerSpinner: Spinner
    private lateinit var modelLabel: TextView
    private lateinit var modelInput: EditText
    private lateinit var apiKeyInput: EditText
    private lateinit var themeSpinner: Spinner
    private lateinit var localeSpinner: Spinner
    private lateinit var settingsSaveButton: Button
    private lateinit var settingsStatusText: TextView

    private var chats: List<Chat> = emptyList()
    private var notes: List<Note> = emptyList()
    private var selectedChatId: String? = null
    private var selectedNoteId: String? = null

    private val availableProviders = listOf("Preview", "Groq")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        container = AppBootstrap(
            dataDirectory = resolveDataDirectory(),
            logger = defaultAppLogger(resolveLogLevel()),
        ).createContainer()
        settings = container.settingsService.load()
        strings = Strings(settings.locale)
        rootView = buildRootView()
        setContentView(rootView)
        refreshAll()
        showScreen(chatScreen)
    }

    private fun resolveDataDirectory(): Path {
        return filesDir.toPath().resolve("personal-assistant-memory")
    }

    private fun resolveLogLevel(): LogLevel {
        val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        return if (isDebuggable) LogLevel.DEBUG else LogLevel.WARN
    }

    private fun buildRootView(): LinearLayout {
        val root = verticalLayout()

        contentFrame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
        }

        chatScreen = buildChatScreen()
        notesScreen = buildNotesScreen()
        settingsScreen = buildSettingsScreen()

        contentFrame.addView(chatScreen)
        contentFrame.addView(notesScreen)
        contentFrame.addView(settingsScreen)
        root.addView(contentFrame)
        root.addView(buildBottomNavigation())
        return root
    }

    private fun buildChatScreen(): LinearLayout {
        chatStatusText = label()
        chatListLabel = label()
        chatListView = ListView(this).apply {
            choiceMode = ListView.CHOICE_MODE_SINGLE
            setOnItemClickListener { _, _, position, _ ->
                chats.getOrNull(position)?.let { chat ->
                    selectedChatId = chat.id
                    renderChat(chat)
                    setItemChecked(position, true)
                }
            }
        }
        chatCreateButton = button { createChat() }
        chatTranscript = label().apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        chatMessageInput = editText(singleLine = false)
        chatSendButton = button { sendChatMessage() }

        val messageRow = horizontalLayout().apply {
            addView(chatMessageInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(chatSendButton)
        }

        val transcriptContainer = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                0,
                1f,
            )
            addView(chatTranscript)
        }

        return verticalLayout().apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            addView(chatStatusText)
            addView(chatListLabel)
            addView(chatListView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(140)))
            addView(chatCreateButton)
            addView(transcriptContainer)
            addView(messageRow)
        }
    }

    private fun buildNotesScreen(): LinearLayout {
        notesListLabel = label()
        notesListView = ListView(this).apply {
            setOnItemClickListener { _, _, position, _ ->
                val note = notes.getOrNull(position) ?: return@setOnItemClickListener
                selectedNoteId = note.id
                loadNote(note)
            }
        }
        noteTextInput = editText(singleLine = false)
        noteTagsInput = editText(singleLine = true)
        noteSourceValue = label()
        noteReminderTimeValue = label()
        noteReminderStateValue = label()
        noteNewButton = button { clearNoteEditor() }
        noteSaveButton = button { saveNote() }
        noteDeleteButton = button { deleteNote() }
        noteStatusText = label()

        val buttons = horizontalLayout().apply {
            addView(noteNewButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(noteSaveButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(noteDeleteButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }

        return verticalLayout().apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            addView(notesListLabel)
            addView(notesListView, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            addView(noteTextInput)
            addView(noteTagsInput)
            addView(noteSourceValue)
            addView(noteReminderTimeValue)
            addView(noteReminderStateValue)
            addView(buttons)
            addView(noteStatusText)
        }
    }

    private fun buildSettingsScreen(): ScrollView {
        providerSpinner = Spinner(this)
        modelLabel = label()
        modelInput = editText(singleLine = true)
        apiKeyInput = editText(singleLine = true).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        themeSpinner = Spinner(this)
        localeSpinner = Spinner(this)
        settingsSaveButton = button { saveSettings() }
        settingsStatusText = label()

        val content = verticalLayout().apply {
            setPadding(dp(12), dp(12), dp(12), dp(12))
            addView(label().apply { text = strings.text("settings.provider") })
            addView(providerSpinner)
            addView(modelLabel)
            addView(modelInput)
            addView(label().apply { text = strings.text("settings.apiKey") })
            addView(apiKeyInput)
            addView(label().apply { text = strings.text("settings.theme") })
            addView(themeSpinner)
            addView(label().apply { text = strings.text("settings.locale") })
            addView(localeSpinner)
            addView(settingsSaveButton)
            addView(settingsStatusText)
        }

        return ScrollView(this).apply { addView(content) }
    }

    private fun buildBottomNavigation(): LinearLayout {
        chatTabButton = button { showScreen(chatScreen) }
        notesTabButton = button { showScreen(notesScreen) }
        settingsTabButton = button { showScreen(settingsScreen) }

        return horizontalLayout().apply {
            setPadding(dp(8), dp(8), dp(8), dp(8))
            addView(chatTabButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(notesTabButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(settingsTabButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun refreshAll() {
        strings = Strings(settings.locale)
        title = strings.text("app.title")
        refreshLocalizedText()
        refreshSettings()
        refreshChats()
        refreshNotes()
        applyTheme()
    }

    private fun refreshLocalizedText() {
        chatTabButton.text = strings.text("tab.chat")
        notesTabButton.text = strings.text("tab.notes")
        settingsTabButton.text = strings.text("tab.settings")
        chatListLabel.text = strings.text("chat.list")
        chatCreateButton.text = strings.text("chat.new")
        chatMessageInput.hint = strings.text("chat.input")
        chatSendButton.text = strings.text("chat.send")
        notesListLabel.text = strings.text("notes.list")
        noteTextInput.hint = strings.text("notes.text")
        noteTagsInput.hint = strings.text("notes.tags")
        noteNewButton.text = strings.text("notes.new")
        noteSaveButton.text = strings.text("notes.save")
        noteDeleteButton.text = strings.text("notes.delete")
        modelInput.hint = strings.text("settings.model")
        apiKeyInput.hint = strings.text("settings.apiKey")
        settingsSaveButton.text = strings.text("settings.save")
        modelLabel.text = strings.text("settings.model")
        chatStatusText.text = chatStatus()
    }

    private fun refreshSettings() {
        providerSpinner.adapter = spinnerAdapter(availableProviders)
        providerSpinner.setSelection(providerSelection(settings.llmConfiguration.provider))
        providerSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                onProviderSelected(availableProviders.getOrElse(position) { availableProviders.first() })
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        modelInput.setText(settings.llmConfiguration.model)
        apiKeyInput.setText(settings.llmConfiguration.apiKey)
        syncProviderFields()

        themeSpinner.adapter = spinnerAdapter(
            listOf(
                strings.text("settings.theme.system"),
                strings.text("settings.theme.light"),
                strings.text("settings.theme.dark"),
            ),
        )
        themeSpinner.setSelection(
            when (settings.theme) {
                AppTheme.SYSTEM -> 0
                AppTheme.LIGHT -> 1
                AppTheme.DARK -> 2
            },
        )

        localeSpinner.adapter = spinnerAdapter(
            listOf(
                strings.text("settings.locale.english"),
                strings.text("settings.locale.spanish"),
            ),
        )
        localeSpinner.setSelection(
            when (settings.locale) {
                AppLocale.ENGLISH -> 0
                AppLocale.SPANISH -> 1
            },
        )
    }

    private fun refreshChats() {
        chats = container.assistantChatService.listChats()
        chatListView.adapter = chatListAdapter(chats.map { chatListItem(it) })
        val selectedIndex = chats.indexOfFirst { it.id == selectedChatId }.takeIf { it >= 0 } ?: 0
        val selectedChat = chats.getOrNull(selectedIndex)
        if (selectedChat != null) {
            selectedChatId = selectedChat.id
            chatListView.setItemChecked(selectedIndex, true)
            renderChat(selectedChat)
        } else {
            chatTranscript.text = strings.text("chat.empty")
        }
        chatStatusText.text = chatStatus()
    }

    private fun renderChat(chat: Chat) {
        chatTranscript.text = if (chat.messages.isEmpty()) {
            strings.text("chat.empty")
        } else {
            chat.messages.joinToString(separator = "\n\n") { renderMessage(it) }
        }
    }

    private fun refreshNotes() {
        notes = container.notesService.listNotes()
        notesListView.adapter = spinnerAdapter(notes.map { noteSummary(it) })
        val selected = selectedNoteId?.let { id -> notes.firstOrNull { it.id == id } }
        if (selected != null) {
            loadNote(selected)
        } else if (notes.isNotEmpty()) {
            val first = notes.first()
            selectedNoteId = first.id
            loadNote(first)
        } else {
            clearNoteEditor()
        }
    }

    private fun loadNote(note: Note) {
        noteTextInput.setText(note.text)
        noteTagsInput.setText(note.tags.joinToString(" "))
        noteSourceValue.text = "${strings.text("notes.source")}: ${sourceLabel(note)}"
        val reminderMetadata = NotePresentation.reminderMetadata(note, strings)
        noteReminderTimeValue.text = reminderMetadata?.timeLabel.orEmpty()
        noteReminderStateValue.text = reminderMetadata?.stateLabel.orEmpty()
    }

    private fun clearNoteEditor() {
        selectedNoteId = null
        noteTextInput.setText("")
        noteTagsInput.setText("")
        noteSourceValue.text = "${strings.text("notes.source")}: ${strings.text("notes.source.user")}"
        noteReminderTimeValue.text = ""
        noteReminderStateValue.text = ""
        noteStatusText.text = ""
    }

    private fun createChat() {
        val chat = container.assistantChatService.createChat()
        selectedChatId = chat.id
        refreshChats()
    }

    private fun sendChatMessage() {
        val chatId = selectedChatId ?: return
        val text = chatMessageInput.text.toString()
        if (text.isBlank()) {
            return
        }
        setChatSending(enabled = false)
        Thread {
            try {
                val result = container.assistantChatService.sendMessage(chatId, text)
                runOnUiThread {
                    chatMessageInput.setText("")
                    refreshChats()
                    renderChat(result.chat)
                    setChatSending(enabled = true)
                }
            } catch (error: Exception) {
                runOnUiThread {
                    setChatSending(enabled = true)
                    toast(error.message ?: "Failed to send message.")
                }
            }
        }.start()
    }

    private fun setChatSending(enabled: Boolean) {
        chatSendButton.isEnabled = enabled
        chatMessageInput.isEnabled = enabled
        chatCreateButton.isEnabled = enabled
        chatListView.isEnabled = enabled
    }

    private fun saveNote() {
        try {
            val note = if (selectedNoteId == null) {
                container.notesService.createNote(
                    text = noteTextInput.text.toString(),
                    tags = parseManualTags(noteTagsInput.text.toString()),
                    reminderTime = null,
                )
            } else {
                val existingNote = notes.firstOrNull { it.id == selectedNoteId } ?: return
                container.notesService.updateNote(
                    noteId = existingNote.id,
                    text = noteTextInput.text.toString(),
                    tags = parseManualTags(noteTagsInput.text.toString()),
                    reminderTime = existingNote.reminderTime,
                )
            }
            selectedNoteId = note.id
            noteStatusText.text = strings.text("status.saved")
            refreshNotes()
        } catch (error: IllegalArgumentException) {
            toast(error.message ?: "Invalid note.")
        }
    }

    private fun deleteNote() {
        val noteId = selectedNoteId ?: return
        container.notesService.deleteNote(noteId)
        clearNoteEditor()
        refreshNotes()
        noteStatusText.text = strings.text("status.saved")
    }

    private fun saveSettings() {
        val provider = selectedProvider()
        val result = container.settingsService.saveDetailed(
            provider = provider,
            model = modelInput.text.toString(),
            apiKey = apiKeyInput.text.toString(),
            theme = when (themeSpinner.selectedItemPosition) {
                1 -> AppTheme.LIGHT
                2 -> AppTheme.DARK
                else -> AppTheme.SYSTEM
            },
            locale = when (localeSpinner.selectedItemPosition) {
                1 -> AppLocale.SPANISH
                else -> AppLocale.ENGLISH
            },
        )
        settings = result.settings
        settingsStatusText.text = if (result.llmSaved) {
            strings.text("status.saved")
        } else {
            strings.text("settings.status.llmNotSaved")
        }
        refreshAll()
    }

    private fun onProviderSelected(provider: String) {
        val providerSettings = container.settingsService.selectProvider(provider)
        settings = settings.withThemeAndLocale(providerSettings.theme, providerSettings.locale)
            .selectProvider(provider)
            .saveLlmConfiguration(providerSettings.llmConfiguration)
        modelInput.setText(providerSettings.llmConfiguration.model)
        apiKeyInput.setText(providerSettings.llmConfiguration.apiKey)
        syncProviderFields()
    }

    private fun syncProviderFields() {
        val isPreview = selectedProvider().equals("Preview", ignoreCase = true)
        modelLabel.visibility = if (isPreview) View.GONE else View.VISIBLE
        modelInput.visibility = if (isPreview) View.GONE else View.VISIBLE
    }

    private fun showScreen(screen: View) {
        chatScreen.visibility = if (screen === chatScreen) View.VISIBLE else View.GONE
        notesScreen.visibility = if (screen === notesScreen) View.VISIBLE else View.GONE
        settingsScreen.visibility = if (screen === settingsScreen) View.VISIBLE else View.GONE
    }

    private fun chatStatus(): String {
        return if (settings.llmConfiguration.isComplete()) {
            strings.text("chat.status.configured")
        } else {
            strings.text("chat.status.missing")
        }
    }

    private fun renderMessage(message: Message): String {
        return "${message.role.name.lowercase().replaceFirstChar { it.uppercase() }}: ${message.text}"
    }

    private fun noteSummary(note: Note): String {
        val preview = note.text.lineSequence().firstOrNull()?.take(32).orEmpty()
        return if (note.tags.isEmpty()) preview else "$preview [${note.tags.joinToString(",")}]"
    }

    private fun chatListItem(chat: Chat): String {
        val preview = chat.messages.lastOrNull()?.text?.lineSequence()?.firstOrNull()?.take(40)
            ?: strings.text("chat.empty")
        return "${chat.title}\n$preview"
    }

    private fun sourceLabel(note: Note): String {
        return when (note.source.name) {
            "USER" -> strings.text("notes.source.user")
            "ASSISTANT" -> strings.text("notes.source.assistant")
            else -> note.source.name.lowercase().replaceFirstChar { it.uppercase() }
        }
    }

    private fun parseManualTags(tagsText: String): List<String> {
        return tagsText.split(Regex("\\s+")).filter { it.isNotBlank() }
    }

    private fun selectedProvider(): String {
        return availableProviders.getOrElse(providerSpinner.selectedItemPosition) { availableProviders.first() }
    }

    private fun providerSelection(savedProvider: String): Int {
        val savedIndex = availableProviders.indexOfFirst { it.equals(savedProvider, ignoreCase = true) }
        return if (savedIndex >= 0) savedIndex else 0
    }

    private fun applyTheme() {
        val background = when (settings.theme) {
            AppTheme.DARK -> Color.rgb(29, 35, 42)
            AppTheme.SYSTEM, AppTheme.LIGHT -> Color.rgb(246, 244, 239)
        }
        val foreground = when (settings.theme) {
            AppTheme.DARK -> Color.rgb(243, 241, 234)
            AppTheme.SYSTEM, AppTheme.LIGHT -> Color.rgb(34, 38, 43)
        }
        val secondary = when (settings.theme) {
            AppTheme.DARK -> Color.rgb(40, 49, 58)
            AppTheme.SYSTEM, AppTheme.LIGHT -> Color.WHITE
        }
        styleView(rootView, background, foreground, secondary)
    }

    private fun styleView(view: View, background: Int, foreground: Int, secondary: Int) {
        when (view) {
            is TextView -> {
                view.setTextColor(foreground)
                if (view is EditText) {
                    view.setBackgroundColor(secondary)
                    view.setHintTextColor(adjustAlpha(foreground, 0.55f))
                } else if (view is Button) {
                    view.setBackgroundColor(secondary)
                } else {
                    view.setBackgroundColor(background)
                }
            }
            is Spinner, is ListView -> view.setBackgroundColor(secondary)
            else -> view.setBackgroundColor(background)
        }

        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                styleView(view.getChildAt(index), background, foreground, secondary)
            }
        }
    }

    private fun adjustAlpha(color: Int, factor: Float): Int {
        val alpha = (Color.alpha(color) * factor).toInt()
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))
    }

    private fun spinnerAdapter(items: List<String>): ArrayAdapter<String> {
        return ArrayAdapter(this, android.R.layout.simple_spinner_item, items).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
    }

    private fun chatListAdapter(items: List<String>): ArrayAdapter<String> {
        return ArrayAdapter(this, android.R.layout.simple_list_item_activated_1, items)
    }

    private fun verticalLayout(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
        }
    }

    private fun horizontalLayout(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            )
        }
    }

    private fun editText(singleLine: Boolean): EditText {
        return EditText(this).apply {
            setSingleLine(singleLine)
        }
    }

    private fun label(): TextView {
        return TextView(this)
    }

    private fun button(onClick: () -> Unit): Button {
        return Button(this).apply {
            setOnClickListener { onClick() }
        }
    }

    private fun dp(value: Int): Int {
        val density = resources.displayMetrics.density
        return (value * density).toInt()
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}
