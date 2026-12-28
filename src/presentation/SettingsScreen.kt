package presentation

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import app.AppContainer
import domain.AppLocale
import domain.AppTheme
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import androidx.lifecycle.viewModelScope

data class SettingsOption(
    val id: String,
    val label: String,
)

data class SupportedProvider(
    val id: String,
    val label: String,
    val requiresApiKey: Boolean,
)

data class SettingsUiState(
    val theme: AppTheme = AppTheme.SYSTEM,
    val locale: AppLocale = AppLocale.ENGLISH,
    val selectedProviderId: String = "",
    val selectedModelId: String = "",
    val apiKey: String = "",
    val providerOptions: List<SettingsOption> = emptyList(),
    val modelOptions: List<SettingsOption> = emptyList(),
    val showModelSelector: Boolean = false,
    val showApiKeyField: Boolean = false,
)

private val previewProvider = SupportedProvider(
    id = "Preview",
    label = "Preview",
    requiresApiKey = false,
)

private val groqProvider = SupportedProvider(
    id = "Groq",
    label = "Groq",
    requiresApiKey = true,
)

private val supportedProviders = listOf(previewProvider, groqProvider)

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModel(
    private val container: AppContainer,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO.limitedParallelism(1),
) : ViewModel() {
    private val _uiState = MutableStateFlow(buildInitialState())
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    fun selectTheme(theme: AppTheme) {
        updateState(theme = theme)
        persistCurrentState()
    }

    fun selectLocale(locale: AppLocale) {
        updateState(locale = locale)
        persistCurrentState()
    }

    fun selectProvider(providerId: String) {
        val selectedProvider = providerById(providerId) ?: return
        val selectedSettings = container.settingsService.selectProvider(selectedProvider.id)
        val selectedConfiguration = selectedSettings.llmConfiguration
        val selectedModelId = selectedConfiguration.model.ifBlank {
            container.settingsService.availableModels(selectedProvider.id).firstOrNull()?.id.orEmpty()
        }
        _uiState.value = buildState(
            theme = _uiState.value.theme,
            locale = _uiState.value.locale,
            provider = selectedProvider,
            modelId = selectedModelId,
            apiKey = selectedConfiguration.apiKey,
        )
        persistCurrentState()
    }

    fun selectModel(modelId: String) {
        updateState(selectedModelId = modelId)
        persistCurrentState()
    }

    fun updateApiKey(apiKey: String) {
        updateState(apiKey = apiKey)
        persistCurrentState()
    }

    private fun buildInitialState(): SettingsUiState {
        val settings = container.settingsService.load()
        val provider = providerById(settings.llmConfiguration.provider) ?: previewProvider
        val modelId = settings.llmConfiguration.model.ifBlank {
            container.settingsService.availableModels(provider.id).firstOrNull()?.id.orEmpty()
        }
        return buildState(
            theme = settings.theme,
            locale = settings.locale,
            provider = provider,
            modelId = modelId,
            apiKey = settings.llmConfiguration.apiKey,
        )
    }

    private fun buildState(
        theme: AppTheme,
        locale: AppLocale,
        provider: SupportedProvider,
        modelId: String,
        apiKey: String,
    ): SettingsUiState {
        val models = container.settingsService.availableModels(provider.id)
        return SettingsUiState(
            theme = theme,
            locale = locale,
            selectedProviderId = provider.id,
            selectedModelId = modelId,
            apiKey = apiKey,
            providerOptions = supportedProviders.map { SettingsOption(id = it.id, label = it.label) },
            modelOptions = models.map { SettingsOption(it.id, it.id) },
            showModelSelector = models.isNotEmpty(),
            showApiKeyField = provider.requiresApiKey,
        )
    }

    private fun persistCurrentState() {
        val state = _uiState.value
        viewModelScope.launch(dispatcher) {
            container.settingsService.save(
                provider = state.selectedProviderId,
                model = state.selectedModelId,
                apiKey = state.apiKey,
                theme = state.theme,
                locale = state.locale,
            )
        }
    }

    private fun updateState(
        theme: AppTheme = _uiState.value.theme,
        locale: AppLocale = _uiState.value.locale,
        selectedProviderId: String = _uiState.value.selectedProviderId,
        selectedModelId: String = _uiState.value.selectedModelId,
        apiKey: String = _uiState.value.apiKey,
    ) {
        val provider = providerById(selectedProviderId) ?: return
        _uiState.value = buildState(
            theme = theme,
            locale = locale,
            provider = provider,
            modelId = selectedModelId,
            apiKey = apiKey,
        )
    }

    private fun providerById(id: String): SupportedProvider? {
        return supportedProviders.firstOrNull { provider -> provider.id.equals(id, ignoreCase = true) }
    }
}

class SettingsViewModelFactory(
    private val container: AppContainer,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        check(modelClass == SettingsViewModel::class.java) {
            "Unsupported ViewModel class: ${modelClass.name}"
        }
        return SettingsViewModel(container) as T
    }
}

