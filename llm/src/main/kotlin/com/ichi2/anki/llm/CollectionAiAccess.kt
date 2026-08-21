// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm

import com.ichi2.anki.libanki.Collection
import com.ichi2.anki.libanki.NotetypeJson
import com.ichi2.anki.libanki.QueueType
import com.ichi2.anki.llm.data.VocabSelectionMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Reads note/note-type data needed by the AI feature, via real [com.ichi2.anki.libanki.Collection]
 * types. Replaces the standalone prototype's `FlashCardsContract`-based ContentProvider queries --
 * callers already hold an open [Collection] (from `CollectionManager.withCol { }`), so there is no
 * cross-process query or permission grant needed here.
 */

fun Collection.aiNotetypes(): List<NotetypeJson> = notetypes.all()

/**
 * Note types that actually have at least one note. AnkiDroid ships several stock note types
 * (Basic, Cloze, ...) whether or not the user ever created a note with them -- the exercise
 * editor's note-type picker uses this instead of [aiNotetypes] so it only offers note types the
 * user actually has, not the full stock list.
 */
fun Collection.aiNotetypesInUse(): List<NotetypeJson> = notetypes.all().filter { findNotes("""note:"${it.name}"""").isNotEmpty() }

fun Collection.aiNotetype(notetypeId: Long): NotetypeJson? = notetypes.get(notetypeId)

/** Field name -> value for a note, in the note type's declared field order. */
fun Collection.aiNoteFields(noteId: Long): Map<String, String> {
    val note = getNote(noteId)
    return note.notetype.fieldsNames
        .zip(note.fields)
        .toMap()
}

/**
 * One reference-vocabulary entry: the resolved "field - field" text, plus the date relevant to
 * why it was picked -- the note's next due date for [VocabSelectionMode.RANDOM]/[VocabSelectionMode.TEMPORAL],
 * or its last-reviewed date for [VocabSelectionMode.RECENTLY_REVIEWED] -- shown in the exercise
 * editor's preview so the displayed date always matches the mode's own ordering criterion.
 */
data class VocabCandidate(
    val text: String,
    val relevantDate: LocalDate,
)

/**
 * Reference-vocabulary entries for [notetypeId], built live from every note of that note type
 * with a mature (review-queue) card, excluding [excludeNoteId] so the LLM isn't handed the
 * answer to the note it's quizzing on. This is the single source of truth for reference
 * vocabulary -- both the chat session's system prompt (via `buildAiSystemPrompt`) and the
 * exercise editor's live preview call this same function, so what you preview is exactly what
 * the LLM will see. No caching -- since this goes through [Collection] directly rather than a
 * cross-process API, there's no reason to snapshot it at exercise-save time.
 *
 * Restricted to [QueueType.Rev] cards specifically (not just "not new"): a card's `due` value
 * means a queue position for new cards and an epoch timestamp for learning cards, but a day
 * number relative to collection creation for review cards -- that day number is what the
 * "most mature first" ordering is computed from.
 *
 * Ordering follows [mode]: [VocabSelectionMode.RANDOM] shuffles every call;
 * [VocabSelectionMode.TEMPORAL] sorts by each note's most mature card's `due` day, highest
 * (furthest in the future, i.e. longest interval) first -- the words the user has known longest
 * come first; [VocabSelectionMode.RECENTLY_REVIEWED] sorts by each note's most recently modified
 * card (`mod`, updated whenever a card is answered), newest first.
 */
fun Collection.aiVocabularyCandidates(
    notetypeId: Long,
    vocabularyFields: List<String>,
    excludeNoteId: Long?,
    mode: VocabSelectionMode,
): List<VocabCandidate> {
    if (vocabularyFields.isEmpty()) return emptyList()
    val notetypeName = aiNotetype(notetypeId)?.name ?: return emptyList()

    val todayDay = sched.today
    val todayDate = LocalDate.now()

    val maxDueByNoteId = mutableMapOf<Long, Int>()
    val maxModByNoteId = mutableMapOf<Long, Long>()
    for (cardId in findCards("""note:"$notetypeName" is:review""")) {
        val card = getCard(cardId)
        if (card.queue != QueueType.Rev) continue
        if (card.nid == excludeNoteId) continue
        val currentMaxDue = maxDueByNoteId[card.nid]
        if (currentMaxDue == null || card.due > currentMaxDue) maxDueByNoteId[card.nid] = card.due
        val currentMaxMod = maxModByNoteId[card.nid]
        if (currentMaxMod == null || card.mod > currentMaxMod) maxModByNoteId[card.nid] = card.mod
    }

    val orderedNoteIds =
        when (mode) {
            VocabSelectionMode.RANDOM -> maxDueByNoteId.keys.shuffled()
            VocabSelectionMode.TEMPORAL -> maxDueByNoteId.entries.sortedByDescending { it.value }.map { it.key }
            VocabSelectionMode.RECENTLY_REVIEWED -> maxModByNoteId.entries.sortedByDescending { it.value }.map { it.key }
        }

    return orderedNoteIds.mapNotNull { noteId ->
        val fields = aiNoteFields(noteId)
        val parts = vocabularyFields.mapNotNull { fields[it]?.trim() }.filter { it.isNotEmpty() }
        val text = parts.takeIf { it.isNotEmpty() }?.joinToString(" - ") ?: return@mapNotNull null
        val relevantDate =
            if (mode == VocabSelectionMode.RECENTLY_REVIEWED) {
                Instant.ofEpochSecond(maxModByNoteId.getValue(noteId)).atZone(ZoneId.systemDefault()).toLocalDate()
            } else {
                val dueDay = maxDueByNoteId.getValue(noteId)
                todayDate.plusDays((dueDay - todayDay).toLong())
            }
        VocabCandidate(text, relevantDate)
    }
}
