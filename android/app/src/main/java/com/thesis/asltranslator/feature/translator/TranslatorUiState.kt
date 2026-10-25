package com.thesis.asltranslator.feature.translator

import androidx.compose.runtime.Immutable
import com.thesis.asltranslator.core.model.TranslationDirection

@Immutable
data class TranslatorUiState(
    val direction: TranslationDirection = TranslationDirection.SIGN_TO_TEXT,
    val isDarkTheme: Boolean = true,
    val isFrontCamera: Boolean = false,
    val isTorchEnabled: Boolean = false,
    val isSettingsOpen: Boolean = false,
    val confidenceThresholdPct: Int = 80,
    val recognizedText: String = "",
    val textToSignInput: String = ""
)

sealed interface TranslatorUiEvent {
    data class SelectDirection(val direction: TranslationDirection) : TranslatorUiEvent
    data object ToggleTorch : TranslatorUiEvent
    data object FlipCamera : TranslatorUiEvent
    data object OpenSettings : TranslatorUiEvent
    data object DismissBottomSheet : TranslatorUiEvent
    data class UpdateConfidenceThreshold(val pct: Int) : TranslatorUiEvent
    data class UpdateTextToSignInput(val text: String) : TranslatorUiEvent
}
