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
import com.ichi2.anki.ui.compose.theme.Theme

/** Edits a note type's Reviewer quick-action guidance (Hint, and later More info). */
class QuickPromptEditorActivity : AnkiActivity() {
    private val notetypeId: Long
        get() = intent.getLongExtra(EXTRA_NOTETYPE_ID, 0L)

    private val viewModel: QuickPromptEditorViewModel by viewModels {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = QuickPromptEditorViewModel(notetypeId) as T
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            ComposeView(this).apply {
                setContent {
                    Theme {
                        QuickPromptEditorScreen(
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
        private const val EXTRA_NOTETYPE_ID = "notetypeId"

        fun intent(
            context: Context,
            notetypeId: Long,
        ) = Intent(context, QuickPromptEditorActivity::class.java).putExtra(EXTRA_NOTETYPE_ID, notetypeId)
    }
}
