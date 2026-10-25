package com.thesis.asltranslator.feature.translator.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material.icons.filled.VideocamOff
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.unit.dp
import com.thesis.asltranslator.core.designsystem.component.GlassIconButton
import com.thesis.asltranslator.core.designsystem.component.StatusPill
import com.thesis.asltranslator.core.designsystem.theme.ElectricCyan
import com.thesis.asltranslator.core.designsystem.theme.JointActiveGreen
import com.thesis.asltranslator.core.designsystem.theme.WarningAmber
import com.thesis.asltranslator.core.designsystem.theme.WarningRed
import com.thesis.asltranslator.core.model.TranslationDirection
import com.thesis.asltranslator.feature.translator.ActiveBottomSheet
import com.thesis.asltranslator.feature.translator.TranslatorUiEvent
import com.thesis.asltranslator.feature.translator.TranslatorUiState

@Composable
fun TopMinimalChrome(
    uiState: TranslatorUiState,
    onEvent: (TranslatorUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val flipRotation by animateFloatAsState(
        targetValue = if (uiState.isFrontCamera) 180f else 0f,
        animationSpec = tween(durationMillis = 350),
        label = "cameraFlipRotation"
    )

    val statusLabel = when {
        !uiState.isCameraActive -> "Privacy Shutter"
        uiState.direction == TranslationDirection.SIGN_TO_TEXT -> "SignLive • Demo"
        else -> "SignSynth • Demo"
    }

    val telemetryText = when {
        !uiState.isCameraActive -> "OFFLINE"
        uiState.direction == TranslationDirection.SIGN_TO_TEXT ->
            "${uiState.activeDemoScenario.latencyMs}ms • ${uiState.activeDemoScenario.fps}fps"
        else -> "${uiState.supportedTokensCount}/${uiState.tokenizedSigns.size} SIGNS"
    }

    val statusDotColor = when {
        !uiState.isCameraActive -> WarningRed
        uiState.direction == TranslationDirection.SIGN_TO_TEXT && uiState.isConfidenceBelowThreshold -> WarningAmber
        uiState.direction == TranslationDirection.SIGN_TO_TEXT -> JointActiveGreen
        else -> ElectricCyan
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusPill(
                label = statusLabel,
                telemetryText = telemetryText,
                indicatorColor = statusDotColor,
                isDarkTheme = uiState.isDarkTheme
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(
                    icon = if (uiState.isTorchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                    contentDesc = "Toggle Torch",
                    onClick = { onEvent(TranslatorUiEvent.ToggleTorch) },
                    isDarkTheme = uiState.isDarkTheme,
                    isActive = uiState.isTorchEnabled,
                    activeTint = WarningAmber
                )

                GlassIconButton(
                    icon = Icons.Default.Cameraswitch,
                    contentDesc = "Flip Camera",
                    onClick = { onEvent(TranslatorUiEvent.FlipCamera) },
                    isDarkTheme = uiState.isDarkTheme,
                    isActive = uiState.isFrontCamera,
                    modifier = Modifier.rotate(flipRotation)
                )

                GlassIconButton(
                    icon = if (uiState.isDarkTheme) Icons.Default.LightMode else Icons.Default.DarkMode,
                    contentDesc = "Toggle Theme",
                    onClick = { onEvent(TranslatorUiEvent.ToggleTheme) },
                    isDarkTheme = uiState.isDarkTheme
                )
            }
        }

        // Secondary compact quick-access row for Thesis Sheets & Camera Privacy Shutter
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                GlassIconButton(
                    icon = if (uiState.isCameraActive) Icons.Default.Videocam else Icons.Default.VideocamOff,
                    contentDesc = "Toggle Camera Privacy Shutter",
                    onClick = { onEvent(TranslatorUiEvent.ToggleCameraActive) },
                    isDarkTheme = uiState.isDarkTheme,
                    isActive = !uiState.isCameraActive,
                    activeTint = WarningRed
                )

                GlassIconButton(
                    icon = Icons.AutoMirrored.Filled.MenuBook,
                    contentDesc = "Open Fixed ASL Vocabulary Sheet",
                    onClick = {
                        onEvent(TranslatorUiEvent.OpenBottomSheet(ActiveBottomSheet.VOCABULARY))
                    },
                    isDarkTheme = uiState.isDarkTheme,
                    isActive = uiState.activeSheet == ActiveBottomSheet.VOCABULARY
                )

                GlassIconButton(
                    icon = Icons.Default.History,
                    contentDesc = "Open Bilingual Session Log Sheet",
                    onClick = {
                        onEvent(TranslatorUiEvent.OpenBottomSheet(ActiveBottomSheet.HISTORY))
                    },
                    isDarkTheme = uiState.isDarkTheme,
                    isActive = uiState.activeSheet == ActiveBottomSheet.HISTORY
                )

                GlassIconButton(
                    icon = Icons.Default.Tune,
                    contentDesc = "Open Optics and Calibration Settings Sheet",
                    onClick = {
                        onEvent(TranslatorUiEvent.OpenBottomSheet(ActiveBottomSheet.SETTINGS))
                    },
                    isDarkTheme = uiState.isDarkTheme,
                    isActive = uiState.activeSheet == ActiveBottomSheet.SETTINGS
                )
            }
        }
    }
}
