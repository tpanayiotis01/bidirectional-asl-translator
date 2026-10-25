package com.thesis.asltranslator.feature.translator

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class TranslatorViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(TranslatorUiState())
    val uiState: StateFlow<TranslatorUiState> = _uiState.asStateFlow()

    fun onEvent(event: TranslatorUiEvent) {
        when (event) {
            is TranslatorUiEvent.SelectDirection -> {
                _uiState.update { it.copy(direction = event.direction) }
            }

            TranslatorUiEvent.ToggleTorch -> {
                _uiState.update { state ->
                    if (state.isFrontCamera) state
                    else state.copy(isTorchEnabled = !state.isTorchEnabled)
                }
            }

            TranslatorUiEvent.FlipCamera -> {
                _uiState.update { state ->
                    val nextFront = !state.isFrontCamera
                    state.copy(
                        isFrontCamera = nextFront,
                        isTorchEnabled = if (nextFront) false else state.isTorchEnabled
                    )
                }
            }

            TranslatorUiEvent.OpenSettings -> {
                _uiState.update { it.copy(isSettingsOpen = true) }
            }

            TranslatorUiEvent.DismissBottomSheet -> {
                _uiState.update { it.copy(isSettingsOpen = false) }
            }

            is TranslatorUiEvent.UpdateConfidenceThreshold -> {
                _uiState.update { it.copy(confidenceThresholdPct = event.pct) }
            }

            is TranslatorUiEvent.UpdateTextToSignInput -> {
                _uiState.update { it.copy(textToSignInput = event.text) }
            }
        }
    }
}
