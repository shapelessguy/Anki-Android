// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.translation

import com.ichi2.anki.llm.provider.LlmMessage
import com.ichi2.anki.llm.provider.LlmProvider
import com.ichi2.anki.llm.provider.LlmReply
import com.ichi2.anki.llm.provider.TokenUsage
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Returns each of [replies] in order, one per call; throws if asked for more than were given. */
private class ScriptedProvider(
    private val replies: List<String>,
) : LlmProvider {
    var callCount = 0
    val historiesSeen = mutableListOf<List<LlmMessage>>()

    override suspend fun complete(
        systemPrompt: String,
        history: List<LlmMessage>,
        newUserMessage: String?,
        temperature: Double?,
    ): LlmReply {
        historiesSeen.add(history)
        val text = replies[callCount]
        callCount++
        return LlmReply(text = text, usage = TokenUsage(promptTokens = 1, completionTokens = 1))
    }
}

class ExerciseTurnOutcomeTest {
    @Test
    fun `a cleanly-parsed first reply needs no retry`() =
        runTest {
            val provider = ScriptedProvider(listOf("""{"reply": "Wie geht's?", "corrections": []}"""))

            val outcome = requestExerciseTurn(provider, "system", emptyList(), "hi")

            assertEquals("Wie geht's?", outcome.reply?.reply)
            assertEquals(1, provider.callCount)
        }

    @Test
    fun `a malformed first reply is retried once with the bad reply pasted back`() =
        runTest {
            // No braces at all, so the tolerant first-'{'-to-last-'}' extraction has nothing to
            // work with either -- genuinely unparseable, not just wrapped in stray text.
            val malformed = "Sure, here you go! Wie geht's? Let me know if that's not clear."
            val corrected = """{"reply": "Wie geht's?", "corrections": []}"""
            val provider = ScriptedProvider(listOf(malformed, corrected))

            val outcome = requestExerciseTurn(provider, "system", emptyList(), "hi")

            assertEquals("Wie geht's?", outcome.reply?.reply)
            assertEquals(2, provider.callCount)
            // The retry's history includes the user's turn and the model's own malformed reply,
            // so the correction request is grounded in what actually went wrong.
            val retryHistory = provider.historiesSeen[1]
            assertTrue(retryHistory.any { it.role == "user" && it.content == "hi" })
            assertTrue(retryHistory.any { it.role == "assistant" && it.content == malformed })
        }

    @Test
    fun `two malformed replies in a row give up after the one retry`() =
        runTest {
            val stillMalformed = "not json at all, sorry"
            val provider = ScriptedProvider(listOf(stillMalformed, stillMalformed))

            val outcome = requestExerciseTurn(provider, "system", emptyList(), "hi")

            assertNull(outcome.reply)
            assertEquals(stillMalformed, outcome.rawText)
            assertEquals(2, provider.callCount)
        }

    @Test
    fun `usage from both attempts is summed when a retry happens`() =
        runTest {
            val provider =
                ScriptedProvider(
                    listOf("garbage", """{"reply": "ok", "corrections": []}"""),
                )

            val outcome = requestExerciseTurn(provider, "system", emptyList(), "hi")

            assertEquals(2, outcome.usage.promptTokens)
            assertEquals(2, outcome.usage.completionTokens)
        }
}
