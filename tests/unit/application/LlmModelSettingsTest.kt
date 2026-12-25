package tests.unit.application

import application.LlmModelCatalog
import application.LlmModelDefinition
import application.SettingsRepository
import application.SettingsService
import domain.AppLocale
import domain.AppSettings
import domain.AppTheme
import domain.LlmConfiguration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LlmModelSettingsTest {
    @Test
    fun groqCatalogContainsRequestedModelsInDefaultOrder() {
        assertEquals(
            listOf("openai/gpt-oss-120b", "openai/gpt-oss-20b", "qwen/qwen3.8-27b"),
            LlmModelCatalog.groq.models.map { it.id },
        )
    }

    @Test
    fun settingsCanSaveAndReloadEveryCatalogModel() {
        val repository = ModelSettingsRepository(AppSettings.defaults())
        val service = SettingsService(repository)

        LlmModelCatalog.groq.models.forEach { model ->
            val result = service.saveDetailed("Groq", model.id, "secret", AppTheme.DARK, AppLocale.SPANISH)

            assertTrue(result.llmSaved)
            assertEquals(model.id, SettingsService(repository).load().llmConfiguration.model)
        }
        assertEquals(LlmModelCatalog.groq.models, service.availableModels("gRoQ"))
        assertTrue(service.availableModels("Preview").isEmpty())
        assertTrue(service.availableModels("unknown").isEmpty())
    }

    @Test
    fun savedModelOutsideCatalogIsPreservedAcrossProviderSelectionAndSave() {
        val catalog = LlmModelCatalog(listOf(LlmModelDefinition("replacement/model", 8192)))
        val oldModel = "llama-3.3-70b-versatile"
        val initial = settings(oldModel).saveLlmConfiguration(LlmConfiguration.create("Preview", "", ""))
        val repository = ModelSettingsRepository(initial)
        val service = SettingsService(repository, modelCatalog = catalog)

        val loaded = service.load()
        val groq = service.selectProvider("Groq").llmConfiguration

        assertEquals("Preview", loaded.llmConfiguration.provider)
        assertEquals(oldModel, groq.model)
        assertEquals("secret", groq.apiKey)
        assertEquals(AppTheme.DARK, loaded.theme)
        assertEquals(AppLocale.SPANISH, loaded.locale)
        assertEquals(0, repository.saveCount)

        val saved = service.save("Groq", oldModel, groq.apiKey, loaded.theme, loaded.locale)
        assertEquals(oldModel, saved.llmConfiguration.model)
        assertEquals(oldModel, service.load().llmConfiguration.model)
        assertEquals(1, repository.saveCount)
    }

    @Test
    fun customModelsArePreservedWithoutWritingOnLoad() {
        val repository = ModelSettingsRepository(settings("custom/model"))
        val service = SettingsService(repository)

        assertEquals("custom/model", service.load().llmConfiguration.model)
        assertEquals(0, repository.saveCount)
        val saved = service.save("Groq", "another/custom", "secret", AppTheme.SYSTEM, AppLocale.ENGLISH)
        assertEquals("another/custom", saved.llmConfiguration.model)
    }

    @Test
    fun incompleteSettingsRemainIncompleteAndPreviewNeedsNoCredentials() {
        val service = SettingsService(ModelSettingsRepository(AppSettings.defaults()))

        assertFalse(service.saveDetailed("Groq", "", "secret", AppTheme.SYSTEM, AppLocale.ENGLISH).llmSaved)
        assertFalse(service.saveDetailed("Groq", LlmModelCatalog.groq.defaultModel.id, "", AppTheme.SYSTEM, AppLocale.ENGLISH).llmSaved)
        assertTrue(service.saveDetailed("Preview", "", "", AppTheme.SYSTEM, AppLocale.ENGLISH).llmSaved)
    }

    @Test
    fun catalogRejectsInvalidConfigurations() {
        val model = LlmModelDefinition("model", 8192)
        val invalidFactories = listOf<() -> LlmModelCatalog>(
            { LlmModelCatalog(emptyList()) },
            { LlmModelCatalog(listOf(model, model)) },
            { LlmModelCatalog(listOf(model.copy(id = ""))) },
            { LlmModelCatalog(listOf(model.copy(contextWindowTokens = 0))) },
        )
        invalidFactories.forEach { factory ->
            assertTrue(runCatching { factory() }.exceptionOrNull() is IllegalArgumentException)
        }
    }

    private fun settings(model: String): AppSettings = AppSettings.create(
        LlmConfiguration.create("Groq", model, "secret"), AppTheme.DARK, AppLocale.SPANISH,
    )
}

private class ModelSettingsRepository(var settings: AppSettings) : SettingsRepository {
    var saveCount = 0

    override fun load(): AppSettings = settings

    override fun save(settings: AppSettings) {
        this.settings = settings
        saveCount++
    }
}
