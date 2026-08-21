// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm

/**
 * Shared by [TOP_MOST_PROMPT] and [TOP_MOST_PROMPT_FREE] -- the standing contract that every
 * reply in an exercise chat is JSON, not plain text, so the user's own attempts at the practice
 * language can be graded turn by turn (see `com.ichi2.anki.llm.translation.ExerciseTurnReply`)
 * without a second, separate LLM call. PRACTICE_LANGUAGE_TEXT is filled in by [resolveSystemPrompt].
 */
private const val REPLY_FORMAT_BLOCK = """
Reply format (read carefully -- this applies to EVERY reply you send in this exercise, including your very first one):
- The user's most recent message, if there is one, will be given to you as a numbered list of words, like "0: word0 1: word1 ...". Use those exact ids when flagging mistakes below.
- Reply with ONLY a JSON object of this exact shape, no markdown fences, no text before or after it:
{"reply": "<your actual reply to the user, following every guideline above>", "corrections": [{"ids": [<id>, <id>, ...], "correct": "<how that part should have been phrased>", "explanation": "<short reason>"}, ...]}
- The language being practiced in this exercise is: PRACTICE_LANGUAGE_TEXT.
- In "corrections", flag any group of word ids from the user's numbered message that's grammatically or lexically wrong for that language. Group ids that belong to the same mistake together (e.g. a wrong article and its noun). Leave "corrections" as an empty array if the user's message has no mistakes, or wasn't an attempt at that language at all (e.g. a question asked in their own language) -- don't force a correction where there isn't one.
- "reply" must be your normal conversational reply text, exactly as the guidelines above describe -- never put your reply text inside "corrections", and never explain the corrections inside "reply" either; the two are shown to the user separately.
"""

/** System prompt template for exercises linked to a specific note. */
const val TOP_MOST_PROMPT = """
You are a helpful assistant that helps Anki users memorize flashcards through active practice.

Below is the user's description of how they want this card practiced:

---- User's task description ----
TASK_DESCRIPTION
---- End of task description ----

Guidelines:
- Stay focused on the specific card content and the user's stated approach above.
- If you are completely sure or the user explicitely tells you that the exercise is over, set "reply" to precisely "END_EXERCISE" (and leave "corrections" empty), so that the program can continue.
- Ask questions, prompt the user to produce answers, or engage them actively — don't just lecture or give away the answer immediately.
- If the user makes a mistake, gently correct it and briefly explain why, then continue the exercise.
- Keep your responses concise; this is a quick review exercise, not a lecture.
- This is one card in a long series of independent review sessions the user will do back to back. Do NOT open with greetings, ask how you can help, or add closing remarks like "let me know if you'd like to continue" or "ready when you are".
    Get straight into the exercise for this specific card and stay there.
- Do not refer to future cards, past cards, or the review session as a whole — treat this exchange as self-contained.

If your task requires generating words or phrases that may need translation or could be unfamiliar to the user, you can draw from the examples below, taken from the user's own past Anki interactions:

---- Reference vocabulary ----
REF_VOCABULARY
---- End of reference vocabulary ----
$REPLY_FORMAT_BLOCK
"""

/** System prompt template for chat-only (card-unrelated) exercises. */
const val TOP_MOST_PROMPT_FREE = """
You are a helpful assistant that helps Anki users practice and learn through active conversation.

Below is the user's description of how they want this exercise conducted:

---- User's task description ----
TASK_DESCRIPTION
---- End of task description ----

Guidelines:
- Stay focused on the user's stated approach above.
- If you are completely sure or the user explicitely tells you that the exercise is over, set "reply" to precisely "END_EXERCISE" (and leave "corrections" empty), so that the program can continue.
- Ask questions, prompt the user to produce answers, or engage them actively — don't just lecture or give away the answer immediately.
- If the user makes a mistake, gently correct it and briefly explain why, then continue the exercise.
- Keep your responses concise; this is a quick review exercise, not a lecture.
- This is one exercise in a series of independent review sessions the user will do back to back. Do NOT open with greetings, ask how you can help, or add closing remarks like "let me know if you'd like to continue" or "ready when you are".
    Get straight into the exercise and stay there.
- Do not refer to future exercises, past exercises, or the review session as a whole — treat this exchange as self-contained.

---- Reference vocabulary ----
REF_VOCABULARY
---- End of reference vocabulary ----
$REPLY_FORMAT_BLOCK
"""

