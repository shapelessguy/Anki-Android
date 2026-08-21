// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.translation

/** A word's exact character range within the original sentence text, preserving real whitespace/punctuation. */
data class WordSpan(
    val word: String,
    val start: Int,
    val end: Int,
)

/**
 * Splits [sentence] into [WordSpan]s -- the same whitespace-delimited word boundaries as
 * [tokenizeForTranslation], but keeping each word's position in the original text so adjacent
 * highlighted words can be merged into one continuous range (see [mergeAdjacentHighlights]).
 */
fun tokenizeWithSpans(sentence: String): List<WordSpan> =
    Regex("\\S+").findAll(sentence).map { match -> WordSpan(match.value, match.range.first, match.range.last + 1) }.toList()

/** One continuous character range to highlight in the original text, tagged with which group ([groupId]) it belongs to. */
data class HighlightRange(
    val start: Int,
    val end: Int,
    val groupId: Int,
)

/**
 * Merges consecutive word ids sharing the same group (per [groupForWordId], null meaning "not
 * highlighted") into one contiguous [HighlightRange] spanning from the first word's start to the
 * last word's end -- covering the whitespace/punctuation between them too, so adjacent same-group
 * words render as one continuous highlight instead of separate highlighted chips with a gap
 * between them. Non-consecutive members of the same group (e.g. a separable verb's far-apart
 * halves) are NOT merged with each other -- each becomes its own range, still tagged with that
 * group's id so callers can treat tapping either one as selecting the same group.
 */
fun mergeAdjacentHighlights(
    spans: List<WordSpan>,
    groupForWordId: (Int) -> Int?,
): List<HighlightRange> {
    val ranges = mutableListOf<HighlightRange>()
    var i = 0
    while (i < spans.size) {
        val group = groupForWordId(i)
        if (group == null) {
            i++
            continue
        }
        var j = i
        while (j + 1 < spans.size && groupForWordId(j + 1) == group) j++
        ranges.add(HighlightRange(spans[i].start, spans[j].end, group))
        i = j + 1
    }
    return ranges
}
