package application

import domain.AppLocale
import domain.AppSettings
import domain.AppTheme
import domain.LlmConfiguration

class SettingsService(
    private val settingsRepository: SettingsRepository,
) {
    fun load(): AppSettings {
        return settingsRepository.load()
    }

    fun save(provider: String, model: String, apiKey: String, theme: AppTheme, locale: AppLocale): AppSettings {
        val settings = AppSettings.create(
            llmConfiguration = LlmConfiguration.create(provider, model, apiKey),
            theme = theme,
            locale = locale,
        )
        settingsRepository.save(settings)
        return settings
    }
}