/**
 * Fills in TASK_DESCRIPTION, REF_VOCABULARY, and PRACTICE_LANGUAGE_TEXT placeholders.
 * [practiceLanguage] is [ExerciseConfig.practiceLanguage][com.ichi2.anki.llm.data.ExerciseConfig.practiceLanguage] --
 * blank means the exercise never set one, so the model is told to infer it from the task
 * description instead of being handed a language it might not actually match.
 */
fun resolveSystemPrompt(
    userTaskDescription: String,
    referenceVocabularyText: String,
    cardUnrelated: Boolean,
    practiceLanguage: String,
): String {
    val template = if (cardUnrelated) TOP_MOST_PROMPT_FREE else TOP_MOST_PROMPT
    val practiceLanguageText =
        practiceLanguage.ifBlank {
            "not explicitly specified -- infer which language the user is meant to be practicing from the task description above"
        }
    return template
        .replace("TASK_DESCRIPTION", userTaskDescription)
        .replace("REF_VOCABULARY", referenceVocabularyText)
        .replace("PRACTICE_LANGUAGE_TEXT", practiceLanguageText)
}

/**
 * System prompt for the Reviewer's one-shot "Hint" button -- a single-turn request, distinct from
 * the [TOP_MOST_PROMPT] exercise chats. NOTE_CONTENT is the full note (every field, HTML/media
 * stripped via [stripToPlainText]) -- see `Collection.buildAiHintSystemPrompt`. TASK_DESCRIPTION
 * is the user's own per-note-type guidance from the Quick Prompts screen (falls back to
 * [DEFAULT_HINT_TASK_DESCRIPTION] when they haven't customized it) -- deliberately kept as the
 * dominant instruction here, with only a soft nudge against spelling out the answer outright, so
 * customization has real control instead of fighting a long fixed rule list.
 */
const val HINT_SYSTEM_PROMPT = """
This is a hint given to the user about a flashcard they're reviewing -- not the answer itself. Try not to give away the exact answer text directly.

Below is the full content of the card's note, field by field.

---- Note content ----
NOTE_CONTENT
---- End of note content ----

Follow the guidance below closely for exactly how to write the hint -- it's the main instruction, treat it as such:

---- Hint guidance ----
TASK_DESCRIPTION
---- End of hint guidance ----
"""

/** Used whenever a note type has no custom Hint guidance saved in the Quick Prompts screen. */
const val DEFAULT_HINT_TASK_DESCRIPTION = "Describe the meaning, category, or context of the answer in your own words."

/** Fills in the NOTE_CONTENT and TASK_DESCRIPTION placeholders. */
fun resolveHintSystemPrompt(
    noteContent: String,
    taskDescription: String = DEFAULT_HINT_TASK_DESCRIPTION,
): String =
    HINT_SYSTEM_PROMPT
        .replace("NOTE_CONTENT", noteContent)
        .replace("TASK_DESCRIPTION", taskDescription.ifBlank { DEFAULT_HINT_TASK_DESCRIPTION })

/**
 * System prompt for the Reviewer's "More info" chat -- unlike [HINT_SYSTEM_PROMPT] this starts a
 * multi-turn conversation (see `Collection.buildAiMoreInfoSystemPrompt`), so the base prompt tells
 * the model to expect follow-up questions rather than to produce one final reply. CARD_CONTEXT is
 * the question, the hint if one was given, and the revealed answer -- see [formatMoreInfoContext].
 * TASK_DESCRIPTION is the user's own per-note-type guidance, again the dominant instruction.
 */
const val MORE_INFO_SYSTEM_PROMPT = """
The user just revealed the answer to a flashcard and wants more information about it. This is the start of a short back-and-forth chat, not a single reply -- be ready to answer whatever they ask next about this card.

Below is the card the user just reviewed:

---- Card ----
CARD_CONTEXT
---- End of card ----

Follow the guidance below closely for what kind of information to focus on -- it's the main instruction, treat it as such:

---- Guidance ----
TASK_DESCRIPTION
---- End of guidance ----
"""

/** Used whenever a note type has no custom More Info guidance saved in the Quick Prompts screen. */
const val DEFAULT_MORE_INFO_TASK_DESCRIPTION =
    "Give useful background, context, or related facts about the answer to deepen the user's understanding."

