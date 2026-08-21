// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.ichi2.anki.R

/** Lists note types so the user can pick one to edit its Reviewer quick-action guidance (Hint, and later More info). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickPromptsScreen(
    viewModel: QuickPromptsViewModel,
    onBack: () -> Unit,
    onSelectNotetype: (Long) -> Unit,
) {
    val state by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.ai_quick_prompts_title)) })
        },
    ) { padding ->
        when {
            state.isLoading ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            state.notetypes.isEmpty() ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.ai_quick_prompts_empty), style = MaterialTheme.typography.bodyMedium)
                }
            else ->
                LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                    items(state.notetypes, key = { it.notetypeId }) { item ->
                        ListItem(
                            modifier = Modifier.clickable { onSelectNotetype(item.notetypeId) },
                            headlineContent = { Text(item.notetypeName) },
                        )
                    }
                }
        }
    }
}
