// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.llm.data.AiSecrets
import com.ichi2.anki.llm.data.ConnectionProfileConfig
import com.ichi2.anki.llm.data.aiConnectionProfiles
import com.ichi2.anki.llm.data.aiReviewHistory
import com.ichi2.anki.llm.data.aiSelectedConnectionProfileId
import com.ichi2.anki.llm.data.saveAiConnectionProfiles
import com.ichi2.anki.llm.data.setAiSelectedConnectionProfileId
import com.ichi2.anki.llm.provider.LlmConfig
import com.ichi2.anki.llm.provider.LlmConnectionProfile
import com.ichi2.anki.llm.provider.LlmProviderFactory
import com.ichi2.anki.llm.provider.Pricing
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient

private const val DEFAULT_ENDPOINT = "https://api.openai.com/v1/chat/completions"
private const val DEFAULT_PROVIDER_ID = "openai_compatible"

sealed interface ConnectionTestResult {
    data object Success : ConnectionTestResult

    data class Failure(
        val message: String,
    ) : ConnectionTestResult
}

data class UsageStats(
    val totalPromptTokens: Int = 0,
    val totalCompletionTokens: Int = 0,
    val totalCost: Double = 0.0,
)

/** In-progress add/edit form for one [LlmConnectionProfile]. [id] is null while creating a new profile. */
data class ProfileDraft(
    val id: Long?,
    val apiEndpoint: String = "",
    val apiToken: String = "",
    val modelName: String = "",
    val inputCostPerMillion: String = "0.0",
    val outputCostPerMillion: String = "0.0",
)

data class LlmSettingsUiState(
    val isLoading: Boolean = true,
    val profiles: List<LlmConnectionProfile> = emptyList(),
    val selectedProfileId: Long? = null,
    val editingProfile: ProfileDraft? = null,
    val isTesting: Boolean = false,
    val testResult: ConnectionTestResult? = null,
    val usageStats: UsageStats = UsageStats(),
)

