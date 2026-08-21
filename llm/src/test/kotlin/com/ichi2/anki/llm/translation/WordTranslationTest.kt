// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.translation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WordTranslationTest {
    // "Der Hund kommt zu Hause zurück" -- 0:Der 1:Hund 2:kommt 3:zu 4:Hause 5:zurück
    private val words = listOf("Der", "Hund", "kommt", "zu", "Hause", "zurück")

    private val separableVerbTranslation =
        SentenceTranslation(
            literal =
                mapOf(
                    "0" to LiteralEntry(word = "Der", translation = "The"),
                    "1" to LiteralEntry(word = "Hund", translation = "Dog"),
                    "2" to LiteralEntry(word = "kommt", translation = "comes"),
                    "3" to LiteralEntry(word = "zu", translation = "to"),
                    "4" to LiteralEntry(word = "Hause", translation = "home"),
                    "5" to LiteralEntry(word = "zurück", translation = "back"),
                ),
            segments =
                listOf(
                    // Non-adjacent ids: the separable verb's two halves are far apart in the sentence.
                    TranslationSegment(ids = listOf(2, 5), translation = "comes back"),
                    TranslationSegment(ids = listOf(3, 4), translation = "home"),
                ),
        )

    @Test
    fun `validates a correct translation with a non-adjacent segment`() {
        assertNull(validateTranslation(separableVerbTranslation, words))
    }

    @Test
    fun `segmentFor finds a non-adjacent segment by any member id`() {
        assertEquals(listOf(2, 5), separableVerbTranslation.segmentFor(2)?.ids)
        assertEquals(listOf(2, 5), separableVerbTranslation.segmentFor(5)?.ids)
        assertNull(separableVerbTranslation.segmentFor(0)) // "Der" has no segment
    }

    @Test
    fun `fails when a word id is missing from literal`() {
        val translation = separableVerbTranslation.copy(literal = separableVerbTranslation.literal - "4")

        val error = validateTranslation(translation, words)

        assertTrue(error is TranslationError.MissingIds && error.missing == setOf(4))
    }

    @Test
    fun `fails when literal has an id outside the expected range`() {
        val translation =
            separableVerbTranslation.copy(
                literal = separableVerbTranslation.literal + ("6" to LiteralEntry(word = "extra", translation = "extra")),
            )

        val error = validateTranslation(translation, words)

        assertTrue(error is TranslationError.UnknownIds && error.unknown == setOf(6))
    }

    @Test
    fun `fails when an echoed word does not match the word actually at that id`() {
        val translation =
            separableVerbTranslation.copy(
                literal = separableVerbTranslation.literal + ("1" to LiteralEntry(word = "Katze", translation = "cat")),
            )

        val error = validateTranslation(translation, words)

        assertTrue(error is TranslationError.WordMismatch && error.id == 1 && error.expectedWord == "Hund" && error.echoedWord == "Katze")
    }

    @Test
    fun `fails when a segment has only one member`() {
        val translation = separableVerbTranslation.copy(segments = listOf(TranslationSegment(ids = listOf(2), translation = "comes")))

        val error = validateTranslation(translation, words)

        assertTrue(error is TranslationError.InvalidSegment)
    }

    @Test
    fun `fails when a word id belongs to two segments`() {
        val translation =
            separableVerbTranslation.copy(
                segments =
                    listOf(
                        TranslationSegment(ids = listOf(2, 5), translation = "comes back"),
                        TranslationSegment(ids = listOf(3, 5), translation = "bogus overlap"),
                    ),
            )

        val error = validateTranslation(translation, words)

        assertTrue(error is TranslationError.InvalidSegment)
    }

    @Test
    fun `sanitizeTranslation drops only the mismatched entry, keeping the rest`() {
        val withOneBadEcho =
            separableVerbTranslation.copy(
                literal = separableVerbTranslation.literal + ("1" to LiteralEntry(word = "Katze", translation = "cat")),
            )

        val sanitized = sanitizeTranslation(withOneBadEcho, words)

        assertEquals(setOf("0", "2", "3", "4", "5"), sanitized.literal.keys)
        assertEquals(separableVerbTranslation.segments, sanitized.segments)
    }

    @Test
    fun `sanitizeTranslation drops an invalid segment but keeps a valid earlier one`() {
        val withBadSegment =
            separableVerbTranslation.copy(
                segments =
                    listOf(
                        TranslationSegment(ids = listOf(2, 5), translation = "comes back"),
                        TranslationSegment(ids = listOf(3), translation = "bogus one-member segment"),
                    ),
            )

        val sanitized = sanitizeTranslation(withBadSegment, words)

        assertEquals(listOf(TranslationSegment(ids = listOf(2, 5), translation = "comes back")), sanitized.segments)
    }

    @Test
    fun `sanitizeTranslation returns empty literal when every entry is wrong`() {
        val allBad =
            separableVerbTranslation.copy(
                literal = words.indices.associate { id -> id.toString() to LiteralEntry(word = "wrong", translation = "wrong") },
            )

        val sanitized = sanitizeTranslation(allBad, words)

        assertTrue(sanitized.literal.isEmpty())
    }

    @Test
    fun `tokenizeForTranslation splits on whitespace`() {
        assertEquals(listOf("Der", "Hund", "kommt", "zu", "Hause", "zurück"), tokenizeForTranslation("Der Hund kommt zu Hause zurück"))
    }

    @Test
    fun `parseSentenceTranslation extracts JSON wrapped in markdown fences`() {
        val fenced = "```json\n{\"literal\": {\"0\": {\"word\": \"Der\", \"translation\": \"The\"}}}\n```"

        val parsed = parseSentenceTranslation(fenced)

        assertEquals(mapOf("0" to LiteralEntry(word = "Der", translation = "The")), parsed?.literal)
    }

    @Test
    fun `parseSentenceTranslation returns null for garbage`() {
        assertNull(parseSentenceTranslation("not json at all"))
    }
}
