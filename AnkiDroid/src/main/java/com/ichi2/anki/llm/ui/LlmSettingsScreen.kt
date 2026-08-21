// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.ichi2.anki.R
import com.ichi2.anki.llm.provider.LlmConnectionProfile

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LlmSettingsScreen(
    viewModel: LlmSettingsViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.ai_settings_title)) }) },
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
            Text(stringResource(R.string.ai_settings_profiles_title), style = MaterialTheme.typography.titleMedium)

            if (state.profiles.isEmpty() && state.editingProfile == null) {
                Text(stringResource(R.string.ai_settings_profiles_empty), style = MaterialTheme.typography.bodyMedium)
            }

            state.profiles.forEach { profile ->
                ProfileRow(
                    profile = profile,
                    selected = profile.id == state.selectedProfileId,
                    onSelect = { viewModel.selectProfile(profile.id) },
                    onEdit = { viewModel.startEditProfile(profile.id) },
                    onDelete = { viewModel.deleteProfile(profile.id) },
                )
            }

            val draft = state.editingProfile
            if (draft != null) {
                ProfileEditor(
                    draft = draft,
                    onEndpointChange = viewModel::updateDraftEndpoint,
                    onTokenChange = viewModel::updateDraftToken,
                    onModelNameChange = viewModel::updateDraftModelName,
                    onInputCostChange = viewModel::updateDraftInputCost,
                    onOutputCostChange = viewModel::updateDraftOutputCost,
                    onSave = viewModel::saveDraftProfile,
                    onCancel = viewModel::cancelEditProfile,
                )
            } else {
                TextButton(onClick = viewModel::startAddProfile) {
                    Text(stringResource(R.string.ai_settings_profile_add))
                }
            }

            HorizontalDivider()

            if (state.isTesting) {
                CircularProgressIndicator()
            } else {
                TextButton(onClick = viewModel::testConnection, enabled = state.selectedProfileId != null) {
                    Text(stringResource(R.string.ai_settings_test_connection))
                }
            }

            state.testResult?.let { result ->
                val message =
                    when (result) {
                        is ConnectionTestResult.Success -> stringResource(R.string.ai_settings_connection_ok)
                        is ConnectionTestResult.Failure -> stringResource(R.string.ai_settings_connection_failed, result.message)
                    }
                val color =
                    if (result is ConnectionTestResult.Success) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.error
                    }
                Text(message, color = color, style = MaterialTheme.typography.bodyMedium)
            }

            Button(
                onClick = { viewModel.save(onBack) },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.ai_settings_save))
            }

            HorizontalDivider()
            Text(stringResource(R.string.ai_settings_usage_title), style = MaterialTheme.typography.titleMedium)
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    UsageRow(stringResource(R.string.ai_settings_usage_prompt_tokens), state.usageStats.totalPromptTokens.toString())
                    UsageRow(
                        stringResource(R.string.ai_settings_usage_completion_tokens),
                        state.usageStats.totalCompletionTokens.toString(),
                    )
                    UsageRow(
                        stringResource(R.string.ai_settings_usage_total_tokens),
                        (state.usageStats.totalPromptTokens + state.usageStats.totalCompletionTokens).toString(),
                    )
                    UsageRow(
                        stringResource(R.string.ai_settings_usage_total_cost),
                        "$" + "%.4f".format(state.usageStats.totalCost),
                    )
                }
            }
        }
    }
}

@Composable
private fun ProfileRow(
    profile: LlmConnectionProfile,
    selected: Boolean,
    onSelect: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    Card(
        modifier =
            Modifier
                .fillMaxWidth()
                .clickable(onClick = onSelect),
        colors =
            CardDefaults.cardColors(
                containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surface,
            ),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = onSelect)
            Column(modifier = Modifier.weight(1f).padding(vertical = 8.dp)) {
                Text(profile.apiEndpoint, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                if (profile.modelName.isNotBlank()) {
                    Text(profile.modelName, style = MaterialTheme.typography.bodySmall)
                }
                Text(
                    "$" + "%.2f".format(profile.pricing.inputPerMillion) + " / $" + "%.2f".format(profile.pricing.outputPerMillion) +
                        " per 1M tokens",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (profile.apiToken.isBlank()) {
                Icon(
                    painterResource(R.drawable.ic_warning),
                    contentDescription = stringResource(R.string.ai_settings_profile_needs_token),
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(end = 4.dp),
                )
            }
            IconButton(onClick = onEdit) {
                Icon(painterResource(R.drawable.ic_edit_note), contentDescription = stringResource(R.string.ai_settings_profile_edit))
            }
            IconButton(onClick = onDelete) {
                Icon(painterResource(R.drawable.ic_delete), contentDescription = stringResource(R.string.ai_settings_profile_delete))
            }
        }
    }
}

@Composable
private fun ProfileEditor(
    draft: ProfileDraft,
    onEndpointChange: (String) -> Unit,
    onTokenChange: (String) -> Unit,
    onModelNameChange: (String) -> Unit,
    onInputCostChange: (String) -> Unit,
    onOutputCostChange: (String) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            // Keyed on draft.id so switching which profile is being edited (or from "new" to an
            // existing one) resets these to the newly-selected profile's values, while staying
            // stable -- not resetting the cursor -- across recompositions of the same profile.
            var endpointField by remember(draft.id) { mutableStateOf(TextFieldValue(draft.apiEndpoint)) }
            KeyboardAwareTextField(
                value = endpointField,
                onValueChange = {
                    endpointField = it
                    onEndpointChange(it.text)
                },
                label = { Text(stringResource(R.string.ai_settings_endpoint)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            var tokenField by remember(draft.id) { mutableStateOf(TextFieldValue(draft.apiToken)) }
            KeyboardAwareTextField(
                value = tokenField,
                onValueChange = {
                    tokenField = it
                    onTokenChange(it.text)
                },
                label = { Text(stringResource(R.string.ai_settings_token)) },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
            var modelNameField by remember(draft.id) { mutableStateOf(TextFieldValue(draft.modelName)) }
            KeyboardAwareTextField(
                value = modelNameField,
                onValueChange = {
                    modelNameField = it
                    onModelNameChange(it.text)
                },
                label = { Text(stringResource(R.string.ai_settings_model)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                var inputCostField by remember(draft.id) { mutableStateOf(TextFieldValue(draft.inputCostPerMillion)) }
                KeyboardAwareTextField(
                    value = inputCostField,
                    onValueChange = {
                        inputCostField = it
                        onInputCostChange(it.text)
                    },
                    label = { Text(stringResource(R.string.ai_settings_input_cost)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
                var outputCostField by remember(draft.id) { mutableStateOf(TextFieldValue(draft.outputCostPerMillion)) }
                KeyboardAwareTextField(
                    value = outputCostField,
                    onValueChange = {
                        outputCostField = it
                        onOutputCostChange(it.text)
                    },
                    label = { Text(stringResource(R.string.ai_settings_output_cost)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.weight(1f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = onCancel) {
                    Text(stringResource(R.string.ai_settings_profile_cancel))
                }
                Button(onClick = onSave) {
                    Text(stringResource(R.string.ai_settings_profile_save))
                }
            }
        }
    }
}

@Composable
private fun UsageRow(
    label: String,
    value: String,
) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}
