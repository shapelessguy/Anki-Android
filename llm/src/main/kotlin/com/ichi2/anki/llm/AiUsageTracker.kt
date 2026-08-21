// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm

import com.ichi2.anki.llm.data.ExerciseId
import com.ichi2.anki.llm.data.ReviewHistoryEntry
import com.ichi2.anki.llm.provider.Pricing
import com.ichi2.anki.llm.provider.TokenUsage

/** Today's day code in the same "days since epoch" unit [ReviewHistoryEntry.dayCode] is keyed on. */
fun currentDayCode(): Int = (System.currentTimeMillis() / 86_400_000L).toInt()

/**
 * Turns the [TokenUsage] replies of one LLM "session" -- a chat, a more-info conversation, or a
 * single one-shot call like the Reviewer's Hint button -- into [ReviewHistoryEntry] values ready
 * to upsert via [com.ichi2.anki.llm.data.recordAiReview]. Every call site builds one of these
 * instead of hand-rolling its own running-total fields and [ReviewHistoryEntry] construction, so
 * adding a new kind of LLM call means constructing a tracker, not re-deriving this bookkeeping.
 *
 * [pricing] is captured once, at construction, from whatever connection profile is active for
 * this session -- a session only ever talks to one profile, and a later edit to that profile's
 * price must not retroactively change what this session is shown to have cost (see
 * [ReviewHistoryEntry.pricing]).
 */
class AiUsageTracker(
    private val exerciseId: ExerciseId,
    private val noteId: Long?,
    private val pricing: Pricing,
    private val dayCode: Int = currentDayCode(),
) {
    private var promptTokensTotal = 0
    private var completionTokensTotal = 0

    /** Adds [usage] to the running totals and returns the entry to upsert. */
    fun record(
        usage: TokenUsage,
        cardStatus: String = "pending",
    ): ReviewHistoryEntry {
        promptTokensTotal += usage.promptTokens
        completionTokensTotal += usage.completionTokens
        return entry(cardStatus)
    }

    /** Re-emits the current running totals under a new [cardStatus] without adding more usage -- e.g. when a session finishes. */
    fun withStatus(cardStatus: String): ReviewHistoryEntry = entry(cardStatus)

    private fun entry(cardStatus: String) =
        ReviewHistoryEntry(
            dayCode = dayCode,
            exerciseId = exerciseId,
            noteId = noteId,
            cardStatus = cardStatus,
            promptTokens = promptTokensTotal,
            completionTokens = completionTokensTotal,
            pricing = pricing,
        )
}
