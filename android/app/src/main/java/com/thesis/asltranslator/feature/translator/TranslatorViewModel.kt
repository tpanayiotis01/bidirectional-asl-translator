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

            is TranslatorUiEvent.UpdateTextToSignInput -> {
                _uiState.update { it.copy(textToSignInput = event.text) }
            }
        }
    }
}
