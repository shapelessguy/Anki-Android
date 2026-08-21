// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.provider

import kotlinx.serialization.Serializable

/**
 * Device-local LLM connection settings. Deliberately not part of [com.ichi2.anki.llm.data.AiConfigStore]
 * (which syncs via the collection) -- the API token must not ride inside the synced collection
 * payload, and a self-hosted endpoint (e.g. Ollama) is often only reachable from one device.
 * See [com.ichi2.anki.llm.data.AiSecrets].
 */
@Serializable
data class LlmConfig(
    val providerId: String, // e.g. "openai", "openai_compatible", "groq", "openrouter", "ollama"
    val apiEndpoint: String,
    val apiToken: String,
    val modelName: String,
    val pricing: Pricing = Pricing(),
)

/** $/1M tokens, used only to estimate cost in the usage summary -- not sent to the provider. */
@Serializable
data class Pricing(
    val inputPerMillion: Double = 0.0,
    val outputPerMillion: Double = 0.0,
)

/**
 * One saved API connection (endpoint + token + model + its pricing) that the user can pick from
 * the AI Settings screen -- e.g. separate entries for a personal OpenAI key and a self-hosted
 * Ollama server, each with their own model and pricing. [LlmConfig.providerId] is still shared
 * across all profiles, since the settings screen doesn't expose a way to vary it per entry.
 *
 * This is a runtime-only merge, not a storage format -- [id], [apiEndpoint], [modelName], and
 * [pricing] sync via [com.ichi2.anki.llm.data.ConnectionProfileConfig], while [apiToken] stays
 * device-local in [com.ichi2.anki.llm.data.AiSecrets]; the settings screen stitches the two back
 * together to edit and display as one profile. See [com.ichi2.anki.llm.data.activeLlmConfig].
 */
data class LlmConnectionProfile(
    val id: Long,
    val apiEndpoint: String,
    val apiToken: String,
    val modelName: String = "",
    val pricing: Pricing = Pricing(),
)
