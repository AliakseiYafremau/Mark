package tests.unit.application

import application.*
import domain.LlmConfiguration
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant

class ChatTitleGeneratorTest {
    private val now = Instant.EPOCH
    private val configuration = LlmConfiguration.create("Groq", "model", "key")

    @Test
    fun generatesTitleWithNoToolsFromSuppliedMessage() {
        var captured: LlmRequest? = null
        val gateway = object : LlmGateway {
            override fun respond(request: LlmRequest): LlmOutcome {
                captured = request; return AssistantReply("  \"Dentist appointment\"  ")
            }
        }
        assertEquals("Dentist appointment", LlmChatTitleGenerator(gateway).generateTitle("Call the dentist", configuration, now))
        assertTrue(captured!!.availableTools.isEmpty())
        assertTrue(captured!!.conversation.messages.single().text.contains("Call the dentist"))
    }

    @Test
    fun errorsToolCallsAndBlankRepliesFallBackToFirstFiveWords() {
        listOf<LlmOutcome?>(LlmError("offline"), ToolCallRequest("unexpected", emptyMap()), AssistantReply("  "), AssistantReply("\"\""), null).forEach { outcome ->
            val gateway = object : LlmGateway {
                override fun respond(request: LlmRequest) = outcome ?: throw IllegalStateException("offline")
            }
            assertEquals("It is time to call", LlmChatTitleGenerator(gateway).generateTitle("It is time to call your dentist", configuration, now))
        }
    }

    @Test
    fun previewIncompleteConfigurationAndEmptyTextHaveDeterministicFallbackWithoutNetwork() {
        val generator = LlmChatTitleGenerator(object : LlmGateway {
            override fun respond(request: LlmRequest): LlmOutcome = error("Must not call LLM")
        })
        listOf(LlmConfiguration.create("Preview", "", ""), LlmConfiguration.create("", "", "")).forEach {
            assertEquals("Hello world", generator.generateTitle("  Hello, world!  ", it, now))
            assertEquals("New chat", generator.generateTitle(" ", it, now))
        }
    }
}
