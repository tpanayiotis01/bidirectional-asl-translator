package com.thesis.asltranslator.feature.translator

import android.app.Application
import android.graphics.Bitmap
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.thesis.asltranslator.core.model.TranslationDirection
import com.thesis.asltranslator.data.sign2text.HolisticLandmarkerEngine
import com.thesis.asltranslator.data.sign2text.OnnxSignTranslator
import com.thesis.asltranslator.data.text2sign.SignLexiconEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.sqrt

class TranslatorViewModel(application: Application) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(TranslatorUiState())
    val uiState: StateFlow<TranslatorUiState> = _uiState.asStateFlow()

    @Volatile
    private var holisticEngine: HolisticLandmarkerEngine? = null

    @Volatile
    private var onnxTranslator: OnnxSignTranslator? = null

    @Volatile
    private var signLexicon: SignLexiconEngine? = null

    @Volatile
    private var isCleared = false

    private var tts: TextToSpeech? = null
    private var ttsReady = false

    // Manual tap-to-record capture state guarded by captureLock
    private val captureLock = Any()
    private var lastFrameTimeMs = 0L
    private var smoothedFps = 0f
    private var lastFrameAspectRatio = OnnxSignTranslator.LANDSCAPE_ASPECT_16_9
    private val recordedFrames = ArrayList<FloatArray>(MAX_CAPTURE_FRAMES)
    private var isRecording = false
    private var isTranslating = false

    init {
        tts = TextToSpeech(application) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.US
                ttsReady = true
            }
        }

        // Load MediaPipe Holistic, ONNX translator, and reverse ASL lexicon off the main thread
        viewModelScope.launch(Dispatchers.IO) {
            val engine = HolisticLandmarkerEngine(application)
            val translator = OnnxSignTranslator(application)
            val lexicon = SignLexiconEngine(application)
            if (isCleared) {
                engine.close()
                translator.close()
            } else {
                holisticEngine = engine
                onnxTranslator = translator
                signLexicon = lexicon
                Log.d(TAG, "Models loaded (MediaPipe Holistic + ONNX Encoder/Decoder + Sign Lexicon)")
            }
        }
    }

    fun onEvent(event: TranslatorUiEvent) {
        when (event) {
            is TranslatorUiEvent.SelectDirection -> {
                resetCaptureBuffer()
                _uiState.update {
                    it.copy(
                        direction = event.direction,
                        isRecordingSign = false,
                        isTranslatingSign = false,
                        recordedFrameCount = 0,
                        captureStateLabel = "READY",
                        liveLandmarks = if (event.direction == TranslationDirection.SIGN_TO_TEXT) it.liveLandmarks else null
                    )
                }
            }

            TranslatorUiEvent.ToggleTorch -> {
                _uiState.update { state ->
                    if (state.isFrontCamera) state else state.copy(isTorchEnabled = !state.isTorchEnabled)
                }
            }

            TranslatorUiEvent.FlipCamera -> {
                resetCaptureBuffer()
                _uiState.update { state ->
                    val nextFront = !state.isFrontCamera
                    state.copy(
                        isFrontCamera = nextFront,
                        isTorchEnabled = if (nextFront) false else state.isTorchEnabled,
                        isRecordingSign = false,
                        isTranslatingSign = false,
                        recordedFrameCount = 0,
                        captureStateLabel = "READY",
                        liveLandmarks = null
                    )
                }
            }

            TranslatorUiEvent.OpenSettings -> _uiState.update { it.copy(isSettingsOpen = true) }
            TranslatorUiEvent.DismissBottomSheet -> _uiState.update { it.copy(isSettingsOpen = false) }
            is TranslatorUiEvent.SelectTextScale -> _uiState.update { it.copy(textScale = event.scale) }
            is TranslatorUiEvent.SelectAnimationSpeed -> _uiState.update { it.copy(animationSpeed = event.speed) }
            is TranslatorUiEvent.SelectDarkTheme -> _uiState.update { it.copy(isDarkTheme = event.isDark) }

            is TranslatorUiEvent.OnCameraPermissionResult -> {
                _uiState.update { it.copy(hasCameraPermission = event.granted) }
            }

            TranslatorUiEvent.ToggleSignRecording -> handleToggleRecording()

            TranslatorUiEvent.SpeakRecognizedText -> {
                val text = _uiState.value.recognizedText
                if (text.isNotBlank()) speak(text)
            }

            TranslatorUiEvent.ToggleTts -> {
                _uiState.update { state ->
                    val next = !state.isTtsEnabled
                    if (!next) tts?.stop()
                    state.copy(isTtsEnabled = next)
                }
            }

            TranslatorUiEvent.ClearRecognizedText -> {
                tts?.stop()
                _uiState.update {
                    it.copy(
                        recognizedText = "",
                        detectedKeywords = emptyList(),
                        confidencePct = 0,
                        lastLatencyMs = 0L
                    )
                }
            }

            is TranslatorUiEvent.UpdateTextToSignInput -> {
                _uiState.update { it.copy(textToSignInput = event.text) }
            }

            TranslatorUiEvent.SubmitTextToSign -> {
                translateTextToSign(_uiState.value.textToSignInput)
            }

            TranslatorUiEvent.ReplaySignAnimation -> {
                _uiState.update { state ->
                    if (state.arSignFrames.isEmpty()) state
                    else state.copy(arPlaybackTrigger = state.arPlaybackTrigger + 1)
                }
            }

            TranslatorUiEvent.ClearTextToSign -> {
                _uiState.update {
                    it.copy(
                        textToSignInput = "",
                        arSignFrames = emptyList(),
                        arFrameLabels = emptyList(),
                        arMatchedGlosses = emptyList(),
                        arUnmatchedWords = emptyList()
                    )
                }
            }

            // ToggleSpeechInput is intercepted by TranslatorRoute to control Android SpeechRecognizer
            TranslatorUiEvent.ToggleSpeechInput -> Unit

            TranslatorUiEvent.ToggleTextToSignArCamera -> {
                _uiState.update { state ->
                    val next = !state.isArCameraInTextToSign
                    Log.i(TAG, "Text -> Sign AR camera ${if (next) "enabled" else "disabled (Hologram Stage)"}")
                    state.copy(isArCameraInTextToSign = next)
                }
            }

            is TranslatorUiEvent.OnSpeechResult -> {
                Log.i(TAG, "Speech -> Sign recognized: \"${event.text}\"")
                _uiState.update { it.copy(textToSignInput = event.text, isListeningSpeech = false) }
                translateTextToSign(event.text)
            }

            is TranslatorUiEvent.OnSpeechListeningChanged -> {
                _uiState.update { it.copy(isListeningSpeech = event.isListening) }
            }
        }
    }

    /** Map typed or spoken English to a stitched 80-landmark ASL trajectory and start AR playback. */
    private fun translateTextToSign(inputText: String) {
        val lexicon = signLexicon
        if (lexicon == null) {
            Log.w(TAG, "Text -> Sign skipped: SignLexiconEngine still loading")
            return
        }
        val result = lexicon.translateToTrajectory(inputText)
        Log.i(
            TAG,
            "Text -> Sign: input=\"$inputText\" | glosses=${result.matchedGlosses} | " +
                "unmatched=${result.unmatchedWords} | frames=${result.frames.size}"
        )
        _uiState.update { state ->
            state.copy(
                arSignFrames = result.frames,
                arFrameLabels = result.frameLabels,
                arMatchedGlosses = result.matchedGlosses,
                arUnmatchedWords = result.unmatchedWords,
                arPlaybackTrigger = if (result.frames.isNotEmpty()) state.arPlaybackTrigger + 1 else state.arPlaybackTrigger
            )
        }
    }

    private fun handleToggleRecording() {
        val (capturedSnapshot, aspectSnapshot) = synchronized(captureLock) {
            if (isTranslating) return
            if (!isRecording) {
                recordedFrames.clear()
                isRecording = true
                Log.i(TAG, "Manual recording started")
                _uiState.update {
                    it.copy(
                        isRecordingSign = true,
                        isTranslatingSign = false,
                        recordedFrameCount = 0,
                        captureStateLabel = "RECORDING"
                    )
                }
                return
            } else {
                isRecording = false
                val snapshot = ArrayList(recordedFrames)
                val aspect = lastFrameAspectRatio
                recordedFrames.clear()
                snapshot to aspect
            }
        }

        finishRecordingAndTranslate(capturedSnapshot, aspectSnapshot)
    }

    /** Process a single upright CameraX frame on the analyzer background executor. */
    fun processCameraFrame(bitmap: Bitmap) {
        if (isCleared || _uiState.value.direction != TranslationDirection.SIGN_TO_TEXT) return

        val nowMs = SystemClock.uptimeMillis()
        if (lastFrameTimeMs > 0L) {
            val dtMs = (nowMs - lastFrameTimeMs).coerceAtLeast(1L)
            val instFps = 1000f / dtMs
            smoothedFps = if (smoothedFps == 0f) instFps else (0.8f * smoothedFps + 0.2f * instFps)
        }
        lastFrameTimeMs = nowMs

        val engine = holisticEngine ?: return
        val frameAspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1).toFloat()
        val pts240 = engine.detectFrame(bitmap)

        var autoStopSnapshot: List<FloatArray>? = null
        val frameCount: Int
        val recordingNow: Boolean
        val translatingNow: Boolean

        synchronized(captureLock) {
            lastFrameAspectRatio = frameAspect
            if (isRecording && !isTranslating) {
                recordedFrames.add(pts240)
                if (recordedFrames.size >= MAX_CAPTURE_FRAMES) {
                    isRecording = false
                    autoStopSnapshot = ArrayList(recordedFrames)
                    recordedFrames.clear()
                }
            }
            frameCount = if (isRecording) recordedFrames.size else _uiState.value.recordedFrameCount
            recordingNow = isRecording
            translatingNow = isTranslating
        }

        _uiState.update {
            it.copy(
                liveLandmarks = pts240,
                fps = smoothedFps.toInt(),
                isRecordingSign = recordingNow,
                recordedFrameCount = if (recordingNow) frameCount else it.recordedFrameCount,
                captureStateLabel = when {
                    translatingNow -> "TRANSLATING"
                    recordingNow -> "RECORDING"
                    else -> "READY"
                }
            )
        }

        if (autoStopSnapshot != null) {
            finishRecordingAndTranslate(autoStopSnapshot, frameAspect)
        }
    }

    private fun finishRecordingAndTranslate(
        rawFrames: List<FloatArray>,
        frameAspectRatioWH: Float
    ) {
        val trimmedFrames = trimIdleHandFrames(rawFrames)
        Log.i(TAG, "Manual recording stopped: raw=${rawFrames.size}, trimmedWithHands=${trimmedFrames.size}")

        if (trimmedFrames.size < MIN_HAND_FRAMES) {
            _uiState.update {
                it.copy(
                    isRecordingSign = false,
                    isTranslatingSign = false,
                    recordedFrameCount = 0,
                    captureStateLabel = "READY",
                    recognizedText = "No hand gesture detected — please keep your hands in frame.",
                    detectedKeywords = emptyList()
                )
            }
            return
        }

        val translator = onnxTranslator
        if (translator == null) {
            _uiState.update {
                it.copy(isRecordingSign = false, isTranslatingSign = false, captureStateLabel = "READY")
            }
            return
        }

        synchronized(captureLock) {
            isTranslating = true
        }
        _uiState.update {
            it.copy(
                isRecordingSign = false,
                isTranslatingSign = true,
                recordedFrameCount = trimmedFrames.size,
                captureStateLabel = "TRANSLATING"
            )
        }

        viewModelScope.launch(Dispatchers.Default) {
            val result = try {
                translator.translate(trimmedFrames, frameAspectRatioWH)
            } catch (e: Exception) {
                Log.e(TAG, "Translation failed", e)
                null
            }

            synchronized(captureLock) {
                isTranslating = false
            }

            if (result != null) {
                _uiState.update { state ->
                    state.copy(
                        isTranslatingSign = false,
                        captureStateLabel = "READY",
                        recognizedText = result.sentence.ifBlank { state.recognizedText },
                        detectedKeywords = result.keywords,
                        confidencePct = result.confidencePct,
                        lastLatencyMs = result.latencyMs
                    )
                }
                if (_uiState.value.isTtsEnabled && result.sentence.isNotBlank()) {
                    speak(result.sentence)
                }
            } else {
                _uiState.update {
                    it.copy(isTranslatingSign = false, captureStateLabel = "READY")
                }
            }
        }
    }

    private fun trimIdleHandFrames(frames: List<FloatArray>): List<FloatArray> {
        val activeIndices = frames.indices.filter { hasVisibleHand(frames[it]) }
        if (activeIndices.size < MIN_HAND_FRAMES) return emptyList()
        val start = (activeIndices.first() - 1).coerceAtLeast(0)
        val end = (activeIndices.last() + 2).coerceAtMost(frames.size)
        return frames.subList(start, end)
    }

    private fun hasVisibleHand(pts240: FloatArray): Boolean {
        var sqSum = 0f
        for (i in 0 until 42 * 3) sqSum += pts240[i] * pts240[i]
        return sqrt(sqSum) > 1e-4f
    }

    private fun speak(text: String) {
        if (!ttsReady) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "asl_translation")
    }

    private fun resetCaptureBuffer() {
        synchronized(captureLock) {
            recordedFrames.clear()
            isRecording = false
            isTranslating = false
        }
    }

    override fun onCleared() {
        isCleared = true
        holisticEngine?.close()
        onnxTranslator?.close()
        tts?.stop()
        tts?.shutdown()
        super.onCleared()
    }

    private companion object {
        const val TAG = "ASL_TRANSLATOR"
        const val MIN_HAND_FRAMES = 4
        const val MAX_CAPTURE_FRAMES = 100
    }
}
