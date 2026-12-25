package application

import domain.AppLocale
import domain.AppSettings
import domain.AppTheme
import domain.LlmConfiguration

data class SettingsSaveResult(
    val settings: AppSettings,
    val llmSaved: Boolean,
)

class SettingsService(
    private val settingsRepository: SettingsRepository,
    private val logger: AppLogger = NoOpAppLogger,
    private val modelCatalog: LlmModelCatalog = LlmModelCatalog.groq,
) {
    fun availableModels(provider: String): List<LlmModelDefinition> {
        return if (provider.equals("Groq", ignoreCase = true)) modelCatalog.models else emptyList()
    }

    fun load(): AppSettings {
        val settings = settingsRepository.load()
        logger.debug(
            event = "settings.load.completed",
            metadata = mapOf(
                "provider" to settings.llmConfiguration.provider,
                "model_present" to settings.llmConfiguration.model.isNotBlank().toString(),
                "api_key_present" to settings.llmConfiguration.apiKey.isNotBlank().toString(),
                "theme" to settings.theme.name,
                "locale" to settings.locale.name,
            ),
        )
        return settings
    }

    fun selectProvider(provider: String): AppSettings {
        val settings = settingsRepository.load().selectProvider(provider)
        logger.debug(
            event = "settings.provider.selected",
            metadata = mapOf(
                "provider" to settings.llmConfiguration.provider,
                "model_present" to settings.llmConfiguration.model.isNotBlank().toString(),
                "api_key_present" to settings.llmConfiguration.apiKey.isNotBlank().toString(),
            ),
        )
        return settings
    }

    fun save(provider: String, model: String, apiKey: String, theme: AppTheme, locale: AppLocale): AppSettings {
        return saveDetailed(provider, model, apiKey, theme, locale).settings
    }

    fun saveDetailed(provider: String, model: String, apiKey: String, theme: AppTheme, locale: AppLocale): SettingsSaveResult {
        val existingSettings = settingsRepository.load()
        val candidateConfiguration = LlmConfiguration.create(provider, model, apiKey)
        val settings = existingSettings
            .selectProvider(provider)
            .withThemeAndLocale(theme, locale)
            .saveLlmConfiguration(candidateConfiguration)
        val llmSaved = candidateConfiguration.isComplete()
        settingsRepository.save(settings)
        logger.info(
            event = "settings.save.completed",
            metadata = mapOf(
                "provider" to settings.llmConfiguration.provider,
                "model_present" to settings.llmConfiguration.model.isNotBlank().toString(),
                "api_key_present" to settings.llmConfiguration.apiKey.isNotBlank().toString(),
                "theme" to settings.theme.name,
                "locale" to settings.locale.name,
                "llm_saved" to llmSaved.toString(),
            ),
        )
        return SettingsSaveResult(settings = settings, llmSaved = llmSaved)
    }

}
