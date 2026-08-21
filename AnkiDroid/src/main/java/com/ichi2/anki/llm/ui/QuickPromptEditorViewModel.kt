// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.llm.aiNotetype
import com.ichi2.anki.llm.data.QuickPromptType
import com.ichi2.anki.llm.data.aiQuickPrompt
import com.ichi2.anki.llm.data.setAiQuickPromptTaskDescription
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class QuickPromptEditorUiState(
    val notetypeName: String = "",
    val hintTaskDescription: String = "",
    val moreInfoTaskDescription: String = "",
    val isLoading: Boolean = true,
)

class QuickPromptEditorViewModel(
    private val notetypeId: Long,
) : ViewModel() {
    private val _uiState = MutableStateFlow(QuickPromptEditorUiState())
    val uiState: StateFlow<QuickPromptEditorUiState> = _uiState

    init {
        load()
    }

    private fun load() {
        viewModelScope.launch {
            val (name, hint, moreInfo) =
                withCol {
                    Triple(
                        aiNotetype(notetypeId)?.name.orEmpty(),
                        aiQuickPrompt(notetypeId, QuickPromptType.HINT)?.taskDescription.orEmpty(),
                        aiQuickPrompt(notetypeId, QuickPromptType.MORE_INFO)?.taskDescription.orEmpty(),
                    )
                }
            _uiState.update {
                it.copy(notetypeName = name, hintTaskDescription = hint, moreInfoTaskDescription = moreInfo, isLoading = false)
            }
        }
    }

    fun updateHintTaskDescription(text: String) = _uiState.update { it.copy(hintTaskDescription = text) }

    fun updateMoreInfoTaskDescription(text: String) = _uiState.update { it.copy(moreInfoTaskDescription = text) }

    fun save(onSaved: () -> Unit) {
        viewModelScope.launch {
            val state = _uiState.value
            withCol {
                setAiQuickPromptTaskDescription(notetypeId, QuickPromptType.HINT, state.hintTaskDescription)
                setAiQuickPromptTaskDescription(notetypeId, QuickPromptType.MORE_INFO, state.moreInfoTaskDescription)
            }
            onSaved()
        }
    }
}
