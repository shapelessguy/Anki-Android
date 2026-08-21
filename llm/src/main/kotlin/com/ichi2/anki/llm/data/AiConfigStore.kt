// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.data

import com.ichi2.anki.libanki.Collection
import com.ichi2.anki.llm.DEFAULT_VOCAB_WORD_BUDGET
import com.ichi2.anki.llm.provider.LlmConfig
import com.ichi2.anki.llm.provider.Pricing
import kotlinx.serialization.Serializable

private const val DEFAULT_PROVIDER_ID = "openai_compatible"

typealias ExerciseId = Long

/**
 * Reserved [ExerciseId] values for [recordAiReview] calls that don't come from a real
 * [ExerciseConfig] -- the Reviewer's Hint and More Info actions still need to persist usage on
 * every LLM call (same rule as exercise chats), but aren't tied to a saved exercise. Negative, so
 * they can never collide with a real exercise id (which starts at 1, see [nextAiExerciseId]).
 * [LlmSettingsViewModel][com.ichi2.anki.llm.ui.LlmSettingsViewModel]'s usage totals sum every
 * entry in [aiReviewHistory] regardless of exerciseId, so these still count towards the total.
 */
const val HINT_PSEUDO_EXERCISE_ID: ExerciseId = -1L
const val MORE_INFO_PSEUDO_EXERCISE_ID: ExerciseId = -2L

/** See [HINT_PSEUDO_EXERCISE_ID] -- used by the word-by-word translation feature's own LLM calls. */
const val TRANSLATION_PSEUDO_EXERCISE_ID: ExerciseId = -3L

/** How reference-vocabulary notes are picked at the start of a chat session -- see [ExerciseConfig]. */
@Serializable
enum class VocabSelectionMode {
    /** Shuffled on every session. */
    RANDOM,

    /** Most mature notes first (highest current scheduling `due`, i.e. best-known words first). */
    TEMPORAL,

    /** Most recently reviewed notes first (highest card modification time). */
    RECENTLY_REVIEWED,
}

/**
 * One exercise definition -- either linked to a note type (used from the Reviewer's "Ask AI"
 * action on notes of that type) or [cardUnrelated] (a free-form chat-only exercise, started
 * from the Exercises screen).
 *
 * The reference-vocabulary pool is *not* stored here -- with direct [Collection] access there's
 * no reason to bake in a snapshot at save time; it's built live from the collection at the start
 * of each chat session (see `buildAiSystemPrompt`), so it always reflects the user's current
 * review state instead of going stale.
 */
@Serializable
data class ExerciseConfig(
    val id: ExerciseId,
    val notetypeId: Long,
    val exerciseName: String,
    val systemPrompt: String,
    val vocabularyFields: List<String> = emptyList(), // note fields used to build the reference vocab list
    val vocabularySelectionMode: VocabSelectionMode = VocabSelectionMode.RANDOM,
    val cardUnrelated: Boolean,
    val vocabularyWordBudget: Int = DEFAULT_VOCAB_WORD_BUDGET,
    // Blank disables the word-by-word translation button in the chat -- see
    // com.ichi2.anki.llm.translation.requestWordTranslation.
    val translationLanguage: String = "",
    // The language the user is meant to be writing in during this exercise, used to grade their
    // messages turn by turn (see com.ichi2.anki.llm.translation.ExerciseTurnReply). Blank means
    // the model infers it from systemPrompt instead -- see PromptTemplates.resolveSystemPrompt.
    val practiceLanguage: String = "",
    // True (the default, matching the feature's original and only behaviour) sends a synthetic
    // "Start the exercise." opening turn as soon as the chat loads, same as before this field
    // existed. False skips that and leaves the chat empty, waiting for the user to type the first
    // message -- see AiChatViewModel.start().
    val aiStartsFirst: Boolean = true,
)

/**
 * Running outcome/usage of one AI chat session -- advisory only, does not affect scheduling.
 * [noteId] is null for a chat-only (card-unrelated) exercise. [cardStatus] is `"pending"` while
 * the session is still in progress; see [recordAiReview].
 *
 * [pricing] is a snapshot of whatever connection profile was actually used for this call, not a
 * reference to it -- so a later edit to that profile's price (or deleting it outright) can't
 * retroactively change what a past call is shown to have cost. Usage totals must sum each entry's
 * own [pricing], never re-price historical tokens against whatever profile happens to be selected
 * now.
 */
@Serializable
data class ReviewHistoryEntry(
    val dayCode: Int,
    val exerciseId: ExerciseId,
    val noteId: Long?,
    val cardStatus: String, // "ok" | "not_ok" | "pending"
    val promptTokens: Int,
    val completionTokens: Int,
    val pricing: Pricing = Pricing(),
)

/**
 * The app's own notion of "well known" notes, since sync-safe collection config has no access
 * to scheduling intervals -- tracked from consecutive "ok" outcomes in the AI chat instead.
 */
@Serializable
data class KnownVocabEntry(
    val notetypeId: Long,
    val noteId: Long,
    val consecutiveOkCount: Int,
    val lastReviewedDayCode: Int,
)

