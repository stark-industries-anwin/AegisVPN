package com.aegisvpn.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val AegisDarkColorScheme = darkColorScheme(
    primary = EmeraldPrimary,
    onPrimary = ObsidianBg,
    primaryContainer = EmeraldGlow,
    onPrimaryContainer = EmeraldPrimary,
    secondary = CyanAccent,
    onSecondary = ObsidianBg,
    secondaryContainer = CyanGlow,
    onSecondaryContainer = CyanAccent,
    tertiary = AmberConnecting,
    background = ObsidianBg,
    onBackground = TextPrimary,
    surface = ObsidianSurface,
    onSurface = TextPrimary,
    surfaceVariant = ObsidianCard,
    onSurfaceVariant = TextSecondary,
    outline = ObsidianBorder,
    outlineVariant = ObsidianBorderSubtle,
    error = RoseError,
    onError = ObsidianBg
)

@Composable
fun AegisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = AegisDarkColorScheme,
        typography = AegisTypography,
        content = content
    )
}
