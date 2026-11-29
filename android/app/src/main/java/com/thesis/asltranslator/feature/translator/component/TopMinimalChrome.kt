package com.thesis.asltranslator.feature.translator.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ViewInAr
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

    val isSignToText = uiState.direction == TranslationDirection.SIGN_TO_TEXT
    val showCameraControls = isSignToText || uiState.isArCameraInTextToSign

    // 1. Compute top-left status pill label, telemetry text, and indicator color for the active mode
    val statusLabel: String
    val telemetryText: String
    val statusDotColor = if (isSignToText) {
        statusLabel = uiState.captureStateLabel
        telemetryText = when {
            uiState.lastLatencyMs > 0L && uiState.fps > 0 -> "${uiState.lastLatencyMs} ms • ${uiState.fps} FPS"
            uiState.fps > 0 -> "${uiState.fps} FPS"
            else -> if (uiState.isFrontCamera) "Front Lens" else "Rear Lens"
        }
        when (uiState.captureStateLabel) {
            "RECORDING" -> WarningRed
            "TRANSLATING" -> ElectricCyan
            else -> JointActiveGreen
        }
    } else {
        statusLabel = if (uiState.isArCameraInTextToSign) "AR VIEW" else "STAGE"
        telemetryText = if (uiState.arSignFrames.isNotEmpty()) {
            "${uiState.arMatchedGlosses.size} sign(s) • ${uiState.animationSpeed.label}"
        } else {
            if (uiState.isArCameraInTextToSign) "Camera On" else "Camera Off"
        }
        ElectricCyan
    }

    // 2. Render status pill (width-constrained) alongside full-size top-right icon controls
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            StatusPill(
                label = statusLabel,
                telemetryText = telemetryText,
                indicatorColor = statusDotColor,
                isDarkTheme = uiState.isDarkTheme
            )
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // In Text -> Sign mode, offer a clean one-tap AR Camera toggle over the Hologram Stage
            if (!isSignToText) {
                GlassIconButton(
                    icon = Icons.Default.ViewInAr,
                    contentDesc = if (uiState.isArCameraInTextToSign) "Switch to Hologram Stage" else "Enable AR Camera",
                    onClick = { onEvent(TranslatorUiEvent.ToggleTextToSignArCamera) },
                    isDarkTheme = uiState.isDarkTheme,
                    isActive = uiState.isArCameraInTextToSign,
                    activeTint = ElectricCyan
                )
            }

            // Flash toggle (rear lens in Sign -> Text only)
            if (isSignToText && !uiState.isFrontCamera) {
                GlassIconButton(
                    icon = if (uiState.isTorchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                    contentDesc = "Toggle Flash",
                    onClick = { onEvent(TranslatorUiEvent.ToggleTorch) },
                    isDarkTheme = uiState.isDarkTheme,
                    isActive = uiState.isTorchEnabled,
                    activeTint = WarningAmber
                )
            }

            // Flip Front/Back Camera (only shown while the camera feed is active)
            if (showCameraControls) {
                GlassIconButton(
                    icon = Icons.Default.Cameraswitch,
                    contentDesc = "Flip Camera",
                    onClick = { onEvent(TranslatorUiEvent.FlipCamera) },
                    isDarkTheme = uiState.isDarkTheme,
                    isActive = uiState.isFrontCamera,
                    modifier = Modifier.rotate(flipRotation)
                )
            }

            // Settings sheet toggle
            GlassIconButton(
                icon = Icons.Default.Settings,
                contentDesc = "Open Settings",
                onClick = { onEvent(TranslatorUiEvent.OpenSettings) },
                isDarkTheme = uiState.isDarkTheme
            )
        }
    }
}
