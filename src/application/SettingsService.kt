package application

import domain.AppLocale
import domain.AppSettings
import domain.AppTheme
import domain.LlmConfiguration

class SettingsService(
    private val settingsRepository: SettingsRepository,
    private val logger: AppLogger = NoOpAppLogger,
) {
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

    fun save(provider: String, model: String, apiKey: String, theme: AppTheme, locale: AppLocale): AppSettings {
        val settings = AppSettings.create(
            llmConfiguration = LlmConfiguration.create(provider, model, apiKey),
            theme = theme,
            locale = locale,
        )
        settingsRepository.save(settings)
        logger.info(
            event = "settings.save.completed",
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
}
