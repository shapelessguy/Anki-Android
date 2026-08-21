// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.translation

import kotlinx.serialization.json.Json

/**
 * Splits a sentence into the words the translation feature treats as individually addressable --
 * a plain whitespace split (see [tokenizeWithSpans], the same boundaries with each word's
 * position kept too). Deliberately simple and deterministic: this is the *only* place word ids
 * are assigned (see [SentenceTranslation]), so the LLM is given these exact words, numbered, and
 * must translate against that fixed numbering rather than re-tokenizing the sentence itself.
 */
fun tokenizeForTranslation(sentence: String): List<String> = tokenizeWithSpans(sentence).map { it.word }

/**
 * System prompt asking for a word-by-word [SentenceTranslation] of [words] into [targetLanguage].
 * The worked examples are load-bearing, not decoration -- each one reliably teaches a rule that's
 * easy to get wrong without seeing it demonstrated: a segment's members don't need to be adjacent
 * (a separable verb, or any discontinuous frame -- copula, perfect tense); a word sitting *inside*
 * such a frame's span isn't automatically part of it, if it's fine on its own it stays its own
 * segment or stands alone; some verb clusters end up adjacent instead of discontinuous depending
 * on clause structure; and most ordinary sentences still have plain standalone words (subject,
 * adverb) even once every phrase is chunked out.
 */