/**
 * A single-shot, per-card Reviewer action that sends the LLM a fixed built-in prompt template
 * (see `PromptTemplates.kt`) plus the user's own guidance for what a good reply looks like --
 * unlike [ExerciseConfig], there's no chat session and no per-exercise setup, just a note-type-
 * scoped piece of guidance text edited from the Quick Prompts screen.
 *
 * [MORE_INFO] is not wired to a Reviewer button yet -- its guidance can already be edited and is
 * stored here so the Quick Prompts screen doesn't need reshaping once that button exists.
 */
@Serializable
enum class QuickPromptType { HINT, MORE_INFO }

@Serializable
data class QuickPromptConfig(
    val notetypeId: Long,
    val type: QuickPromptType,
    val taskDescription: String,
)

/**
 * Everything about a saved LLM connection *except* the API token -- endpoint, model, and pricing
 * are not secret, so they sync across devices via [Collection.config] like the rest of the app's
 * small settings, letting a profile created on one device show up ready-to-use (minus the token)
 * on another. The token itself must never ride along in the synced payload -- it stays local,
 * keyed by [id], in [AiSecrets]. See [activeLlmConfig].
 */
@Serializable
data class ConnectionProfileConfig(
    val id: Long,
    val apiEndpoint: String,
    val modelName: String = "",
    val pricing: Pricing = Pricing(),
)

/**
 * Reads/writes AI feature state through [Collection.config] -- the same generic synced
 * key-value store Anki already uses for small settings (current deck, sort order, etc). This is
 * NOT a private local database: every value here rides inside the collection payload and
 * propagates to other devices on the next AnkiWeb sync.
 *
 * [ReviewHistoryEntry] and [KnownVocabEntry] are capped ([MAX_REVIEW_HISTORY_ENTRIES],
 * [MAX_KNOWN_VOCAB_ENTRIES]) since collection config is meant for small settings blobs that are
 * re-sent whole on every sync, not an unbounded log.
 */
private const val KEY_EXERCISES = "llm.exercises"
private const val KEY_NOTETYPE_DEFAULTS = "llm.notetypeDefaults"
private const val KEY_REVIEW_HISTORY = "llm.reviewHistory"
private const val KEY_KNOWN_VOCAB = "llm.knownVocab"
private const val KEY_QUICK_PROMPTS = "llm.quickPrompts"
private const val KEY_CONNECTION_PROFILES = "llm.connectionProfiles"
private const val KEY_SELECTED_CONNECTION_PROFILE = "llm.selectedConnectionProfileId"

private const val MAX_REVIEW_HISTORY_ENTRIES = 500
private const val MAX_KNOWN_VOCAB_ENTRIES = 2000

fun Collection.aiExercises(): List<ExerciseConfig> = config.get<List<ExerciseConfig>>(KEY_EXERCISES) ?: emptyList()

fun Collection.aiExercise(id: ExerciseId): ExerciseConfig? = aiExercises().find { it.id == id }

/** Assigns a fresh id one greater than the highest existing one; 1 if there are no exercises yet. */
fun Collection.nextAiExerciseId(): ExerciseId = (aiExercises().maxOfOrNull { it.id } ?: 0L) + 1

fun Collection.saveAiExercise(exercise: ExerciseConfig) {
    val updated = aiExercises().filterNot { it.id == exercise.id } + exercise
    config.set(KEY_EXERCISES, updated)
}

fun Collection.deleteAiExercise(id: ExerciseId) {
    config.set(KEY_EXERCISES, aiExercises().filterNot { it.id == id })
    config.set(KEY_NOTETYPE_DEFAULTS, aiNotetypeDefaults().filterNot { it.value == id })
}

/**
 * Map of note type id -> default exercise id, set from the exercise editor.
 *
 * Filters out entries pointing at a deleted or chat-only exercise -- this is the single place
 * every caller (the Reviewer's lookup, the Exercises list's "Default" badge, the editor's
 * initial checkbox state) reads the default from, so a stale entry left behind by an older,
 * buggier build (or an exercise that was flipped to chat-only after being made a default)
 * self-heals here instead of needing a one-off migration.
 */
fun Collection.aiNotetypeDefaults(): Map<Long, ExerciseId> {
    val stored = config.get<Map<String, ExerciseId>>(KEY_NOTETYPE_DEFAULTS) ?: return emptyMap()
    val exercises = aiExercises().associateBy { it.id }
    return stored
        .mapKeys { (notetypeId, _) -> notetypeId.toLong() }
        .filterValues { exerciseId -> exercises[exerciseId]?.cardUnrelated == false }
}

fun Collection.setDefaultAiExercise(
    notetypeId: Long,
    exerciseId: ExerciseId,
) {
    // A chat-only exercise isn't tied to any specific card, so it must never become what the
    // Reviewer's "Ask AI" action auto-picks for a note type -- guard here, not just in the UI,
    // since this is the one place that actually writes the default.
    val exercise = aiExercise(exerciseId) ?: return
    if (exercise.cardUnrelated) return
    val updated = aiNotetypeDefaults() + (notetypeId to exerciseId)
    config.set(KEY_NOTETYPE_DEFAULTS, updated.mapKeys { (notetypeId, _) -> notetypeId.toString() })
}

