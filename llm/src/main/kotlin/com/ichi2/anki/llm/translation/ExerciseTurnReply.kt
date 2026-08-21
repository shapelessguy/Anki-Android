// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.translation

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One assistant turn in an exercise chat -- [reply] is the actual conversational text shown to
 * the user, and [corrections] grades their *previous* message, word by word, against the
 * exercise's practice language (see [ExerciseConfig.practiceLanguage][com.ichi2.anki.llm.data.ExerciseConfig.practiceLanguage]).
 * Both live in one LLM call/reply rather than a second, separate one -- unlike the word
 * translation feature, this needs the ongoing conversation's context to grade correctly, and a
 * standalone call would mean re-explaining that whole context a second time.
 *
 * [corrections] only lists what's *wrong* -- a word id absent from every correction's [UserCorrection.ids]
 * is implicitly fine, so a fully correct (or not-applicable, e.g. a question asked in the user's
 * own language) message just gets an empty list. See [validateCorrections].
 */
@Serializable
data class ExerciseTurnReply(
    val reply: String,
    val corrections: List<UserCorrection> = emptyList(),
)

/**
 * One grammatical mistake in the user's previous message, identified by the word ids (from that
 * message's own numbering, see `tokenizeForTranslation`) it spans -- grouped together when one
 * mistake covers more than one word (e.g. a wrong article and the noun it modifies).
 */
@Serializable
data class UserCorrection(
    val ids: List<Int>,
    val correct: String,
    val explanation: String = "",
)

sealed interface CorrectionError {
    data object ParseFailed : CorrectionError

    data class InvalidCorrection(
        val correction: UserCorrection,
        val reason: String,
    ) : CorrectionError
}

/**
 * Checks that every [UserCorrection] in [corrections] references only valid ids (within
 * `0 until userMessageWordCount`) with no id claimed by more than one correction. Unlike
 * [validateTranslation], there's no "every id must be covered" requirement -- an uncorrected id is
 * simply fine. Returns null when valid.
 */
fun validateCorrections(
    corrections: List<UserCorrection>,
    userMessageWordCount: Int,
): CorrectionError? {
    val validIds = (0 until userMessageWordCount).toSet()
    val claimedIds = mutableSetOf<Int>()
    for (correction in corrections) {
        if (correction.ids.isEmpty()) {
            return CorrectionError.InvalidCorrection(correction, "a correction must reference at least one word id")
        }
        if (correction.ids.toSet().size != correction.ids.size) {
            return CorrectionError.InvalidCorrection(correction, "member ids must be unique")
        }
        val outOfRange = correction.ids.filterNot { it in validIds }
        if (outOfRange.isNotEmpty()) {
            return CorrectionError.InvalidCorrection(correction, "unknown word id(s): $outOfRange")
        }
        val alreadyClaimed = correction.ids.filter { it in claimedIds }
        if (alreadyClaimed.isNotEmpty()) {
            return CorrectionError.InvalidCorrection(correction, "word id(s) $alreadyClaimed already belong to another correction")
        }
        claimedIds += correction.ids
    }
    return null
}

private val exerciseTurnReplyJson = Json { ignoreUnknownKeys = true }

/**
 * Extracts and decodes an [ExerciseTurnReply] from [rawText], the same tolerant way
 * [parseSentenceTranslation] does (substring between the first `{` and the last `}`, so stray
 * markdown fences or commentary around the JSON don't break parsing).
 */
fun parseExerciseTurnReply(rawText: String): ExerciseTurnReply? {
    val start = rawText.indexOf('{')
    val end = rawText.lastIndexOf('}')
    if (start == -1 || end == -1 || end < start) return null
    return runCatching { exerciseTurnReplyJson.decodeFromString<ExerciseTurnReply>(rawText.substring(start, end + 1)) }.getOrNull()
}
