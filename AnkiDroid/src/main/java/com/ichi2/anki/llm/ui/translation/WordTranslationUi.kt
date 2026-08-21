// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui.translation

import com.ichi2.anki.llm.translation.SentenceTranslation

/**
 * Per-message state of the word-by-word translation feature (see
 * [com.ichi2.anki.llm.translation.requestWordTranslation]) -- lives on
 * [com.ichi2.anki.llm.ui.ChatMessageUi] and is entirely in-memory, not persisted: leaving the
 * chat and coming back re-fetches on the next tap.
 */
sealed interface WordTranslationUi {
    /** Not yet requested for this message -- the translate button shows in its default state. */
    data object Idle : WordTranslationUi

    data object Loading : WordTranslationUi

    data class Loaded(
        val translation: SentenceTranslation,
    ) : WordTranslationUi

    data object Error : WordTranslationUi
}
