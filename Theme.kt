package com.commandcentre.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val Teal = Color(0xFF4FD1C5)
val Amber = Color(0xFFF6AD55)
val Rose = Color(0xFFF56565)
val Violet = Color(0xFF9F7AEA)
val Sky = Color(0xFF63B3ED)
val Mint = Color(0xFF68D391)
val Ink = Color(0xFF0B1020)

private val CommandColors = darkColorScheme(
    primary = Teal,
    onPrimary = Color(0xFF00201D),
    primaryContainer = Color(0xFF12403C),
    onPrimaryContainer = Color(0xFFB8F5EE),
    secondary = Amber,
    onSecondary = Color(0xFF2B1700),
    secondaryContainer = Color(0xFF3A2A12),
    onSecondaryContainer = Color(0xFFFFDDB3),
    tertiary = Violet,
    error = Rose,
    background = Ink,
    onBackground = Color(0xFFE6EAF2),
    surface = Ink,
    onSurface = Color(0xFFE6EAF2),
    surfaceVariant = Color(0xFF1C2540),
    onSurfaceVariant = Color(0xFF9AA4BC),
    surfaceContainerLowest = Color(0xFF080C18),
    surfaceContainerLow = Color(0xFF0F1526),
    surfaceContainer = Color(0xFF111829),
    surfaceContainerHigh = Color(0xFF161E33),
    surfaceContainerHighest = Color(0xFF182136),
    outline = Color(0xFF3A4560),
    outlineVariant = Color(0xFF263049),
)

@Composable
fun CommandTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = CommandColors, content = content)
}

fun priorityColor(p: Int): Color = when (p) {
    2 -> Rose
    1 -> Amber
    else -> Sky
}

fun priorityLabel(p: Int): String = when (p) {
    2 -> "High"
    1 -> "Medium"
    else -> "Low"
}
