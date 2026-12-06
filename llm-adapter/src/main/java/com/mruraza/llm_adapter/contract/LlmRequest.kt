package com.mruraza.llm_adapter.contract

enum class LlmRole { SYSTEM, USER, ASSISTANT, TOOL }

data class LlmMessage(
    val role: LlmRole,
    val content: String
)

/**
 * Provider-independent request. Nothing here is OpenRouter/OpenAI specific.
 * PromptManager currently returns a String, so [fromPrompt] is the main entry point.
 */
data class LlmRequest(
    val messages: List<LlmMessage>,
    /** null = let the provider choose its default / fallback list. */
    val model: String? = null,
    val temperature: Float? = null,
    val maxTokens: Int? = null,
    val topP: Float? = null,
    val stopSequences: List<String> = emptyList(),
    /** Free-form tags for logging/tracing (sessionId, agentId...). Never sent to the model. */
    val metadata: Map<String, String> = emptyMap()
) {
    companion object {
        /** Wrap a compiled prompt string (PromptManager.compile(...)) into a request. */
        fun fromPrompt(
            prompt: String,
            systemPrompt: String? = null,
            model: String? = null,
            temperature: Float? = null,
            maxTokens: Int? = null,
            metadata: Map<String, String> = emptyMap()
        ): LlmRequest {
            val messages = buildList {
                if (!systemPrompt.isNullOrBlank()) add(LlmMessage(LlmRole.SYSTEM, systemPrompt))
                add(LlmMessage(LlmRole.USER, prompt))
            }
            return LlmRequest(messages, model, temperature, maxTokens, metadata = metadata)
        }
    }
}