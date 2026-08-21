// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ichi2.anki.R
import com.ichi2.anki.llm.DEFAULT_HINT_TASK_DESCRIPTION
import com.ichi2.anki.llm.DEFAULT_MORE_INFO_TASK_DESCRIPTION

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickPromptEditorScreen(
    viewModel: QuickPromptEditorViewModel,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = { TopAppBar(title = { Text(state.notetypeName) }) },
    ) { padding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp)
                    .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(stringResource(R.string.ai_quick_prompt_hint_label), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.ai_quick_prompt_hint_description), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = state.hintTaskDescription,
                onValueChange = viewModel::updateHintTaskDescription,
                modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp),
                placeholder = { Text(DEFAULT_HINT_TASK_DESCRIPTION) },
            )

            Text(stringResource(R.string.ai_quick_prompt_more_info_label), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.ai_quick_prompt_more_info_description), style = MaterialTheme.typography.bodySmall)
            OutlinedTextField(
                value = state.moreInfoTaskDescription,
                onValueChange = viewModel::updateMoreInfoTaskDescription,
                modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp),
                placeholder = { Text(DEFAULT_MORE_INFO_TASK_DESCRIPTION) },
            )

            Button(
                onClick = { viewModel.save(onSaved) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.ai_quick_prompt_editor_save))
            }
        }
    }
}