/** The exercise the Reviewer's "Ask AI" action should use for a card of this note type, if any. */
fun Collection.defaultAiExerciseFor(notetypeId: Long): ExerciseConfig? {
    val exerciseId = aiNotetypeDefaults()[notetypeId] ?: return null
    return aiExercise(exerciseId)
}

fun Collection.aiReviewHistory(): List<ReviewHistoryEntry> = config.get<List<ReviewHistoryEntry>>(KEY_REVIEW_HISTORY) ?: emptyList()

/**
 * Upserts by `(dayCode, exerciseId, noteId)`, replacing any existing entry for the same session
 * rather than appending a new one. This is deliberately called after *every* LLM reply (see
 * [com.ichi2.anki.llm.ui.AiChatViewModel]'s token tracking, not just when the session finishes)
 * so a token/cost total is never lost if the user just backs out mid-chat -- the API call (and
 * whatever it's billed) already happened either way.
 */
fun Collection.recordAiReview(entry: ReviewHistoryEntry) {
    val withoutPrevious =
        aiReviewHistory().filterNot { it.dayCode == entry.dayCode && it.exerciseId == entry.exerciseId && it.noteId == entry.noteId }
    val updated = (withoutPrevious + entry).takeLast(MAX_REVIEW_HISTORY_ENTRIES)
    config.set(KEY_REVIEW_HISTORY, updated)
}

fun Collection.aiKnownVocab(): List<KnownVocabEntry> = config.get<List<KnownVocabEntry>>(KEY_KNOWN_VOCAB) ?: emptyList()

fun Collection.recordAiKnownVocab(entry: KnownVocabEntry) {
    val withoutPrevious = aiKnownVocab().filterNot { it.notetypeId == entry.notetypeId && it.noteId == entry.noteId }
    val updated = (withoutPrevious + entry).takeLast(MAX_KNOWN_VOCAB_ENTRIES)
    config.set(KEY_KNOWN_VOCAB, updated)
}

fun Collection.aiQuickPrompts(): List<QuickPromptConfig> = config.get<List<QuickPromptConfig>>(KEY_QUICK_PROMPTS) ?: emptyList()

fun Collection.aiQuickPrompt(
    notetypeId: Long,
    type: QuickPromptType,
): QuickPromptConfig? = aiQuickPrompts().find { it.notetypeId == notetypeId && it.type == type }

/** A blank [taskDescription] clears the override (back to the feature's built-in default guidance). */
fun Collection.setAiQuickPromptTaskDescription(
    notetypeId: Long,
    type: QuickPromptType,
    taskDescription: String,
) {
    val trimmed = taskDescription.trim()
    val withoutExisting = aiQuickPrompts().filterNot { it.notetypeId == notetypeId && it.type == type }
    val updated = if (trimmed.isEmpty()) withoutExisting else withoutExisting + QuickPromptConfig(notetypeId, type, trimmed)
    config.set(KEY_QUICK_PROMPTS, updated)
}

fun Collection.aiConnectionProfiles(): List<ConnectionProfileConfig> =
    config.get<List<ConnectionProfileConfig>>(KEY_CONNECTION_PROFILES) ?: emptyList()

fun Collection.saveAiConnectionProfiles(profiles: List<ConnectionProfileConfig>) {
    config.set(KEY_CONNECTION_PROFILES, profiles)
}

fun Collection.aiSelectedConnectionProfileId(): Long? = config.get<Long>(KEY_SELECTED_CONNECTION_PROFILE)

fun Collection.setAiSelectedConnectionProfileId(id: Long?) {
    if (id == null) {
        config.remove(KEY_SELECTED_CONNECTION_PROFILE)
    } else {
        config.set(KEY_SELECTED_CONNECTION_PROFILE, id)
    }
}

/**
 * The [LlmConfig] to actually make API calls with, merging the synced profile metadata with the
 * token stored locally in [secrets]. Null if no profile is selected, the selected profile was
 * deleted (only [ConnectionProfileConfig.id] is used to look it up, so this can happen after a
 * sync from another device), or this device simply doesn't have a token for it yet -- a profile
 * synced in from elsewhere isn't usable here until the user re-enters its token locally, which is
 * the same "not configured" state the rest of the app already handles.
 */
fun Collection.activeLlmConfig(secrets: AiSecrets): LlmConfig? {
    val selectedId = aiSelectedConnectionProfileId() ?: return null
    val profile = aiConnectionProfiles().find { it.id == selectedId } ?: return null
    val token = secrets.getToken(selectedId)
    if (token.isBlank()) return null
    return LlmConfig(
        providerId = DEFAULT_PROVIDER_ID,
        apiEndpoint = profile.apiEndpoint,
        apiToken = token,
        modelName = profile.modelName,
        pricing = profile.pricing,
    )
}
