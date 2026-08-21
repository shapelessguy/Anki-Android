// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import com.ichi2.anki.AnkiActivity
import com.ichi2.anki.R
import com.ichi2.anki.llm.data.ExerciseId
import com.ichi2.anki.ui.compose.theme.Theme

/**
 * The AI practice chat. Started either from the Reviewer's "Ask AI" action (with [EXTRA_NOTE_ID]
 * set, scoping the chat to that one note) or from [ExercisesActivity] for a chat-only exercise
 * (no note id -- see [ExerciseEditorViewModel]'s `cardUnrelated` flag).
 */
class AiChatActivity : AnkiActivity() {
    private val exerciseId: ExerciseId
        get() = intent.getLongExtra(EXTRA_EXERCISE_ID, 0L)
    private val noteId: Long?
        get() = intent.getLongExtra(EXTRA_NOTE_ID, NO_ID).takeIf { it != NO_ID }

    private val viewModel: AiChatViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = AiChatViewModel(exerciseId, noteId, application) as T
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            ComposeView(this).apply {
                setContent {
                    Theme {
                        AiChatScreen(
                            viewModel = viewModel,
                            title = getString(R.string.action_ask_ai),
                            onBack = { finish() },
                        )
                    }
                }
            },
        )
    }

    companion object {
        private const val NO_ID = -1L
        private const val EXTRA_EXERCISE_ID = "exerciseId"
        private const val EXTRA_NOTE_ID = "noteId"

        fun forNote(
            context: Context,
            exerciseId: ExerciseId,
            noteId: Long,
        ) = Intent(context, AiChatActivity::class.java)
            .putExtra(EXTRA_EXERCISE_ID, exerciseId)
            .putExtra(EXTRA_NOTE_ID, noteId)

        fun chatOnlyIntent(
            context: Context,
            exerciseId: ExerciseId,
        ) = Intent(context, AiChatActivity::class.java).putExtra(EXTRA_EXERCISE_ID, exerciseId)
    }
}
