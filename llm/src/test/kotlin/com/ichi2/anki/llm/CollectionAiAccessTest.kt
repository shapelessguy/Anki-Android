// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm

import com.ichi2.anki.libanki.CardType
import com.ichi2.anki.libanki.QueueType
import com.ichi2.anki.libanki.testutils.InMemoryAnkiTest
import com.ichi2.anki.libanki.testutils.ext.addNote
import com.ichi2.anki.libanki.testutils.ext.newNote
import com.ichi2.anki.llm.data.VocabSelectionMode
import org.hamcrest.MatcherAssert.assertThat
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.empty
import org.hamcrest.Matchers.equalTo
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.nullValue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CollectionAiAccessTest : InMemoryAnkiTest() {
    @Test
    fun `aiNotetypes lists the Basic note type by default`() {
        assertThat(col.aiNotetypes().map { it.name }, hasItem("Basic"))
    }

    @Test
    fun `aiNotetype returns null for an unknown id`() {
        assertThat(col.aiNotetype(999_999L), nullValue())
    }

    @Test
    fun `aiNoteFields maps field names to values in note type field order`() {
        val note =
            col.newNote().apply {
                setItem("Front", "question")
                setItem("Back", "answer")
            }
        col.addNote(note)

        val fields = col.aiNoteFields(note.id)

        assertThat(fields["Front"], equalTo("question"))
        assertThat(fields["Back"], equalTo("answer"))
    }

    @Test
    fun `aiVocabularyCandidates excludes notes that have never been reviewed`() {
        val note = col.newNote().apply { setItem("Front", "question") }
        col.addNote(note)
        val notetypeId = note.notetype.id

        // brand-new note, no review log entries yet -- must not show up as "ever reviewed"
        assertThat(
            col.aiVocabularyCandidates(notetypeId, listOf("Front"), excludeNoteId = null, mode = VocabSelectionMode.RANDOM),
            empty(),
        )
    }

    @Test
    fun `aiVocabularyCandidates returns empty for an unknown note type`() {
        assertThat(
            col.aiVocabularyCandidates(999_999L, listOf("Front"), excludeNoteId = null, mode = VocabSelectionMode.RANDOM),
            empty(),
        )
    }

    @Test
    fun `aiVocabularyCandidates returns empty when no vocabulary fields are configured`() {
        val note = col.newNote().apply { setItem("Front", "question") }
        col.addNote(note)

        assertThat(
            col.aiVocabularyCandidates(note.notetype.id, emptyList(), excludeNoteId = null, mode = VocabSelectionMode.RANDOM),
            empty(),
        )
    }

    /**
     * The normal card-save path re-stamps `mod` to the current time server-side, ignoring
     * whatever value the caller set -- expected for a field that exists for sync conflict
     * resolution, but it means tests need to patch it directly via raw SQL afterwards to get a
     * deterministic value.
     */
    private fun com.ichi2.anki.libanki.Card.forceMod(mod: Long) {
        col.db.execute("update cards set mod = ? where id = ?", mod, id)
    }

    @Test
    fun `aiVocabularyCandidates with RECENTLY_REVIEWED mode orders by most recently modified card first`() {
        val older = col.newNote().apply { setItem("Front", "older") }
        col.addNote(older)
        older.cards(col).first().update {
            type = CardType.Rev
            queue = QueueType.Rev
            due = col.sched.today + 5
        }
        older.cards(col).first().forceMod(1_000L)

        val newer = col.newNote().apply { setItem("Front", "newer") }
        col.addNote(newer)
        newer.cards(col).first().update {
            type = CardType.Rev
            queue = QueueType.Rev
            due = col.sched.today + 5
        }
        newer.cards(col).first().forceMod(2_000L)

        val result =
            col.aiVocabularyCandidates(
                older.notetype.id,
                listOf("Front"),
                excludeNoteId = null,
                mode = VocabSelectionMode.RECENTLY_REVIEWED,
            )

        assertThat(result.map { it.text }, contains("newer", "older"))
    }

    @Test
    fun `aiVocabularyCandidates relevantDate reflects the last-reviewed date under RECENTLY_REVIEWED mode`() {
        val note = col.newNote().apply { setItem("Front", "word") }
        col.addNote(note)
        val reviewedOn = LocalDate.of(2024, 1, 15)
        note.cards(col).first().update {
            type = CardType.Rev
            queue = QueueType.Rev
            due = col.sched.today + 5
        }
        note.cards(col).first().forceMod(reviewedOn.atStartOfDay(ZoneId.systemDefault()).toEpochSecond())

        val result =
            col.aiVocabularyCandidates(
                note.notetype.id,
                listOf("Front"),
                excludeNoteId = null,
                mode = VocabSelectionMode.RECENTLY_REVIEWED,
            )

        assertThat(result.single().relevantDate, equalTo(reviewedOn))
    }
}
