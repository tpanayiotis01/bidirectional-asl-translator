package com.thesis.asltranslator.feature.translator

import android.graphics.Bitmap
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.thesis.asltranslator.core.designsystem.component.DirectionSegmentedSwitcher
import com.thesis.asltranslator.core.designsystem.component.LiquidGlassCard
import com.thesis.asltranslator.core.designsystem.theme.AslTranslatorTheme
import com.thesis.asltranslator.core.model.TranslationDirection
import com.thesis.asltranslator.feature.settings.SettingsBottomSheet
import com.thesis.asltranslator.feature.translator.component.ArViewportCanvas
import com.thesis.asltranslator.feature.translator.component.SignToTextHudContent
import com.thesis.asltranslator.feature.translator.component.TextToSignHudContent
import com.thesis.asltranslator.feature.translator.component.TopMinimalChrome

@Composable
fun TranslatorScreen(
    uiState: TranslatorUiState,
    onEvent: (TranslatorUiEvent) -> Unit,
    modifier: Modifier = Modifier,
    onAnalyzeFrame: (Bitmap) -> Unit = {}
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // 1. AR Viewfinder / Camera Backdrop
        ArViewportCanvas(
            uiState = uiState,
            onAnalyzeFrame = onAnalyzeFrame,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Top Controls Chrome (Status pill + Flash + Flip Camera + Settings)
        TopMinimalChrome(
            uiState = uiState,
            onEvent = onEvent,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
        )

        // 3. Bottom Controls — Direction Switcher & Translation / Text Box
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            LiquidGlassCard(
                isDarkTheme = uiState.isDarkTheme,
                modifier = Modifier.fillMaxWidth()
            ) {
                DirectionSegmentedSwitcher(
                    currentDirection = uiState.direction,
                    onSelectDirection = { onEvent(TranslatorUiEvent.SelectDirection(it)) },
                    isDarkTheme = uiState.isDarkTheme
                )

                Spacer(modifier = Modifier.height(12.dp))

                AnimatedContent(
                    targetState = uiState.direction,
                    label = "HudContentTransition"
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

        // 4. Modal Settings Sheet
        if (uiState.isSettingsOpen) {
            SettingsBottomSheet(
                uiState = uiState,
                onEvent = onEvent
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun TranslatorScreenSignToTextPreview() {
    AslTranslatorTheme(darkTheme = true) {
        TranslatorScreen(
            uiState = TranslatorUiState(direction = TranslationDirection.SIGN_TO_TEXT),
            onEvent = {}
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun TranslatorScreenTextToSignPreview() {
    AslTranslatorTheme(darkTheme = true) {
        TranslatorScreen(
            uiState = TranslatorUiState(direction = TranslationDirection.TEXT_TO_SIGN),
            onEvent = {}
        )
    }
}
