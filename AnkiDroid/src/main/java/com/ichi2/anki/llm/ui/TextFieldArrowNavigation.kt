// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/**
 * Hand-rolled arrow-key cursor movement for a multi-line [TextFieldValue], bypassing Jetpack
 * Compose's own built-in arrow-key handling entirely. This exists because Compose has arrow-key-
 * driven *focus* navigation baked in at the framework level -- see
 * https://github.com/JetBrains/compose-multiplatform/issues/680, an open, unresolved issue as of
 * writing -- which steals focus away from a text field once an arrow key reaches a text boundary,
 * with no documented way to disable it from outside. The caller (see AiChatScreen's
 * onPreviewKeyEvent) must therefore consume every arrow key press itself, before Compose's own
 * handling ever sees it, and use these functions to compute the resulting cursor/selection.
 *
 * [arrowUp]/[arrowDown] split lines on the literal '\n' character the user typed, not on visual
 * (soft-wrapped) lines -- a deliberate simplification for a short chat compose box; a long line
 * that wraps within one paragraph is still treated as a single line for Up/Down purposes.
 */

internal fun TextFieldValue.arrowLeft(extendSelection: Boolean): TextFieldValue {
    val newEnd = (selection.end - 1).coerceAtLeast(0)
    return if (extendSelection) {
        copy(selection = TextRange(selection.start, newEnd))
    } else {
        val collapsedTo = if (!selection.collapsed) selection.min else newEnd
        copy(selection = TextRange(collapsedTo))
    }
}

internal fun TextFieldValue.arrowRight(extendSelection: Boolean): TextFieldValue {
    val newEnd = (selection.end + 1).coerceAtMost(text.length)
    return if (extendSelection) {
        copy(selection = TextRange(selection.start, newEnd))
    } else {
        val collapsedTo = if (!selection.collapsed) selection.max else newEnd
        copy(selection = TextRange(collapsedTo))
    }
}

internal fun TextFieldValue.arrowUp(extendSelection: Boolean): TextFieldValue = moveVertical(extendSelection, up = true)

internal fun TextFieldValue.arrowDown(extendSelection: Boolean): TextFieldValue = moveVertical(extendSelection, up = false)

private fun TextFieldValue.moveVertical(
    extendSelection: Boolean,
    up: Boolean,
): TextFieldValue {
    val pos = selection.end
    val curLineStart = lineStart(text, pos)
    val curLineEnd = lineEnd(text, pos)
    val newEnd =
        if (up) {
            if (curLineStart == 0) {
                pos // already on the first line -- nowhere to go
            } else {
                val column = pos - curLineStart
                val prevLineEnd = curLineStart - 1 // the '\n' just before this line
                val prevLineStart = lineStart(text, prevLineEnd)
                (prevLineStart + column).coerceAtMost(prevLineEnd)
            }
        } else {
            if (curLineEnd == text.length) {
                pos // already on the last line -- nowhere to go
            } else {
                val column = pos - curLineStart
                val nextLineStart = curLineEnd + 1 // just past the '\n' ending this line
                val nextLineEnd = lineEnd(text, nextLineStart)
                (nextLineStart + column).coerceAtMost(nextLineEnd)
            }
        }
    return if (extendSelection) {
        copy(selection = TextRange(selection.start, newEnd))
    } else {
        copy(selection = TextRange(newEnd))
    }
}

/** Index right after the nearest '\n' at or before [pos], or 0 if [pos] is on the first line. */
private fun lineStart(
    text: String,
    pos: Int,
): Int {
    val newline = text.substring(0, pos).lastIndexOf('\n')
    return if (newline == -1) 0 else newline + 1
}

/** Index of the nearest '\n' at or after [pos], or the text's length if [pos] is on the last line. */
private fun lineEnd(
    text: String,
    pos: Int,
): Int {
    val newline = text.indexOf('\n', pos)
    return if (newline == -1) text.length else newline
}
