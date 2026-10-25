package com.thesis.asltranslator.feature.translator.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.dp
import com.thesis.asltranslator.core.designsystem.theme.ElectricCyan
import com.thesis.asltranslator.core.designsystem.theme.SpeechBlue
import com.thesis.asltranslator.core.designsystem.theme.WarningAmber
import com.thesis.asltranslator.feature.translator.TranslatorUiEvent
import com.thesis.asltranslator.feature.translator.TranslatorUiState

@Composable
fun ArViewportCanvas(
    uiState: TranslatorUiState,
    onEvent: (TranslatorUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCameraFeedBackdrop(
                isDarkTheme = uiState.isDarkTheme,
                isTorchEnabled = uiState.isTorchEnabled,
                isFrontCamera = uiState.isFrontCamera
            )
            drawViewfinderReticle(accentColor = ElectricCyan)
        }
    }
}

private fun DrawScope.drawCameraFeedBackdrop(
    isDarkTheme: Boolean,
    isTorchEnabled: Boolean,
    isFrontCamera: Boolean
) {
    val topColor = if (isDarkTheme) Color(0xFF0A0F18) else Color(0xFFDCE6F2)
    val midColor = if (isDarkTheme) Color(0xFF101926) else Color(0xFFE9F0F8)
    val bottomColor = if (isDarkTheme) Color(0xFF090C12) else Color(0xFFD2DFEE)

    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(topColor, midColor, bottomColor)
        )
    )

    // Subtle spatial grid
    val gridColor = if (isDarkTheme) {
        ElectricCyan.copy(alpha = 0.04f)
    } else {
        SpeechBlue.copy(alpha = 0.06f)
    }
    val step = 72.dp.toPx()
    var x = 0f
    while (x < size.width) {
        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), 1f)
        x += step
    }
    var y = 0f
    while (y < size.height) {
        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1f)
        y += step
    }

    // Flash/Torch illumination when active on rear camera
    if (isTorchEnabled && !isFrontCamera) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    WarningAmber.copy(alpha = 0.18f),
                    ElectricCyan.copy(alpha = 0.05f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.5f, size.height * 0.40f),
                radius = size.minDimension * 0.65f
            ),
            radius = size.minDimension * 0.65f,
            center = Offset(size.width * 0.5f, size.height * 0.40f)
        )
    }
}

private fun DrawScope.drawViewfinderReticle(accentColor: Color) {
    val left = size.width * 0.12f
    val right = size.width * 0.88f
    val top = size.height * 0.22f
    val bottom = size.height * 0.62f
    val cornerLen = 28.dp.toPx()
    val stroke = 2.dp.toPx()
    val color = accentColor.copy(alpha = 0.35f)

    // Top-left
    drawLine(color, Offset(left, top), Offset(left + cornerLen, top), stroke, StrokeCap.Round)
    drawLine(color, Offset(left, top), Offset(left, top + cornerLen), stroke, StrokeCap.Round)

    // Top-right
    drawLine(color, Offset(right, top), Offset(right - cornerLen, top), stroke, StrokeCap.Round)
    drawLine(color, Offset(right, top), Offset(right - cornerLen, top), stroke, StrokeCap.Round)

    // Bottom-left
    drawLine(color, Offset(left, bottom), Offset(left + cornerLen, bottom), stroke, StrokeCap.Round)
    drawLine(color, Offset(left, bottom), Offset(left, bottom - cornerLen), stroke, StrokeCap.Round)

    // Bottom-right
    drawLine(color, Offset(right, bottom), Offset(right - cornerLen, bottom), stroke, StrokeCap.Round)
    drawLine(color, Offset(right, bottom), Offset(right, bottom - cornerLen), stroke, StrokeCap.Round)
}
