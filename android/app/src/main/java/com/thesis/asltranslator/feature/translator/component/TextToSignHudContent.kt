package com.thesis.asltranslator.feature.translator.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.thesis.asltranslator.core.designsystem.component.TelemetryBadge
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassBorderDim
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassRecessed
import com.thesis.asltranslator.core.designsystem.theme.ElectricCyan
import com.thesis.asltranslator.core.designsystem.theme.JointActiveGreen
import com.thesis.asltranslator.core.designsystem.theme.ObsidianDeepCanvas
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassBorderDim
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassRecessed
import com.thesis.asltranslator.core.designsystem.theme.WarningAmber
import com.thesis.asltranslator.core.designsystem.theme.WarningRed
import com.thesis.asltranslator.core.model.TokenSupportStatus
import com.thesis.asltranslator.feature.translator.TranslatorUiEvent
import com.thesis.asltranslator.feature.translator.TranslatorUiState

@Composable
fun TextToSignHudContent(
    uiState: TranslatorUiState,
    onEvent: (TranslatorUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val hasOov = uiState.oovTokens.isNotEmpty()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header: Sign Token Flow Status + Supported/OOV Telemetry Badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "SIGN TOKEN FLOW TIMELINE",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            TelemetryBadge(
                text = if (hasOov) {
                    "${uiState.oovTokens.size} OOV UNSUPPORTED"
                } else {
                    "${uiState.supportedTokensCount} SUPPORTED SIGNS"
                },
                accentColor = if (hasOov) WarningAmber else ElectricCyan
            )
        }

        // Tokenized Gloss Flow Chips
        if (uiState.tokenizedSigns.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(if (uiState.isDarkTheme) ObsidianGlassRecessed else CeramicGlassRecessed)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "Type a phrase or tap a quick conversational chip below to generate ASL gloss tokens.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                uiState.tokenizedSigns.forEachIndexed { idx, token ->
                    val isCurrent = idx == uiState.activeSignTokenIndex
                    val isOov = token.status == TokenSupportStatus.OUT_OF_VOCABULARY

                    val chipColor = when {
                        isOov -> WarningRed
                        isCurrent -> JointActiveGreen
                        else -> ElectricCyan
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                chipColor.copy(alpha = if (isCurrent) 0.24f else 0.12f)
                            )
                            .border(
                                width = if (isCurrent) 1.5.dp else 1.dp,
                                color = chipColor.copy(alpha = if (isCurrent) 0.9f else 0.45f),
                                shape = RoundedCornerShape(12.dp)
                            )
                            .clickable { onEvent(TranslatorUiEvent.SelectTokenAtIndex(idx)) }
                            .padding(horizontal = 11.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = if (isOov) "${token.gloss} (OOV)" else token.gloss,
                                style = MaterialTheme.typography.labelMedium,
                                color = chipColor
                            )
                        }
                    }
                }
            }
        }

        // Transparent Out-Of-Vocabulary (OOV) Warning Banner (Core Requirement 1B)
        if (hasOov) {
            val oovList = uiState.oovTokens.joinToString(", ") { "\"${it.rawText}\"" }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(WarningRed.copy(alpha = 0.14f))
                    .border(1.dp, WarningRed.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = WarningRed,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Unsupported vocabulary ($oovList): outside fixed 20-sign thesis lexicon.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Playback Bar: Play/Pause, Step, Replay & Speed Selector (0.75x / 1.0x / 1.5x)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(if (uiState.isDarkTheme) ObsidianGlassRecessed else CeramicGlassRecessed)
                .border(
                    1.dp,
                    if (uiState.isDarkTheme) ObsidianGlassBorderDim else CeramicGlassBorderDim,
                    RoundedCornerShape(16.dp)
                )
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(ElectricCyan)
                        .semantics { contentDescription = "Play or Pause ASL Synthesis" }
                        .clickable { onEvent(TranslatorUiEvent.ToggleSynthesisPlayback) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (uiState.isPlayingSynthesis) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = ObsidianDeepCanvas,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = { onEvent(TranslatorUiEvent.StepNextSignToken) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.SkipNext,
                        contentDescription = "Next Sign Token",
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(
                    onClick = { onEvent(TranslatorUiEvent.ReplaySynthesis) },
                    modifier = Modifier.size(32.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Replay,
                        contentDescription = "Replay Sign Sequence",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            // Speed Selector Pills
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(0.75f, 1.0f, 1.5f).forEach { speed ->
                    val selected = uiState.playbackSpeed == speed
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(
                                if (selected) ElectricCyan.copy(alpha = 0.22f) else Color.Transparent
                            )
                            .border(
                                width = 1.dp,
                                color = if (selected) ElectricCyan else Color.Transparent,
                                shape = CircleShape
                            )
                            .clickable { onEvent(TranslatorUiEvent.SelectPlaybackSpeed(speed)) }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "${speed}x",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (selected) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Quick Action Conversational Pills
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            uiState.quickActionPhrases.forEach { phrase ->
                val isSelected = uiState.textToSignInput.equals(phrase, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (isSelected) {
                                ElectricCyan.copy(alpha = 0.20f)
                            } else if (uiState.isDarkTheme) {
                                ObsidianGlassRecessed
                            } else {
                                CeramicGlassRecessed
                            }
                        )
                        .border(
                            width = 1.dp,
                            color = if (isSelected) ElectricCyan else ObsidianGlassBorderDim,
                            shape = CircleShape
                        )
                        .clickable { onEvent(TranslatorUiEvent.SelectQuickPhrase(phrase)) }
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = phrase,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isSelected) ElectricCyan else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Recessed Frosted Text Input Well + Log Turn Action
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = uiState.textToSignInput,
                onValueChange = { onEvent(TranslatorUiEvent.UpdateTextToSignInput(it)) },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        text = "Enter phrase to map to fixed ASL vocabulary...",
                        style = MaterialTheme.typography.bodyMedium
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
                trailingIcon = {
                    if (uiState.textToSignInput.isNotEmpty()) {
                        IconButton(
                            onClick = { onEvent(TranslatorUiEvent.ClearTextToSignInput) }
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Clear Input Text",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = if (uiState.isDarkTheme) ObsidianGlassBorderDim else CeramicGlassBorderDim,
                    focusedContainerColor = if (uiState.isDarkTheme) ObsidianGlassRecessed else CeramicGlassRecessed,
                    unfocusedContainerColor = if (uiState.isDarkTheme) ObsidianGlassRecessed else CeramicGlassRecessed
                )
            )

            OutlinedButton(
                onClick = { onEvent(TranslatorUiEvent.LogCurrentTurn) },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.BookmarkAdd,
                    contentDescription = "Save Turn to Session Log",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
