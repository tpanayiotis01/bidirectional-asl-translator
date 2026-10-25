package com.thesis.asltranslator.feature.translator.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.Settings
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

    val statusDotColor = if (uiState.direction == TranslationDirection.SIGN_TO_TEXT) {
        JointActiveGreen
    } else {
        ElectricCyan
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        StatusPill(
            label = uiState.direction.label,
            telemetryText = if (uiState.isFrontCamera) "Front Lens" else "Rear Lens",
            indicatorColor = statusDotColor,
            isDarkTheme = uiState.isDarkTheme
        )

        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Flash Toggle (Torch) — available on rear lens
            if (!uiState.isFrontCamera) {
                GlassIconButton(
                    icon = if (uiState.isTorchEnabled) Icons.Default.FlashOn else Icons.Default.FlashOff,
                    contentDesc = "Toggle Flash",
                    onClick = { onEvent(TranslatorUiEvent.ToggleTorch) },
                    isDarkTheme = uiState.isDarkTheme,
                    isActive = uiState.isTorchEnabled,
                    activeTint = WarningAmber
                )
            }

            // Flip Front/Back Camera
            GlassIconButton(
                icon = Icons.Default.Cameraswitch,
                contentDesc = "Flip Camera",
                onClick = { onEvent(TranslatorUiEvent.FlipCamera) },
                isDarkTheme = uiState.isDarkTheme,
                isActive = uiState.isFrontCamera,
                modifier = Modifier.rotate(flipRotation)
            )

            // Settings Sheet Toggle
            GlassIconButton(
                icon = Icons.Default.Settings,
                contentDesc = "Open Settings",
                onClick = { onEvent(TranslatorUiEvent.OpenSettings) },
                isDarkTheme = uiState.isDarkTheme
            )
        }
    }
}
