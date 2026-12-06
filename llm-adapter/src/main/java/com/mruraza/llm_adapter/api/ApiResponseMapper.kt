package com.mruraza.llm_adapter.api

import com.mruraza.llm_adapter.contract.LlmChunk
import com.mruraza.llm_adapter.contract.LlmException
import com.mruraza.llm_adapter.contract.LlmResponse
import com.mruraza.llm_adapter.contract.LlmUsage
import org.json.JSONException
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

/** One parsed line of an SSE stream. */
sealed interface SseEvent {
    data class Chunk(val chunk: LlmChunk) : SseEvent
    data object Done : SseEvent
    data object Ignore : SseEvent
}

/** OpenRouter JSON / SSE / HTTP errors -> contract types. */
@Singleton
class ApiResponseMapper @Inject constructor() {

    // ---------------- normal response ----------------

    fun parseResponse(body: String): LlmResponse {
        val root = try {
            JSONObject(body)
        } catch (e: JSONException) {
            throw LlmException.ParseError("Invalid JSON from provider", e)
        }
        // OpenRouter can return an error object with HTTP 200
        root.optJSONObject("error")?.let { throw errorFromJson(it) }

        val choices = root.optJSONArray("choices")
        if (choices == null || choices.length() == 0) throw LlmException.EmptyResponse()
        val choice = choices.getJSONObject(0)
        val text = choice.optJSONObject("message")?.stringOrNull("content").orEmpty()
        if (text.isBlank()) throw LlmException.EmptyResponse()

        return LlmResponse(
            text = text,
            model = root.stringOrNull("model"),
            finishReason = choice.stringOrNull("finish_reason"),
            usage = parseUsage(root.optJSONObject("usage"))
        )
    }

    // ---------------- streaming ----------------

    fun parseStreamLine(line: String): SseEvent {
        val trimmed = line.trim()
        // blank lines and ": OPENROUTER PROCESSING" keep-alive comments
        if (trimmed.isEmpty() || trimmed.startsWith(":")) return SseEvent.Ignore
        if (!trimmed.startsWith("data:")) return SseEvent.Ignore

        val payload = trimmed.removePrefix("data:").trim()
        if (payload == "[DONE]") return SseEvent.Done

        val root = try {
            JSONObject(payload)
        } catch (e: JSONException) {
            throw LlmException.ParseError("Invalid stream chunk", e)
        }
        root.optJSONObject("error")?.let { throw errorFromJson(it) }

        val choice = root.optJSONArray("choices")?.optJSONObject(0)
        val delta = choice?.optJSONObject("delta")?.stringOrNull("content").orEmpty()
        val finish = choice?.stringOrNull("finish_reason")
        val usage = parseUsage(root.optJSONObject("usage"))

        if (delta.isEmpty() && finish == null && usage == null) return SseEvent.Ignore
        return SseEvent.Chunk(LlmChunk(delta, finish, usage, root.stringOrNull("model")))
    }

    // ---------------- errors ----------------

    /** For non-2xx HTTP responses. */
    fun toApiResponseMapperException(httpCode: Int, body: String?, retryAfterHeader: String? = null): LlmException {
        val message = extractMessage(body) ?: "HTTP $httpCode"
        return toApiResponseMapperExceptionn(httpCode, message, retryAfterHeader)
    }

    fun toApiResponseMapperExceptionn(httpCode: Int, message: String, retryAfterHeader: String? = null): LlmException =
        when (httpCode) {
            400 -> LlmException.InvalidRequest(message)
            401, 403 -> LlmException.Authentication(message)
            402 -> LlmException.InvalidRequest("Insufficient credits / payment required: $message")
            404 -> LlmException.ModelNotAvailable(null, message)
            408 -> LlmException.Timeout()
            429 -> LlmException.RateLimit(
                retryAfterMs = retryAfterHeader?.trim()?.toLongOrNull()?.times(1000),
                message = message
            )
            in 500..599 -> LlmException.ServerError(httpCode, message)
            else -> LlmException.Unknown("HTTP $httpCode: $message")
        }

    private fun errorFromJson(error: JSONObject): LlmException {
        val code = error.optInt("code", 0)
        val message = error.stringOrNull("message") ?: "Unknown provider error"
        return if (code == 0) LlmException.Unknown(message) else toApiResponseMapperException(code, message)
    }

    private fun extractMessage(body: String?): String? {
        if (body.isNullOrBlank()) return null
        return try {
            JSONObject(body).optJSONObject("error")?.stringOrNull("message") ?: body.take(300)
        } catch (e: JSONException) {
            body.take(300)
        }
    }

    private fun parseUsage(obj: JSONObject?): LlmUsage? {
        if (obj == null) return null
        val prompt = obj.optInt("prompt_tokens", 0)
        val completion = obj.optInt("completion_tokens", 0)
        val total = obj.optInt("total_tokens", prompt + completion)
        return LlmUsage(prompt, completion, total)
    }
}

/** org.json returns the string "null" for JSON null; this returns a real null instead. */
internal fun JSONObject.stringOrNull(key: String): String? =
    if (!has(key) || isNull(key)) null else getString(key)