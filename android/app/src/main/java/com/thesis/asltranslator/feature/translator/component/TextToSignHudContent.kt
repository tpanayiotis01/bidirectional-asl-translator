package com.thesis.asltranslator.feature.translator.component

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassBorderDim
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassRecessed
import com.thesis.asltranslator.core.designsystem.theme.ElectricCyan
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassBorderDim
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassRecessed
import com.thesis.asltranslator.feature.translator.TranslatorUiEvent
import com.thesis.asltranslator.feature.translator.TranslatorUiState

@Composable
fun TextToSignHudContent(
    uiState: TranslatorUiState,
    onEvent: (TranslatorUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val focusManager = LocalFocusManager.current

    OutlinedTextField(
        value = uiState.textToSignInput,
        onValueChange = { onEvent(TranslatorUiEvent.UpdateTextToSignInput(it)) },
        modifier = modifier.fillMaxWidth(),
        placeholder = {
            Text(
                text = "Type text to translate...",
                style = MaterialTheme.typography.bodyLarge
            )
        },
        singleLine = false,
        maxLines = 4,
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(
            capitalization = KeyboardCapitalization.Sentences,
            autoCorrectEnabled = true,
            keyboardType = KeyboardType.Text,
            imeAction = ImeAction.Done
        ),
        keyboardActions = KeyboardActions(
            onDone = { focusManager.clearFocus() }
        ),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = ElectricCyan,
            unfocusedBorderColor = if (uiState.isDarkTheme) ObsidianGlassBorderDim else CeramicGlassBorderDim,
            focusedContainerColor = if (uiState.isDarkTheme) ObsidianGlassRecessed else CeramicGlassRecessed,
            unfocusedContainerColor = if (uiState.isDarkTheme) ObsidianGlassRecessed else CeramicGlassRecessed
        )
    )
}
