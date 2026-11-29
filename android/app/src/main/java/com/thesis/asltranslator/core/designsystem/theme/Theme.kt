package com.thesis.asltranslator.core.designsystem.theme

import android.app.Activity
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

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
    val view = LocalView.current

    // Keep system status/navigation bar icons readable when switching between Dark and Light mode
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !darkTheme
            controller.isAppearanceLightNavigationBars = !darkTheme
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AslTranslatorTypography,
        content = content
    )
}
