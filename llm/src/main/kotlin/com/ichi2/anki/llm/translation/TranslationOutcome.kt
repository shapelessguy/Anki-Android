// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.translation

import com.ichi2.anki.llm.provider.LlmMessage
import com.ichi2.anki.llm.provider.LlmProvider

sealed interface TranslationOutcome {
    data class Success(
        val translation: SentenceTranslation,
        val promptTokens: Int,
        val completionTokens: Int,
    ) : TranslationOutcome

    data object Failure : TranslationOutcome
}

private sealed interface ParsedAttempt {
    data class Usable(
        val translation: SentenceTranslation,
    ) : ParsedAttempt

    data class Unusable(
        val error: TranslationError,
    ) : ParsedAttempt
}

/**
 * Parses [rawText] and salvages whatever's usable via [sanitizeTranslation] rather than rejecting
 * the whole reply over one bad entry -- see [sanitizeTranslation]'s doc. Only [ParsedAttempt.Unusable]
 * when the JSON doesn't parse at all, or parses but sanitizes down to nothing (every single entry
 * was wrong) -- both cases genuinely have nothing to show, so they're the only ones worth a retry.
 */
private fun parseAndSanitize(
    rawText: String,
    words: List<String>,
): ParsedAttempt {
    val parsed = parseSentenceTranslation(rawText) ?: return ParsedAttempt.Unusable(TranslationError.ParseFailed)
    val sanitized = sanitizeTranslation(parsed, words)
    if (sanitized.literal.isEmpty()) {
        return ParsedAttempt.Unusable(validateTranslation(parsed, words) ?: TranslationError.ParseFailed)
    }
    return ParsedAttempt.Usable(sanitized)
}

/**
 * Fetches a word-by-word [SentenceTranslation] of [sentence] into [targetLanguage] via [provider].
 * A completely separate exchange from whatever exercise chat [sentence] came from -- its own
 * system prompt, no shared history -- so it can't derail, or be derailed by, the ongoing
 * conversation.
 *
 * If the first reply doesn't parse or fails [validateTranslation], retries exactly once with the
 * specific validation problem fed back to the model as a correction request -- LLMs are
 * meaningfully better at fixing a named mistake than blindly retrying the same prompt. Gives up
 * after that; the caller shows a plain failure state rather than risking a third, unbounded retry
 * loop.
 */
suspend fun requestWordTranslation(
    provider: LlmProvider,
    sentence: String,
    targetLanguage: String,
): TranslationOutcome {
    val words = tokenizeForTranslation(sentence)
    if (words.isEmpty()) return TranslationOutcome.Failure
    val systemPrompt = buildTranslationPrompt(words, targetLanguage)

    val firstReply =
        runCatching { provider.complete(systemPrompt, emptyList(), "Return the JSON now.") }.getOrNull()
            ?: return TranslationOutcome.Failure

    when (val first = parseAndSanitize(firstReply.text, words)) {
        is ParsedAttempt.Usable ->
            return TranslationOutcome.Success(first.translation, firstReply.usage.promptTokens, firstReply.usage.completionTokens)
        is ParsedAttempt.Unusable -> {
            val history = listOf(LlmMessage("user", "Return the JSON now."), LlmMessage("assistant", firstReply.text))
            val retryMessage = "That reply was invalid: ${first.error.describe()}. Resend only the corrected JSON, same format as before."
            val retryReply =
                runCatching { provider.complete(systemPrompt, history, retryMessage) }.getOrNull()
                    ?: return TranslationOutcome.Failure
            val promptTokens = firstReply.usage.promptTokens + retryReply.usage.promptTokens
            val completionTokens = firstReply.usage.completionTokens + retryReply.usage.completionTokens
            return when (val retry = parseAndSanitize(retryReply.text, words)) {
                is ParsedAttempt.Usable -> TranslationOutcome.Success(retry.translation, promptTokens, completionTokens)
                is ParsedAttempt.Unusable -> TranslationOutcome.Failure
            }
        }
    }
}
