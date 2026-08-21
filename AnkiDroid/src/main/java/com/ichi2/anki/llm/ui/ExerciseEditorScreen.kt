// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.ichi2.anki.R
import com.ichi2.anki.llm.VocabCandidate
import com.ichi2.anki.llm.data.ExerciseId
import com.ichi2.anki.llm.data.VocabSelectionMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExerciseEditorScreen(
    viewModel: ExerciseEditorViewModel,
    onBack: () -> Unit,
    onSaved: (ExerciseId) -> Unit,
) {
    val state by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (state.isNew) stringResource(R.string.ai_exercise_new) else state.exerciseName) },
                actions = {
                    if (!state.isNew) {
                        IconButton(onClick = { viewModel.delete(onBack) }) {
                            Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.ai_exercise_delete))
                        }
                    }
                },
            )
        },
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
            Text(stringResource(R.string.ai_exercise_name), style = MaterialTheme.typography.titleSmall)
            var exerciseNameField by remember { mutableStateOf(TextFieldValue(state.exerciseName)) }
            KeyboardAwareTextField(
                value = exerciseNameField,
                onValueChange = {
                    exerciseNameField = it
                    viewModel.updateExerciseName(it.text)
                },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )

            if (state.isNew) {
                Text(stringResource(R.string.ai_exercise_notetype), style = MaterialTheme.typography.titleSmall)
                NotetypeDropdown(state.notetypeName, state.availableNotetypes, viewModel::selectNotetype)
            }

            Text(stringResource(R.string.ai_exercise_system_prompt), style = MaterialTheme.typography.titleSmall)
            var systemPromptField by remember { mutableStateOf(TextFieldValue(state.systemPrompt)) }
            KeyboardAwareTextField(
                value = systemPromptField,
                onValueChange = {
                    systemPromptField = it
                    viewModel.updateSystemPrompt(it.text)
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 150.dp),
                placeholder = { Text(stringResource(R.string.ai_exercise_system_prompt_hint)) },
            )

            if (!state.cardUnrelated) {
                // Field-placeholder chips only make sense against a specific card's fields, which
                // a chat-only exercise doesn't have -- {{Field}} would always resolve blank.
                Text(stringResource(R.string.ai_exercise_available_fields), style = MaterialTheme.typography.titleSmall)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.availableFields) { field ->
                        AssistChip(
                            onClick = {
                                val inserted = systemPromptField.text + "{{$field}}"
                                systemPromptField = TextFieldValue(inserted, selection = TextRange(inserted.length))
                                viewModel.updateSystemPrompt(inserted)
                            },
                            label = { Text(field) },
                        )
                    }
                }
            }

            // Reference vocabulary is still pulled from every note of this exercise's note type,
            // regardless of the specific card in play -- so it applies to chat-only exercises too.
            Text(stringResource(R.string.ai_exercise_vocabulary_fields), style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.availableFields) { field ->
                    FilterChip(
                        selected = field in state.vocabularyFields,
                        onClick = { viewModel.toggleVocabularyField(field) },
                        label = { Text(field) },
                    )
                }
            }

            var budgetField by
                remember(state.vocabularyWordBudget) { mutableStateOf(TextFieldValue(state.vocabularyWordBudget.toString())) }
            KeyboardAwareTextField(
                value = budgetField,
                onValueChange = { field ->
                    budgetField = field
                    field.text.toIntOrNull()?.let(viewModel::updateVocabularyWordBudget)
                },
                label = { Text(stringResource(R.string.ai_exercise_vocabulary_budget)) },
                supportingText = { Text(stringResource(R.string.ai_exercise_vocabulary_budget_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(stringResource(R.string.ai_exercise_vocabulary_order), style = MaterialTheme.typography.titleSmall)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    FilterChip(
                        selected = state.vocabularySelectionMode == VocabSelectionMode.RANDOM,
                        onClick = { viewModel.setVocabularySelectionMode(VocabSelectionMode.RANDOM) },
                        label = { Text(stringResource(R.string.ai_exercise_vocabulary_order_random)) },
                    )
                }
                item {
                    FilterChip(
                        selected = state.vocabularySelectionMode == VocabSelectionMode.TEMPORAL,
                        onClick = { viewModel.setVocabularySelectionMode(VocabSelectionMode.TEMPORAL) },
                        label = { Text(stringResource(R.string.ai_exercise_vocabulary_order_temporal)) },
                    )
                }
                item {
                    FilterChip(
                        selected = state.vocabularySelectionMode == VocabSelectionMode.RECENTLY_REVIEWED,
                        onClick = { viewModel.setVocabularySelectionMode(VocabSelectionMode.RECENTLY_REVIEWED) },
                        label = { Text(stringResource(R.string.ai_exercise_vocabulary_order_recent)) },
                    )
                }
            }

            if (state.vocabularyFields.isNotEmpty()) {
                VocabularyPreview(state.vocabularyPreview, state.isLoadingPreview)
            }

            Text(stringResource(R.string.ai_exercise_translation_language), style = MaterialTheme.typography.titleSmall)
            var translationLanguageField by remember { mutableStateOf(TextFieldValue(state.translationLanguage)) }
            KeyboardAwareTextField(
                value = translationLanguageField,
                onValueChange = {
                    translationLanguageField = it
                    viewModel.updateTranslationLanguage(it.text)
                },
                placeholder = { Text(stringResource(R.string.ai_exercise_translation_language_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text(stringResource(R.string.ai_exercise_practice_language), style = MaterialTheme.typography.titleSmall)
            var practiceLanguageField by remember { mutableStateOf(TextFieldValue(state.practiceLanguage)) }
            KeyboardAwareTextField(
                value = practiceLanguageField,
                onValueChange = {
                    practiceLanguageField = it
                    viewModel.updatePracticeLanguage(it.text)
                },
                placeholder = { Text(stringResource(R.string.ai_exercise_practice_language_hint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = state.aiStartsFirst, onCheckedChange = viewModel::setAiStartsFirst)
                Text(stringResource(R.string.ai_exercise_ai_starts_first))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = state.cardUnrelated, onCheckedChange = viewModel::setCardUnrelated)
                Text(stringResource(R.string.ai_exercise_chat_only_mode))
            }

            if (!state.cardUnrelated) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = state.setAsDefault, onCheckedChange = viewModel::setAsDefault)
                    Text(stringResource(R.string.ai_exercise_set_default, state.notetypeName))
                }
            }

            Button(
                onClick = { viewModel.save(onSaved) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.ai_exercise_save))
            }
        }
    }
}

