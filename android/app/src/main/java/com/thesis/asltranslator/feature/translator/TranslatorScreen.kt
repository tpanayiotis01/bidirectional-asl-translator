package com.thesis.asltranslator.feature.translator

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.thesis.asltranslator.core.designsystem.component.DirectionSegmentedSwitcher
import com.thesis.asltranslator.core.designsystem.component.LiquidGlassCard
import com.thesis.asltranslator.core.designsystem.theme.AslTranslatorTheme
import com.thesis.asltranslator.core.model.TranslationDirection
import com.thesis.asltranslator.feature.history.HistoryBottomSheet
import com.thesis.asltranslator.feature.settings.SettingsBottomSheet
import com.thesis.asltranslator.feature.translator.component.ArViewportCanvas
import com.thesis.asltranslator.feature.translator.component.SignToTextHudContent
import com.thesis.asltranslator.feature.translator.component.TextToSignHudContent
import com.thesis.asltranslator.feature.translator.component.TopMinimalChrome
import com.thesis.asltranslator.feature.vocabulary.VocabularyBottomSheet
import kotlin.math.roundToLong
import kotlinx.coroutines.delay

@Composable
fun TranslatorScreen(
    uiState: TranslatorUiState,
    onEvent: (TranslatorUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val snackbarHostState = remember { SnackbarHostState() }

    // Display transient feedback messages in Snackbar
    LaunchedEffect(uiState.snackbarMessage) {
        val message = uiState.snackbarMessage
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            onEvent(TranslatorUiEvent.DismissSnackbar)
        }
    }

    // Automatic sign token progression during Text -> Sign synthesis playback
    LaunchedEffect(
        uiState.direction,
        uiState.isPlayingSynthesis,
        uiState.playbackSpeed,
        uiState.tokenizedSigns.size,
        uiState.activeSignTokenIndex
    ) {
        if (uiState.direction == TranslationDirection.TEXT_TO_SIGN &&
            uiState.isPlayingSynthesis &&
            uiState.tokenizedSigns.size > 1
        ) {
            val stepDelayMs = (1800f / uiState.playbackSpeed).roundToLong().coerceAtLeast(650L)
            delay(stepDelayMs)
            onEvent(TranslatorUiEvent.StepNextSignToken)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // 1. Full-Screen AR Viewport & Landmarks Canvas
        ArViewportCanvas(
            uiState = uiState,
            onEvent = onEvent,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Top Minimal Chrome (Telemetry Crown)
        TopMinimalChrome(
            uiState = uiState,
            onEvent = onEvent,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
        )

        // 3. Lower Reachability Tier — Floating Liquid Glass HUD Card with IME Keyboard Docking
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.fillMaxWidth()
            )

            LiquidGlassCard(
                isDarkTheme = uiState.isDarkTheme,
                highContrastBorder = uiState.highContrastBorder,
                modifier = Modifier.fillMaxWidth()
            ) {
                DirectionSegmentedSwitcher(
                    currentDirection = uiState.direction,
                    onSelectDirection = { onEvent(TranslatorUiEvent.SelectDirection(it)) },
                    isDarkTheme = uiState.isDarkTheme
                )

                Spacer(modifier = Modifier.height(14.dp))

                AnimatedContent(
                    targetState = uiState.direction,
                    label = "BidirectionalHudTransition"
                ) { targetDirection ->
                    when (targetDirection) {
                        TranslationDirection.SIGN_TO_TEXT -> {
                            SignToTextHudContent(
                                uiState = uiState,
                                onEvent = onEvent
                            )
                        }
                        TranslationDirection.TEXT_TO_SIGN -> {
                            TextToSignHudContent(
                                uiState = uiState,
                                onEvent = onEvent
                            )
                        }
                    }
                }
            }
        }

        // 4. Modal Bottom Sheets (Vocabulary, Bilingual History Log, Settings)
        when (uiState.activeSheet) {
            ActiveBottomSheet.VOCABULARY -> {
                VocabularyBottomSheet(
                    uiState = uiState,
                    onEvent = onEvent
                )
            }
            ActiveBottomSheet.HISTORY -> {
                HistoryBottomSheet(
                    uiState = uiState,
                    onEvent = onEvent
                )
            }
            ActiveBottomSheet.SETTINGS -> {
                SettingsBottomSheet(
                    uiState = uiState,
                    onEvent = onEvent
                )
            }
            ActiveBottomSheet.NONE -> Unit
        }
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 915)
@Composable
private fun TranslatorScreenSignToTextPreview() {
    AslTranslatorTheme(darkTheme = true) {
        TranslatorScreen(
            uiState = TranslatorUiState(direction = TranslationDirection.SIGN_TO_TEXT),
            onEvent = {}
        )
    }
}

@Preview(showBackground = true, widthDp = 412, heightDp = 915)
@Composable
private fun TranslatorScreenTextToSignPreview() {
    AslTranslatorTheme(darkTheme = true) {
        TranslatorScreen(
            uiState = TranslatorUiState(direction = TranslationDirection.TEXT_TO_SIGN),
            onEvent = {}
        )
    }
}
