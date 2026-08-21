// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.ui.platform.ComposeView
import com.ichi2.anki.AnkiActivity
import com.ichi2.anki.ui.compose.theme.Theme

/** Entry point from DeckPicker -- pick a note type to customize its Reviewer quick-action guidance. */
class QuickPromptsActivity : AnkiActivity() {
    private val viewModel: QuickPromptsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            ComposeView(this).apply {
                setContent {
                    Theme {
                        QuickPromptsScreen(
                            viewModel = viewModel,
                            onBack = { finish() },
                            onSelectNotetype = { notetypeId ->
                                startActivity(QuickPromptEditorActivity.intent(this@QuickPromptsActivity, notetypeId))
                            },
                        )
                    }
                }
            },
        )
    }

    override fun onResume() {
        super.onResume()
        // Picks up edits made in QuickPromptEditorActivity since this was last shown.
        viewModel.reload()
    }

    companion object {
        fun intent(context: Context) = Intent(context, QuickPromptsActivity::class.java)
    }
}