@Composable
fun SettingsDialog(
    uiState: SettingsUiState,
    strings: Strings,
    onDismiss: () -> Unit,
    onThemeSelected: (AppTheme) -> Unit,
    onLocaleSelected: (AppLocale) -> Unit,
    onProviderSelected: (String) -> Unit,
    onModelSelected: (String) -> Unit,
    onApiKeyChanged: (String) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    AlertDialog(
        modifier = Modifier.testTag("settings-dialog"),
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Default.Settings,
                contentDescription = null,
            )
        },
        title = {
            Text(strings.text("settings.title"))
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(MarkSpacing.medium),
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
            ) {
                Text(strings.text("settings.appearance"), style = MaterialTheme.typography.titleMedium)
                SelectionField(
                    label = strings.text("settings.theme"),
                    value = themeLabel(uiState.theme, strings),
                    options = listOf(
                        SettingsOption(AppTheme.SYSTEM.name, strings.text("settings.theme.system")),
                        SettingsOption(AppTheme.LIGHT.name, strings.text("settings.theme.light")),
                        SettingsOption(AppTheme.DARK.name, strings.text("settings.theme.dark")),
                    ),
                    onSelected = { id -> onThemeSelected(AppTheme.valueOf(id)) },
                    tag = "settings-theme-selector",
                )
                SelectionField(
                    label = strings.text("settings.locale"),
                    value = localeLabel(uiState.locale, strings),
                    options = listOf(
                        SettingsOption(AppLocale.ENGLISH.name, strings.text("settings.locale.english")),
                        SettingsOption(AppLocale.SPANISH.name, strings.text("settings.locale.spanish")),
                    ),
                    onSelected = { id -> onLocaleSelected(AppLocale.valueOf(id)) },
                    tag = "settings-locale-selector",
                )
                Text(strings.text("settings.assistant"), style = MaterialTheme.typography.titleMedium)
                SelectionField(
                    label = strings.text("settings.provider"),
                    value = uiState.providerOptions.firstOrNull { option -> option.id == uiState.selectedProviderId }?.label.orEmpty(),
                    options = uiState.providerOptions,
                    onSelected = onProviderSelected,
                    tag = "settings-provider-selector",
                )
                if (uiState.showModelSelector) {
                    EditableSelectionField(
                        label = strings.text("settings.model"),
                        value = uiState.selectedModelId,
                        options = uiState.modelOptions,
                        onValueChange = onModelSelected,
                        tag = "settings-model-selector",
                    )
                }
                if (uiState.showApiKeyField) {
                    OutlinedTextField(
                        value = uiState.apiKey,
                        onValueChange = onApiKeyChanged,
                        label = { Text(strings.text("settings.apiKey")) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = MaterialTheme.shapes.medium,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings-api-key-input"),
                    )
                }
                if (android.os.Build.VERSION.SDK_INT >= 31) {
                    TextButton(onClick = {
                        context.startActivity(android.content.Intent(
                            android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            android.net.Uri.parse("package:${context.packageName}"),
                        ))
                    }) {
                        Text(strings.text("reminders.permission.open"))
                    }
                }
            }
        },
        confirmButton = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("close-settings"),
                ) {
                    Text(strings.text("settings.close"))
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EditableSelectionField(
    label: String,
    value: String,
    options: List<SettingsOption>,
    onValueChange: (String) -> Unit,
    tag: String,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${tag}-container"),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            shape = MaterialTheme.shapes.medium,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
                .menuAnchor(
                    type = MenuAnchorType.Companion.PrimaryEditable,
                    enabled = true,
                ),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    onClick = {
                        expanded = false
                        onValueChange(option.id)
                    },
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionField(
    label: String,
    value: String,
    options: List<SettingsOption>,
    onSelected: (String) -> Unit,
    tag: String,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = !expanded },
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${tag}-container"),
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = {},
            readOnly = true,
            label = { Text(label) },
            shape = MaterialTheme.shapes.medium,
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
                .menuAnchor(
                    type = MenuAnchorType.Companion.PrimaryNotEditable,
                    enabled = true,
                ),
        )
        ExposedDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = option.label,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    },
                    onClick = {
                        expanded = false
                        onSelected(option.id)
                    },
                )
            }
        }
    }
}

private fun themeLabel(theme: AppTheme, strings: Strings): String {
    return when (theme) {
        AppTheme.SYSTEM -> strings.text("settings.theme.system")
        AppTheme.LIGHT -> strings.text("settings.theme.light")
        AppTheme.DARK -> strings.text("settings.theme.dark")
    }
}

private fun localeLabel(locale: AppLocale, strings: Strings): String {
    return when (locale) {
        AppLocale.ENGLISH -> strings.text("settings.locale.english")
        AppLocale.SPANISH -> strings.text("settings.locale.spanish")
    }
}
