package com.thesis.asltranslator.feature.translator.component

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassFill
import com.thesis.asltranslator.core.designsystem.theme.ElectricCyan
import com.thesis.asltranslator.core.designsystem.theme.JointActiveGreen
import com.thesis.asltranslator.core.designsystem.theme.ObsidianDeepCanvas
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassBorderLight
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassFill
import com.thesis.asltranslator.core.designsystem.theme.SpeechBlue
import com.thesis.asltranslator.core.designsystem.theme.WarningAmber
import com.thesis.asltranslator.core.designsystem.theme.WarningRed
import com.thesis.asltranslator.core.model.TokenSupportStatus
import com.thesis.asltranslator.core.model.TranslationDirection
import com.thesis.asltranslator.feature.translator.TranslatorUiEvent
import com.thesis.asltranslator.feature.translator.TranslatorUiState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private val HAND_CONNECTIONS = listOf(
    // Thumb
    0 to 1, 1 to 2, 2 to 3, 3 to 4,
    // Index
    0 to 5, 5 to 6, 6 to 7, 7 to 8,
    // Middle
    0 to 9, 9 to 10, 10 to 11, 11 to 12,
    // Ring
    0 to 13, 13 to 14, 14 to 15, 15 to 16,
    // Pinky
    0 to 17, 17 to 18, 18 to 19, 19 to 20,
    // Palm bridge
    5 to 9, 9 to 13, 13 to 17
)

@Composable
fun ArViewportCanvas(
    uiState: TranslatorUiState,
    onEvent: (TranslatorUiEvent) -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "arViewportLoop")
    val animPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = (2600 / uiState.playbackSpeed).roundToInt().coerceAtLeast(900),
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "gesturePhase"
    )

    Box(modifier = modifier.fillMaxSize()) {
        if (!uiState.isCameraActive) {
            PrivacyShutterStandbyView(
                isDarkTheme = uiState.isDarkTheme,
                onResumeCamera = { onEvent(TranslatorUiEvent.ToggleCameraActive) }
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawSimulatedCameraFeedBackdrop(
                    isDarkTheme = uiState.isDarkTheme,
                    isTorchEnabled = uiState.isTorchEnabled,
                    isFrontCamera = uiState.isFrontCamera
                )

                drawOpticalTargetingReticle(
                    accentColor = if (uiState.isConfidenceBelowThreshold &&
                        uiState.direction == TranslationDirection.SIGN_TO_TEXT
                    ) {
                        WarningAmber
                    } else {
                        ElectricCyan
                    }
                )

                if (uiState.direction == TranslationDirection.SIGN_TO_TEXT) {
                    if (uiState.showLandmarkSkeleton) {
                        drawMediaPipe21HandSkeleton(
                            phase = animPhase,
                            isMirrored = uiState.isFrontCamera,
                            poseSeed = uiState.activeDemoScenario.ordinal,
                            isLowConfidence = uiState.isConfidenceBelowThreshold
                        )
                    }
                } else {
                    val activeToken = uiState.currentActiveToken
                    val effectivePhase = if (uiState.isPlayingSynthesis) animPhase else 0.6f
                    drawHolographicSigningRig(
                        phase = effectivePhase,
                        posePreset = activeToken?.posePresetIndex ?: 0,
                        isOov = activeToken?.status == TokenSupportStatus.OUT_OF_VOCABULARY
                    )
                }
            }

            // Floating AR Telemetry / Hand-Anchored Pill in the upper-middle viewport
            FloatingArViewportTag(
                uiState = uiState,
                animPhase = animPhase,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 154.dp, start = 20.dp, end = 20.dp)
            )
        }
    }
}

