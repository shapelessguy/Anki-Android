// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.ui.platform.ComposeView
import com.ichi2.anki.AnkiActivity
import com.ichi2.anki.ui.compose.theme.Theme

/** Entry point from DeckPicker's overflow menu -- lists AI exercises, grouped by note type. */
class ExercisesActivity : AnkiActivity() {
    private val viewModel: ExercisesViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            ComposeView(this).apply {
                setContent {
                    Theme {
                        ExercisesScreen(
                            viewModel = viewModel,
                            onBack = { finish() },
                            onSettingsClick = { startActivity(Intent(this@ExercisesActivity, LlmSettingsActivity::class.java)) },
                            onNewExercise = { startActivity(ExerciseEditorActivity.newExerciseIntent(this@ExercisesActivity)) },
                            onEditExercise = { id ->
                                startActivity(ExerciseEditorActivity.editExerciseIntent(this@ExercisesActivity, id))
                            },
                            onStartChatOnlyExercise = { id ->
                                startActivity(AiChatActivity.chatOnlyIntent(this@ExercisesActivity, id))
                            },
                        )
                    }
                }
            },
        )
    }

    override fun onResume() {
        super.onResume()
        // Picks up edits made in ExerciseEditorActivity/LlmSettingsActivity since this was last shown.
        viewModel.reload()
    }

    companion object {
        fun intent(context: Context) = Intent(context, ExercisesActivity::class.java)
    }
}
