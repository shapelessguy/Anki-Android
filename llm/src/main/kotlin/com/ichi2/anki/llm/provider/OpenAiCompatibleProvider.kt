// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.provider

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Covers any endpoint speaking the OpenAI chat-completions schema: OpenAI itself, Groq,
 * Together, OpenRouter, a local Ollama/LM Studio server, etc. This is the single most useful
 * provider to implement first since it covers the widest range of "bring your own endpoint"
 * setups.
 */
class OpenAiCompatibleProvider(
    private val client: OkHttpClient,
    private val apiEndpoint: String, // e.g. "https://api.openai.com/v1/chat/completions"
    private val apiToken: String,
    private val modelName: String,
) : LlmProvider {
    override suspend fun complete(
        systemPrompt: String,
        history: List<LlmMessage>,
        newUserMessage: String?,
        temperature: Double?,
    ): LlmReply {
        val messages =
            buildList {
                add(LlmMessage("system", systemPrompt))
                addAll(history)
                newUserMessage?.let { add(LlmMessage("user", it)) }
            }
        val requestBody =
            json.encodeToString(
                ChatRequest.serializer(),
                ChatRequest(model = modelName, messages = messages, temperature = temperature),
            )

        val request =
            Request
                .Builder()
                .url(apiEndpoint)
                .addHeader("Authorization", "Bearer $apiToken")
                .post(requestBody.toRequestBody("application/json".toMediaType()))
                .build()

        return withContext(Dispatchers.IO) {
            client.newCall(request).execute().use { resp ->
                val responseBody = resp.body.string()
                if (!resp.isSuccessful) {
                    val errorDetail =
                        runCatching { json.decodeFromString(ChatErrorEnvelope.serializer(), responseBody).error?.message }
                            .getOrNull() ?: resp.message
                    throw IllegalStateException("HTTP ${resp.code}: $errorDetail")
                }

                val parsed = json.decodeFromString(ChatResponse.serializer(), responseBody)
                val text =
                    parsed.choices
                        .firstOrNull()
                        ?.message
                        ?.content
                        ?: throw IllegalStateException("LLM response had no choices")
                LlmReply(
                    text = text,
                    usage =
                        TokenUsage(
                            promptTokens = parsed.usage?.promptTokens ?: 0,
                            completionTokens = parsed.usage?.completionTokens ?: 0,
                        ),
                )
            }
        }
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}

@Serializable
private data class ChatRequest(
    val model: String,
    val messages: List<LlmMessage>,
    val temperature: Double? = null,
)

@Serializable
private data class ChatResponse(
    val choices: List<ChatChoice> = emptyList(),
    val usage: ChatUsage? = null,
)

@Serializable
private data class ChatChoice(
    val message: LlmMessage,
)

@Serializable
private data class ChatUsage(
    @SerialName("prompt_tokens") val promptTokens: Int = 0,
    @SerialName("completion_tokens") val completionTokens: Int = 0,
)

@Serializable
private data class ChatErrorEnvelope(
    val error: ChatError? = null,
)

@Serializable
private data class ChatError(
    val message: String? = null,
)
