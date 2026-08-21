// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.data

import com.ichi2.anki.libanki.testutils.InMemoryAnkiTest
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.nullValue
import org.junit.Test

class AiConfigStoreTest : InMemoryAnkiTest() {
    @Test
    fun `no exercises by default`() {
        assertThat(col.aiExercises(), empty())
    }

    @Test
    fun `saveAiExercise round-trips through Collection config`() {
        val exercise = sampleExercise(id = 1L)

        col.saveAiExercise(exercise)

        assertThat(col.aiExercises(), contains(exercise))
        assertThat(col.aiExercise(1L), equalTo(exercise))
    }

    @Test
    fun `saveAiExercise round-trips populated vocabulary fields, selection mode, and budget`() {
        val exercise =
            sampleExercise(id = 1L).copy(
                vocabularyFields = listOf("German", "English"),
                vocabularySelectionMode = VocabSelectionMode.TEMPORAL,
                vocabularyWordBudget = 150,
            )

        col.saveAiExercise(exercise)

        val reloaded = col.aiExercise(1L)
        assertThat(reloaded, equalTo(exercise))
        assertThat(reloaded?.vocabularyFields, equalTo(listOf("German", "English")))
        assertThat(reloaded?.vocabularySelectionMode, equalTo(VocabSelectionMode.TEMPORAL))
        assertThat(reloaded?.vocabularyWordBudget, equalTo(150))
    }

    @Test
    fun `aiStartsFirst defaults to true and round-trips when set to false`() {
        val defaultExercise = sampleExercise(id = 1L)
        assertThat(defaultExercise.aiStartsFirst, equalTo(true))

        val userStartsExercise = defaultExercise.copy(id = 2L, aiStartsFirst = false)
        col.saveAiExercise(userStartsExercise)

        assertThat(col.aiExercise(2L)?.aiStartsFirst, equalTo(false))
    }

    @Test
    fun `saveAiExercise overwrites an existing exercise with the same id`() {
        col.saveAiExercise(sampleExercise(id = 1L, exerciseName = "v1"))
        col.saveAiExercise(sampleExercise(id = 1L, exerciseName = "v2"))

        assertThat(col.aiExercises(), contains(sampleExercise(id = 1L, exerciseName = "v2")))
    }

    @Test
    fun `nextAiExerciseId increments past the highest existing id`() {
        assertThat(col.nextAiExerciseId(), equalTo(1L))

        col.saveAiExercise(sampleExercise(id = 5L))

        assertThat(col.nextAiExerciseId(), equalTo(6L))
    }

    @Test
    fun `default exercise lookup follows the notetype defaults map`() {
        val exercise = sampleExercise(id = 1L, notetypeId = 42L)
        col.saveAiExercise(exercise)

        assertThat(col.defaultAiExerciseFor(42L), nullValue())

        col.setDefaultAiExercise(notetypeId = 42L, exerciseId = 1L)

        assertThat(col.defaultAiExerciseFor(42L), equalTo(exercise))
        assertThat(col.defaultAiExerciseFor(99L), nullValue())
    }

    @Test
    fun `setDefaultAiExercise refuses to store a chat-only exercise as a notetype default`() {
        val chatOnly = sampleExercise(id = 1L, notetypeId = 42L).copy(cardUnrelated = true)
        col.saveAiExercise(chatOnly)

        col.setDefaultAiExercise(notetypeId = 42L, exerciseId = 1L)

        assertThat(col.defaultAiExerciseFor(42L), nullValue())
    }

    @Test
    fun `aiNotetypeDefaults filters out a default that was later turned chat-only`() {
        // Simulates the bug report: an exercise was made a notetype's default while it was still
        // card-bound, then edited into chat-only mode -- the stored default map still points at
        // it, but it must stop being reported as the default everywhere (Reviewer lookup, the
        // Exercises list's badge, the editor's initial checkbox state) without a data migration.
        col.saveAiExercise(sampleExercise(id = 1L, notetypeId = 42L))
        col.setDefaultAiExercise(notetypeId = 42L, exerciseId = 1L)

        col.saveAiExercise(sampleExercise(id = 1L, notetypeId = 42L).copy(cardUnrelated = true))

        assertThat(col.defaultAiExerciseFor(42L), nullValue())
        assertThat(col.aiNotetypeDefaults()[42L], nullValue())
    }

    @Test
    fun `deleteAiExercise also clears it from notetype defaults`() {
        col.saveAiExercise(sampleExercise(id = 1L, notetypeId = 42L))
        col.setDefaultAiExercise(notetypeId = 42L, exerciseId = 1L)

        col.deleteAiExercise(1L)

        assertThat(col.aiExercises(), empty())
        assertThat(col.defaultAiExerciseFor(42L), nullValue())
    }

