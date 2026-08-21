// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.ichi2.anki.R
import com.ichi2.anki.llm.translation.SentenceTranslation
import com.ichi2.anki.llm.translation.UserCorrection
import com.ichi2.anki.llm.translation.mergeAdjacentHighlights
import com.ichi2.anki.llm.translation.tokenizeWithSpans
import com.ichi2.anki.llm.ui.translation.WordTranslationUi

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AiChatScreen(
    viewModel: AiChatViewModel,
    title: String,
    onBack: () -> Unit,
) {
    val state by viewModel.uiState.collectAsState()
    var draft by remember { mutableStateOf(TextFieldValue("")) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(painterResource(R.drawable.ic_baseline_arrow_back_24), contentDescription = null)
                    }
                },
            )
        },
    ) { padding ->
        when {
            state.isLoading ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            state.notConfigured ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.ai_chat_not_configured), style = MaterialTheme.typography.bodyMedium)
                }
            state.finished ->
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
                    Text(stringResource(R.string.ai_chat_no_more), style = MaterialTheme.typography.bodyMedium)
                }
            else -> {
                Column(Modifier.fillMaxSize().padding(padding)) {
                    val listState = rememberLazyListState()
                    LaunchedEffect(state.messages) {
                        if (state.messages.isNotEmpty()) {
                            listState.animateScrollToItem(0)
                        }
                    }
                    LazyColumn(
                        state = listState,
                        reverseLayout = true,
                        modifier = Modifier.weight(1f).fillMaxWidth().padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val reversed = state.messages.asReversed()
                        itemsIndexed(reversed) { reversedIndex, message ->
                            val originalIndex = state.messages.lastIndex - reversedIndex
                            MessageBubble(
                                message = message,
                                showTranslateButton = state.translationEnabled,
                                onTranslateClick = { viewModel.requestTranslation(originalIndex) },
                            )
                        }
                    }

                    val inputFocusRequester = remember { FocusRequester() }
                    // Set on send, consumed the moment waitingForLlm next flips back to false --
                    // i.e. as soon as the field is re-enabled -- so a physical keyboard user never
                    // has to tap back into the field between turns. Stays false otherwise, so the
                    // chat's own initial load (also a waitingForLlm true->false flip) doesn't
                    // steal focus/pop the keyboard on entry.
                    var awaitingRefocus by remember { mutableStateOf(false) }
                    LaunchedEffect(state.waitingForLlm) {
                        if (!state.waitingForLlm && awaitingRefocus) {
                            inputFocusRequester.requestFocus()
                            awaitingRefocus = false
                        }
                    }

                    // Set right before clearing the field on send, to the text that was just
                    // cleared -- some hardware keyboards deliver Enter's newline commit through a
                    // separate, delayed path that isn't stopped by consuming the KeyEvent, so a
                    // stray onValueChange echoing (a prefix of) the old text can arrive just after
                    // the field's been cleared and "un-clear" it. Only a call that actually looks
                    // like that echo gets dropped; real typing is never a prefix match of the
                    // message that was just sent, so this can't eat legitimate input.
                    var suppressedSendEcho by remember { mutableStateOf<String?>(null) }

                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.Bottom) {
                        val send = {
                            if (draft.text.isNotBlank()) {
                                viewModel.onUserSend(draft.text)
                                suppressedSendEcho = draft.text
                                draft = TextFieldValue("")
                                awaitingRefocus = true
                            }
                        }
                        // Enter sends (Shift+Enter still inserts a newline, handled inside the
                        // component); arrow keys stay in the field instead of stealing focus.
                        KeyboardAwareTextField(
                            value = draft,
                            onValueChange = { newValue ->
                                val echoOf = suppressedSendEcho
                                suppressedSendEcho = null
                                if (echoOf == null || !newValue.text.startsWith(echoOf)) {
                                    draft = newValue
                                }
                            },
                            modifier = Modifier.weight(1f).focusRequester(inputFocusRequester),
                            enabled = !state.waitingForLlm,
                            maxLines = 3,
                            onSubmit = send,
                        )
                        Spacer(Modifier.width(8.dp))
                        IconButton(onClick = send) {
                            Text("➤")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessageUi,
    showTranslateButton: Boolean,
    onTranslateClick: () -> Unit,
) {
    val alignment =
        when (message.sender) {
            ChatMessageUi.Sender.USER -> Alignment.CenterEnd
            ChatMessageUi.Sender.LLM -> Alignment.CenterStart
            ChatMessageUi.Sender.SYSTEM -> Alignment.Center
        }
    val containerColor =
        when (message.sender) {
            ChatMessageUi.Sender.USER -> MaterialTheme.colorScheme.primaryContainer
            ChatMessageUi.Sender.LLM -> MaterialTheme.colorScheme.surfaceVariant
            ChatMessageUi.Sender.SYSTEM -> MaterialTheme.colorScheme.background
        }
    val contentColor =
        when (message.sender) {
            ChatMessageUi.Sender.USER -> MaterialTheme.colorScheme.onPrimaryContainer
            ChatMessageUi.Sender.LLM -> MaterialTheme.colorScheme.onSurfaceVariant
            ChatMessageUi.Sender.SYSTEM -> MaterialTheme.colorScheme.onSurfaceVariant
        }
    Box(Modifier.fillMaxWidth(), contentAlignment = alignment) {
        Surface(color = containerColor, shape = RoundedCornerShape(8.dp)) {
            Column(modifier = Modifier.widthIn(max = 480.dp).padding(12.dp)) {
                val loadedTranslation = message.translation as? WordTranslationUi.Loaded
                when {
                    loadedTranslation != null ->
                        TranslatableText(text = message.text, translation = loadedTranslation.translation, contentColor = contentColor)
                    message.corrections.isNotEmpty() ->
                        CorrectableText(text = message.text, corrections = message.corrections, contentColor = contentColor)
                    else -> Text(text = message.text, color = contentColor)
                }
                if (showTranslateButton && message.sender == ChatMessageUi.Sender.LLM) {
                    TranslateAction(state = message.translation, onClick = onTranslateClick)
                }
            }
        }
    }
}

@Composable
private fun TranslateAction(
    state: WordTranslationUi,
    onClick: () -> Unit,
) {
    when (state) {
        WordTranslationUi.Idle ->
            IconButton(onClick = onClick, modifier = Modifier.padding(top = 4.dp)) {
                Icon(
                    painterResource(R.drawable.ic_language_black_24dp),
                    contentDescription = stringResource(R.string.ai_chat_translate_button),
                    modifier = Modifier.widthIn(max = 20.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        WordTranslationUi.Loading ->
            CircularProgressIndicator(modifier = Modifier.padding(8.dp).size(16.dp), strokeWidth = 2.dp)
        is WordTranslationUi.Loaded -> {} // shown inline via TranslatableText, no action needed
        WordTranslationUi.Error ->
            TextButton(onClick = onClick) {
                Text(stringResource(R.string.ai_chat_translate_failed), style = MaterialTheme.typography.bodySmall)
            }
    }
}

/**
 * Renders [text] as individually tappable words, via one [Text] carrying a [LinkAnnotation] per
 * word rather than one composable per word -- that's what lets adjacent same-segment words merge
 * into one continuous highlight (covering the space/punctuation between them too) instead of
 * separate highlighted chips with a gap. Tapping a word reveals its translation below.
 */
@Composable
private fun TranslatableText(
    text: String,
    translation: SentenceTranslation,
    contentColor: Color,
) {
    val spans = remember(text) { tokenizeWithSpans(text) }
    var selectedWordId by remember(text) { mutableIntStateOf(-1) }
    val selectedSegment = translation.segmentFor(selectedWordId)

    val ranges =
        remember(spans, selectedWordId, selectedSegment) {
            mergeAdjacentHighlights(spans) { id ->
                if (id == selectedWordId || selectedSegment?.ids?.contains(id) == true) 0 else null
            }
        }
    val highlightColor = contentColor.copy(alpha = 0.2f)
    val annotated =
        buildAnnotatedString {
            append(text)
            ranges.forEach { range -> addStyle(SpanStyle(background = highlightColor), range.start, range.end) }
            // A link region per individual word (not merged) -- any word, highlighted or not,
            // must be tappable so it can become the new selection. LinkAnnotation defaults to
            // hyperlink styling (blue + underline) unless overridden, which isn't wanted here --
            // the background highlight above is the only visual cue.
            val noLinkStyling = TextLinkStyles(style = SpanStyle(color = Color.Unspecified, textDecoration = TextDecoration.None))
            spans.forEachIndexed { id, span ->
                addLink(
                    LinkAnnotation.Clickable(tag = "word-$id", styles = noLinkStyling) {
                        selectedWordId = if (id == selectedWordId) -1 else id
                    },
                    span.start,
                    span.end,
                )
            }
        }

    Text(text = annotated, color = contentColor)

    val literal = translation.literal[selectedWordId.toString()]
    if (literal != null) {
        Surface(
            color = contentColor.copy(alpha = 0.08f),
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.padding(top = 6.dp).fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(8.dp)) {
                Text(
                    "“${spans[selectedWordId].word}” → ${literal.translation}",
                    color = contentColor,
                    style = MaterialTheme.typography.bodySmall,
                )
                selectedSegment?.let {
                    Text(
                        "Together: ${it.translation}",
                        color = contentColor,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}

/**
 * Renders [text] (the user's own message) with any word covered by [corrections] permanently
 * highlighted -- unlike [TranslatableText], flagged words are visible at a glance without
 * needing a tap first, matching how a spell-checker underlines a mistake. Adjacent words flagged
 * by the same correction merge into one continuous highlight, same as [TranslatableText]'s
 * segments. Tapping a flagged word reveals the correct phrasing and a short explanation;
 * unflagged text is plain and non-interactive.
 */
@Composable
private fun CorrectableText(
    text: String,
    corrections: List<UserCorrection>,
    contentColor: Color,
) {
    val spans = remember(text) { tokenizeWithSpans(text) }
    var selectedCorrectionIndex by remember(text) { mutableIntStateOf(-1) }
    val correctionIndexByWordId =
        remember(corrections) {
            buildMap<Int, Int> { corrections.forEachIndexed { index, correction -> correction.ids.forEach { id -> put(id, index) } } }
        }
    val errorColor = MaterialTheme.colorScheme.error

    val ranges = remember(spans, correctionIndexByWordId) { mergeAdjacentHighlights(spans) { id -> correctionIndexByWordId[id] } }
    val annotated =
        buildAnnotatedString {
            append(text)
            ranges.forEach { range ->
                val isSelected = range.groupId == selectedCorrectionIndex
                addStyle(
                    SpanStyle(
                        color = errorColor,
                        background = errorColor.copy(alpha = if (isSelected) 0.25f else 0.12f),
                        fontWeight = FontWeight.Bold,
                        textDecoration = TextDecoration.Underline,
                    ),
                    range.start,
                    range.end,
                )
                // Linking the whole merged range (not per-word) is fine here, unlike
                // TranslatableText's per-word links -- only flagged words are ever tappable, and
                // every word in one merged range already shares the same correction index.
                // Styles repeated here (not just above in addStyle) because LinkAnnotation
                // defaults to hyperlink styling (blue + underline) that would otherwise show
                // through instead of the red/bold/underline this is actually meant to look like.
                addLink(
                    LinkAnnotation.Clickable(
                        tag = "correction-${range.groupId}",
                        styles =
                            TextLinkStyles(
                                style =
                                    SpanStyle(
                                        color = errorColor,
                                        fontWeight = FontWeight.Bold,
                                        textDecoration = TextDecoration.Underline,
                                    ),
                            ),
                    ) {
                        selectedCorrectionIndex = if (range.groupId == selectedCorrectionIndex) -1 else range.groupId
                    },
                    range.start,
                    range.end,
                )
            }
        }

    Text(text = annotated, color = contentColor)

    val selected = corrections.getOrNull(selectedCorrectionIndex)
    if (selected != null) {
        Surface(
            color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f),
            shape = RoundedCornerShape(6.dp),
            modifier = Modifier.padding(top = 6.dp).fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(8.dp)) {
                Text(
                    "Should be: “${selected.correct}”",
                    color = contentColor,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Bold,
                )
                if (selected.explanation.isNotBlank()) {
                    Text(
                        selected.explanation,
                        color = contentColor,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        }
    }
}
