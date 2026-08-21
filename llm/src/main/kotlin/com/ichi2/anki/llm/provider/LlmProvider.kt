// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.provider

import kotlinx.serialization.Serializable

/** A single turn in the conversation, mirrors the message list OpenAI-style chat APIs expect. */
@Serializable
data class LlmMessage(
    val role: String, // "system" | "user" | "assistant"
    val content: String,
)

data class TokenUsage(
    val promptTokens: Int,
    val completionTokens: Int,
)

data class LlmReply(
    val text: String,
    val usage: TokenUsage,
)

/**
 * One call shape, many providers, keyed by a provider id string -- see [LlmProviderFactory].
 *
 * Add a new provider by implementing this interface and registering it in
 * [LlmProviderFactory].
 */
interface LlmProvider {
    /**
     * [temperature] is left to the provider's own default when null. Most callers want that --
     * translation and grading calls need the model to stay close to what it's told, not drift.
     * Pass an explicit value only where variety is actually wanted (e.g. starting a new exercise).
     */
    suspend fun complete(
        systemPrompt: String,
        history: List<LlmMessage>,
        newUserMessage: String?,
        temperature: Double? = null,
    ): LlmReply
}
