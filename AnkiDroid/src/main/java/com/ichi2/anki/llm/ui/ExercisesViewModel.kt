// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.llm.aiNotetypes
import com.ichi2.anki.llm.data.ExerciseConfig
import com.ichi2.anki.llm.data.ExerciseId
import com.ichi2.anki.llm.data.aiExercises
import com.ichi2.anki.llm.data.aiNotetypeDefaults
import com.ichi2.anki.llm.data.deleteAiExercise
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ExerciseListItem(
    val exercise: ExerciseConfig,
    val notetypeName: String,
    val isDefaultForNotetype: Boolean,
)

data class ExercisesUiState(
    val exercises: List<ExerciseListItem> = emptyList(),
    val isLoading: Boolean = true,
)

class ExercisesViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(ExercisesUiState())
    val uiState: StateFlow<ExercisesUiState> = _uiState

    init {
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val items =
                withCol {
                    val notetypeNames = aiNotetypes().associate { it.id to it.name }
                    val defaults = aiNotetypeDefaults()
                    aiExercises()
                        .map { exercise ->
                            ExerciseListItem(
                                exercise = exercise,
                                notetypeName = notetypeNames[exercise.notetypeId] ?: exercise.notetypeId.toString(),
                                isDefaultForNotetype = defaults[exercise.notetypeId] == exercise.id,
                            )
                        }.sortedWith(
                            compareByDescending<ExerciseListItem> { it.exercise.cardUnrelated }
                                .thenBy { it.notetypeName }
                                .thenBy { it.exercise.exerciseName },
                        )
                }
            _uiState.update { it.copy(exercises = items, isLoading = false) }
        }
    }

    fun deleteExercise(id: ExerciseId) {
        viewModelScope.launch {
            withCol { deleteAiExercise(id) }
            reload()
        }
    }
}
