package com.thesis.asltranslator.feature.translator

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thesis.asltranslator.core.designsystem.theme.AslTranslatorTheme
import java.util.Locale

@Composable
fun TranslatorRoute(
    viewModel: TranslatorViewModel = viewModel()
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // 1. Native Android SpeechRecognizer for Speech -> Sign input (created & destroyed with this route)
    val speechRecognizer = remember(context) {
        if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context)
        } else {
            null
        }
    }

    DisposableEffect(speechRecognizer) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                viewModel.onEvent(TranslatorUiEvent.OnSpeechListeningChanged(true))
            }
            override fun onResults(results: Bundle?) {
                val spoken = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (spoken.isNotBlank()) {
                    viewModel.onEvent(TranslatorUiEvent.OnSpeechResult(spoken))
                } else {
                    viewModel.onEvent(TranslatorUiEvent.OnSpeechListeningChanged(false))
                }
            }
            override fun onError(error: Int) {
                Log.w("ASL_TRANSLATOR", "SpeechRecognizer error code=$error")
                viewModel.onEvent(TranslatorUiEvent.OnSpeechListeningChanged(false))
            }
            override fun onEndOfSpeech() {
                viewModel.onEvent(TranslatorUiEvent.OnSpeechListeningChanged(false))
            }
            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                if (partial.isNotBlank()) {
                    viewModel.onEvent(TranslatorUiEvent.UpdateTextToSignInput(partial))
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        onDispose { speechRecognizer?.destroy() }
    }

    fun startSpeechCapture() {
        val recognizer = speechRecognizer
        if (recognizer == null) {
            Log.w("ASL_TRANSLATOR", "SpeechRecognizer unavailable on this device")
            return
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.US.toLanguageTag())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        viewModel.onEvent(TranslatorUiEvent.OnSpeechListeningChanged(true))
        recognizer.startListening(intent)
    }

    // 2. Runtime permission launchers for Camera (Sign -> Text) and Microphone (Speech -> Sign)
    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.onEvent(TranslatorUiEvent.OnCameraPermissionResult(granted))
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startSpeechCapture()
    }

    LaunchedEffect(Unit) {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            viewModel.onEvent(TranslatorUiEvent.OnCameraPermissionResult(true))
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // 3. Intercept speech toggle to start/stop SpeechRecognizer, forwarding all other events to ViewModel
    val handleEvent: (TranslatorUiEvent) -> Unit = { event ->
        if (event == TranslatorUiEvent.ToggleSpeechInput) {
            if (uiState.isListeningSpeech) {
                speechRecognizer?.stopListening()
                viewModel.onEvent(TranslatorUiEvent.OnSpeechListeningChanged(false))
            } else {
                val hasAudio = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (hasAudio) startSpeechCapture()
                else audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        } else {
            viewModel.onEvent(event)
        }
    }

    AslTranslatorTheme(darkTheme = uiState.isDarkTheme) {
        TranslatorScreen(
            uiState = uiState,
            onEvent = handleEvent,
            onAnalyzeFrame = viewModel::processCameraFrame
        )
    }
}
