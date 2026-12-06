package com.mruraza.llm_adapter.contract

/** One piece of a streamed answer. Concatenate [delta]s to get the full text. */
data class LlmChunk(
    val delta: String = "",
    val finishReason: String? = null,
    /** Usually only present on the last chunk(s). */
    val usage: LlmUsage? = null,
    val model: String? = null
) {
    val isFinal: Boolean get() = finishReason != null
}