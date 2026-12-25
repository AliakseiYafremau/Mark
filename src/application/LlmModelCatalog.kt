package application

data class LlmRateLimits(
    val requestsPerMinute: Int,
    val requestsPerDay: Int,
    val tokensPerMinute: Int,
    val tokensPerDay: Int,
)

data class LlmModelDefinition(
    val id: String,
    val contextWindowTokens: Int,
    val preview: Boolean = false,
    val freeTierLimits: LlmRateLimits? = null,
    val includeReasoning: Boolean? = null,
)

class LlmModelCatalog(
    val models: List<LlmModelDefinition>,
) {
    init {
        require(models.isNotEmpty()) { "A model catalog must have a default model." }
        require(models.all { it.id.isNotBlank() && it.contextWindowTokens > 0 })
        require(models.map { it.id }.distinct().size == models.size) { "Model ids must be unique." }
    }

    // Ordering determines the default; custom ids remain usable without a release.
    val defaultModel: LlmModelDefinition get() = models.first()

    fun find(modelId: String): LlmModelDefinition? = models.firstOrNull { it.id == modelId }

    companion object {
        // Groq Free Plan snapshot, checked 2026-12-25:
        // https://console.groq.com/docs/rate-limits
        // These are reference limits, not a local quota counter. Groq enforces account limits.
        private val freeTierLimits = LlmRateLimits(
            requestsPerMinute = 10,
            requestsPerDay = 100,
            tokensPerMinute = 8_000,
            tokensPerDay = 200_000,
        )

        // All supported Groq model settings live here. See https://console.groq.com/docs/models
        val groq = LlmModelCatalog(
            models = listOf(
                LlmModelDefinition(
                    id = "openai/gpt-oss-120b",
                    contextWindowTokens = 131_072,
                    freeTierLimits = freeTierLimits,
                    includeReasoning = false,
                ),
                LlmModelDefinition(
                    id = "openai/gpt-oss-20b",
                    contextWindowTokens = 131_072,
                    freeTierLimits = freeTierLimits,
                    includeReasoning = false,
                ),
                LlmModelDefinition(
                    id = "qwen/qwen3.8-27b",
                    contextWindowTokens = 131_072,
                    preview = true,
                    freeTierLimits = freeTierLimits,
                    includeReasoning = false,
                ),
            ),
        )
    }
}
