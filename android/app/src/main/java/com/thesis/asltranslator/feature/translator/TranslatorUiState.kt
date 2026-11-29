package com.thesis.asltranslator.feature.translator

import androidx.compose.runtime.Immutable
import com.thesis.asltranslator.core.model.TranslationDirection

@Immutable
enum class TranslationTextScale(val label: String) {
    NORMAL("Normal"),
    LARGE("Large"),
    EXTRA_LARGE("Extra Large")
}

@Immutable
enum class AnimationSpeed(val label: String, val multiplier: Float) {
    SLOW("0.75x", 0.75f),
    NORMAL("1.0x", 1.0f),
    FAST("1.25x", 1.25f)
}

/** Single immutable UI state shared by both Sign -> Text and Text/Speech -> Sign modes. */
@Immutable
data class TranslatorUiState(
    val direction: TranslationDirection = TranslationDirection.SIGN_TO_TEXT,
    val isDarkTheme: Boolean = true,
    val isFrontCamera: Boolean = false,
    val isTorchEnabled: Boolean = false,
    val isSettingsOpen: Boolean = false,
    val textScale: TranslationTextScale = TranslationTextScale.NORMAL,
    val animationSpeed: AnimationSpeed = AnimationSpeed.NORMAL,
    val hasCameraPermission: Boolean = false,
    // Sign -> Text capture & output state
    val isRecordingSign: Boolean = false,
    val isTranslatingSign: Boolean = false,
    val recordedFrameCount: Int = 0,
    val captureStateLabel: String = "READY",
    val recognizedText: String = "",
    val detectedKeywords: List<String> = emptyList(),
    val confidencePct: Int = 0,
    val liveLandmarks: FloatArray? = null,
    val fps: Int = 0,
    val lastLatencyMs: Long = 0L,
    val isTtsEnabled: Boolean = true,
    // Text/Speech -> Sign AR playback state
    val textToSignInput: String = "",
    val isListeningSpeech: Boolean = false,
    val isArCameraInTextToSign: Boolean = false,
    val arSignFrames: List<FloatArray> = emptyList(),
    val arFrameLabels: List<String> = emptyList(),
    val arMatchedGlosses: List<String> = emptyList(),
    val arUnmatchedWords: List<String> = emptyList(),
    val arPlaybackTrigger: Int = 0
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TranslatorUiState) return false
        return direction == other.direction &&
            isDarkTheme == other.isDarkTheme &&
            isFrontCamera == other.isFrontCamera &&
            isTorchEnabled == other.isTorchEnabled &&
            isSettingsOpen == other.isSettingsOpen &&
            textScale == other.textScale &&
            animationSpeed == other.animationSpeed &&
            hasCameraPermission == other.hasCameraPermission &&
            isRecordingSign == other.isRecordingSign &&
            isTranslatingSign == other.isTranslatingSign &&
            recordedFrameCount == other.recordedFrameCount &&
            captureStateLabel == other.captureStateLabel &&
            recognizedText == other.recognizedText &&
            detectedKeywords == other.detectedKeywords &&
            confidencePct == other.confidencePct &&
            liveLandmarks.contentEquals(other.liveLandmarks) &&
            fps == other.fps &&
            lastLatencyMs == other.lastLatencyMs &&
            isTtsEnabled == other.isTtsEnabled &&
            textToSignInput == other.textToSignInput &&
            isListeningSpeech == other.isListeningSpeech &&
            isArCameraInTextToSign == other.isArCameraInTextToSign &&
            arSignFrames === other.arSignFrames &&
            arFrameLabels == other.arFrameLabels &&
            arMatchedGlosses == other.arMatchedGlosses &&
            arUnmatchedWords == other.arUnmatchedWords &&
            arPlaybackTrigger == other.arPlaybackTrigger
    }

    override fun hashCode(): Int {
        var result = direction.hashCode()
        result = 31 * result + isDarkTheme.hashCode()
        result = 31 * result + isFrontCamera.hashCode()
        result = 31 * result + isTorchEnabled.hashCode()
        result = 31 * result + isSettingsOpen.hashCode()
        result = 31 * result + textScale.hashCode()
        result = 31 * result + animationSpeed.hashCode()
        result = 31 * result + hasCameraPermission.hashCode()
        result = 31 * result + isRecordingSign.hashCode()
        result = 31 * result + isTranslatingSign.hashCode()
        result = 31 * result + recordedFrameCount
        result = 31 * result + captureStateLabel.hashCode()
        result = 31 * result + recognizedText.hashCode()
        result = 31 * result + detectedKeywords.hashCode()
        result = 31 * result + confidencePct
        result = 31 * result + (liveLandmarks?.contentHashCode() ?: 0)
        result = 31 * result + fps
        result = 31 * result + lastLatencyMs.hashCode()
        result = 31 * result + isTtsEnabled.hashCode()
        result = 31 * result + textToSignInput.hashCode()
        result = 31 * result + isListeningSpeech.hashCode()
        result = 31 * result + isArCameraInTextToSign.hashCode()
        result = 31 * result + System.identityHashCode(arSignFrames)
        result = 31 * result + arFrameLabels.hashCode()
        result = 31 * result + arMatchedGlosses.hashCode()
        result = 31 * result + arUnmatchedWords.hashCode()
        result = 31 * result + arPlaybackTrigger
        return result
    }
}

sealed interface TranslatorUiEvent {
    data class SelectDirection(val direction: TranslationDirection) : TranslatorUiEvent
    data object ToggleTorch : TranslatorUiEvent
    data object FlipCamera : TranslatorUiEvent
    data object OpenSettings : TranslatorUiEvent
    data object DismissBottomSheet : TranslatorUiEvent
    data class SelectTextScale(val scale: TranslationTextScale) : TranslatorUiEvent
    data class SelectAnimationSpeed(val speed: AnimationSpeed) : TranslatorUiEvent
    data class SelectDarkTheme(val isDark: Boolean) : TranslatorUiEvent
    data class OnCameraPermissionResult(val granted: Boolean) : TranslatorUiEvent
    // Sign -> Text events
    data object ToggleSignRecording : TranslatorUiEvent
    data object SpeakRecognizedText : TranslatorUiEvent
    data object ToggleTts : TranslatorUiEvent
    data object ClearRecognizedText : TranslatorUiEvent
    // Text/Speech -> Sign events
    data class UpdateTextToSignInput(val text: String) : TranslatorUiEvent
    data object SubmitTextToSign : TranslatorUiEvent
    data object ReplaySignAnimation : TranslatorUiEvent
    data object ClearTextToSign : TranslatorUiEvent
    data object ToggleSpeechInput : TranslatorUiEvent
    data object ToggleTextToSignArCamera : TranslatorUiEvent
    data class OnSpeechResult(val text: String) : TranslatorUiEvent
    data class OnSpeechListeningChanged(val isListening: Boolean) : TranslatorUiEvent
}
