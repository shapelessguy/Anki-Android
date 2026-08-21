// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.translation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ExerciseTurnReplyTest {
    // A German sentence with a gender mistake: "Ich sehe der Katze" (should be "die Katze").
    private val genderMistake = listOf(UserCorrection(ids = listOf(2, 3), correct = "die Katze", explanation = "Katze is feminine"))

    @Test
    fun `validates a correction referencing valid, non-overlapping ids`() {
        assertNull(validateCorrections(genderMistake, userMessageWordCount = 4))
    }

    @Test
    fun `an empty corrections list is always valid`() {
        assertNull(validateCorrections(emptyList(), userMessageWordCount = 4))
    }

    @Test
    fun `fails when a correction references an out-of-range id`() {
        val corrections = listOf(UserCorrection(ids = listOf(4), correct = "x"))

        val error = validateCorrections(corrections, userMessageWordCount = 4)

        assertTrue(error is CorrectionError.InvalidCorrection)
    }

    @Test
    fun `fails when a correction has no ids`() {
        val corrections = listOf(UserCorrection(ids = emptyList(), correct = "x"))

        val error = validateCorrections(corrections, userMessageWordCount = 4)

        assertTrue(error is CorrectionError.InvalidCorrection)
    }

    @Test
    fun `fails when a word id is claimed by two corrections`() {
        val corrections =
            listOf(
                UserCorrection(ids = listOf(2, 3), correct = "die Katze"),
                UserCorrection(ids = listOf(3), correct = "something else"),
            )

        val error = validateCorrections(corrections, userMessageWordCount = 4)

        assertTrue(error is CorrectionError.InvalidCorrection)
    }

    @Test
    fun `parseExerciseTurnReply decodes reply and corrections`() {
        val raw =
            """{"reply": "Almost! One fix:", "corrections": [{"ids": [2, 3], "correct": "die Katze", "explanation": "Katze is feminine"}]}"""

        val parsed = parseExerciseTurnReply(raw)

        assertEquals("Almost! One fix:", parsed?.reply)
        assertEquals(genderMistake, parsed?.corrections)
    }

    @Test
    fun `parseExerciseTurnReply defaults corrections to empty when omitted`() {
        val parsed = parseExerciseTurnReply("""{"reply": "Nice, all correct!"}""")

        assertEquals(emptyList<UserCorrection>(), parsed?.corrections)
    }

    @Test
    fun `parseExerciseTurnReply extracts JSON wrapped in markdown fences`() {
        val fenced = "```json\n{\"reply\": \"hi\"}\n```"

        assertEquals("hi", parseExerciseTurnReply(fenced)?.reply)
    }

    @Test
    fun `parseExerciseTurnReply returns null for plain text`() {
        assertNull(parseExerciseTurnReply("not json at all"))
    }
}
