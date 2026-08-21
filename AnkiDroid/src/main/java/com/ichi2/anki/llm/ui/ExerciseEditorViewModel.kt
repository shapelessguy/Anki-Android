// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.llm.DEFAULT_VOCAB_WORD_BUDGET
import com.ichi2.anki.llm.VocabCandidate
import com.ichi2.anki.llm.aiNotetype
import com.ichi2.anki.llm.aiNotetypesInUse
import com.ichi2.anki.llm.aiVocabularyCandidates
import com.ichi2.anki.llm.data.ExerciseConfig
import com.ichi2.anki.llm.data.ExerciseId
import com.ichi2.anki.llm.data.VocabSelectionMode
import com.ichi2.anki.llm.data.aiExercise
import com.ichi2.anki.llm.data.aiNotetypeDefaults
import com.ichi2.anki.llm.data.deleteAiExercise
import com.ichi2.anki.llm.data.nextAiExerciseId
import com.ichi2.anki.llm.data.saveAiExercise
import com.ichi2.anki.llm.data.setDefaultAiExercise
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExerciseEditorUiState(
    val notetypeId: Long = 0L,
    val notetypeName: String = "",
    val availableNotetypes: List<Pair<Long, String>> = emptyList(),
    val availableFields: List<String> = emptyList(),
    val exerciseName: String = "",
    val systemPrompt: String = "",
    val vocabularyFields: List<String> = emptyList(),
    val vocabularySelectionMode: VocabSelectionMode = VocabSelectionMode.RANDOM,
    val vocabularyWordBudget: Int = DEFAULT_VOCAB_WORD_BUDGET,
    val translationLanguage: String = "",
    val practiceLanguage: String = "",
    val aiStartsFirst: Boolean = true,
    val cardUnrelated: Boolean = false,
    val setAsDefault: Boolean = false,
    val isNew: Boolean = true,
    val isLoading: Boolean = true,
    val vocabularyPreview: List<VocabCandidate> = emptyList(),
    val isLoadingPreview: Boolean = false,
)