@Composable
private fun FloatingArViewportTag(
    uiState: TranslatorUiState,
    animPhase: Float,
    modifier: Modifier = Modifier
) {
    val driftX = (sin(animPhase.toDouble()) * 8.0).roundToInt()
    val driftY = (cos(animPhase.toDouble()) * 5.0).roundToInt()

    val pillBg = if (uiState.isDarkTheme) ObsidianGlassFill else CeramicGlassFill
    val activeToken = uiState.currentActiveToken

    val badgeColor = when {
        uiState.direction == TranslationDirection.SIGN_TO_TEXT && uiState.isConfidenceBelowThreshold -> WarningAmber
        uiState.direction == TranslationDirection.SIGN_TO_TEXT -> JointActiveGreen
        activeToken?.status == TokenSupportStatus.OUT_OF_VOCABULARY -> WarningRed
        else -> ElectricCyan
    }

    val titleText = when (uiState.direction) {
        TranslationDirection.SIGN_TO_TEXT -> uiState.activeDemoScenario.activeGlossBadge
        TranslationDirection.TEXT_TO_SIGN -> {
            if (activeToken == null) {
                "HOLOGRAPHIC RIG • READY"
            } else if (activeToken.status == TokenSupportStatus.OUT_OF_VOCABULARY) {
                "OOV UNSUPPORTED • [${activeToken.gloss}]"
            } else {
                val idx = uiState.activeSignTokenIndex + 1
                val total = uiState.tokenizedSigns.size
                "SYNTHESIZING ASL • [${activeToken.gloss}] ($idx/$total)"
            }
        }
    }

    val subtitleText = when (uiState.direction) {
        TranslationDirection.SIGN_TO_TEXT -> {
            val lens = if (uiState.isFrontCamera) "FRONT MIRRORED" else "REAR RGB"
            "21-JOINT MEDIAPIPE OVERLAY • $lens (DEMO)"
        }
        TranslationDirection.TEXT_TO_SIGN -> {
            activeToken?.handshapeSummary ?: "Enter text below to animate fixed-vocabulary signs"
        }
    }

    Column(
        modifier = modifier
            .offset { IntOffset(driftX, driftY) }
            .clip(RoundedCornerShape(18.dp))
            .background(pillBg)
            .border(1.dp, badgeColor.copy(alpha = 0.65f), RoundedCornerShape(18.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(badgeColor)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = titleText,
                style = MaterialTheme.typography.labelSmall,
                color = badgeColor
            )
        }
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitleText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun PrivacyShutterStandbyView(
    isDarkTheme: Boolean,
    onResumeCamera: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isDarkTheme) ObsidianDeepCanvas else Color(0xFFE8EEF6)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height * 0.42f)
            listOf(70f, 130f, 195f, 260f).forEachIndexed { idx, radius ->
                drawCircle(
                    color = ElectricCyan.copy(alpha = 0.14f - idx * 0.025f),
                    radius = radius,
                    center = center,
                    style = Stroke(width = 1.5f)
                )
            }
        }

        Column(
            modifier = Modifier
                .padding(horizontal = 32.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(if (isDarkTheme) ObsidianGlassFill else CeramicGlassFill)
                .border(1.dp, ObsidianGlassBorderLight, RoundedCornerShape(28.dp))
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(WarningRed.copy(alpha = 0.16f))
                    .border(1.dp, WarningRed.copy(alpha = 0.6f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Lock,
                    contentDescription = null,
                    tint = WarningRed,
                    modifier = Modifier.size(26.dp)
                )
            }

            Text(
                text = "CAMERA INACTIVE • PRIVACY SHUTTER ENGAGED",
                style = MaterialTheme.typography.labelSmall,
                color = WarningRed,
                textAlign = TextAlign.Center
            )

            Text(
                text = "Optical Feed Paused",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )

            Text(
                text = "No RGB camera frames or MediaPipe hand landmarks are processed while the privacy shutter is engaged.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(4.dp))

            Button(
                onClick = onResumeCamera,
                colors = ButtonDefaults.buttonColors(
                    containerColor = ElectricCyan,
                    contentColor = ObsidianDeepCanvas
                ),
                shape = CircleShape
            ) {
                Icon(
                    imageVector = Icons.Default.Videocam,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Resume Camera Feed",
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

private fun DrawScope.drawSimulatedCameraFeedBackdrop(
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

    // Subtle spatial calibration grid
    val gridColor = if (isDarkTheme) {
        ElectricCyan.copy(alpha = 0.055f)
    } else {
        SpeechBlue.copy(alpha = 0.08f)
    }
    val step = 68.dp.toPx()
    var x = 0f
    while (x < size.width) {
        drawLine(
            color = gridColor,
            start = Offset(x, 0f),
            end = Offset(x, size.height),
            strokeWidth = 1f
        )
        x += step
    }
    var y = 0f
    while (y < size.height) {
        drawLine(
            color = gridColor,
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 1f
        )
        y += step
    }

    // Torch radial illumination glow when enabled
    if (isTorchEnabled && !isFrontCamera) {
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    WarningAmber.copy(alpha = 0.22f),
                    ElectricCyan.copy(alpha = 0.08f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.5f, size.height * 0.38f),
                radius = size.minDimension * 0.65f
            ),
            radius = size.minDimension * 0.65f,
            center = Offset(size.width * 0.5f, size.height * 0.38f)
        )
    }
}

private fun DrawScope.drawOpticalTargetingReticle(accentColor: Color) {
    val left = size.width * 0.14f
    val right = size.width * 0.86f
    val top = size.height * 0.20f
    val bottom = size.height * 0.56f
    val cornerLen = 28.dp.toPx()
    val stroke = 2.dp.toPx()
    val color = accentColor.copy(alpha = 0.42f)

    // Top-left bracket
    drawLine(color, Offset(left, top), Offset(left + cornerLen, top), stroke, StrokeCap.Round)
    drawLine(color, Offset(left, top), Offset(left, top + cornerLen), stroke, StrokeCap.Round)

    // Top-right bracket
    drawLine(color, Offset(right, top), Offset(right - cornerLen, top), stroke, StrokeCap.Round)
    drawLine(color, Offset(right, top), Offset(right, top + cornerLen), stroke, StrokeCap.Round)

    // Bottom-left bracket
    drawLine(color, Offset(left, bottom), Offset(left + cornerLen, bottom), stroke, StrokeCap.Round)
    drawLine(color, Offset(left, bottom), Offset(left, bottom - cornerLen), stroke, StrokeCap.Round)

    // Bottom-right bracket
    drawLine(color, Offset(right, bottom), Offset(right - cornerLen, bottom), stroke, StrokeCap.Round)
    drawLine(color, Offset(right, bottom), Offset(right, bottom - cornerLen), stroke, StrokeCap.Round)
}

private fun DrawScope.drawMediaPipe21HandSkeleton(
    phase: Float,
    isMirrored: Boolean,
    poseSeed: Int,
    isLowConfidence: Boolean
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.39f
    val scale = size.minDimension * 0.33f
    val mirrorSign = if (isMirrored) -1f else 1f

    val swayX = sin(phase) * 0.04f
    val swayY = cos(phase * 0.8f) * 0.03f
    val flex = (sin(phase * 1.4f + poseSeed) * 0.05f)

    // Normalized 21 MediaPipe hand landmarks relative to hand center
    val relativeLandmarks = listOf(
        Offset(0.00f, 0.42f),   // 0: WRIST
        // Thumb (1..4)
        Offset(-0.18f, 0.30f),
        Offset(-0.31f, 0.16f),
        Offset(-0.40f, 0.02f),
        Offset(-0.47f - flex, -0.10f),
        // Index (5..8)
        Offset(-0.16f, 0.04f),
        Offset(-0.19f, -0.16f),
        Offset(-0.20f, -0.32f),
        Offset(-0.21f, -0.46f + flex),
        // Middle (9..12)
        Offset(-0.04f, 0.01f),
        Offset(-0.04f, -0.21f),
        Offset(-0.04f, -0.38f),
        Offset(-0.04f, -0.52f - flex),
        // Ring (13..16)
        Offset(0.08f, 0.04f),
        Offset(0.10f, -0.16f),
        Offset(0.11f, -0.31f),
        Offset(0.12f, -0.44f + flex),
        // Pinky (17..20)
        Offset(0.20f, 0.11f),
        Offset(0.25f, -0.06f),
        Offset(0.28f, -0.19f),
        Offset(0.31f, -0.30f - flex)
    )

    val points = relativeLandmarks.map { pt ->
        Offset(
            x = cx + (pt.x * mirrorSign + swayX) * scale,
            y = cy + (pt.y + swayY) * scale
        )
    }

    val boneColor = if (isLowConfidence) WarningAmber else ElectricCyan
    val jointColor = if (isLowConfidence) WarningAmber else JointActiveGreen

    // Outer ambient glow on bones
    HAND_CONNECTIONS.forEach { (startIdx, endIdx) ->
        drawLine(
            color = boneColor.copy(alpha = 0.26f),
            start = points[startIdx],
            end = points[endIdx],
            strokeWidth = 9.dp.toPx(),
            cap = StrokeCap.Round
        )
        drawLine(
            color = boneColor,
            start = points[startIdx],
            end = points[endIdx],
            strokeWidth = 3.dp.toPx(),
            cap = StrokeCap.Round
        )
    }

    // Draw all 21 joints
    points.forEachIndexed { idx, pt ->
        val isFingertipOrWrist = idx == 0 || idx == 4 || idx == 8 || idx == 12 || idx == 16 || idx == 20
        val radius = if (isFingertipOrWrist) 6.5.dp.toPx() else 4.5.dp.toPx()
        drawCircle(
            color = jointColor.copy(alpha = 0.30f),
            radius = radius * 1.9f,
            center = pt
        )
        drawCircle(
            color = jointColor,
            radius = radius,
            center = pt
        )
        drawCircle(
            color = ObsidianDeepCanvas,
            radius = radius * 0.38f,
            center = pt
        )
    }
}

private fun DrawScope.drawHolographicSigningRig(
    phase: Float,
    posePreset: Int,
    isOov: Boolean
) {
    val cx = size.width * 0.5f
    val cy = size.height * 0.38f
    val unit = size.minDimension * 0.28f

    val primaryColor = if (isOov) WarningRed else ElectricCyan
    val secondaryColor = if (isOov) WarningAmber else JointActiveGreen

    // Holographic upper-body torso & shoulder reference wireframe
    val neck = Offset(cx, cy - unit * 0.52f)
    val headCenter = Offset(cx, cy - unit * 0.82f)
    val leftShoulder = Offset(cx - unit * 0.62f, cy - unit * 0.36f)
    val rightShoulder = Offset(cx + unit * 0.62f, cy - unit * 0.36f)
    val sternum = Offset(cx, cy + unit * 0.18f)

    // Head halo
    drawCircle(
        color = primaryColor.copy(alpha = 0.35f),
        radius = unit * 0.22f,
        center = headCenter,
        style = Stroke(width = 2.dp.toPx())
    )

    // Torso reference lines
    drawLine(primaryColor.copy(alpha = 0.35f), leftShoulder, rightShoulder, 2.5.dp.toPx(), StrokeCap.Round)
    drawLine(primaryColor.copy(alpha = 0.28f), neck, sternum, 2.dp.toPx(), StrokeCap.Round)

    // Compute animated hand positions based on posePreset
    val wave = sin(phase)
    val cosWave = cos(phase)

    val leftWrist = when (posePreset % 5) {
        0 -> Offset(cx - unit * (0.38f + 0.08f * wave), cy + unit * (0.05f + 0.06f * cosWave))
        1 -> Offset(cx - unit * 0.25f, cy - unit * (0.08f + 0.10f * wave))
        2 -> Offset(cx - unit * 0.45f, cy + unit * 0.12f)
        3 -> Offset(cx - unit * (0.30f - 0.10f * wave), cy - unit * 0.04f)
        else -> Offset(cx - unit * 0.35f, cy + unit * (0.08f * wave))
    }

    val rightWrist = when (posePreset % 5) {
        0 -> Offset(cx + unit * (0.36f + 0.10f * cosWave), cy - unit * (0.12f + 0.08f * wave))
        1 -> Offset(cx + unit * (0.22f + 0.12f * wave), cy - unit * 0.18f)
        2 -> Offset(cx + unit * 0.30f, cy - unit * (0.05f + 0.14f * sin(phase)))
        3 -> Offset(cx + unit * (0.34f + 0.08f * wave), cy - unit * 0.06f)
        else -> Offset(cx + unit * (0.28f + 0.12f * cosWave), cy - unit * (0.10f + 0.08f * wave))
    }

    val leftElbow = Offset((leftShoulder.x + leftWrist.x) * 0.5f - unit * 0.14f, cy + unit * 0.14f)
    val rightElbow = Offset((rightShoulder.x + rightWrist.x) * 0.5f + unit * 0.14f, cy + unit * 0.12f)

    // Draw holographic arms
    listOf(
        leftShoulder to leftElbow,
        leftElbow to leftWrist,
        rightShoulder to rightElbow,
        rightElbow to rightWrist
    ).forEach { (a, b) ->
        drawLine(primaryColor.copy(alpha = 0.24f), a, b, 8.dp.toPx(), StrokeCap.Round)
        drawLine(primaryColor, a, b, 2.8.dp.toPx(), StrokeCap.Round)
    }

    // Motion trajectory arc between hands
    val trajectoryPath = Path().apply {
        moveTo(leftWrist.x, leftWrist.y)
        quadraticTo(
            cx,
            cy - unit * (0.34f + 0.08f * wave),
            rightWrist.x,
            rightWrist.y
        )
    }
    drawPath(
        path = trajectoryPath,
        color = secondaryColor.copy(alpha = 0.45f),
        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
    )

    // Draw stylized 5-finger fan on both wrists
    drawStylizedHolographicHand(leftWrist, unit * 0.22f, isLeft = true, phase = phase, primaryColor, secondaryColor)
    drawStylizedHolographicHand(rightWrist, unit * 0.22f, isLeft = false, phase = phase, primaryColor, secondaryColor)
}

private fun DrawScope.drawStylizedHolographicHand(
    wrist: Offset,
    handScale: Float,
    isLeft: Boolean,
    phase: Float,
    boneColor: Color,
    jointColor: Color
) {
    val dir = if (isLeft) -1f else 1f
    val fingerAngles = listOf(-0.65f, -0.30f, 0.0f, 0.28f, 0.55f)
    drawCircle(jointColor, radius = 5.dp.toPx(), center = wrist)

    fingerAngles.forEachIndexed { idx, baseAngle ->
        val angle = baseAngle * dir - (PI.toFloat() / 2f) + sin(phase + idx * 0.4f) * 0.08f
        val mid = Offset(
            x = wrist.x + cos(angle) * handScale * 0.55f,
            y = wrist.y + sin(angle) * handScale * 0.55f
        )
        val tip = Offset(
            x = wrist.x + cos(angle) * handScale,
            y = wrist.y + sin(angle) * handScale
        )
        drawLine(boneColor, wrist, mid, 2.2.dp.toPx(), StrokeCap.Round)
        drawLine(boneColor, mid, tip, 2.dp.toPx(), StrokeCap.Round)
        drawCircle(jointColor, radius = 3.2.dp.toPx(), center = mid)
        drawCircle(jointColor, radius = 4.dp.toPx(), center = tip)
    }
}
