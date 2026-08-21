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
import com.ichi2.anki.llm.data.ExerciseId
import com.ichi2.anki.ui.compose.theme.Theme

/** Create/edit one AI exercise. Pass [EXTRA_EXERCISE_ID] to edit; omit it to create a new one. */
class ExerciseEditorActivity : AnkiActivity() {
    private val exerciseId: ExerciseId?
        get() = intent.getLongExtra(EXTRA_EXERCISE_ID, NO_ID).takeIf { it != NO_ID }
    private val preselectedNotetypeId: Long?
        get() = intent.getLongExtra(EXTRA_NOTETYPE_ID, NO_ID).takeIf { it != NO_ID }

    private val viewModel: ExerciseEditorViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = ExerciseEditorViewModel(exerciseId, preselectedNotetypeId) as T
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            ComposeView(this).apply {
                setContent {
                    Theme {
                        ExerciseEditorScreen(
                            viewModel = viewModel,
                            onBack = { finish() },
                            onSaved = { finish() },
                        )
                    }
                }
            },
        )
    }

    companion object {
        private const val NO_ID = -1L
        private const val EXTRA_EXERCISE_ID = "exerciseId"
        private const val EXTRA_NOTETYPE_ID = "notetypeId"

        fun newExerciseIntent(context: Context) = Intent(context, ExerciseEditorActivity::class.java)

        fun editExerciseIntent(
            context: Context,
            exerciseId: ExerciseId,
        ) = Intent(context, ExerciseEditorActivity::class.java).putExtra(EXTRA_EXERCISE_ID, exerciseId)

        /** Used by the Reviewer's "Ask AI" action when no default exercise exists yet for this note type. */
        fun newExerciseForNotetypeIntent(
            context: Context,
            notetypeId: Long,
        ) = Intent(context, ExerciseEditorActivity::class.java).putExtra(EXTRA_NOTETYPE_ID, notetypeId)
    }
}
