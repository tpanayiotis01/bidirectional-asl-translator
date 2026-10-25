package com.thesis.asltranslator.feature.translator

import androidx.lifecycle.ViewModel
import com.thesis.asltranslator.core.model.SessionLogEntry
import com.thesis.asltranslator.core.model.TokenSupportStatus
import com.thesis.asltranslator.core.model.TranslationDirection
import com.thesis.asltranslator.data.repository.FixedVocabularyRepository
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class TranslatorViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(TranslatorUiState())
    val uiState: StateFlow<TranslatorUiState> = _uiState.asStateFlow()

    private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm:ss")

    fun onEvent(event: TranslatorUiEvent) {
        when (event) {
            is TranslatorUiEvent.SelectDirection -> {
                _uiState.update { it.copy(direction = event.direction) }
            }

            TranslatorUiEvent.ToggleTheme -> {
                _uiState.update { it.copy(isDarkTheme = !it.isDarkTheme) }
            }

            TranslatorUiEvent.ToggleHighContrast -> {
                _uiState.update { it.copy(highContrastBorder = !it.highContrastBorder) }
            }

            TranslatorUiEvent.ToggleCameraActive -> {
                _uiState.update { state ->
                    val nextActive = !state.isCameraActive
                    state.copy(
                        isCameraActive = nextActive,
                        isTorchEnabled = if (!nextActive) false else state.isTorchEnabled
                    )
                }
            }

            TranslatorUiEvent.FlipCamera -> {
                _uiState.update { state ->
                    val nextFront = !state.isFrontCamera
                    state.copy(
                        isFrontCamera = nextFront,
                        isTorchEnabled = if (nextFront) false else state.isTorchEnabled,
                        snackbarMessage = if (nextFront) {
                            "Front camera selected (landmarks mirrored)"
                        } else {
                            "Rear camera selected"
                        }
                    )
                }
            }

            TranslatorUiEvent.ToggleTorch -> {
                _uiState.update { state ->
                    if (!state.isCameraActive) {
                        state.copy(snackbarMessage = "Enable camera first to use flashlight")
                    } else if (state.isFrontCamera) {
                        state.copy(snackbarMessage = "Torch is only available on the rear camera")
                    } else {
                        state.copy(isTorchEnabled = !state.isTorchEnabled)
                    }
                }
            }

            TranslatorUiEvent.ToggleSkeletonOverlay -> {
                _uiState.update { it.copy(showLandmarkSkeleton = !it.showLandmarkSkeleton) }
            }

            is TranslatorUiEvent.UpdateConfidenceThreshold -> {
                _uiState.update {
                    it.copy(confidenceThresholdPct = event.thresholdPct.coerceIn(50, 95))
                }
            }

            is TranslatorUiEvent.SelectDemoScenario -> {
                _uiState.update { it.copy(activeDemoScenario = event.scenario) }
            }

            TranslatorUiEvent.SpeakCurrentTranslation -> {
                _uiState.update { state ->
                    state.copy(
                        snackbarMessage = "Demo Placeholder: Android TTS speech output for \"${state.activeDemoScenario.recognizedSentence}\" connects in Phase 4"
                    )
                }
            }

            TranslatorUiEvent.LogCurrentTurn -> {
                _uiState.update { state ->
                    val now = LocalTime.now().format(timeFormatter)
                    val newEntry = if (state.direction == TranslationDirection.SIGN_TO_TEXT) {
                        SessionLogEntry(
                            id = "turn-${state.sessionLogs.size + 1}",
                            timestamp = now,
                            direction = TranslationDirection.SIGN_TO_TEXT,
                            primaryText = state.activeDemoScenario.recognizedSentence,
                            glossSequence = state.activeDemoScenario.glossSequence,
                            confidencePct = state.activeDemoScenario.confidencePct,
                            hasOovWarning = false
                        )
                    } else {
                        SessionLogEntry(
                            id = "turn-${state.sessionLogs.size + 1}",
                            timestamp = now,
                            direction = TranslationDirection.TEXT_TO_SIGN,
                            primaryText = state.textToSignInput.ifBlank { "(Empty input)" },
                            glossSequence = state.tokenizedSigns.map { token ->
                                if (token.status == TokenSupportStatus.OUT_OF_VOCABULARY) {
                                    "${token.gloss} (OOV)"
                                } else {
                                    token.gloss
                                }
                            },
                            confidencePct = null,
                            hasOovWarning = state.oovTokens.isNotEmpty()
                        )
                    }
                    state.copy(
                        sessionLogs = listOf(newEntry) + state.sessionLogs,
                        snackbarMessage = "Turn saved to Bilingual Session Log"
                    )
                }
            }

            is TranslatorUiEvent.UpdateTextToSignInput -> {
                val tokens = FixedVocabularyRepository.tokenizeToSignSequence(event.text)
                _uiState.update {
                    it.copy(
                        textToSignInput = event.text,
                        tokenizedSigns = tokens,
                        activeSignTokenIndex = 0
                    )
                }
            }

            TranslatorUiEvent.ClearTextToSignInput -> {
                _uiState.update {
                    it.copy(
                        textToSignInput = "",
                        tokenizedSigns = emptyList(),
                        activeSignTokenIndex = 0,
                        isPlayingSynthesis = false
                    )
                }
            }

            is TranslatorUiEvent.SelectQuickPhrase -> {
                val tokens = FixedVocabularyRepository.tokenizeToSignSequence(event.phrase)
                _uiState.update {
                    it.copy(
                        textToSignInput = event.phrase,
                        tokenizedSigns = tokens,
                        activeSignTokenIndex = 0,
                        isPlayingSynthesis = true
                    )
                }
            }

            is TranslatorUiEvent.SelectTokenAtIndex -> {
                _uiState.update { state ->
                    if (event.index in state.tokenizedSigns.indices) {
                        state.copy(activeSignTokenIndex = event.index)
                    } else {
                        state
                    }
                }
            }

            TranslatorUiEvent.ToggleSynthesisPlayback -> {
                _uiState.update { state ->
                    if (state.tokenizedSigns.isEmpty()) {
                        state.copy(snackbarMessage = "Enter text or select a quick phrase to synthesize")
                    } else {
                        state.copy(isPlayingSynthesis = !state.isPlayingSynthesis)
                    }
                }
            }

            TranslatorUiEvent.StepNextSignToken -> {
                _uiState.update { state ->
                    if (state.tokenizedSigns.isEmpty()) {
                        state
                    } else {
                        val nextIdx = (state.activeSignTokenIndex + 1) % state.tokenizedSigns.size
                        state.copy(activeSignTokenIndex = nextIdx)
                    }
                }
            }

            TranslatorUiEvent.ReplaySynthesis -> {
                _uiState.update { state ->
                    state.copy(
                        activeSignTokenIndex = 0,
                        isPlayingSynthesis = state.tokenizedSigns.isNotEmpty()
                    )
                }
            }

            is TranslatorUiEvent.SelectPlaybackSpeed -> {
                _uiState.update { it.copy(playbackSpeed = event.speed) }
            }

            is TranslatorUiEvent.PreviewVocabularySign -> {
                val entry = FixedVocabularyRepository.supportedGlossMap[event.gloss]
                val phrase = entry?.displayPhrase ?: event.gloss
                val tokens = FixedVocabularyRepository.tokenizeToSignSequence(phrase)
                _uiState.update {
                    it.copy(
                        direction = TranslationDirection.TEXT_TO_SIGN,
                        textToSignInput = phrase,
                        tokenizedSigns = tokens,
                        activeSignTokenIndex = 0,
                        isPlayingSynthesis = true,
                        activeSheet = ActiveBottomSheet.NONE,
                        snackbarMessage = "Previewing fixed vocabulary sign: [${event.gloss}]"
                    )
                }
            }

            is TranslatorUiEvent.SelectVocabularyCategory -> {
                _uiState.update { it.copy(vocabularyCategoryFilter = event.category) }
            }

            is TranslatorUiEvent.OpenBottomSheet -> {
                _uiState.update { it.copy(activeSheet = event.sheet) }
            }

            TranslatorUiEvent.DismissBottomSheet -> {
                _uiState.update { it.copy(activeSheet = ActiveBottomSheet.NONE) }
            }

            TranslatorUiEvent.ClearSessionLogs -> {
                _uiState.update {
                    it.copy(
                        sessionLogs = emptyList(),
                        snackbarMessage = "Session log cleared"
                    )
                }
            }

            TranslatorUiEvent.DismissSnackbar -> {
                _uiState.update { it.copy(snackbarMessage = null) }
            }
        }
    }
}
