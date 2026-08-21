// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.translation

import com.ichi2.anki.llm.provider.LlmMessage
import com.ichi2.anki.llm.provider.LlmProvider
import com.ichi2.anki.llm.provider.TokenUsage

/**
 * Outcome of [requestExerciseTurn] -- [reply] is the parsed [ExerciseTurnReply] when the model's
 * text decoded cleanly (on the first try or the one retry), or null when even the retry came back
 * as something other than the required JSON shape. [rawText] is always the text of whichever
 * attempt is being reported (the retry's, if one happened) -- callers with nothing better to show
 * when [reply] is null fall back to it rather than showing nothing, and callers that succeed use
 * it as the assistant's turn in their own persisted history, so a malformed first draft never
 * lingers there once a correction lands.
 */
data class ExerciseTurnOutcome(
    val reply: ExerciseTurnReply?,
    val rawText: String,
    val usage: TokenUsage,
)

/**
 * Sends [newUserMessage] and parses the reply as an [ExerciseTurnReply]. Some models occasionally
 * ignore the "reply with ONLY the JSON object" instruction and send back plain prose, a stray
 * remark glued onto otherwise-valid JSON, or similar -- when that happens, retries exactly once,
 * pasting the malformed reply back into the conversation and asking for the same turn again as
 * corrected JSON. Same corrective-retry shape `TranslationOutcome.requestWordTranslation` uses for
 * the word-translation feature, applied here so a parse failure costs one retry instead of
 * dumping raw JSON text into the chat.
 *
 * [history] is left untouched by the retry itself (the corrective back-and-forth is discarded
 * once this returns) -- the caller decides what to append to its own persisted history based on
 * [ExerciseTurnOutcome.rawText].
 *
 * A network failure on the *first* call propagates -- there's nothing yet to fall back to. A
 * network failure on the retry is not fatal: the first (unparsed) reply and its usage are still
 * returned rather than losing that exchange over a retry that didn't get to run.
 */
suspend fun requestExerciseTurn(
    provider: LlmProvider,
    systemPrompt: String,
    history: List<LlmMessage>,
    newUserMessage: String,
    temperature: Double? = null,
): ExerciseTurnOutcome {
    val firstReply = provider.complete(systemPrompt, history, newUserMessage, temperature)
    val firstParsed = parseExerciseTurnReply(firstReply.text)
    if (firstParsed != null) {
        return ExerciseTurnOutcome(firstParsed, firstReply.text, firstReply.usage)
    }

    val retryHistory = history + LlmMessage("user", newUserMessage) + LlmMessage("assistant", firstReply.text)
    val retryMessage =
        "That reply wasn't valid JSON in the required {\"reply\": ..., \"corrections\": [...]} shape " +
            "(no markdown fences, no text before or after it). Resend only the corrected JSON for this same turn."
    val retryReply =
        runCatching { provider.complete(systemPrompt, retryHistory, retryMessage, temperature) }.getOrNull()
            ?: return ExerciseTurnOutcome(reply = null, rawText = firstReply.text, usage = firstReply.usage)

    val retryParsed = parseExerciseTurnReply(retryReply.text)
    val usage =
        TokenUsage(
            promptTokens = firstReply.usage.promptTokens + retryReply.usage.promptTokens,
            completionTokens = firstReply.usage.completionTokens + retryReply.usage.completionTokens,
        )
    return ExerciseTurnOutcome(retryParsed, retryReply.text, usage)
}
