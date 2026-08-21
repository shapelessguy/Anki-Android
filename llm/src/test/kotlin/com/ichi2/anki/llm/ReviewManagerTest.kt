// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm

import com.ichi2.anki.libanki.CardType
import com.ichi2.anki.libanki.QueueType
import com.ichi2.anki.libanki.testutils.InMemoryAnkiTest
import com.ichi2.anki.libanki.testutils.ext.addNote
import com.ichi2.anki.libanki.testutils.ext.newNote
import com.ichi2.anki.llm.data.ExerciseConfig
import com.ichi2.anki.llm.data.QuickPromptType
import com.ichi2.anki.llm.data.VocabSelectionMode
import com.ichi2.anki.llm.data.setAiQuickPromptTaskDescription
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.not
import org.junit.Test

class ReviewManagerTest : InMemoryAnkiTest() {
    @Test
    fun `buildAiSystemPrompt resolves field placeholders from the note`() {
        val exercise = sampleExercise(systemPrompt = "Practice the word {{Front}}, meaning {{Back}}.")

        val prompt = col.buildAiSystemPrompt(exercise, mapOf("Front" to "Hund", "Back" to "dog"), excludeNoteId = null)

        assertThat(prompt, containsString("Practice the word Hund, meaning dog."))
    }

    @Test
    fun `buildAiSystemPrompt leaves unresolvable placeholders blank when there is no note`() {
        val exercise = sampleExercise(systemPrompt = "Practice {{Front}}.", cardUnrelated = true)

        val prompt = col.buildAiSystemPrompt(exercise, noteFields = null, excludeNoteId = null)

        assertThat(prompt, containsString("Practice ."))
    }

    @Test
    fun `buildAiSystemPrompt fetches the reference vocabulary live from mature notes`() {
        val note = col.newNote().apply { setItem("Front", "Katze") }
        col.addNote(note)
        note.firstCardAsReview()

        val exercise = sampleExercise(notetypeId = note.notetype.id, vocabularyFields = listOf("Front"))

        val prompt = col.buildAiSystemPrompt(exercise, noteFields = null, excludeNoteId = null)

        assertThat(prompt, containsString("- Katze"))
    }

    @Test
    fun `buildAiSystemPrompt excludes the note currently being asked about from its own reference vocabulary`() {
        val note = col.newNote().apply { setItem("Front", "Katze") }
        col.addNote(note)
        note.firstCardAsReview()

        val exercise = sampleExercise(notetypeId = note.notetype.id, vocabularyFields = listOf("Front"))

        val prompt = col.buildAiSystemPrompt(exercise, noteFields = null, excludeNoteId = note.id)

        assertThat(prompt, not(containsString("Katze")))
    }

    @Test
    fun `buildAiHintSystemPrompt embeds the note's fields stripped of markup`() {
        val note =
            col.newNote().apply {
                setItem("Front", "sit down (not <i>festsetzen</i>)")
                setItem("Back", "sich setzen")
            }
        col.addNote(note)

        val prompt = col.buildAiHintSystemPrompt(note.id)

        assertThat(prompt, containsString("Front: sit down (not festsetzen)"))
        assertThat(prompt, containsString("Back: sich setzen"))
        assertThat(prompt, not(containsString("<i>")))
    }

    @Test
    fun `buildAiHintSystemPrompt uses the note type's custom guidance from the Quick Prompts screen`() {
        val note = col.newNote().apply { setItem("Front", "sit down") }
        col.addNote(note)
        col.setAiQuickPromptTaskDescription(note.notetype.id, QuickPromptType.HINT, "Give a hint in the style of a pirate.")

        val prompt = col.buildAiHintSystemPrompt(note.id)

        assertThat(prompt, containsString("Give a hint in the style of a pirate."))
    }

    @Test
    fun `buildAiMoreInfoSystemPrompt embeds the question, answer, and hint when given`() {
        val note =
            col.newNote().apply {
                setItem("Front", "sit down")
                setItem("Back", "sich setzen")
            }
        col.addNote(note)
        val card = note.cards(col).first()

        val prompt = col.buildAiMoreInfoSystemPrompt(card, hintText = "a common posture change")

        assertThat(prompt, containsString("sit down"))
        assertThat(prompt, containsString("sich setzen"))
        assertThat(prompt, containsString("a common posture change"))
        assertThat(prompt, containsString("start of a short back-and-forth chat"))
    }

    @Test
    fun `buildAiMoreInfoSystemPrompt omits the hint section when none was given`() {
        val note =
            col.newNote().apply {
                setItem("Front", "sit down")
                setItem("Back", "sich setzen")
            }
        col.addNote(note)
        val card = note.cards(col).first()

        val prompt = col.buildAiMoreInfoSystemPrompt(card, hintText = null)

        assertThat(prompt, not(containsString("Hint already given")))
    }

    @Test
    fun `buildAiMoreInfoSystemPrompt uses the note type's custom guidance from the Quick Prompts screen`() {
        val note =
            col.newNote().apply {
                setItem("Front", "sit down")
                setItem("Back", "sich setzen")
            }
        col.addNote(note)
        val card = note.cards(col).first()
        col.setAiQuickPromptTaskDescription(note.notetype.id, QuickPromptType.MORE_INFO, "Focus on etymology.")

        val prompt = col.buildAiMoreInfoSystemPrompt(card, hintText = null)

        assertThat(prompt, containsString("Focus on etymology."))
    }

    /** Puts this note's first card directly into the review queue, as if it had matured through learning. */
    private fun com.ichi2.anki.libanki.Note.firstCardAsReview() {
        cards(col).first().update {
            type = CardType.Rev
            queue = QueueType.Rev
            due = col.sched.today + 10
        }
    }

    private fun sampleExercise(
        systemPrompt: String = "practice",
        notetypeId: Long = 1L,
        vocabularyFields: List<String> = emptyList(),
        cardUnrelated: Boolean = false,
    ) = ExerciseConfig(
        id = 1L,
        notetypeId = notetypeId,
        exerciseName = "practice",
        systemPrompt = systemPrompt,
        vocabularyFields = vocabularyFields,
        vocabularySelectionMode = VocabSelectionMode.RANDOM,
        cardUnrelated = cardUnrelated,
    )
}
