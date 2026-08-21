// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class TextFieldArrowNavigationTest {
    @Test
    fun `arrowLeft moves the cursor back one character`() {
        val field = TextFieldValue("hello", selection = TextRange(3))

        val moved = field.arrowLeft(extendSelection = false)

        assertEquals(TextRange(2), moved.selection)
    }

    @Test
    fun `arrowLeft clamps at the start of the text`() {
        val field = TextFieldValue("hello", selection = TextRange(0))

        val moved = field.arrowLeft(extendSelection = false)

        assertEquals(TextRange(0), moved.selection)
    }

    @Test
    fun `arrowRight moves the cursor forward one character`() {
        val field = TextFieldValue("hello", selection = TextRange(3))

        val moved = field.arrowRight(extendSelection = false)

        assertEquals(TextRange(4), moved.selection)
    }

    @Test
    fun `arrowRight clamps at the end of the text`() {
        val field = TextFieldValue("hello", selection = TextRange(5))

        val moved = field.arrowRight(extendSelection = false)

        assertEquals(TextRange(5), moved.selection)
    }

    @Test
    fun `arrowLeft with an active selection collapses to its start`() {
        val field = TextFieldValue("hello world", selection = TextRange(2, 7))

        val moved = field.arrowLeft(extendSelection = false)

        assertEquals(TextRange(2), moved.selection)
    }

    @Test
    fun `arrowRight with an active selection collapses to its end`() {
        val field = TextFieldValue("hello world", selection = TextRange(2, 7))

        val moved = field.arrowRight(extendSelection = false)

        assertEquals(TextRange(7), moved.selection)
    }

    @Test
    fun `arrowLeft extending selection keeps the anchor and moves the active end back`() {
        val field = TextFieldValue("hello world", selection = TextRange(5, 5))

        val moved = field.arrowLeft(extendSelection = true)

        assertEquals(TextRange(5, 4), moved.selection)
    }

    @Test
    fun `arrowRight extending selection keeps the anchor and moves the active end forward`() {
        val field = TextFieldValue("hello world", selection = TextRange(5, 5))

        val moved = field.arrowRight(extendSelection = true)

        assertEquals(TextRange(5, 6), moved.selection)
    }

    @Test
    fun `arrowUp on single-line text is a no-op`() {
        val field = TextFieldValue("hello", selection = TextRange(3))

        val moved = field.arrowUp(extendSelection = false)

        assertEquals(TextRange(3), moved.selection)
    }

    @Test
    fun `arrowDown on single-line text is a no-op`() {
        val field = TextFieldValue("hello", selection = TextRange(3))

        val moved = field.arrowDown(extendSelection = false)

        assertEquals(TextRange(3), moved.selection)
    }

    @Test
    fun `arrowUp moves to the same column on the previous line`() {
        // "abc\ndef" -- cursor at index 5 is column 1 of the second line ("d"=4 "e"=5).
        val field = TextFieldValue("abc\ndef", selection = TextRange(5))

        val moved = field.arrowUp(extendSelection = false)

        // Column 1 of the first line ("a"=0 "b"=1) is index 1.
        assertEquals(TextRange(1), moved.selection)
    }

    @Test
    fun `arrowDown moves to the same column on the next line`() {
        val field = TextFieldValue("abc\ndef", selection = TextRange(1))

        val moved = field.arrowDown(extendSelection = false)

        assertEquals(TextRange(5), moved.selection)
    }

    @Test
    fun `arrowDown clamps to the end of a shorter next line`() {
        // "abcdef\nab" -- cursor at the very end of the first line (column 6), second line is
        // only 2 characters long, so the cursor should land at its end, not overshoot.
        val field = TextFieldValue("abcdef\nab", selection = TextRange(6))

        val moved = field.arrowDown(extendSelection = false)

        assertEquals(TextRange(9), moved.selection)
    }

    @Test
    fun `arrowUp clamps to the end of a shorter previous line`() {
        val field = TextFieldValue("ab\nabcdef", selection = TextRange(9))

        val moved = field.arrowUp(extendSelection = false)

        assertEquals(TextRange(2), moved.selection)
    }

    @Test
    fun `arrowUp on the first line is a no-op`() {
        val field = TextFieldValue("abc\ndef", selection = TextRange(1))

        val moved = field.arrowUp(extendSelection = false)

        assertEquals(TextRange(1), moved.selection)
    }

    @Test
    fun `arrowDown on the last line is a no-op`() {
        val field = TextFieldValue("abc\ndef", selection = TextRange(5))

        val moved = field.arrowDown(extendSelection = false)

        assertEquals(TextRange(5), moved.selection)
    }
}
