// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.llm.ui

import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation

/**
 * A drop-in replacement for [androidx.compose.material3.OutlinedTextField] that owns its own
 * hardware-keyboard arrow-key handling instead of leaving it to Compose's built-in behaviour --
 * see [TextFieldArrowNavigation]'s doc for why that's necessary (arrow-key-driven *focus*
 * navigation is baked into the framework itself, with no documented way to disable it). Built on
 * [BasicTextField] directly, decorated with the same [OutlinedTextFieldDefaults.DecorationBox]
 * Material3's own OutlinedTextField uses internally, so it looks identical.
 *
 * [onSubmit], if given, is called on a plain Enter press (consumed, no newline inserted) --
 * Shift+Enter always inserts a newline instead, regardless. Leave null for fields where Enter
 * shouldn't do anything special (every field here except the chat compose box).
 */
@Composable
fun KeyboardAwareTextField(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    supportingText: @Composable (() -> Unit)? = null,
    enabled: Boolean = true,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    onSubmit: (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val colors = OutlinedTextFieldDefaults.colors()
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier =
            modifier.onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    onSubmit != null && event.key == Key.Enter && !event.isShiftPressed -> {
                        onSubmit()
                        true
                    }
                    event.key == Key.DirectionLeft -> {
                        onValueChange(value.arrowLeft(event.isShiftPressed))
                        true
                    }
                    event.key == Key.DirectionRight -> {
                        onValueChange(value.arrowRight(event.isShiftPressed))
                        true
                    }
                    event.key == Key.DirectionUp -> {
                        onValueChange(value.arrowUp(event.isShiftPressed))
                        true
                    }
                    event.key == Key.DirectionDown -> {
                        onValueChange(value.arrowDown(event.isShiftPressed))
                        true
                    }
                    else -> false
                }
            },
        enabled = enabled,
        singleLine = singleLine,
        maxLines = maxLines,
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
        interactionSource = interactionSource,
        textStyle = LocalTextStyle.current.copy(color = colors.focusedTextColor),
        cursorBrush = SolidColor(colors.cursorColor),
    ) { innerTextField ->
        OutlinedTextFieldDefaults.DecorationBox(
            value = value.text,
            innerTextField = innerTextField,
            enabled = enabled,
            singleLine = singleLine,
            visualTransformation = visualTransformation,
            interactionSource = interactionSource,
            label = label,
            placeholder = placeholder,
            supportingText = supportingText,
            colors = colors,
            container = {
                OutlinedTextFieldDefaults.Container(
                    enabled = enabled,
                    isError = false,
                    interactionSource = interactionSource,
                    colors = colors,
                )
            },
        )
    }
}
