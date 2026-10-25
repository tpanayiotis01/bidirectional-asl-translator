package com.thesis.asltranslator.feature.history

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.thesis.asltranslator.core.designsystem.component.TelemetryBadge
import com.thesis.asltranslator.core.designsystem.theme.ElectricCyan
import com.thesis.asltranslator.core.designsystem.theme.JointActiveGreen
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassBorderDim
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassRecessed
import com.thesis.asltranslator.core.designsystem.theme.WarningAmber
import com.thesis.asltranslator.core.model.TranslationDirection
import com.thesis.asltranslator.feature.translator.TranslatorUiEvent
import com.thesis.asltranslator.feature.translator.TranslatorUiState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryBottomSheet(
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
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "BILINGUAL CONVERSATION TRANSCRIPT",
                        style = MaterialTheme.typography.labelSmall,
                        color = ElectricCyan
                    )
                    Text(
                        text = "Session Turn Log",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (uiState.sessionLogs.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { onEvent(TranslatorUiEvent.ClearSessionLogs) },
                        shape = CircleShape
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Clear",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }

            if (uiState.sessionLogs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            if (uiState.isDarkTheme) ObsidianGlassRecessed else MaterialTheme.colorScheme.surfaceVariant
                        )
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "No conversation turns logged yet. Tap 'Log' in the translator HUD to record Sign ↔ Text turns.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(360.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.sessionLogs, key = { it.id }) { item ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(18.dp))
                                .background(
                                    if (uiState.isDarkTheme) ObsidianGlassRecessed else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(1.dp, ObsidianGlassBorderDim, RoundedCornerShape(18.dp))
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TelemetryBadge(
                                    text = item.direction.label,
                                    accentColor = if (item.direction == TranslationDirection.SIGN_TO_TEXT) {
                                        JointActiveGreen
                                    } else {
                                        ElectricCyan
                                    }
                                )

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (item.confidencePct != null) {
                                        Text(
                                            text = "${item.confidencePct}% match",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = JointActiveGreen
                                        )
                                    }
                                    if (item.hasOovWarning) {
                                        Text(
                                            text = "Contains OOV",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = WarningAmber
                                        )
                                    }
                                    Text(
                                        text = item.timestamp,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Text(
                                text = item.primaryText,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface
                            )

                            if (item.glossSequence.isNotEmpty()) {
                                Text(
                                    text = "Glosses: " + item.glossSequence.joinToString(" → ") { "[$it]" },
                                    style = MaterialTheme.typography.labelMedium,
                                    color = ElectricCyan
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
