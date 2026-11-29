package com.thesis.asltranslator.feature.translator.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.FiberManualRecord
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.thesis.asltranslator.core.designsystem.theme.ElectricCyan
import com.thesis.asltranslator.core.designsystem.theme.ObsidianDeepCanvas
import com.thesis.asltranslator.core.designsystem.theme.WarningAmber
import com.thesis.asltranslator.core.designsystem.theme.WarningRed
import com.thesis.asltranslator.feature.translator.TranslationTextScale
import com.thesis.asltranslator.feature.translator.TranslatorUiEvent
import com.thesis.asltranslator.feature.translator.TranslatorUiState

@Composable
fun SignToTextHudContent(
    uiState: TranslatorUiState,
    onEvent: (TranslatorUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val textStyle = when (uiState.textScale) {
        TranslationTextScale.NORMAL -> MaterialTheme.typography.headlineSmall
        TranslationTextScale.LARGE -> MaterialTheme.typography.headlineMedium
        TranslationTextScale.EXTRA_LARGE -> MaterialTheme.typography.headlineLarge
    }

    val displayText = when {
        uiState.isRecordingSign -> "Recording gesture... (${uiState.recordedFrameCount} frames)"
        uiState.isTranslatingSign -> "Translating ${uiState.recordedFrameCount} frames..."
        uiState.recognizedText.isNotBlank() -> uiState.recognizedText
        uiState.hasCameraPermission -> "Tap 'Start Recording Sign' below, sign in frame, then tap 'Stop & Translate'."
        else -> "Grant camera permission to begin live ASL translation."
    }

    val isActiveOutput = !uiState.isRecordingSign && !uiState.isTranslatingSign && uiState.recognizedText.isNotBlank()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Header displays confidence (%) and inference latency when a translation is available
            Text(
                text = when {
                    uiState.lastLatencyMs > 0L && uiState.confidencePct > 0 ->
                        "TRANSLATION OUTPUT • ${uiState.confidencePct}% • ${uiState.lastLatencyMs} MS"
                    uiState.lastLatencyMs > 0L ->
                        "TRANSLATION OUTPUT • ${uiState.lastLatencyMs} MS"
                    else -> "TRANSLATION OUTPUT"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isActiveOutput) {
                    IconButton(
                        onClick = { onEvent(TranslatorUiEvent.SpeakRecognizedText) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.RecordVoiceOver,
                            contentDescription = "Speak Translation",
                            tint = ElectricCyan,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                IconButton(
                    onClick = { onEvent(TranslatorUiEvent.ToggleTts) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = if (uiState.isTtsEnabled) {
                            Icons.AutoMirrored.Filled.VolumeUp
                        } else {
                            Icons.AutoMirrored.Filled.VolumeOff
                        },
                        contentDescription = if (uiState.isTtsEnabled) "Mute Auto-Speech" else "Enable Auto-Speech",
                        tint = if (uiState.isTtsEnabled) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }

                if (isActiveOutput) {
                    IconButton(
                        onClick = { onEvent(TranslatorUiEvent.ClearRecognizedText) },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Clear,
                            contentDescription = "Clear Translation",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }

        Text(
            text = displayText,
            style = textStyle,
            color = when {
                uiState.isRecordingSign -> WarningRed
                uiState.isTranslatingSign -> WarningAmber
                isActiveOutput -> MaterialTheme.colorScheme.onSurface
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
        )

        if (!uiState.isRecordingSign && !uiState.isTranslatingSign && uiState.detectedKeywords.isNotEmpty()) {
            Text(
                text = "Key signs: ${uiState.detectedKeywords.joinToString(", ")}",
                style = MaterialTheme.typography.labelMedium,
                color = ElectricCyan
            )
        }

        val buttonContainerColor: Color
        val buttonContentColor: Color
        val buttonIcon = when {
            uiState.isTranslatingSign -> {
                buttonContainerColor = WarningAmber.copy(alpha = 0.25f)
                buttonContentColor = WarningAmber
                Icons.Default.HourglassTop
            }
            uiState.isRecordingSign -> {
                buttonContainerColor = WarningRed
                buttonContentColor = Color.White
                Icons.Default.Stop
            }
            else -> {
                buttonContainerColor = ElectricCyan
                buttonContentColor = ObsidianDeepCanvas
                Icons.Default.FiberManualRecord
            }
        }
        val buttonLabel = when {
            uiState.isTranslatingSign -> "Translating..."
            uiState.isRecordingSign -> "Stop & Translate (${uiState.recordedFrameCount}f)"
            else -> "Start Recording Sign"
        }

        Button(
            onClick = { onEvent(TranslatorUiEvent.ToggleSignRecording) },
            enabled = uiState.hasCameraPermission && !uiState.isTranslatingSign,
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = buttonContainerColor,
                contentColor = buttonContentColor,
                disabledContainerColor = WarningAmber.copy(alpha = 0.25f),
                disabledContentColor = WarningAmber
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = buttonIcon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = buttonLabel,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
            )
        }
    }
}
