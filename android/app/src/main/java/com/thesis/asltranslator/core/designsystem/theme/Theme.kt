package com.thesis.asltranslator.core.designsystem.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

private val ObsidianDarkColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = ObsidianDeepCanvas,
    primaryContainer = ElectricCyan,
    secondary = JointActiveGreen,
    tertiary = SpeechBlue,
    background = ObsidianDeepCanvas,
    surface = ObsidianSurface,
    surfaceVariant = ObsidianSurfaceContainer,
    onBackground = OnObsidianPrimary,
    onSurface = OnObsidianPrimary,
    onSurfaceVariant = OnObsidianSecondary,
    error = WarningRed
)

private val CeramicLightColorScheme = lightColorScheme(
    primary = SpeechBlue,
    onPrimary = CeramicLightSurface,
    primaryContainer = ElectricCyan,
    secondary = JointActiveGreen,
    tertiary = SpeechBlue,
    background = CeramicLightCanvas,
    surface = CeramicLightSurface,
    surfaceVariant = CeramicLightSurfaceContainer,
    onBackground = OnCeramicPrimary,
    onSurface = OnCeramicPrimary,
    onSurfaceVariant = OnCeramicSecondary,
    error = WarningRed
)

@Composable
fun AslTranslatorTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) ObsidianDarkColorScheme else CeramicLightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AslTranslatorTypography,
        content = content
    )
}
