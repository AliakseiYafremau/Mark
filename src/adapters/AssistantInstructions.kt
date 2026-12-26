package adapters

import application.LlmRequestPurpose

internal object AssistantInstructions {
    private val prompts by lazy {
        LlmRequestPurpose.entries.associateWith { purpose ->
            val fileName = when (purpose) {
                LlmRequestPurpose.CHAT -> "chat.md"
                LlmRequestPurpose.REMINDER -> "reminder.md"
                LlmRequestPurpose.CHAT_TITLE -> "chat-title.md"
            }
            val path = "/assistant-instructions/$fileName"
            val stream = checkNotNull(AssistantInstructions::class.java.getResourceAsStream(path)) {
                "Assistant instructions resource is missing: $path"
            }
            stream.bufferedReader(Charsets.UTF_8).use { it.readText().trim() }.also {
                check(it.isNotBlank()) { "Assistant instructions resource is empty: $path" }
            }
        }
    }

    fun forPurpose(purpose: LlmRequestPurpose): String = prompts.getValue(purpose)
}
