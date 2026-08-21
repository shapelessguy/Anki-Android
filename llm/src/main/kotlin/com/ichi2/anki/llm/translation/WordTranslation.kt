// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.translation

import kotlinx.serialization.Serializable

/**
 * Word-by-word translation of one LLM-generated sentence, keyed by the word ids assigned when the
 * sentence was tokenized (see [tokenizeForTranslation]) -- never by the word text itself, since a
 * word can repeat within a sentence.
 *
 * [literal] has exactly one entry per word id (as a string key, since JSON object keys must be
 * strings), translating that word on its own. [segments] chunks the sentence into grammatical
 * phrases -- an article with its noun, a preposition with the noun phrase it governs, a separable
 * verb's parts, a fixed idiom -- covering most words in a typical sentence, not just the narrower
 * case of words that are flatly wrong translated alone. A word with nothing attached to it simply
 * has no entry here, so nothing is ever duplicated between a segment and its members' [literal]
 * translations. See [validateTranslation].
 */
@Serializable
data class SentenceTranslation(
    val literal: Map<String, LiteralEntry>,
    val segments: List<TranslationSegment> = emptyList(),
) {
    /** The segment containing word [id], if any -- at most one, enforced by [validateTranslation]. */
    fun segmentFor(id: Int): TranslationSegment? = segments.find { id in it.ids }
}

/**
 * One word's translation, with [word] echoing back the *exact* source word the model was told to
 * translate at this id -- purely for us to cross-check in [validateTranslation]. Models are
 * unreliable at silently keeping a numbered mapping straight across a whole sentence: they can
 * translate fluently but attach the result to the wrong id, passing every structural check (every
 * id present once, no gaps) while still being wrong. Making the model restate what it thinks it's
 * translating turns that into something we can actually catch instead of trusting blindly.
 */
@Serializable
data class LiteralEntry(
    val word: String,
    val translation: String,
)

/**
 * One grammatical phrase's worth of word ids translated together rather than word-by-word -- e.g.
 * an article with its noun, or a German separable verb whose two halves can sit far apart in the
 * sentence, so [ids] is a list of member ids, not a contiguous range.
 */
@Serializable
data class TranslationSegment(
    val ids: List<Int>,
    val translation: String,
)

/** Why a [SentenceTranslation] failed [validateTranslation] -- also used to build a corrective follow-up prompt. */
sealed interface TranslationError {
    /** The reply wasn't valid JSON matching [SentenceTranslation]'s shape at all. */
    data object ParseFailed : TranslationError

    data class MissingIds(
        val missing: Set<Int>,
    ) : TranslationError

    data class UnknownIds(
        val unknown: Set<Int>,
    ) : TranslationError

    /** [LiteralEntry.word] at [id] doesn't match the word actually at that position -- see [LiteralEntry]'s doc. */
    data class WordMismatch(
        val id: Int,
        val expectedWord: String,
        val echoedWord: String,
    ) : TranslationError

    data class InvalidSegment(
        val segment: TranslationSegment,
        val reason: String,
    ) : TranslationError

    /** Human-readable description, fed back to the model verbatim on retry -- see `requestWordTranslation`. */
    fun describe(): String =
        when (this) {
            ParseFailed -> "the reply was not valid JSON matching the required schema"
            is MissingIds -> "these word ids were missing from \"literal\": ${missing.sorted()}"
            is UnknownIds -> "these word ids in \"literal\" don't exist in the numbered word list: ${unknown.sorted()}"
            is WordMismatch ->
                "word id $id: you echoed \"$echoedWord\" but the numbered list says id $id is \"$expectedWord\" -- " +
                    "your ids have drifted out of alignment with the numbered list, recheck every id"
            is InvalidSegment -> "segment ${segment.ids} is invalid: $reason"
        }
}

