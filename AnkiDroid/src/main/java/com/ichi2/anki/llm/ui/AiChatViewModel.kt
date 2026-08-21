// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ichi2.anki.CollectionManager.withCol
import com.ichi2.anki.llm.AiUsageTracker
import com.ichi2.anki.llm.aiNoteFields
import com.ichi2.anki.llm.buildAiSystemPrompt
import com.ichi2.anki.llm.data.AiSecrets
import com.ichi2.anki.llm.data.ExerciseId
import com.ichi2.anki.llm.data.TRANSLATION_PSEUDO_EXERCISE_ID
import com.ichi2.anki.llm.data.activeLlmConfig
import com.ichi2.anki.llm.data.aiExercise
import com.ichi2.anki.llm.data.recordAiReview
import com.ichi2.anki.llm.provider.LlmMessage
import com.ichi2.anki.llm.provider.LlmProvider
import com.ichi2.anki.llm.provider.LlmProviderFactory
import com.ichi2.anki.llm.provider.Pricing
import com.ichi2.anki.llm.provider.TokenUsage
import com.ichi2.anki.llm.translation.TranslationOutcome
import com.ichi2.anki.llm.translation.UserCorrection
import com.ichi2.anki.llm.translation.requestExerciseTurn
import com.ichi2.anki.llm.translation.requestWordTranslation
import com.ichi2.anki.llm.translation.tokenizeForTranslation
import com.ichi2.anki.llm.translation.validateCorrections
import com.ichi2.anki.llm.ui.translation.WordTranslationUi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/**
 * Used only for the synthetic "Start the exercise." opening turn -- pushed above what a provider's
 * own default likely is so that reopening the same exercise (same system prompt, same opening
 * line, every time) doesn't keep landing on the same story. Left as the provider default for
 * every other call in this file: grading a user's answer should stay close to what it's told, not
 * drift the same way starting fresh is allowed to.
 */
private const val EXERCISE_OPENING_TEMPERATURE = 1.1

data class ChatMessageUi(
    val text: String,
    val sender: Sender,
    val translation: WordTranslationUi = WordTranslationUi.Idle,
    // Only ever set on a USER message, once the following assistant turn grades it -- see
    // AiChatViewModel.applyCorrectionsToLastUserMessage.
    val corrections: List<UserCorrection> = emptyList(),
) {
    enum class Sender { USER, LLM, SYSTEM }
}

data class AiChatUiState(
    val messages: List<ChatMessageUi> = emptyList(),
    val waitingForLlm: Boolean = true,
    val cardUnrelated: Boolean = false,
    val isLoading: Boolean = true,
    val finished: Boolean = false,
    val notConfigured: Boolean = false,
    val error: String? = null,
    // True when this exercise has a translation language configured -- see ExerciseConfig.translationLanguage.
    val translationEnabled: Boolean = false,
)

