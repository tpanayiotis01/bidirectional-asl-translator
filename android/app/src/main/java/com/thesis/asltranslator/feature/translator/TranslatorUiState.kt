package com.thesis.asltranslator.feature.translator

import androidx.compose.runtime.Immutable
import com.thesis.asltranslator.core.model.DemoScenario
import com.thesis.asltranslator.core.model.SessionLogEntry
import com.thesis.asltranslator.core.model.SignToken
import com.thesis.asltranslator.core.model.TokenSupportStatus
import com.thesis.asltranslator.core.model.TranslationDirection
import com.thesis.asltranslator.core.model.VocabularyEntry
import com.thesis.asltranslator.data.repository.FixedVocabularyRepository

@Immutable
enum class ActiveBottomSheet {
    NONE,
    VOCABULARY,
    HISTORY,
    SETTINGS
}

@Immutable
data class TranslatorUiState(
    val direction: TranslationDirection = TranslationDirection.SIGN_TO_TEXT,
    val isDarkTheme: Boolean = true,
    val highContrastBorder: Boolean = false,
    val isCameraActive: Boolean = true,
    val isFrontCamera: Boolean = false,
    val isTorchEnabled: Boolean = false,
    val showLandmarkSkeleton: Boolean = true,
    val confidenceThresholdPct: Int = 70,
    val activeDemoScenario: DemoScenario = DemoScenario.CLINIC_ASSISTANCE,
    val textToSignInput: String = "The clinic is straight ahead, second door on the right",
    val tokenizedSigns: List<SignToken> = FixedVocabularyRepository.tokenizeToSignSequence(
        "The clinic is straight ahead, second door on the right"
    ),
    val activeSignTokenIndex: Int = 0,
    val isPlayingSynthesis: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    val vocabularyEntries: List<VocabularyEntry> = FixedVocabularyRepository.vocabularyEntries,
    val vocabularyCategoryFilter: String = "All",
    val quickActionPhrases: List<String> = FixedVocabularyRepository.quickActionPhrases,
    val sessionLogs: List<SessionLogEntry> = FixedVocabularyRepository.initialSessionLogs(),
    val activeSheet: ActiveBottomSheet = ActiveBottomSheet.NONE,
    val snackbarMessage: String? = null
) {
    val oovTokens: List<SignToken>
        get() = tokenizedSigns.filter { it.status == TokenSupportStatus.OUT_OF_VOCABULARY }

    val supportedTokensCount: Int
        get() = tokenizedSigns.count { it.status == TokenSupportStatus.SUPPORTED }

    val currentActiveToken: SignToken?
        get() = tokenizedSigns.getOrNull(activeSignTokenIndex.coerceIn(0, (tokenizedSigns.size - 1).coerceAtLeast(0)))

    val isConfidenceBelowThreshold: Boolean
        get() = activeDemoScenario.confidencePct < confidenceThresholdPct
}

sealed interface TranslatorUiEvent {
    data class SelectDirection(val direction: TranslationDirection) : TranslatorUiEvent
    data object ToggleTheme : TranslatorUiEvent
    data object ToggleHighContrast : TranslatorUiEvent
    data object ToggleCameraActive : TranslatorUiEvent
    data object FlipCamera : TranslatorUiEvent
    data object ToggleTorch : TranslatorUiEvent
    data object ToggleSkeletonOverlay : TranslatorUiEvent
    data class UpdateConfidenceThreshold(val thresholdPct: Int) : TranslatorUiEvent
    data class SelectDemoScenario(val scenario: DemoScenario) : TranslatorUiEvent
    data object SpeakCurrentTranslation : TranslatorUiEvent
    data object LogCurrentTurn : TranslatorUiEvent
    data class UpdateTextToSignInput(val text: String) : TranslatorUiEvent
    data object ClearTextToSignInput : TranslatorUiEvent
    data class SelectQuickPhrase(val phrase: String) : TranslatorUiEvent
    data class SelectTokenAtIndex(val index: Int) : TranslatorUiEvent
    data object ToggleSynthesisPlayback : TranslatorUiEvent
    data object StepNextSignToken : TranslatorUiEvent
    data object ReplaySynthesis : TranslatorUiEvent
    data class SelectPlaybackSpeed(val speed: Float) : TranslatorUiEvent
    data class PreviewVocabularySign(val gloss: String) : TranslatorUiEvent
    data class SelectVocabularyCategory(val category: String) : TranslatorUiEvent
    data class OpenBottomSheet(val sheet: ActiveBottomSheet) : TranslatorUiEvent
    data object DismissBottomSheet : TranslatorUiEvent
    data object ClearSessionLogs : TranslatorUiEvent
    data object DismissSnackbar : TranslatorUiEvent
}
