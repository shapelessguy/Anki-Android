// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.provider

import okhttp3.OkHttpClient

/**
 * Picks the right [LlmProvider] for a [LlmConfig.providerId].
 *
 * To add a provider (e.g. a native Anthropic or Gemini SDK instead of an OpenAI-compatible
 * endpoint): implement [LlmProvider], add a branch here.
 */
class LlmProviderFactory(
    private val httpClient: OkHttpClient,
) {
    fun create(config: LlmConfig): LlmProvider =
        when (config.providerId) {
            "openai_compatible", "openai", "groq", "openrouter", "ollama" ->
                OpenAiCompatibleProvider(
                    client = httpClient,
                    apiEndpoint = config.apiEndpoint,
                    apiToken = config.apiToken,
                    modelName = config.modelName,
                )
            else -> throw IllegalArgumentException("Unknown LLM provider: ${config.providerId}")
        }
}
