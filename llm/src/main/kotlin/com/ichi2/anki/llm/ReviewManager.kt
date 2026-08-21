// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm

import com.ichi2.anki.libanki.Card
import com.ichi2.anki.libanki.Collection
import com.ichi2.anki.llm.data.ExerciseConfig
import com.ichi2.anki.llm.data.QuickPromptType
import com.ichi2.anki.llm.data.aiQuickPrompt

/**
 * Builds the system prompt for one AI chat session against [exercise]. The caller (the
 * Reviewer's "Ask AI" action, or the Exercises screen for a chat-only exercise) supplies
 * [noteFields] up front -- there is no "which card is next" queue here, unlike the standalone
 * prototype this was ported from. The Reviewer already decides which card is on screen; this
 * chat is scoped to that one note. [excludeNoteId] (that same note) is kept out of the
 * reference-vocabulary pool so the LLM isn't handed the answer to the card being asked about.
 *
 * The reference-vocabulary pool is fetched live via [aiVocabularyCandidates] rather than read
 * from a stored snapshot -- see [ExerciseConfig]'s doc comment.
 */
fun Collection.buildAiSystemPrompt(
    exercise: ExerciseConfig,
    noteFields: Map<String, String>?,
    excludeNoteId: Long?,
): String {
    val resolvedTask = resolvePlaceholders(exercise.systemPrompt, noteFields)
    val candidates = aiVocabularyCandidates(exercise.notetypeId, exercise.vocabularyFields, excludeNoteId, exercise.vocabularySelectionMode)
    val refVocab = formatVocabPool(candidates.map { it.text }, exercise.vocabularyWordBudget)
    return resolveSystemPrompt(resolvedTask, refVocab, exercise.cardUnrelated, exercise.practiceLanguage)
}

/**
 * Builds the system prompt for the Reviewer's one-shot "Hint" action -- gives the LLM the note's
 * full content (every field, HTML/media stripped) so it can hint at the answer without revealing
 * it. Unlike [buildAiSystemPrompt] this isn't tied to an [ExerciseConfig]: the surrounding rules
 * are fixed, and the call is a single turn, not a chat session. Only the guidance text (what a
 * good hint looks like for this note type) is customizable, via the Quick Prompts screen --
 * falls back to the feature's built-in default when the note type has no override.
 */
fun Collection.buildAiHintSystemPrompt(noteId: Long): String {
    val notetypeId = getNote(noteId).notetype.id
    val taskDescription = aiQuickPrompt(notetypeId, QuickPromptType.HINT)?.taskDescription.orEmpty()
    return resolveHintSystemPrompt(formatNoteContent(aiNoteFields(noteId)), taskDescription)
}

/**
 * Builds the system prompt for the Reviewer's "More info" chat, started after the answer is
 * revealed. Unlike [buildAiHintSystemPrompt] this seeds a multi-turn conversation rather than one
 * reply, so the card context (question, the hint if one was given, and the revealed answer) is
 * handed over up front and the model is told to expect follow-up questions. Only the guidance
 * text is customizable, via the Quick Prompts screen -- same pattern as the Hint action.
 */
fun Collection.buildAiMoreInfoSystemPrompt(
    card: Card,
    hintText: String?,
): String {
    val notetypeId = card.note(this).notetype.id
    val cardContext =
        formatMoreInfoContext(
            title = stripToPlainText(card.question(this)),
            hint = hintText,
            reply = stripToPlainText(card.answer(this)),
        )
    val taskDescription = aiQuickPrompt(notetypeId, QuickPromptType.MORE_INFO)?.taskDescription.orEmpty()
    return resolveMoreInfoSystemPrompt(cardContext, taskDescription)
}

private fun resolvePlaceholders(
    template: String,
    fields: Map<String, String>?,
): String =
    Regex("\\{\\{(.*?)\\}\\}").replace(template) { match ->
        val fieldName = match.groupValues[1].trim()
        fields?.get(fieldName).orEmpty()
    }