/**
 * Live preview of exactly what `Collection.aiVocabularyCandidates` would hand the LLM right
 * now -- same function, same ordering, same data, just rendered instead of formatted into a
 * prompt. Word/expression on the left, its current scheduling due date on the right.
 */
@Composable
private fun VocabularyPreview(
    candidates: List<VocabCandidate>,
    isLoading: Boolean,
) {
    Text(
        stringResource(R.string.ai_exercise_vocabulary_preview, candidates.size),
        style = MaterialTheme.typography.titleSmall,
    )
    when {
        isLoading -> CircularProgressIndicator(modifier = Modifier.padding(8.dp))
        candidates.isEmpty() ->
            Text(
                stringResource(R.string.ai_exercise_vocabulary_preview_empty),
                style = MaterialTheme.typography.bodySmall,
            )
        else ->
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 300.dp)) {
                items(candidates) { candidate ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(candidate.text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                        Text(candidate.relevantDate.toString(), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
    }
}

@Composable
private fun NotetypeDropdown(
    selectedName: String,
    options: List<Pair<Long, String>>,
    onSelect: (Long) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = selectedName,
            onValueChange = {},
            readOnly = true,
            modifier =
                Modifier
                    .fillMaxWidth()
                    .clickable { expanded = true },
            enabled = false,
        )
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { (id, name) ->
                DropdownMenuItem(
                    text = { Text(name) },
                    onClick = {
                        onSelect(id)
                        expanded = false
                    },
                )
            }
        }
    }
}
