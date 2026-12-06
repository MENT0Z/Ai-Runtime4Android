package com.mruraza.llm_adapter.api

import com.mruraza.llm_adapter.contract.LlmMessage
import com.mruraza.llm_adapter.contract.LlmRequest
import com.mruraza.llm_adapter.contract.LlmRole
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** LlmRequest -> OpenAI-compatible JSON body used by OpenRouter's /chat/completions. */
@Singleton
class ApiRequestMapper @Inject constructor(
    private val config: OpenRouterConfig
) {

    fun toJson(request: LlmRequest, model: String, stream: Boolean): String {
        val root = JSONObject()
        root.put("model", model)
        root.put("messages", toMessages(request.messages))
        request.temperature?.let { root.put("temperature", it.toDouble()) }
        request.topP?.let { root.put("top_p", it.toDouble()) }
        request.maxTokens?.let { root.put("max_tokens", it) }
        if (request.stopSequences.isNotEmpty()) root.put("stop", JSONArray(request.stopSequences))
        if (stream) root.put("stream", true)
        return root.toString()
    }

    private fun toMessages(messages: List<LlmMessage>): JSONArray {
        val prepared = if (config.inlineSystemPrompt) inlineSystem(messages) else messages
        val array = JSONArray()
        for (m in prepared) {
            val obj = JSONObject()
            when (m.role) {
                LlmRole.SYSTEM -> obj.put("role", "system").put("content", m.content)
                LlmRole.USER -> obj.put("role", "user").put("content", m.content)
                LlmRole.ASSISTANT -> obj.put("role", "assistant").put("content", m.content)
                // A real "tool" role needs a tool_call_id; until tool calling exists, send as user text.
                LlmRole.TOOL -> obj.put("role", "user").put("content", "Tool result:\n${m.content}")
            }
            array.put(obj)
        }
        return array
    }

    /** Merge all system messages into the first user message. */
    private fun inlineSystem(messages: List<LlmMessage>): List<LlmMessage> {
        val system = messages.filter { it.role == LlmRole.SYSTEM }.joinToString("\n\n") { it.content }
        val rest = messages.filter { it.role != LlmRole.SYSTEM }.toMutableList()
        if (system.isBlank()) return rest
        val firstUser = rest.indexOfFirst { it.role == LlmRole.USER }
        if (firstUser >= 0) {
            rest[firstUser] = rest[firstUser].copy(content = "$system\n\n${rest[firstUser].content}")
        } else {
            rest.add(0, LlmMessage(LlmRole.USER, system))
        }
        return rest
    }
}