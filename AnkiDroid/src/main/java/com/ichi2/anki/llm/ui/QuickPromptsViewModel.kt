// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.llm.aiNotetypesInUse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class QuickPromptNotetypeItem(
    val notetypeId: Long,
    val notetypeName: String,
)

data class QuickPromptsUiState(
    val notetypes: List<QuickPromptNotetypeItem> = emptyList(),
    val isLoading: Boolean = true,
)

class QuickPromptsViewModel : ViewModel() {
    private val _uiState = MutableStateFlow(QuickPromptsUiState())
    val uiState: StateFlow<QuickPromptsUiState> = _uiState

    init {
        reload()
    }

    fun reload() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            val notetypes =
                withCol {
                    aiNotetypesInUse().map { QuickPromptNotetypeItem(it.id, it.name) }
                }
            _uiState.update { it.copy(notetypes = notetypes, isLoading = false) }
        }
    }
}