/**
 * Checks that [translation] has exactly one [SentenceTranslation.literal] entry per word id in
 * [words]' indices, that each entry's echoed [LiteralEntry.word] actually matches the word at that
 * id (see [LiteralEntry]), and that every segment references only valid, non-overlapping ids with
 * at least two members. Returns null when valid.
 */
fun validateTranslation(
    translation: SentenceTranslation,
    words: List<String>,
): TranslationError? {
    val expectedIds = words.indices.toSet()
    val literalIds =
        translation.literal.keys
            .mapNotNull { it.toIntOrNull() }
            .toSet()

    val missing = expectedIds - literalIds
    if (missing.isNotEmpty()) return TranslationError.MissingIds(missing)
    val unknown = literalIds - expectedIds
    if (unknown.isNotEmpty()) return TranslationError.UnknownIds(unknown)
    if (translation.literal.size != words.size) {
        // literal.keys weren't unique parseable ints covering exactly the expected range
        // (e.g. a duplicate or non-numeric key) even though the set-based checks above passed.
        return TranslationError.UnknownIds(emptySet())
    }

    for (id in words.indices) {
        val entry = translation.literal[id.toString()] ?: continue // unreachable given the checks above
        if (!entry.word.equals(words[id], ignoreCase = true)) {
            return TranslationError.WordMismatch(id, expectedWord = words[id], echoedWord = entry.word)
        }
    }

    val claimedIds = mutableSetOf<Int>()
    for (segment in translation.segments) {
        if (segment.ids.size < 2) {
            return TranslationError.InvalidSegment(segment, "a segment must have at least two member ids")
        }
        if (segment.ids.toSet().size != segment.ids.size) {
            return TranslationError.InvalidSegment(segment, "member ids must be unique")
        }
        val outOfRange = segment.ids.filterNot { it in expectedIds }
        if (outOfRange.isNotEmpty()) {
            return TranslationError.InvalidSegment(segment, "unknown word id(s): $outOfRange")
        }
        val alreadyClaimed = segment.ids.filter { it in claimedIds }
        if (alreadyClaimed.isNotEmpty()) {
            return TranslationError.InvalidSegment(segment, "word id(s) $alreadyClaimed already belong to another segment")
        }
        claimedIds += segment.ids
    }
    return null
}

/**
 * Builds the best usable [SentenceTranslation] out of [parsed] by dropping individual defects
 * instead of failing the whole reply the way [validateTranslation] does -- a model that gets
 * eleven of twelve words right shouldn't lose all twelve because of one echoed-word mismatch or
 * one malformed segment. Each [LiteralEntry] is kept only if its id is in range and its echoed
 * word matches (see [validateTranslation]); each segment is kept only if its ids are valid,
 * unique, and don't overlap a segment already accepted (checked in the order [parsed] lists them,
 * so an earlier good segment is never bumped by a later bad one). Never fails -- an entirely
 * unusable [parsed] just comes back with empty [SentenceTranslation.literal] and
 * [SentenceTranslation.segments], which the caller (`requestWordTranslation`) treats as "nothing
 * to show".
 */
fun sanitizeTranslation(
    parsed: SentenceTranslation,
    words: List<String>,
): SentenceTranslation {
    val literal =
        words.indices
            .mapNotNull { id ->
                val entry = parsed.literal[id.toString()] ?: return@mapNotNull null
                if (!entry.word.equals(words[id], ignoreCase = true)) return@mapNotNull null
                id.toString() to entry
            }.toMap()

    val expectedIds = words.indices.toSet()
    val claimedIds = mutableSetOf<Int>()
    val segments = mutableListOf<TranslationSegment>()
    for (segment in parsed.segments) {
        val ids = segment.ids
        val isValid =
            ids.size >= 2 &&
                ids.toSet().size == ids.size &&
                ids.all { it in expectedIds } &&
                ids.none { it in claimedIds }
        if (isValid) {
            segments += segment
            claimedIds += ids
        }
    }
    return SentenceTranslation(literal = literal, segments = segments)
}
