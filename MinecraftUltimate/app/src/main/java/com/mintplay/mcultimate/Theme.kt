package com.mintplay.mcultimate

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/** True when the app runs on a television; layouts read it for 10-foot sizing. */
val LocalTv = staticCompositionLocalOf { false }

@Composable
fun MuTheme(tv: Boolean, content: @Composable () -> Unit) {
    val d = LocalDensity.current
    // On a TV the same layout is drawn larger (10-foot UI), not simplified.
    val density = if (tv) Density(d.density * 1.35f, d.fontScale) else d
    CompositionLocalProvider(LocalTv provides tv, LocalDensity provides density) {
        MaterialTheme(
            colorScheme = darkColorScheme(
                primary = Palette.grass, onPrimary = Palette.void, background = Palette.void,
                surface = Palette.solid, onSurface = Palette.ink, onBackground = Palette.ink,
                secondary = Palette.ion, outline = Palette.line,
            ),
            content = content,
        )
    }
}