    @Test
    fun `review history is capped and keeps only the most recent entries`() {
        repeat(510) { i ->
            col.recordAiReview(
                ReviewHistoryEntry(
                    dayCode = i,
                    exerciseId = 1L,
                    noteId = i.toLong(),
                    cardStatus = "ok",
                    promptTokens = 0,
                    completionTokens = 0,
                ),
            )
        }

        val history = col.aiReviewHistory()
        assertThat(history.size, equalTo(500))
        assertThat(history.first().dayCode, equalTo(10)) // oldest 10 entries dropped
        assertThat(history.last().dayCode, equalTo(509))
    }

    @Test
    fun `recordAiReview upserts by day, exercise, and note instead of appending duplicates`() {
        // Simulates the real flow: token totals are persisted after every LLM turn, not just
        // when the session finishes, so repeated calls for the same in-progress session must
        // replace the previous entry rather than piling up.
        col.recordAiReview(
            ReviewHistoryEntry(
                dayCode = 1,
                exerciseId = 1L,
                noteId = 100L,
                cardStatus = "pending",
                promptTokens = 10,
                completionTokens = 5,
            ),
        )
        col.recordAiReview(
            ReviewHistoryEntry(
                dayCode = 1,
                exerciseId = 1L,
                noteId = 100L,
                cardStatus = "pending",
                promptTokens = 25,
                completionTokens = 12,
            ),
        )
        col.recordAiReview(
            ReviewHistoryEntry(dayCode = 1, exerciseId = 1L, noteId = 100L, cardStatus = "ok", promptTokens = 40, completionTokens = 20),
        )

        val history = col.aiReviewHistory()
        assertThat(history.size, equalTo(1))
        assertThat(history.single().cardStatus, equalTo("ok"))
        assertThat(history.single().promptTokens, equalTo(40))
        assertThat(history.single().completionTokens, equalTo(20))
    }

    @Test
    fun `recordAiReview accepts a null noteId for chat-only exercises`() {
        col.recordAiReview(
            ReviewHistoryEntry(
                dayCode = 1,
                exerciseId = 1L,
                noteId = null,
                cardStatus = "pending",
                promptTokens = 10,
                completionTokens = 5,
            ),
        )

        assertThat(col.aiReviewHistory().single().noteId, nullValue())
    }

    @Test
    fun `recordAiKnownVocab replaces the prior entry for the same note`() {
        col.recordAiKnownVocab(KnownVocabEntry(notetypeId = 1L, noteId = 100L, consecutiveOkCount = 1, lastReviewedDayCode = 1))
        col.recordAiKnownVocab(KnownVocabEntry(notetypeId = 1L, noteId = 100L, consecutiveOkCount = 2, lastReviewedDayCode = 2))

        assertThat(col.aiKnownVocab(), contains(KnownVocabEntry(1L, 100L, 2, 2)))
    }

    @Test
    fun `setAiQuickPromptTaskDescription saves and overwrites guidance for a notetype and type`() {
        col.setAiQuickPromptTaskDescription(42L, QuickPromptType.HINT, "Be terse.")
        assertThat(col.aiQuickPrompt(42L, QuickPromptType.HINT)?.taskDescription, equalTo("Be terse."))

        col.setAiQuickPromptTaskDescription(42L, QuickPromptType.HINT, "Be verbose.")
        assertThat(col.aiQuickPrompt(42L, QuickPromptType.HINT)?.taskDescription, equalTo("Be verbose."))
    }

    @Test
    fun `setAiQuickPromptTaskDescription keeps HINT and MORE_INFO guidance independent for the same notetype`() {
        col.setAiQuickPromptTaskDescription(42L, QuickPromptType.HINT, "Hint guidance.")
        col.setAiQuickPromptTaskDescription(42L, QuickPromptType.MORE_INFO, "More info guidance.")

        assertThat(col.aiQuickPrompt(42L, QuickPromptType.HINT)?.taskDescription, equalTo("Hint guidance."))
        assertThat(col.aiQuickPrompt(42L, QuickPromptType.MORE_INFO)?.taskDescription, equalTo("More info guidance."))
    }

    @Test
    fun `setAiQuickPromptTaskDescription with a blank string clears the override`() {
        col.setAiQuickPromptTaskDescription(42L, QuickPromptType.HINT, "Be terse.")

        col.setAiQuickPromptTaskDescription(42L, QuickPromptType.HINT, "   ")

        assertThat(col.aiQuickPrompt(42L, QuickPromptType.HINT), nullValue())
    }

    private fun sampleExercise(
        id: ExerciseId,
        notetypeId: Long = 1L,
        exerciseName: String = "practice",
    ) = ExerciseConfig(
        id = id,
        notetypeId = notetypeId,
        exerciseName = exerciseName,
        systemPrompt = "practice {{Front}}",
        cardUnrelated = false,
    )
}
