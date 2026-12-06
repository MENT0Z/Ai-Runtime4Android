package com.mruraza.llm_adapter.contract

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

interface LlmProvider {
    val id: String
    val capabilities: LlmCapabilities
    suspend fun isAvailable(): Boolean
    suspend fun generate(request: LlmRequest): LlmResponse
    fun stream(request: LlmRequest): Flow<LlmChunk>
}

suspend fun LlmProvider.generate(
    prompt: String,
    systemPrompt: String? = null,
    model: String? = null,
    temperature: Float? = null,
    maxTokens: Int? = null
): LlmResponse =
    generate(LlmRequest.fromPrompt(prompt, systemPrompt, model, temperature, maxTokens))

fun LlmProvider.streamText(prompt: String, systemPrompt: String? = null): Flow<String> =
    stream(LlmRequest.fromPrompt(prompt, systemPrompt)).map { it.delta }
