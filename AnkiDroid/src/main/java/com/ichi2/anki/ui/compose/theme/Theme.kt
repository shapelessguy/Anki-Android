// SPDX-License-Identifier: GPL-3.0-or-later

package com.ichi2.anki.ui.compose.theme

import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.google.android.material.color.MaterialColors
import androidx.appcompat.R as AppCompatR
import com.google.android.material.R as MaterialR

/**
 * Wraps Compose content so it picks up AnkiDroid's active XML theme (light, plain, dark,
 * black) as a Material3 [ColorScheme]. The XML themes stay the source of truth -- this reads
 * their resolved attributes rather than defining a parallel set of color tokens in Kotlin, so a
 * theme change in app settings (which already calls `recreate()`) propagates automatically.
 *
 * See docs/development/compose.md for the conventions this follows.
 */
@Composable
fun Theme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val colorScheme = remember(context) { context.toComposeColorScheme() }
    MaterialTheme(colorScheme = colorScheme, content = content)
}

/**
 * Only the color roles AnkiDroid's actual (AppCompat-based, not Material3-aware) XML themes
 * reliably define as a properly-contrasting pair get overridden here. Material3-only tonal
 * roles (primaryContainer, surfaceVariant, outline, ...) are left at Material3's own defaults
 * -- AnkiDroid's theme was never designed around that tonal-container system, so pulling those
 * attrs individually produced mismatched, low-contrast pairs (e.g. an unreadable FAB).
 */
private fun Context.toComposeColorScheme(): ColorScheme {
    fun attrColor(attrResId: Int) = Color(MaterialColors.getColor(this, attrResId, javaClass.simpleName))
    val base = if (isNightModeActive()) darkColorScheme() else lightColorScheme()
    return base.copy(
        primary = attrColor(AppCompatR.attr.colorPrimary),
        onPrimary = attrColor(MaterialR.attr.colorOnPrimary),
        secondary = attrColor(MaterialR.attr.colorSecondary),
        onSecondary = attrColor(MaterialR.attr.colorOnSecondary),
        error = attrColor(AppCompatR.attr.colorError),
        onError = attrColor(MaterialR.attr.colorOnError),
        surface = attrColor(MaterialR.attr.colorSurface),
        onSurface = attrColor(MaterialR.attr.colorOnSurface),
        background = attrColor(MaterialR.attr.colorSurface),
        onBackground = attrColor(MaterialR.attr.colorOnSurface),
    )
}

private fun Context.isNightModeActive(): Boolean =
    (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
