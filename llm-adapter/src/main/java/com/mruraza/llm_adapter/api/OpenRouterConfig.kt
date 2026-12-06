package com.mruraza.llm_adapter.api

/**
 * Provided by the :app module (it owns BuildConfig / secrets). Example:
 *
 *   @Provides @Singleton
 *   fun openRouterConfig() = OpenRouterConfig(
 *       apiKeyProvider = { BuildConfig.OPENROUTER_API_KEY },
 *       appReferer = "https://yourapp.example", appTitle = "My Agent Runtime"
 *   )
 */
data class OpenRouterConfig(
    val apiKeyProvider: () -> String,
    val baseUrl: String = "https://openrouter.ai/api/v1",
    /** Tried in order; next one is used on rate-limit / model-unavailable / server errors. */
    val models: List<String> = DEFAULT_FREE_MODELS,
    /** Optional OpenRouter attribution headers. */
    val appReferer: String? = null,
    val appTitle: String? = null,
    val connectTimeoutMs: Long = 15_000,
    val readTimeoutMs: Long = 90_000,
    val maxRetries: Int = 2,
    val retryBackoffMs: Long = 1_000,
    val maxContextTokens: Int = 32_768,
    /**
     * Some free models reject the "system" role. When true, system messages are merged into
     * the first user message instead.
     */
    val inlineSystemPrompt: Boolean = false
) {
    companion object {
        /**
         * Free model ids change often. Verify at https://openrouter.ai/models?max_price=0
         * and override [models] if any of these are gone.
         */
        val DEFAULT_FREE_MODELS = listOf(
            "meta-llama/llama-3.3-70b-instruct:free",
            "deepseek/deepseek-chat-v3-0324:free",
            "google/gemma-3-27b-it:free",
            "mistralai/mistral-small-3.1-24b-instruct:free"
        )
    }
}