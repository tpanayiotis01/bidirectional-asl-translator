package com.thesis.asltranslator.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.thesis.asltranslator.core.designsystem.component.SlidingSegmentedControl
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassBorderDim
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassBorderDim
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassRecessed
import com.thesis.asltranslator.feature.translator.AnimationSpeed
import com.thesis.asltranslator.feature.translator.TranslationTextScale
import com.thesis.asltranslator.feature.translator.TranslatorUiEvent
import com.thesis.asltranslator.feature.translator.TranslatorUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    uiState: TranslatorUiState,
    onEvent: (TranslatorUiEvent) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = { onEvent(TranslatorUiEvent.DismissBottomSheet) },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Sheet header
            Column {
                Text(
                    text = "SETTINGS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "Translation & Display",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            // 1. Appearance (Dark / Light smooth slider)
            SegmentedSettingCard(
                title = "Appearance",
                subtitle = "Switch between Dark and Light display themes",
                options = listOf("Dark" to true, "Light" to false),
                selectedValue = uiState.isDarkTheme,
                isDarkTheme = uiState.isDarkTheme,
                onSelect = { onEvent(TranslatorUiEvent.SelectDarkTheme(it)) }
            )

            // 2. Translation Text Size (smooth slider)
            SegmentedSettingCard(
                title = "Translation Text Size",
                subtitle = "Adjust text scale for comfortable reading at a distance",
                options = TranslationTextScale.entries.map { it.label to it },
                selectedValue = uiState.textScale,
                isDarkTheme = uiState.isDarkTheme,
                onSelect = { onEvent(TranslatorUiEvent.SelectTextScale(it)) }
            )

            // 3. Sign Animation Speed (smooth slider)
            SegmentedSettingCard(
                title = "Sign Animation Speed",
                subtitle = "Playback speed for sign representations (Text → Sign)",
                options = AnimationSpeed.entries.map { it.label to it },
                selectedValue = uiState.animationSpeed,
                isDarkTheme = uiState.isDarkTheme,
                onSelect = { onEvent(TranslatorUiEvent.SelectAnimationSpeed(it)) }
            )
        }
    }
}

/** Setting card wrapping a smooth sliding segmented control. */
@Composable
private fun <T> SegmentedSettingCard(
    title: String,
    subtitle: String,
    options: List<Pair<String, T>>,
    selectedValue: T,
    isDarkTheme: Boolean,
    onSelect: (T) -> Unit
) {
    val cardBg = if (isDarkTheme) ObsidianGlassRecessed else MaterialTheme.colorScheme.surfaceVariant
    val borderColor = if (isDarkTheme) ObsidianGlassBorderDim else CeramicGlassBorderDim

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(cardBg)
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        SlidingSegmentedControl(
            options = options,
            selectedValue = selectedValue,
            onSelect = onSelect,
            isDarkTheme = isDarkTheme
        )
    }
}
