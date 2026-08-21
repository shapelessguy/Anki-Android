// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.translation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class HighlightMergingTest {
    @Test
    fun `tokenizeWithSpans reports each word's exact character range`() {
        val spans = tokenizeWithSpans("Der Hund kommt")

        assertEquals(listOf(WordSpan("Der", 0, 3), WordSpan("Hund", 4, 8), WordSpan("kommt", 9, 14)), spans)
    }

    @Test
    fun `mergeAdjacentHighlights merges consecutive same-group words into one range`() {
        // "Der Hund kommt zu Hause zurück" -- ids 0,1 ("Der Hund") are one segment.
        val spans = tokenizeWithSpans("Der Hund kommt zu Hause zurück")
        val groups = mapOf(0 to 1, 1 to 1)

        val ranges = mergeAdjacentHighlights(spans) { id -> groups[id] }

        assertEquals(listOf(HighlightRange(spans[0].start, spans[1].end, groupId = 1)), ranges)
    }

    @Test
    fun `mergeAdjacentHighlights keeps non-adjacent same-group words as separate ranges`() {
        // "kommt" (id 2) and "zurück" (id 5) are one segment but far apart -- must not merge with
        // "zu Hause" (ids 3, 4) sitting between them.
        val spans = tokenizeWithSpans("Der Hund kommt zu Hause zurück")
        val groups = mapOf(2 to 1, 5 to 1, 3 to 2, 4 to 2)

        val ranges = mergeAdjacentHighlights(spans) { id -> groups[id] }

        assertEquals(
            listOf(
                HighlightRange(spans[2].start, spans[2].end, groupId = 1),
                HighlightRange(spans[3].start, spans[4].end, groupId = 2),
                HighlightRange(spans[5].start, spans[5].end, groupId = 1),
            ),
            ranges,
        )
    }

    @Test
    fun `mergeAdjacentHighlights returns nothing when no word is grouped`() {
        val spans = tokenizeWithSpans("Der Hund kommt")

        val ranges = mergeAdjacentHighlights(spans) { null }

        assertEquals(emptyList<HighlightRange>(), ranges)
    }
}