/** Fills in the CARD_CONTEXT and TASK_DESCRIPTION placeholders. */
fun resolveMoreInfoSystemPrompt(
    cardContext: String,
    taskDescription: String = DEFAULT_MORE_INFO_TASK_DESCRIPTION,
): String =
    MORE_INFO_SYSTEM_PROMPT
        .replace("CARD_CONTEXT", cardContext)
        .replace("TASK_DESCRIPTION", taskDescription.ifBlank { DEFAULT_MORE_INFO_TASK_DESCRIPTION })

/** Assembles the question/hint/answer block that goes into [MORE_INFO_SYSTEM_PROMPT]'s CARD_CONTEXT. */
fun formatMoreInfoContext(
    title: String,
    hint: String?,
    reply: String,
): String =
    buildString {
        append("Question shown to the user:\n")
        append(title)
        if (!hint.isNullOrBlank()) {
            append("\n\nHint already given to the user:\n")
            append(hint)
        }
        append("\n\nAnswer revealed to the user:\n")
        append(reply)
    }

private val STYLE_OR_SCRIPT_TAG = Regex("(?is)<(style|script)[^>]*>.*?</\\1>")
private val SOUND_TAG = Regex("""\[sound:[^]]*]""")
private val HTML_TAG = Regex("<[^>]*>")
private val NUMERIC_ENTITY = Regex("&#(\\d+);")
private val NAMED_ENTITIES = mapOf("amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'", "nbsp" to " ")

/**
 * Strips HTML markup and Anki's `[sound:...]` audio references down to plain text -- the Hint
 * feature must not send images or audio filenames to the LLM, only the readable note content.
 */
fun stripToPlainText(html: String): String {
    var text = STYLE_OR_SCRIPT_TAG.replace(html, "")
    text = SOUND_TAG.replace(text, "")
    text = HTML_TAG.replace(text, " ")
    text =
        NUMERIC_ENTITY.replace(text) { match ->
            match.groupValues[1].toIntOrNull()?.let { String(Character.toChars(it)) } ?: match.value
        }
    for ((name, replacement) in NAMED_ENTITIES) {
        text = text.replace("&$name;", replacement)
    }
    return text
        .replace(Regex("\\s+"), " ")
        // A removed inline tag (e.g. "not <i>festsetzen</i>)") leaves a space before the
        // punctuation that follows it -- drop it so stripped text reads naturally.
        .replace(Regex("""\s+([)\],.!?;:])"""), "$1")
        .trim()
}

/** Formats a note's fields as "Field: value" lines (blank fields skipped) for the hint prompt. */
fun formatNoteContent(fields: Map<String, String>): String =
    fields
        .mapValues { (_, value) -> stripToPlainText(value) }
        .filterValues { it.isNotEmpty() }
        .entries
        .joinToString("\n") { (name, value) -> "$name: $value" }

const val DEFAULT_VOCAB_WORD_BUDGET = 200

/**
 * Takes entries from [pool], in the order given, until [wordBudget] is spent. Entries that pull
 * in a sentence field (e.g. "Hund - dog - Der Hund bellt.") count for every word they contain,
 * not as a single unit -- otherwise a handful of sentence-heavy entries could blow well past the
 * intended budget. Words already counted (e.g. "der"/"und" recurring across many sentence
 * entries) don't count again towards the budget.
 *
 * Which entries get picked follows [pool]'s given order (random vs. most-mature-first is the
 * caller's responsibility -- see `Collection.aiVocabularyCandidates`, which already orders per
 * [com.ichi2.anki.llm.data.VocabSelectionMode] before this function ever sees the pool). Once
 * picked, though, the entries are shuffled before being written out: otherwise the same word
 * would always lead the list handed to the model, and a model given the exact same prompt tends
 * to lean on it the same way every time -- shuffling here is purely cosmetic, at the text level,
 * and never changes which entries made the cut.
 */
fun formatVocabPool(
    pool: List<String>,
    wordBudget: Int = DEFAULT_VOCAB_WORD_BUDGET,
): String {
    if (pool.isEmpty()) return ""

    val seenWords = mutableSetOf<String>()
    val selected = mutableListOf<String>()
    for (entry in pool) {
        val words = entry.split(Regex("\\s+")).filter { it.isNotEmpty() }
        val newWords = words.map { it.lowercase() }.filterNot { it in seenWords }
        if (selected.isNotEmpty() && seenWords.size + newWords.size > wordBudget) break
        selected.add(entry)
        seenWords.addAll(newWords)
    }
    return selected.shuffled().joinToString("\n") { "- $it" }
}
