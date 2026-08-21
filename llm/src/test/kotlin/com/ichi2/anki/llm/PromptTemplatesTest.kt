// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PromptTemplatesTest {
    @Test
    fun `resolveSystemPrompt substitutes placeholders in the card-linked template`() {
        val result = resolveSystemPrompt("describe this verb", "- laufen - to run", cardUnrelated = false, practiceLanguage = "German")

        assertTrue(result.contains("describe this verb"))
        assertTrue(result.contains("- laufen - to run"))
        assertTrue(result.contains("helps Anki users memorize flashcards"))
        assertTrue(result.contains("The language being practiced in this exercise is: German"))
        assertFalse(result.contains("TASK_DESCRIPTION"))
        assertFalse(result.contains("REF_VOCABULARY"))
        assertFalse(result.contains("PRACTICE_LANGUAGE_TEXT"))
    }

    @Test
    fun `resolveSystemPrompt uses the free-form template when cardUnrelated`() {
        val result = resolveSystemPrompt("quiz me on verbs", "", cardUnrelated = true, practiceLanguage = "")

        assertTrue(result.contains("helps Anki users practice and learn through active conversation"))
        assertFalse(result.contains("helps Anki users memorize flashcards"))
    }

    @Test
    fun `resolveSystemPrompt tells the model to infer the practice language when left blank`() {
        val result = resolveSystemPrompt("quiz me on verbs", "", cardUnrelated = true, practiceLanguage = "")

        assertTrue(result.contains("infer which language the user is meant to be practicing"))
    }

    @Test
    fun `formatVocabPool returns empty string for an empty pool`() {
        assertEquals("", formatVocabPool(emptyList()))
    }

    @Test
    fun `formatVocabPool always includes the first entry even if it exceeds the budget alone`() {
        val result = formatVocabPool(listOf("one two three four five"), wordBudget = 2)

        assertEquals("- one two three four five", result)
    }

    @Test
    fun `formatVocabPool includes every entry when the budget is generous`() {
        val pool = listOf("cat - Katze", "dog - Hund", "bird - Vogel")

        val result = formatVocabPool(pool, wordBudget = 100)

        pool.forEach { entry -> assertTrue(result.contains("- $entry"), "missing entry: $entry") }
    }

    @Test
    fun `formatVocabPool does not double-count words shared across entries`() {
        // "cat" appears in both entries: word-dedup means the combined new-word count is 3
        // (cat, dog, bird), not 4, so both entries fit within a budget of 3.
        val pool = listOf("cat dog", "cat bird")

        val result = formatVocabPool(pool, wordBudget = 3)

        assertTrue(result.contains("- cat dog"))
        assertTrue(result.contains("- cat bird"))
    }

    @Test
    fun `formatVocabPool includes every selected entry regardless of shuffled presentation order`() {
        val pool = (1..8).map { "word$it" }

        val result = formatVocabPool(pool, wordBudget = 100)

        val lines = result.lines().toSet()
        assertEquals(pool.map { "- $it" }.toSet(), lines)
    }

    @Test
    fun `formatVocabPool does not always present the same entry first`() {
        val pool = (1..8).map { "word$it" }

        val firstLines = (1..30).map { formatVocabPool(pool, wordBudget = 100).lines().first() }

        // Negligible chance of every one of 30 calls landing on the same first entry by pure luck
        // (1/8)^29 -- if this ever flakes, the shuffle isn't actually happening.
        assertTrue(firstLines.toSet().size > 1)
    }

    @Test
    fun `stripToPlainText removes tags, sound refs, and unescapes entities`() {
        val result = stripToPlainText("""<b>sit down</b> [sound:word.mp3] &amp; <img src="x.jpg"> more &nbsp;text""")

        assertEquals("sit down & more text", result)
    }

    @Test
    fun `stripToPlainText drops style and script blocks entirely`() {
        val result = stripToPlainText("<style>.x{color:red}</style>hello<script>alert(1)</script>")

        assertEquals("hello", result)
    }

    @Test
    fun `formatNoteContent skips blank fields and strips markup from the rest`() {
        val result = formatNoteContent(linkedMapOf("Front" to "<b>sit down</b>", "Back" to "  ", "Notes" to "false friend"))

        assertEquals("Front: sit down\nNotes: false friend", result)
    }

    @Test
    fun `resolveHintSystemPrompt substitutes the note content placeholder and falls back to the default guidance`() {
        val result = resolveHintSystemPrompt("Front: sit down\nBack: sich setzen")

        assertTrue(result.contains("Front: sit down"))
        assertTrue(result.contains("Back: sich setzen"))
        assertFalse(result.contains("NOTE_CONTENT"))
        assertFalse(result.contains("TASK_DESCRIPTION"))
        assertTrue(result.contains(DEFAULT_HINT_TASK_DESCRIPTION))
        assertTrue(result.contains("Try not to give away the exact answer text directly"))
    }

    @Test
    fun `resolveHintSystemPrompt uses custom guidance over the default when given`() {
        val result = resolveHintSystemPrompt("Front: sit down", taskDescription = "Give a hint in the style of a pirate.")

        assertTrue(result.contains("Give a hint in the style of a pirate."))
        assertFalse(result.contains(DEFAULT_HINT_TASK_DESCRIPTION))
    }

    @Test
    fun `resolveHintSystemPrompt falls back to the default guidance when given a blank string`() {
        val result = resolveHintSystemPrompt("Front: sit down", taskDescription = "   ")

        assertTrue(result.contains(DEFAULT_HINT_TASK_DESCRIPTION))
    }

    @Test
    fun `resolveMoreInfoSystemPrompt substitutes the card context placeholder and falls back to the default guidance`() {
        val result = resolveMoreInfoSystemPrompt("Question shown to the user:\nsit down\n\nAnswer revealed to the user:\nsich setzen")

        assertTrue(result.contains("sit down"))
        assertTrue(result.contains("sich setzen"))
        assertFalse(result.contains("CARD_CONTEXT"))
        assertFalse(result.contains("TASK_DESCRIPTION"))
        assertTrue(result.contains(DEFAULT_MORE_INFO_TASK_DESCRIPTION))
        assertTrue(result.contains("start of a short back-and-forth chat"))
    }

    @Test
    fun `resolveMoreInfoSystemPrompt uses custom guidance over the default when given`() {
        val result = resolveMoreInfoSystemPrompt("card context", taskDescription = "Focus on etymology.")

        assertTrue(result.contains("Focus on etymology."))
        assertFalse(result.contains(DEFAULT_MORE_INFO_TASK_DESCRIPTION))
    }

    @Test
    fun `formatMoreInfoContext includes the hint only when one was given`() {
        val withHint = formatMoreInfoContext(title = "sit down", hint = "a common posture change", reply = "sich setzen")
        val withoutHint = formatMoreInfoContext(title = "sit down", hint = null, reply = "sich setzen")

        assertTrue(withHint.contains("Hint already given to the user:"))
        assertTrue(withHint.contains("a common posture change"))
        assertFalse(withoutHint.contains("Hint already given to the user:"))
    }
}
