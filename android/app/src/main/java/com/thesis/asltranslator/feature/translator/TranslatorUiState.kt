package com.thesis.asltranslator.feature.translator

import androidx.compose.runtime.Immutable
import com.thesis.asltranslator.core.model.TranslationDirection

@Immutable
data class TranslatorUiState(
    val direction: TranslationDirection = TranslationDirection.SIGN_TO_TEXT,
    val isDarkTheme: Boolean = true,
    val recognizedText: String = "",
    val textToSignInput: String = ""
)

sealed interface TranslatorUiEvent {
    data class SelectDirection(val direction: TranslationDirection) : TranslatorUiEvent
    data class UpdateTextToSignInput(val text: String) : TranslatorUiEvent
}
