/*
 * Copyright (C) 2026 podxboq
 *
 * This file is part of Yahora.
 *
 * Yahora is free software: you can redistribute it and/or modify it under the
 * terms of the GNU General Public License as published by the Free Software
 * Foundation, either version 3 of the License, or (at your option) any later
 * version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT
 * ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS
 * FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with
 * this program. If not, see <https://www.gnu.org/licenses/>.
 */
package com.podxboq.yahora.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext

private val Violet = Color(0xFFBB86FC)
private val VioletText = Color(0xFFD6AEFF)
private val VioletPanel = Color(0xFF191122)

/** Lavender text on black, for logging something in the dark without a glare. */
private val NightColorScheme = darkColorScheme(
    primary = Violet,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF462764),
    onPrimaryContainer = VioletText,
    inversePrimary = Violet,
    secondary = Violet,
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF392151),
    onSecondaryContainer = VioletText,
    background = Color.Black,
    onBackground = VioletText,
    surface = Color.Black,
    onSurface = VioletText,
    surfaceVariant = VioletPanel,
    onSurfaceVariant = VioletText,
    surfaceTint = Color.Transparent,
    inverseSurface = Color(0xFF39284B),
    inverseOnSurface = VioletText,
    outline = Color(0xFF8766A8),
    outlineVariant = Color(0xFF543B70),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = VioletPanel,
    surfaceContainer = VioletPanel,
    surfaceContainerHigh = VioletPanel,
    surfaceContainerHighest = VioletPanel,
)

private val LocalNightMode = staticCompositionLocalOf { false }

/** The colour a tag is drawn in: the user's own, dimmed in night mode. */
@Composable
fun tagColor(color: Color): Color =
    if (LocalNightMode.current) lerp(Color.Black, color, 0.62f) else color

/** Night mode is the user's own switch, and wins over the system's dark theme. */
@Composable
fun YahoraTheme(
    isNightMode: Boolean = false,
    darkTheme: Boolean = isSystemInDarkTheme(),
    // Material You wallpaper colors, available from Android 12 onwards.
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colorScheme = when {
        isNightMode -> NightColorScheme

        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> darkColorScheme()
        else -> lightColorScheme()
    }

    CompositionLocalProvider(LocalNightMode provides isNightMode) {
        MaterialTheme(
            colorScheme = colorScheme,
            content = content,
        )
    }
}
