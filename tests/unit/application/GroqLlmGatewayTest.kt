package tests.unit.application

import adapters.GroqLlmGateway
import adapters.JsonHttpTransport
import application.AssistantReply
import application.ExecutedToolCall
import application.LlmRequest
import application.LlmToolArgument
import application.LlmToolSpecification
import application.ToolResult
import domain.Chat
import domain.LlmConfiguration
import domain.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

class GroqLlmGatewayTest {
    @Test
    fun groqGatewayOmitsNullAssistantContentWhenReplayingToolCalls() {
        val transport = RecordingTransport(
            responseBody =
                """
                {
                  "choices": [
                    {
                      "message": {
                        "content": "Кассандра - это распределенная NoSQL база данных."
                      }
                    }
                  ]
                }
                """.trimIndent(),
        )
        val gateway = GroqLlmGateway(transport = transport)
        val now = Instant.parse("2026-08-13T09:00:00Z")
        val chat = Chat.createUserStartedChat(
            id = "chat-1",
            title = "Definition",
            now = now,
        ).apply {
            addMessage(
                Message.userPlainText(
                    id = "message-1",
                    text = "что такое Кассандра?",
                    createdAt = now,
                ),
            )
        }

        val outcome = gateway.respond(
            LlmRequest(
                configuration = LlmConfiguration.create("Groq", "llama-3.3-70b-versatile", "secret"),
                conversation = chat,
                latestUserMessage = "что такое Кассандра?",
                availableTools = listOf(
                    LlmToolSpecification(
                        name = "search_notes",
                        description = "Search notes by free-text query across note text and tags.",
                        arguments = listOf(
                            LlmToolArgument("query", "Free-text query to match against notes.", required = true),
                        ),
                    ),
                ),
                toolResults = listOf(
                    ToolResult(
                        toolName = "search_notes",
                        summary = "search_notes found no notes for \"Кассандра\".",
                        visibleToUser = false,
                    ),
                ),
                executedToolCalls = listOf(
                    ExecutedToolCall(
                        toolCallId = "call-1",
                        toolName = "search_notes",
                        arguments = mapOf("query" to "Кассандра"),
                        result = ToolResult(
                            toolName = "search_notes",
                            summary = "search_notes found no notes for \"Кассандра\".",
                            visibleToUser = false,
                        ),
                    ),
                ),
            ),
        )

        assertEquals(
            AssistantReply("Кассандра - это распределенная NoSQL база данных."),
            outcome,
        )
        assertFalse(transport.requestBody.contains("\"content\":null"))
        assertTrue(transport.requestBody.contains("\"role\":\"assistant\""))
        assertTrue(transport.requestBody.contains("\"tool_calls\""))
        assertTrue(transport.requestBody.contains("\"role\":\"tool\""))
        assertTrue(transport.requestBody.contains("\"tool_call_id\":\"call-1\""))
    }

    @Test
    fun groqGatewayRemapsDeprecatedLlama31InstantModel() {
        val transport = RecordingTransport(
            responseBody =
                """
                {
                  "choices": [
                    {
                      "message": {
                        "content": "ok"
                      }
                    }
                  ]
                }
                """.trimIndent(),
        )
        val gateway = GroqLlmGateway(transport = transport)
        val now = Instant.parse("2026-08-13T09:00:00Z")
        val chat = Chat.createUserStartedChat(
            id = "chat-1",
            title = "Question",
            now = now,
        ).apply {
            addMessage(
                Message.userPlainText(
                    id = "message-1",
                    text = "hello",
                    createdAt = now,
                ),
            )
        }

        gateway.respond(
            LlmRequest(
                configuration = LlmConfiguration.create("Groq", "llama-3.1-8b-instant", "secret"),
                conversation = chat,
                latestUserMessage = "hello",
                availableTools = emptyList(),
                toolResults = emptyList(),
                executedToolCalls = emptyList(),
            ),
        )

        assertTrue(transport.requestBody.contains("\"model\":\"llama-3.3-70b-versatile\""))
        assertFalse(transport.requestBody.contains("llama-3.1-8b-instant"))
    }
}

private class RecordingTransport(
    private val responseBody: String,
) : JsonHttpTransport {
    var requestBody: String = ""
        private set

    override fun postJson(url: String, apiKey: String, body: String): String {
        requestBody = body
        return responseBody
    }
}