class LlmSettingsViewModel(
    application: Application,
) : AndroidViewModel(application) {
    private val secrets = AiSecrets(application)
    private val providerFactory = LlmProviderFactory(OkHttpClient())

    private val _uiState = MutableStateFlow(LlmSettingsUiState())
    val uiState: StateFlow<LlmSettingsUiState> = _uiState

    init {
        viewModelScope.launch {
            val (profileConfigs, selectedProfileId) =
                withCol { aiConnectionProfiles() to aiSelectedConnectionProfileId() }
            _uiState.update {
                it.copy(
                    isLoading = false,
                    profiles = profileConfigs.map { config -> config.toRuntimeProfile(secrets) },
                    selectedProfileId = selectedProfileId,
                )
            }
            loadUsageStats()
        }
    }

    private fun loadUsageStats() {
        viewModelScope.launch {
            val history = withCol { aiReviewHistory() }
            val prompt = history.sumOf { it.promptTokens }
            val completion = history.sumOf { it.completionTokens }
            // Each entry carries the pricing that was actually in effect for that call -- never
            // re-price historical tokens against whatever profile happens to be selected now.
            val cost =
                history.sumOf { entry ->
                    (entry.promptTokens * entry.pricing.inputPerMillion / 1_000_000.0) +
                        (entry.completionTokens * entry.pricing.outputPerMillion / 1_000_000.0)
                }
            _uiState.update { it.copy(usageStats = UsageStats(prompt, completion, cost)) }
        }
    }

    private fun selectedProfile(): LlmConnectionProfile? =
        _uiState.value.let { state -> state.profiles.find { it.id == state.selectedProfileId } }

    fun selectProfile(id: Long) {
        _uiState.update { it.copy(selectedProfileId = id) }
        loadUsageStats()
    }

    fun deleteProfile(id: Long) {
        _uiState.update {
            it.copy(
                profiles = it.profiles.filterNot { profile -> profile.id == id },
                selectedProfileId = it.selectedProfileId.takeUnless { selected -> selected == id },
            )
        }
        loadUsageStats()
    }

    fun startAddProfile() {
        // Pre-fill with a sensible default endpoint only for the very first profile, same as the
        // old single-config screen used to default to before anything was ever saved.
        val defaultEndpoint = if (_uiState.value.profiles.isEmpty()) DEFAULT_ENDPOINT else ""
        _uiState.update { it.copy(editingProfile = ProfileDraft(id = null, apiEndpoint = defaultEndpoint)) }
    }

    fun startEditProfile(id: Long) {
        val profile = _uiState.value.profiles.find { it.id == id } ?: return
        _uiState.update {
            it.copy(
                editingProfile =
                    ProfileDraft(
                        id = profile.id,
                        apiEndpoint = profile.apiEndpoint,
                        apiToken = profile.apiToken,
                        modelName = profile.modelName,
                        inputCostPerMillion = profile.pricing.inputPerMillion.toString(),
                        outputCostPerMillion = profile.pricing.outputPerMillion.toString(),
                    ),
            )
        }
    }

    fun cancelEditProfile() = _uiState.update { it.copy(editingProfile = null) }

    fun updateDraftEndpoint(endpoint: String) = updateDraft { it.copy(apiEndpoint = endpoint) }

    fun updateDraftToken(token: String) = updateDraft { it.copy(apiToken = token) }

    fun updateDraftModelName(name: String) = updateDraft { it.copy(modelName = name) }

    fun updateDraftInputCost(cost: String) = updateDraft { it.copy(inputCostPerMillion = cost) }

    fun updateDraftOutputCost(cost: String) = updateDraft { it.copy(outputCostPerMillion = cost) }

    private fun updateDraft(transform: (ProfileDraft) -> ProfileDraft) =
        _uiState.update { state -> state.editingProfile?.let { state.copy(editingProfile = transform(it)) } ?: state }

    /** Commits the in-progress [ProfileDraft] into the (not-yet-persisted) profile list -- [save] writes it to disk. */
    fun saveDraftProfile() {
        val draft = _uiState.value.editingProfile ?: return
        val profile =
            LlmConnectionProfile(
                // Computed from in-memory state, not secrets.nextProfileId() -- that reads what's
                // on disk, which is stale until Save is pressed, so adding two new profiles in the
                // same editing session without saving in between would hand out the same id twice.
                id = draft.id ?: ((_uiState.value.profiles.maxOfOrNull { it.id } ?: 0L) + 1),
                apiEndpoint = draft.apiEndpoint,
                apiToken = draft.apiToken,
                modelName = draft.modelName,
                pricing =
                    Pricing(
                        inputPerMillion = draft.inputCostPerMillion.toDoubleOrNull() ?: 0.0,
                        outputPerMillion = draft.outputCostPerMillion.toDoubleOrNull() ?: 0.0,
                    ),
            )
        _uiState.update { state ->
            val updatedProfiles = state.profiles.filterNot { it.id == profile.id } + profile
            val selectedProfileId = state.selectedProfileId ?: profile.id // first saved profile becomes selected by default
            state.copy(profiles = updatedProfiles, selectedProfileId = selectedProfileId, editingProfile = null)
        }
        loadUsageStats()
    }

    fun testConnection() {
        val profile = selectedProfile() ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isTesting = true, testResult = null) }
            val result =
                withContext(Dispatchers.IO) {
                    try {
                        val provider = providerFactory.create(currentConfig(profile))
                        provider.complete("You are a test bot. Reply only with 'OK'.", emptyList(), "ping")
                        ConnectionTestResult.Success
                    } catch (e: Exception) {
                        ConnectionTestResult.Failure(e.message ?: e.toString())
                    }
                }
            _uiState.update { it.copy(isTesting = false, testResult = result) }
        }
    }

    fun save(onSaved: () -> Unit) {
        val state = _uiState.value
        viewModelScope.launch {
            // Diffed against what's still on disk (not this ViewModel's own prior snapshot) so a
            // profile removed on another device and never seen here still gets its local token
            // cleaned up once this device's own edits are saved over it.
            val previousIds = withCol { aiConnectionProfiles() }.map { it.id }.toSet()
            val currentIds = state.profiles.map { it.id }.toSet()
            withCol {
                saveAiConnectionProfiles(state.profiles.map { it.toSyncedConfig() })
                setAiSelectedConnectionProfileId(state.selectedProfileId)
            }
            state.profiles.forEach { secrets.setToken(it.id, it.apiToken) }
            (previousIds - currentIds).forEach { secrets.removeToken(it) }
            loadUsageStats()
            onSaved()
        }
    }

    private fun currentConfig(profile: LlmConnectionProfile) =
        LlmConfig(
            providerId = DEFAULT_PROVIDER_ID,
            apiEndpoint = profile.apiEndpoint.ifBlank { DEFAULT_ENDPOINT },
            apiToken = profile.apiToken,
            modelName = profile.modelName,
            pricing = profile.pricing,
        )
}

private fun ConnectionProfileConfig.toRuntimeProfile(secrets: AiSecrets) =
    LlmConnectionProfile(
        id = id,
        apiEndpoint = apiEndpoint,
        apiToken = secrets.getToken(id),
        modelName = modelName,
        pricing = pricing,
    )

private fun LlmConnectionProfile.toSyncedConfig() =
    ConnectionProfileConfig(
        id = id,
        apiEndpoint = apiEndpoint,
        modelName = modelName,
        pricing = pricing,
    )