/** [existingExerciseId] is null when creating a new exercise. */
class ExerciseEditorViewModel(
    private val existingExerciseId: ExerciseId?,
    preselectedNotetypeId: Long?,
) : ViewModel() {
    private val _uiState = MutableStateFlow(ExerciseEditorUiState(notetypeId = preselectedNotetypeId ?: 0L))
    val uiState: StateFlow<ExerciseEditorUiState> = _uiState

    private var resolvedId: ExerciseId? = existingExerciseId

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            val (notetypes, existing, notetypeId, notetypeName, fields, isDefault) =
                withCol {
                    val notetypes = aiNotetypesInUse().map { it.id to it.name }
                    val existing = existingExerciseId?.let { aiExercise(it) }
                    val notetypeId =
                        existing?.notetypeId
                            ?: _uiState.value.notetypeId.takeIf { it != 0L }
                            ?: notetypes.firstOrNull()?.first
                            ?: 0L
                    // Falls back to a direct lookup for an existing exercise whose note type no
                    // longer has any notes (so it dropped out of aiNotetypesInUse()'s list).
                    val notetypeName = notetypes.find { it.first == notetypeId }?.second ?: aiNotetype(notetypeId)?.name.orEmpty()
                    val fields = aiNotetype(notetypeId)?.fieldsNames ?: emptyList()
                    val isDefault = existing != null && aiNotetypeDefaults()[notetypeId] == existing.id
                    LoadResult(notetypes, existing, notetypeId, notetypeName, fields, isDefault)
                }
            _uiState.update {
                it.copy(
                    notetypeId = notetypeId,
                    notetypeName = notetypeName,
                    availableNotetypes = notetypes,
                    availableFields = fields,
                    exerciseName = existing?.exerciseName ?: it.exerciseName,
                    systemPrompt = existing?.systemPrompt ?: it.systemPrompt,
                    vocabularyFields = existing?.vocabularyFields ?: emptyList(),
                    vocabularySelectionMode = existing?.vocabularySelectionMode ?: VocabSelectionMode.RANDOM,
                    vocabularyWordBudget = existing?.vocabularyWordBudget ?: DEFAULT_VOCAB_WORD_BUDGET,
                    translationLanguage = existing?.translationLanguage ?: it.translationLanguage,
                    practiceLanguage = existing?.practiceLanguage ?: it.practiceLanguage,
                    aiStartsFirst = existing?.aiStartsFirst ?: true,
                    cardUnrelated = existing?.cardUnrelated ?: false,
                    setAsDefault = isDefault,
                    isNew = existing == null,
                    isLoading = false,
                )
            }
            loadVocabularyPreview()
        }
    }

    fun selectNotetype(notetypeId: Long) {
        viewModelScope.launch {
            val fields = withCol { aiNotetype(notetypeId)?.fieldsNames ?: emptyList() }
            _uiState.update {
                it.copy(
                    notetypeId = notetypeId,
                    notetypeName =
                        it.availableNotetypes
                            .find { pair -> pair.first == notetypeId }
                            ?.second
                            .orEmpty(),
                    availableFields = fields,
                    vocabularyFields = emptyList(),
                )
            }
            loadVocabularyPreview()
        }
    }

    fun updateExerciseName(name: String) = _uiState.update { it.copy(exerciseName = name) }

    fun updateSystemPrompt(prompt: String) = _uiState.update { it.copy(systemPrompt = prompt) }

    fun toggleVocabularyField(field: String) {
        _uiState.update {
            val updated = if (field in it.vocabularyFields) it.vocabularyFields - field else it.vocabularyFields + field
            it.copy(vocabularyFields = updated)
        }
        loadVocabularyPreview()
    }

    fun setVocabularySelectionMode(mode: VocabSelectionMode) {
        _uiState.update { it.copy(vocabularySelectionMode = mode) }
        loadVocabularyPreview()
    }

    /**
     * Refreshes [ExerciseEditorUiState.vocabularyPreview] via the exact same
     * `aiVocabularyCandidates` call the chat session uses at start-up -- what you see here is
     * what the LLM will get, live from the collection, not a stored/stale snapshot.
     */
    private fun loadVocabularyPreview() {
        viewModelScope.launch {
            val state = _uiState.value
            if (state.vocabularyFields.isEmpty()) {
                _uiState.update { it.copy(vocabularyPreview = emptyList(), isLoadingPreview = false) }
                return@launch
            }
            _uiState.update { it.copy(isLoadingPreview = true) }
            val preview =
                withCol {
                    aiVocabularyCandidates(state.notetypeId, state.vocabularyFields, excludeNoteId = null, state.vocabularySelectionMode)
                }
            _uiState.update { it.copy(vocabularyPreview = preview, isLoadingPreview = false) }
        }
    }

    fun updateVocabularyWordBudget(budget: Int) = _uiState.update { it.copy(vocabularyWordBudget = budget.coerceAtLeast(0)) }

    fun updateTranslationLanguage(language: String) = _uiState.update { it.copy(translationLanguage = language) }

    fun updatePracticeLanguage(language: String) = _uiState.update { it.copy(practiceLanguage = language) }

    fun setAiStartsFirst(startsFirst: Boolean) = _uiState.update { it.copy(aiStartsFirst = startsFirst) }

    // A chat-only exercise can never be a note type's default (enforced again, at the point of
    // truth, by AiConfigStore.setDefaultAiExercise) -- clear the checkbox here too so the UI
    // doesn't show a "set as default" state that save() would silently drop.
    fun setCardUnrelated(unrelated: Boolean) =
        _uiState.update { it.copy(cardUnrelated = unrelated, setAsDefault = if (unrelated) false else it.setAsDefault) }

    fun setAsDefault(default: Boolean) = _uiState.update { it.copy(setAsDefault = default) }

    fun save(onSaved: (ExerciseId) -> Unit) {
        viewModelScope.launch {
            val id = persistCurrentState()
            val state = _uiState.value
            if (state.setAsDefault) {
                withCol { setDefaultAiExercise(state.notetypeId, id) }
            }
            onSaved(id)
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val id = existingExerciseId ?: return
        viewModelScope.launch {
            withCol { deleteAiExercise(id) }
            onDeleted()
        }
    }

    /** Persists the current editor fields (not [ExerciseEditorUiState.setAsDefault]) and returns the exercise's id. */
    private suspend fun persistCurrentState(): ExerciseId {
        val state = _uiState.value
        val id = resolvedId ?: withCol { nextAiExerciseId() }.also { resolvedId = it }
        withCol {
            saveAiExercise(
                ExerciseConfig(
                    id = id,
                    notetypeId = state.notetypeId,
                    exerciseName = state.exerciseName,
                    systemPrompt = state.systemPrompt,
                    vocabularyFields = state.vocabularyFields,
                    vocabularySelectionMode = state.vocabularySelectionMode,
                    cardUnrelated = state.cardUnrelated,
                    vocabularyWordBudget = state.vocabularyWordBudget,
                    translationLanguage = state.translationLanguage,
                    practiceLanguage = state.practiceLanguage,
                    aiStartsFirst = state.aiStartsFirst,
                ),
            )
        }
        return id
    }

    private data class LoadResult(
        val notetypes: List<Pair<Long, String>>,
        val existing: ExerciseConfig?,
        val notetypeId: Long,
        val notetypeName: String,
        val fields: List<String>,
        val isDefault: Boolean,
    )
}
