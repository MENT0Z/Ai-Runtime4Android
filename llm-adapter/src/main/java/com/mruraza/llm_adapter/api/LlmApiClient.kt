package com.mruraza.llm_adapter.api

import com.mruraza.llm_adapter.contract.LlmException
import com.mruraza.llm_adapter.di.LlmHttpClient
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.net.SocketTimeoutException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Thin HTTP layer: sends JSON, returns raw body / raw SSE lines.
 * Knows nothing about LlmRequest. All failures are thrown as [LlmException].
 */
@Singleton
class LlmApiClient @Inject constructor(
    @LlmHttpClient private val http: OkHttpClient,
    private val config: OpenRouterConfig,
    private val responseMapper: ApiResponseMapper
) {
    private val jsonType = "application/json; charset=utf-8".toMediaType()

    /** POST and return the response body string. Cancels the HTTP call if the coroutine is cancelled. */
    suspend fun postJson(path: String, json: String): String =
        suspendCancellableCoroutine { cont ->
            val call = http.newCall(buildRequest(path, json, stream = false))
            cont.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(mapIo(e))
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { r ->
                        try {
                            val body = r.body?.string().orEmpty()
                            if (r.isSuccessful) {
                                if (cont.isActive) cont.resume(body)
                            } else if (cont.isActive) {
                                cont.resumeWithException(
                                    responseMapper.toApiResponseMapperException(r.code, body, r.header("Retry-After"))
                                )
                            }
                        } catch (e: IOException) {
                            if (cont.isActive) cont.resumeWithException(mapIo(e))
                        }
                    }
                }
            })
        }

    /** POST with stream=true and emit raw SSE lines. Cancelling the collector aborts the call. */
    fun postJsonStream(path: String, json: String): Flow<String> = callbackFlow {
        val call = try {
            http.newCall(buildRequest(path, json, stream = true))
        } catch (e: LlmException) {
            close(e)
            return@callbackFlow
        }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                close(mapIo(e))
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { r ->
                    if (!r.isSuccessful) {
                        close(responseMapper.toApiResponseMapperException(r.code, r.body?.string(), r.header("Retry-After")))
                        return
                    }
                    try {
                        val source = r.body?.source()
                        if (source == null) {
                            close(LlmException.EmptyResponse())
                            return
                        }
                        while (!source.exhausted()) {
                            val line = source.readUtf8Line() ?: break
                            trySend(line)
                        }
                        close()
                    } catch (e: IOException) {
                        close(mapIo(e))
                    }
                }
            }
        })
        awaitClose { call.cancel() }
    }.buffer(Channel.UNLIMITED)

    // ---------------- helpers ----------------

    private fun buildRequest(path: String, json: String, stream: Boolean): Request {
        val key = config.apiKeyProvider().trim()
        if (key.isEmpty()) throw LlmException.NotConfigured("OpenRouter API key is empty")

        val url = config.baseUrl.trimEnd('/') + "/" + path.trimStart('/')
        val builder = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $key")
            .header("Accept", if (stream) "text/event-stream" else "application/json")
            .post(json.toRequestBody(jsonType))
        config.appReferer?.let { builder.header("HTTP-Referer", it) }
        config.appTitle?.let { builder.header("X-Title", it) }
        return builder.build()
    }

    private fun mapIo(e: IOException): LlmException = when (e) {
        is SocketTimeoutException -> LlmException.Timeout(e)
        else -> LlmException.Network(e)
    }
}