fun buildTranslationPrompt(
    words: List<String>,
    targetLanguage: String,
): String {
    val numberedWords = words.mapIndexed { id, word -> "$id: $word" }.joinToString("\n")
    return """
You are a precise linguistic annotation tool for a language learner. You are given a sentence, already split into a numbered list of words, and a target language. Translate it word by word, and chunk it into phrases, the way a language teacher would break the sentence down for a student.

Target language: $targetLanguage

Sentence words, numbered in order:
$numberedWords

Rules:
1. Produce a "literal" entry for EVERY word listed above, translating that single word on its own into the target language. Every id from the list must appear exactly once as a key in "literal" -- none skipped, none invented, none repeated. Each entry is an object {"word": "...", "translation": "..."} where "word" is copied EXACTLY, character for character, from the numbered list above at that id -- do not paraphrase, normalize case, or strip punctuation. This is how you keep each id attached to the right word: fill in "word" from the numbered list FIRST, then fill in "translation" for that same word, one id at a time, in order. Never write a translation and then guess which id it belongs to.
2. Group words that form a natural grammatical phrase into a "segments" entry -- not just cases where a word is flatly wrong translated alone. This includes: an article or adjective together with its noun, a preposition together with the noun phrase it governs, a separable verb's parts (even when far apart in the sentence), and fixed phrases or idioms. Each segment entry has "ids" (every member word's number, in any order) and "translation" (the natural translation of the whole phrase together).
3. Only leave a word out of "segments" entirely if it truly stands alone -- no article, no preposition, no separable prefix, nothing attached to it. In a typical sentence, most content words end up inside some segment; standalone words are the exception, not the rule.
4. A word id must appear in at most one segment.
5. Reply with ONLY the JSON object below, filled in -- no markdown code fences, no explanation, no text before or after it.

{"literal": {"0": {"word": "...", "translation": "..."}, "1": {"word": "...", "translation": "..."}, ...}, "segments": [{"ids": [<id>, <id>, ...], "translation": "..."}, ...]}

Example 1 -- German sentence "Der Hund kommt zu Hause zurück", target language English:
Words: 0: Der  1: Hund  2: kommt  3: zu  4: Hause  5: zurück
Correct reply:
{"literal": {"0": {"word": "Der", "translation": "The"}, "1": {"word": "Hund", "translation": "Dog"}, "2": {"word": "kommt", "translation": "comes"}, "3": {"word": "zu", "translation": "to"}, "4": {"word": "Hause", "translation": "home"}, "5": {"word": "zurück", "translation": "back"}}, "segments": [{"ids": [0, 1], "translation": "The dog"}, {"ids": [2, 5], "translation": "comes back"}, {"ids": [3, 4], "translation": "home"}]}
Note: "Der" (0) and "Hund" (1) are grouped even though "The" and "Dog" are each correct alone -- they're still one noun phrase, "The dog". "kommt" (2) and "zurück" (5) are far apart but form one separable verb "zurückkommen" -> one segment. "zu" (3) and "Hause" (4) form the fixed phrase "zu Hause", sitting *between* the separable verb's two halves -> its own, different segment, not merged into the verb's. Every word in this example ends up in some segment; that won't always be true, but don't assume most words stand alone.

Example 2 -- German sentence "Er scheint ganz freundlich zu sein", target language English:
Words: 0: Er  1: scheint  2: ganz  3: freundlich  4: zu  5: sein
Correct reply:
{"literal": {"0": {"word": "Er", "translation": "He"}, "1": {"word": "scheint", "translation": "seems"}, "2": {"word": "ganz", "translation": "quite"}, "3": {"word": "freundlich", "translation": "friendly"}, "4": {"word": "zu", "translation": "to"}, "5": {"word": "sein", "translation": "be"}}, "segments": [{"ids": [1, 4, 5], "translation": "seems to be"}, {"ids": [2, 3], "translation": "quite friendly"}]}
Note: "scheint" (1) and "zu sein" (4, 5) form one discontinuous copula frame, "seems to be" -- not a separable verb, but the exact same principle: members far apart, still one segment. "ganz" (2) and "freundlich" (3) sit inside that frame's span but are their OWN separate segment, "quite friendly" -- do not swallow everything a discontinuous frame wraps around into the frame's own segment; judge the wrapped words on their own merits first.

Example 3 -- German sentence "Ich habe gestern einen langen Brief geschrieben", target language English:
Words: 0: Ich  1: habe  2: gestern  3: einen  4: langen  5: Brief  6: geschrieben
Correct reply:
{"literal": {"0": {"word": "Ich", "translation": "I"}, "1": {"word": "habe", "translation": "have"}, "2": {"word": "gestern", "translation": "yesterday"}, "3": {"word": "einen", "translation": "a"}, "4": {"word": "langen", "translation": "long"}, "5": {"word": "Brief", "translation": "letter"}, "6": {"word": "geschrieben", "translation": "written"}}, "segments": [{"ids": [1, 6], "translation": "wrote"}, {"ids": [3, 4, 5], "translation": "a long letter"}]}
Note: "habe" (1) and "geschrieben" (6) are a discontinuous perfect-tense frame, "wrote" -- German's auxiliary + past participle wraps around the entire object every time, so this shape comes up constantly; don't glue everything in between into one giant segment. "einen langen Brief" (3, 4, 5) is one noun-phrase segment with three members, not just two -- segments aren't limited to pairs. "Ich" (0) and "gestern" (2) both stand alone: a plain subject and a plain time adverb are the ordinary case, not something to force into a segment.

Example 4 -- German sentence 'Es tut mir wirklich leid, dass ich deinen Geburtstag vergessen habe.', target language English:
Words: 0: Es  1: tut  2: mir  3: wirklich  4: leid,  5: dass  6: ich  7: deinen  8: Geburtstag  9: vergessen  10: habe.
Correct reply:
{"literal": {"0": {"word": "Es", "translation": "It"}, "1": {"word": "tut", "translation": "does"}, "2": {"word": "mir", "translation": "to me"}, "3": {"word": "wirklich", "translation": "really"}, "4": {"word": "leid,", "translation": "sorrow,"}, "5": {"word": "dass", "translation": "that"}, "6": {"word": "ich", "translation": "I"}, "7": {"word": "deinen", "translation": "your"}, "8": {"word": "Geburtstag", "translation": "birthday"}, "9": {"word": "vergessen", "translation": "forgotten"}, "10": {"word": "habe.", "translation": "have."}}, "segments": [{"ids": [1, 2, 4], "translation": "am sorry"}, {"ids": [7, 8], "translation": "your birthday"}, {"ids": [9, 10], "translation": "forgot"}]}
Note: "tut" (1), "mir" (2), and "leid," (4) together are the fixed idiom "am sorry" -- but "wirklich" (3), sitting right in between them, is NOT part of it: it translates fine alone ("really") and gets no segment of its own either, exactly like example 2's principle. "vergessen" (9) and "habe." (10) are the same kind of verb-cluster frame as example 3's "habe...geschrieben", but here the two parts land ADJACENT to each other, because a subordinate clause (after "dass") pushes both parts to the very end together -- discontinuous is not the default shape, judge each sentence's actual word order. "Es" (0), "dass" (5), and "ich" (6) all stand alone. Also note ids 4 and 10 keep the exact trailing punctuation from the numbered list ("leid,", "habe.") in their echoed "word" -- copy it character for character, comma and period included, per rule 1.
"""
}

private val json = Json { ignoreUnknownKeys = true }

/**
 * Extracts and decodes a [SentenceTranslation] from [rawText], tolerating markdown code fences or
 * stray text around the JSON (some providers add these despite being told not to) by taking the
 * substring between the first `{` and the last `}`. Returns null if nothing there decodes cleanly
 * -- the caller (`requestWordTranslation`) treats that the same as a validation failure.
 */
fun parseSentenceTranslation(rawText: String): SentenceTranslation? {
    val start = rawText.indexOf('{')
    val end = rawText.lastIndexOf('}')
    if (start == -1 || end == -1 || end < start) return null
    return runCatching { json.decodeFromString<SentenceTranslation>(rawText.substring(start, end + 1)) }.getOrNull()
}
