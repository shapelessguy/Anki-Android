// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.viewModels
import androidx.compose.ui.platform.ComposeView
import com.ichi2.anki.AnkiActivity
import com.ichi2.anki.ui.compose.theme.Theme

class LlmSettingsActivity : AnkiActivity() {
    private val viewModel: LlmSettingsViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(
            ComposeView(this).apply {
                setContent {
                    Theme {
                        LlmSettingsScreen(viewModel = viewModel, onBack = { finish() })
                    }
                }
            },
        )
    }

    companion object {
        fun intent(context: Context) = Intent(context, LlmSettingsActivity::class.java)
    }
}