/** [noteId] is null for a chat-only (card-unrelated) exercise. */
class AiChatViewModel(
    private val exerciseId: ExerciseId,
    private val noteId: Long?,
    application: Application,
) : AndroidViewModel(application) {
    private val secrets = AiSecrets(application)
    private val providerFactory = LlmProviderFactory(OkHttpClient())

    private val _uiState = MutableStateFlow(AiChatUiState())
    val uiState: StateFlow<AiChatUiState> = _uiState

    private val conversationHistory = mutableListOf<LlmMessage>()
    private var systemPrompt = ""
    private var provider: LlmProvider? = null
    private var usageTracker: AiUsageTracker? = null
    private var translationLanguage = ""
    private var translationPricing = Pricing()

    init {
        start()
    }

    private fun start() {
        viewModelScope.launch {
            _uiState.update { AiChatUiState(isLoading = true) }
            val llmConfig = withCol { activeLlmConfig(secrets) }
            if (llmConfig == null) {
                _uiState.update { it.copy(isLoading = false, notConfigured = true) }
                return@launch
            }
            runCatching {
                withCol {
                    val exercise = requireNotNull(aiExercise(exerciseId)) { "exercise not found" }
                    val fields = noteId?.let { aiNoteFields(it) }
                    val prompt = buildAiSystemPrompt(exercise, fields, excludeNoteId = noteId)
                    exercise to prompt
                }
            }.onSuccess { (exercise, prompt) ->
                systemPrompt = prompt
                provider = providerFactory.create(llmConfig)
                usageTracker = AiUsageTracker(exerciseId, noteId, llmConfig.pricing)
                translationLanguage = exercise.translationLanguage
                translationPricing = llmConfig.pricing
                _uiState.update {
                    it.copy(
                        cardUnrelated = exercise.cardUnrelated,
                        isLoading = false,
                        translationEnabled = translationLanguage.isNotBlank(),
                        // The "…" placeholder means "waiting on an LLM reply" -- only true here
                        // when the AI is about to speak first. When the user starts instead, the
                        // chat just opens empty and ready for their first message.
                        messages = if (exercise.aiStartsFirst) listOf(ChatMessageUi("…", ChatMessageUi.Sender.SYSTEM)) else emptyList(),
                        waitingForLlm = exercise.aiStartsFirst,
                    )
                }
                if (exercise.aiStartsFirst) sendOpening()
            }.onFailure { e -> showError(e.message ?: e.toString()) }
        }
    }

    private fun sendOpening() {
        val activeProvider = provider ?: return
        viewModelScope.launch {
            // Some providers 400 on an empty user turn, so kick things off with a synthetic one.
            // There's no real user text here, so nothing to grade -- corrections is discarded.
            val opening = "Start the exercise."
            // Raised above the provider default so repeat runs of the same exercise (identical
            // system prompt + identical opening line) don't all converge on the same story --
            // see EXERCISE_OPENING_TEMPERATURE's doc.
            runCatching {
                requestExerciseTurn(
                    activeProvider,
                    systemPrompt,
                    conversationHistory,
                    newUserMessage = opening,
                    temperature = EXERCISE_OPENING_TEMPERATURE,
                )
            }.onSuccess { outcome ->
                conversationHistory.add(LlmMessage("user", opening))
                conversationHistory.add(LlmMessage("assistant", outcome.rawText))
                trackTokensAndPersist(outcome.usage)
                val displayReply = outcome.reply?.reply ?: outcome.rawText
                replaceLastMessage(ChatMessageUi(displayReply, ChatMessageUi.Sender.LLM))
                _uiState.update { it.copy(waitingForLlm = false) }
            }.onFailure { e -> showError(e.message ?: e.toString()) }
        }
    }

    fun onUserSend(text: String) {
        val trimmed = text.trim()
        val activeProvider = provider
        if (trimmed.isEmpty() || _uiState.value.waitingForLlm || activeProvider == null) return

        _uiState.update {
            it.copy(
                messages =
                    it.messages + ChatMessageUi(trimmed, ChatMessageUi.Sender.USER) +
                        ChatMessageUi("…", ChatMessageUi.Sender.SYSTEM),
                waitingForLlm = true,
            )
        }

        val words = tokenizeForTranslation(trimmed)
        val numberedMessage = buildNumberedUserMessage(trimmed, words)

        viewModelScope.launch {
            runCatching { requestExerciseTurn(activeProvider, systemPrompt, conversationHistory, newUserMessage = numberedMessage) }
                .onSuccess { outcome ->
                    // History keeps the clean text the user actually typed, not the numbered
                    // annotation -- that annotation is only for grading this one turn.
                    conversationHistory.add(LlmMessage("user", trimmed))
                    conversationHistory.add(LlmMessage("assistant", outcome.rawText))
                    trackTokensAndPersist(outcome.usage)
                    val displayReply = outcome.reply?.reply ?: outcome.rawText
                    applyCorrectionsToLastUserMessage(outcome.reply?.corrections.orEmpty(), words.size)
                    replaceLastMessage(ChatMessageUi(displayReply, ChatMessageUi.Sender.LLM))
                    _uiState.update { it.copy(waitingForLlm = false) }
                    if (displayReply.contains("END_EXERCISE") && displayReply.length < 20) {
                        finish(cardStatus = "ok")
                    }
                }.onFailure { e -> showError(e.message ?: e.toString()) }
        }
    }

    /** Appends a numbered word breakdown the model must use verbatim when grading this turn -- see PromptTemplates' reply format block. */
    private fun buildNumberedUserMessage(
        text: String,
        words: List<String>,
    ): String {
        if (words.isEmpty()) return text
        val numbered = words.mapIndexed { id, word -> "$id: $word" }.joinToString(" ")
        return "$text\n\n[Your message, numbered for grading: $numbered]"
    }

    /**
     * Attaches [corrections] to the most recent USER message, dropping them entirely if they fail
     * [validateCorrections] against [userMessageWordCount] -- a malformed grading result is
     * silently ignored rather than shown, since the exercise reply itself already came through.
     */
    private fun applyCorrectionsToLastUserMessage(
        corrections: List<UserCorrection>,
        userMessageWordCount: Int,
    ) {
        if (corrections.isEmpty() || validateCorrections(corrections, userMessageWordCount) != null) return
        _uiState.update { state ->
            val lastUserIndex = state.messages.indexOfLast { it.sender == ChatMessageUi.Sender.USER }
            if (lastUserIndex == -1) return@update state
            state.copy(
                messages =
                    state.messages.mapIndexed { i, message ->
                        if (i == lastUserIndex) message.copy(corrections = corrections) else message
                    },
            )
        }
    }

    private fun finish(cardStatus: String) {
        val tracker = usageTracker ?: return
        viewModelScope.launch {
            withCol { recordAiReview(tracker.withStatus(cardStatus)) }
            _uiState.update { it.copy(finished = true) }
        }
    }

    /**
     * Fetches a word-by-word translation for the LLM message at [messageIndex] -- a separate,
     * one-shot LLM exchange (see [requestWordTranslation]), independent of [conversationHistory]
     * so it can't derail the exercise. Result lives only on that message's
     * [ChatMessageUi.translation] in memory; leaving the chat and coming back re-fetches.
     */
    fun requestTranslation(messageIndex: Int) {
        val activeProvider = provider ?: return
        val message = _uiState.value.messages.getOrNull(messageIndex) ?: return
        if (message.sender != ChatMessageUi.Sender.LLM) return
        if (message.translation is WordTranslationUi.Loading || message.translation is WordTranslationUi.Loaded) return
        if (translationLanguage.isBlank()) return

        updateMessageTranslation(messageIndex, WordTranslationUi.Loading)
        viewModelScope.launch {
            when (val outcome = requestWordTranslation(activeProvider, message.text, translationLanguage)) {
                is TranslationOutcome.Success -> {
                    updateMessageTranslation(messageIndex, WordTranslationUi.Loaded(outcome.translation))
                    val tracker = AiUsageTracker(TRANSLATION_PSEUDO_EXERCISE_ID, noteId, translationPricing)
                    val usage = TokenUsage(outcome.promptTokens, outcome.completionTokens)
                    withCol { recordAiReview(tracker.record(usage, cardStatus = "ok")) }
                }
                TranslationOutcome.Failure -> updateMessageTranslation(messageIndex, WordTranslationUi.Error)
            }
        }
    }

    private fun updateMessageTranslation(
        messageIndex: Int,
        translation: WordTranslationUi,
    ) {
        _uiState.update { state ->
            state.copy(
                messages =
                    state.messages.mapIndexed { i, message ->
                        if (i == messageIndex) message.copy(translation = translation) else message
                    },
            )
        }
    }

    /**
     * Updates the running token totals and immediately persists them, upserted as a "pending"
     * entry -- called after *every* successful LLM reply, not just when the session finishes, so
     * usage/cost is never lost if the user just backs out of the chat mid-session. The API call
     * (and whatever it's billed) already happened regardless of how the session ends.
     */
    private suspend fun trackTokensAndPersist(usage: TokenUsage) {
        val tracker = usageTracker ?: return
        withCol { recordAiReview(tracker.record(usage)) }
    }

    private fun replaceLastMessage(new: ChatMessageUi) {
        _uiState.update { it.copy(messages = it.messages.dropLast(1) + new) }
    }

    private fun showError(message: String) {
        replaceLastMessage(ChatMessageUi("Error: $message", ChatMessageUi.Sender.SYSTEM))
        _uiState.update { it.copy(waitingForLlm = false, error = message) }
    }
}
