package com.thesis.asltranslator.feature.translator

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.thesis.asltranslator.core.designsystem.theme.AslTranslatorTheme

@Composable
fun TranslatorRoute(
    viewModel: TranslatorViewModel = viewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    AslTranslatorTheme(darkTheme = uiState.isDarkTheme) {
        TranslatorScreen(
            uiState = uiState,
            onEvent = viewModel::onEvent
        )
    }
}
