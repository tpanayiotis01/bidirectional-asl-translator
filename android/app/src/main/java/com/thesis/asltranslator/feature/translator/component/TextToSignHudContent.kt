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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassBorderDim
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassRecessed
import com.thesis.asltranslator.core.designsystem.theme.ElectricCyan
import com.thesis.asltranslator.core.designsystem.theme.ObsidianDeepCanvas
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassBorderDim
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassRecessed
import com.thesis.asltranslator.core.designsystem.theme.WarningAmber
import com.thesis.asltranslator.core.designsystem.theme.WarningRed
import com.thesis.asltranslator.feature.translator.TranslatorUiEvent
import com.thesis.asltranslator.feature.translator.TranslatorUiState

@Composable
fun TextToSignHudContent(
    uiState: TranslatorUiState,
    onEvent: (TranslatorUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current
    val hasPlayback = uiState.arSignFrames.isNotEmpty()
    val accentColor = MaterialTheme.colorScheme.primary

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 1. Native keyboard input paired with Speech-to-Text mic & clear actions
        OutlinedTextField(
            value = uiState.textToSignInput,
            onValueChange = { onEvent(TranslatorUiEvent.UpdateTextToSignInput(it)) },
            modifier = Modifier.fillMaxWidth(),
            placeholder = {
                Text(
                    text = if (uiState.isListeningSpeech) "Listening..." else "Type or speak English...",
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            trailingIcon = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (uiState.textToSignInput.isNotEmpty() || hasPlayback) {
                        IconButton(onClick = { onEvent(TranslatorUiEvent.ClearTextToSign) }) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = "Clear Text",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    IconButton(onClick = { onEvent(TranslatorUiEvent.ToggleSpeechInput) }) {
                        Icon(
                            imageVector = if (uiState.isListeningSpeech) Icons.Default.Stop else Icons.Default.Mic,
                            contentDescription = if (uiState.isListeningSpeech) "Stop Listening" else "Speak English",
                            tint = if (uiState.isListeningSpeech) WarningRed else accentColor
                        )
                    }
                }
            },
            singleLine = false,
            maxLines = 3,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences,
                autoCorrectEnabled = true,
                keyboardType = KeyboardType.Text,
                imeAction = ImeAction.Done
            ),
            keyboardActions = KeyboardActions(
                onDone = {
                    focusManager.clearFocus()
                    onEvent(TranslatorUiEvent.SubmitTextToSign)
                }
            ),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = ElectricCyan,
                unfocusedBorderColor = if (uiState.isDarkTheme) ObsidianGlassBorderDim else CeramicGlassBorderDim,
                focusedContainerColor = if (uiState.isDarkTheme) ObsidianGlassRecessed else CeramicGlassRecessed,
                unfocusedContainerColor = if (uiState.isDarkTheme) ObsidianGlassRecessed else CeramicGlassRecessed
            )
        )

        // 2. Honest feedback on matched ASL glosses and any words outside the 29-entry lexicon
        if (uiState.arMatchedGlosses.isNotEmpty()) {
            Text(
                text = "ASL Gloss: ${uiState.arMatchedGlosses.joinToString("  →  ")}",
                style = MaterialTheme.typography.labelMedium,
                color = accentColor
            )
        }
        if (uiState.arUnmatchedWords.isNotEmpty()) {
            Text(
                text = "Not in lexicon: ${uiState.arUnmatchedWords.joinToString(", ")}",
                style = MaterialTheme.typography.labelSmall,
                color = WarningAmber
            )
        }

        // 3. Translate & Replay actions
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    focusManager.clearFocus()
                    onEvent(TranslatorUiEvent.SubmitTextToSign)
                },
                enabled = uiState.textToSignInput.isNotBlank(),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = ObsidianDeepCanvas
                ),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Sign in AR",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                )
            }

            if (hasPlayback) {
                OutlinedButton(
                    onClick = { onEvent(TranslatorUiEvent.ReplaySignAnimation) },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = accentColor)
                ) {
                    Icon(
                        imageVector = Icons.Default.Replay,
                        contentDescription = "Replay Sign",
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Replay",
                        color = accentColor,
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}
