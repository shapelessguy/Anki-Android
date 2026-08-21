// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.ichi2.anki.R
import com.ichi2.anki.llm.data.ExerciseId

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExercisesScreen(
    viewModel: ExercisesViewModel,
    onBack: () -> Unit,
    onSettingsClick: () -> Unit,
    onNewExercise: () -> Unit,
    onEditExercise: (ExerciseId) -> Unit,
    onStartChatOnlyExercise: (ExerciseId) -> Unit,
) {
    val state by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.ai_exercises_title)) },
                actions = {
                    IconButton(onClick = onSettingsClick) {
                        Icon(
                            painterResource(R.drawable.ic_settings_black),
                            contentDescription = stringResource(R.string.ai_settings_title),
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNewExercise,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(painterResource(R.drawable.ic_add), contentDescription = stringResource(R.string.ai_exercise_new))
            }
        },
    ) { padding ->
        when {
            state.isLoading ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            state.exercises.isEmpty() ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.ai_exercises_empty), style = MaterialTheme.typography.bodyMedium)
                }
            else ->
                LazyColumn(Modifier.fillMaxSize().padding(padding)) {
                    items(state.exercises, key = { it.exercise.id }) { item ->
                        ExerciseRow(
                            item = item,
                            onClick = { onEditExercise(item.exercise.id) },
                            onStartChatOnly = { onStartChatOnlyExercise(item.exercise.id) },
                        )
                    }
                }
        }
    }
}

@Composable
private fun ExerciseRow(
    item: ExerciseListItem,
    onClick: () -> Unit,
    onStartChatOnly: () -> Unit,
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        headlineContent = { Text(item.exercise.exerciseName) },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.notetypeName, style = MaterialTheme.typography.bodySmall)
                if (item.isDefaultForNotetype) {
                    Text(
                        stringResource(R.string.ai_exercise_default_badge),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        trailingContent = {
            if (item.exercise.cardUnrelated) {
                TextButton(onClick = onStartChatOnly) {
                    Text(stringResource(R.string.ai_exercise_start_chat))
                }
            }
        },
    )
}
