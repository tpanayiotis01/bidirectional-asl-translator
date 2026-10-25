package com.thesis.asltranslator.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.thesis.asltranslator.core.designsystem.theme.ElectricCyan
import com.thesis.asltranslator.core.designsystem.theme.JointActiveGreen
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassBorderDim
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassRecessed
import com.thesis.asltranslator.feature.translator.TranslatorUiEvent
import com.thesis.asltranslator.feature.translator.TranslatorUiState
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    uiState: TranslatorUiState,
    onEvent: (TranslatorUiEvent) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = { onEvent(TranslatorUiEvent.DismissBottomSheet) },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column {
                Text(
                    text = "SETTINGS & CALIBRATION",
                    style = MaterialTheme.typography.labelSmall,
                    color = ElectricCyan
                )
                Text(
                    text = "Camera & Translation Settings",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // Camera Lens Toggle
            SettingToggleRow(
                title = "Front Camera",
                subtitle = if (uiState.isFrontCamera) {
                    "Front selfie lens active"
                } else {
                    "Rear RGB lens active"
                },
                checked = uiState.isFrontCamera,
                isDarkTheme = uiState.isDarkTheme,
                onCheckedChange = { onEvent(TranslatorUiEvent.FlipCamera) }
            )

            // Flash / Torch Toggle (only for rear camera)
            if (!uiState.isFrontCamera) {
                SettingToggleRow(
                    title = "Camera Flash / Torch",
                    subtitle = if (uiState.isTorchEnabled) "Flash is ON" else "Flash is OFF",
                    checked = uiState.isTorchEnabled,
                    isDarkTheme = uiState.isDarkTheme,
                    onCheckedChange = { onEvent(TranslatorUiEvent.ToggleTorch) }
                )
            }

            // Confidence Threshold Slider
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        if (uiState.isDarkTheme) ObsidianGlassRecessed else MaterialTheme.colorScheme.surfaceVariant
                    )
                    .border(1.dp, ObsidianGlassBorderDim, RoundedCornerShape(18.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Sign Detection Confidence",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${uiState.confidenceThresholdPct}%",
                        style = MaterialTheme.typography.labelLarge,
                        color = JointActiveGreen
                    )
                }

                Text(
                    text = "Minimum confidence threshold for recognizing ASL gestures.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Slider(
                    value = uiState.confidenceThresholdPct.toFloat(),
                    onValueChange = {
                        onEvent(TranslatorUiEvent.UpdateConfidenceThreshold(it.roundToInt()))
                    },
                    valueRange = 50f..95f,
                    colors = SliderDefaults.colors(
                        thumbColor = ElectricCyan,
                        activeTrackColor = ElectricCyan
                    )
                )
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    isDarkTheme: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(
                if (isDarkTheme) ObsidianGlassRecessed else MaterialTheme.colorScheme.surfaceVariant
            )
            .border(1.dp, ObsidianGlassBorderDim, RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = ElectricCyan,
                checkedTrackColor = ElectricCyan.copy(alpha = 0.30f)
            )
        )
    }
}
