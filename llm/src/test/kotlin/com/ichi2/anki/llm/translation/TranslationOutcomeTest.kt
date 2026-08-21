// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.translation

import com.ichi2.anki.llm.provider.LlmMessage
import com.ichi2.anki.llm.provider.LlmProvider
import com.ichi2.anki.llm.provider.LlmReply
import com.ichi2.anki.llm.provider.TokenUsage
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Always returns the same reply, regardless of what it's asked -- a model that repeats the same mistake on retry. */
private class FixedReplyProvider(
    private val text: String,
) : LlmProvider {
    var callCount = 0

    override suspend fun complete(
        systemPrompt: String,
        history: List<LlmMessage>,
        newUserMessage: String?,
        temperature: Double?,
    ): LlmReply {
        callCount++
        return LlmReply(text = text, usage = TokenUsage(promptTokens = 1, completionTokens = 1))
    }
}

class TranslationOutcomeTest {
    // "Der Hund kommt" -- one word (id 1, "Hund") echoed wrong, the rest fine. A model that gets
    // 2 out of 3 words right shouldn't lose all 3 just because of that one bad entry.
    private val mostlyGoodReply =
        """{"literal": {"0": {"word": "Der", "translation": "The"}, "1": {"word": "Katze", "translation": "cat"}, "2": {"word": "kommt", "translation": "comes"}}}"""

    @Test
    fun `a single bad entry no longer sinks the whole translation`() =
        runTest {
            val provider = FixedReplyProvider(mostlyGoodReply)

            val outcome = requestWordTranslation(provider, "Der Hund kommt", "English")

            check(outcome is TranslationOutcome.Success) { "expected Success but got $outcome" }
            // The mismatched "Hund"/"Katze" entry is dropped, but the two good ones survive.
            assertEquals(setOf("0", "2"), outcome.translation.literal.keys)
            assertEquals("The", outcome.translation.literal["0"]?.translation)
            assertEquals("comes", outcome.translation.literal["2"]?.translation)
            // Salvaged on the first attempt -- no retry spent on a reply that was mostly fine.
            assertEquals(1, provider.callCount)
        }

    @Test
    fun `a reply with nothing usable still retries once then fails`() =
        runTest {
            // Every id echoes the wrong word -- nothing to salvage.
            val allBadReply =
                """{"literal": {"0": {"word": "X", "translation": "The"}, "1": {"word": "Y", "translation": "cat"}, "2": {"word": "Z", "translation": "comes"}}}"""
            val provider = FixedReplyProvider(allBadReply)

            val outcome = requestWordTranslation(provider, "Der Hund kommt", "English")

            assertTrue(outcome is TranslationOutcome.Failure)
            assertEquals(2, provider.callCount) // one retry attempted before giving up
        }

    @Test
    fun `an invalid segment is dropped but a valid one and the literal entries survive`() =
        runTest {
            val reply =
                """
                {"literal": {"0": {"word": "Der", "translation": "The"}, "1": {"word": "Hund", "translation": "Dog"}, "2": {"word": "kommt", "translation": "comes"}},
                 "segments": [{"ids": [0, 1], "translation": "The dog"}, {"ids": [2], "translation": "bogus one-member segment"}]}
                """.trimIndent()
            val provider = FixedReplyProvider(reply)

            val outcome = requestWordTranslation(provider, "Der Hund kommt", "English")

            check(outcome is TranslationOutcome.Success) { "expected Success but got $outcome" }
            assertEquals(listOf(TranslationSegment(ids = listOf(0, 1), translation = "The dog")), outcome.translation.segments)
            assertEquals(1, provider.callCount)
        }
}
