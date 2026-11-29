package com.thesis.asltranslator.feature.translator.component

import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassBorderDim
import com.thesis.asltranslator.core.designsystem.theme.CeramicGlassFill
import com.thesis.asltranslator.core.designsystem.theme.ElectricCyan
import com.thesis.asltranslator.core.designsystem.theme.ElectricCyanLight
import com.thesis.asltranslator.core.designsystem.theme.JointActiveGreen
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassBorderLight
import com.thesis.asltranslator.core.designsystem.theme.ObsidianGlassFill
import com.thesis.asltranslator.core.designsystem.theme.SpeechBlue
import com.thesis.asltranslator.core.designsystem.theme.WarningAmber
import com.thesis.asltranslator.core.designsystem.theme.WarningRed
import com.thesis.asltranslator.core.model.TranslationDirection
import com.thesis.asltranslator.data.sign2text.HolisticSchema
import com.thesis.asltranslator.feature.translator.TranslatorUiState
import kotlinx.coroutines.delay
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

@Composable
fun ArViewportCanvas(
    uiState: TranslatorUiState,
    modifier: Modifier = Modifier,
    onAnalyzeFrame: (Bitmap) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestAnalyze by rememberUpdatedState(onAnalyzeFrame)
    val latestIsFront by rememberUpdatedState(uiState.isFrontCamera)

    val cameraExecutor = remember { Executors.newSingleThreadExecutor() }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var analyzedFrameSize by remember { mutableStateOf(IntSize.Zero) }
    var arFrameIndex by remember { mutableIntStateOf(0) }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    DisposableEffect(Unit) {
        onDispose { cameraExecutor.shutdown() }
    }

    val isSignToText = uiState.direction == TranslationDirection.SIGN_TO_TEXT
    val showCamera = uiState.hasCameraPermission && (isSignToText || uiState.isArCameraInTextToSign)

    // 1. Bind CameraX only when camera is active; unbind cleanly on Stage to save power
    if (uiState.hasCameraPermission) {
        LaunchedEffect(showCamera, isSignToText, uiState.isFrontCamera, lifecycleOwner) {
            val providerFuture = ProcessCameraProvider.getInstance(context)
            providerFuture.addListener(
                {
                    val cameraProvider = providerFuture.get()
                    cameraProvider.unbindAll()

                    if (!showCamera) {
                        boundCamera = null
                        return@addListener
                    }

                    val preview = Preview.Builder().build().also {
                        it.surfaceProvider = previewView.surfaceProvider
                    }
                    val selector = if (uiState.isFrontCamera) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }

                    boundCamera = if (isSignToText) {
                        val analysis = ImageAnalysis.Builder()
                            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                            .build()
                            .also { analyzerUseCase ->
                                analyzerUseCase.setAnalyzer(cameraExecutor) { imageProxy ->
                                    try {
                                        val bitmap = imageProxy.toUprightBitmap(mirrorHorizontally = latestIsFront)
                                        analyzedFrameSize = IntSize(bitmap.width, bitmap.height)
                                        latestAnalyze(bitmap)
                                    } finally {
                                        imageProxy.close()
                                    }
                                }
                            }
                        cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview, analysis)
                    } else {
                        cameraProvider.bindToLifecycle(lifecycleOwner, selector, preview)
                    }
                },
                ContextCompat.getMainExecutor(context)
            )
        }

        LaunchedEffect(boundCamera, uiState.isTorchEnabled, uiState.isFrontCamera, isSignToText) {
            boundCamera?.cameraControl?.enableTorch(isSignToText && uiState.isTorchEnabled && !uiState.isFrontCamera)
        }
    }

    // 2. Play-once animation timer for Text/Speech -> Sign (restarts on new input or Replay tap)
    LaunchedEffect(
        uiState.direction,
        uiState.arSignFrames,
        uiState.arPlaybackTrigger,
        uiState.animationSpeed
    ) {
        if (isSignToText || uiState.arSignFrames.isEmpty()) {
            arFrameIndex = 0
            return@LaunchedEffect
        }
        val frameDelayMs = (50L / uiState.animationSpeed.multiplier).toLong().coerceAtLeast(16L)
        for (idx in uiState.arSignFrames.indices) {
            arFrameIndex = idx
            if (idx < uiState.arSignFrames.lastIndex) delay(frameDelayMs)
        }
    }

    val activeArFrame = if (!isSignToText && uiState.arSignFrames.isNotEmpty()) {
        uiState.arSignFrames[arFrameIndex.coerceIn(0, uiState.arSignFrames.lastIndex)]
    } else {
        null
    }
    val activeArLabel = if (activeArFrame != null && uiState.arFrameLabels.isNotEmpty()) {
        uiState.arFrameLabels[arFrameIndex.coerceIn(0, uiState.arFrameLabels.lastIndex)]
    } else {
        ""
    }

    // 3. Composite camera feed (or studio stage), stylized signing avatar / live hand HUD, and active gloss pill
    Box(modifier = modifier.fillMaxSize()) {
        if (showCamera) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )
        }

        Canvas(modifier = Modifier.fillMaxSize()) {
            when {
                !isSignToText && !showCamera -> drawHologramStageBackdrop(
                    isDarkTheme = uiState.isDarkTheme,
                    hasActiveSign = activeArFrame != null
                )
                !showCamera -> drawCameraFeedBackdrop(
                    isDarkTheme = uiState.isDarkTheme,
                    isTorchEnabled = uiState.isTorchEnabled,
                    isFrontCamera = uiState.isFrontCamera
                )
            }

            // Subtle contrast scrim behind the signing avatar when overlaid on a live AR camera feed
            if (!isSignToText && showCamera && activeArFrame != null) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0x88080D16), Color(0x36080D16), Color.Transparent),
                        center = Offset(size.width * 0.50f, size.height * 0.40f),
                        radius = size.minDimension * 0.62f
                    ),
                    radius = size.minDimension * 0.62f,
                    center = Offset(size.width * 0.50f, size.height * 0.40f)
                )
            }

            if (isSignToText && uiState.liveLandmarks != null) {
                drawLiveHandOverlay(
                    landmarks240 = uiState.liveLandmarks,
                    frameSize = analyzedFrameSize,
                    isRecording = uiState.isRecordingSign
                )
            }
            if (activeArFrame != null) {
                drawSigningAvatar(
                    landmarks240 = activeArFrame,
                    useLightStage = !uiState.isDarkTheme && !showCamera
                )
            }
            if (isSignToText) {
                val (reticleColor, reticleAlpha, reticleWidth) = when {
                    uiState.isRecordingSign -> Triple(WarningRed, 0.85f, 3.dp)
                    uiState.isTranslatingSign -> Triple(WarningAmber, 0.85f, 3.dp)
                    else -> Triple(ElectricCyan, 0.35f, 2.dp)
                }
                drawViewfinderReticle(
                    accentColor = reticleColor,
                    alpha = reticleAlpha,
                    strokeWidthDp = reticleWidth.toPx()
                )
            }
        }

        if (activeArLabel.isNotEmpty()) {
            val useLightPill = !uiState.isDarkTheme && !showCamera
            Text(
                text = "SIGNING: $activeArLabel",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = if (useLightPill) Color(0xFF0369A1) else ElectricCyanLight,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 100.dp)
                    .background(if (useLightPill) CeramicGlassFill else ObsidianGlassFill, RoundedCornerShape(20.dp))
                    .border(
                        1.dp,
                        if (useLightPill) CeramicGlassBorderDim else ObsidianGlassBorderLight,
                        RoundedCornerShape(20.dp)
                    )
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }
    }
}

private fun ImageProxy.toUprightBitmap(mirrorHorizontally: Boolean): Bitmap {
    val raw = toBitmap()
    val rotation = imageInfo.rotationDegrees
    val maxDim = max(raw.width, raw.height)
    val scale = min(1f, 640f / maxDim.coerceAtLeast(1))
    val matrix = Matrix().apply {
        if (rotation != 0) postRotate(rotation.toFloat())
        val sx = if (mirrorHorizontally) -scale else scale
        postScale(sx, scale)
    }
    return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, matrix, true)
}

private class AvatarFingerSegment(
    val p1: Offset,
    val p2: Offset,
    val width: Float,
    val isTip: Boolean
)

/**
 * Minimalist frosted AR hologram mannequin driven directly by the 80 real 3D Holistic landmarks:
 * smooth studio-lit frosted bust & head, subtle live facial NMM curves, continuous 2-pass arms,
 * and high-contrast luminous anatomical hands (zero uncanny cartoon features or retargeting error).
 */
private fun DrawScope.drawSigningAvatar(
    landmarks240: FloatArray,
    useLightStage: Boolean
) {
    if (landmarks240.size < HolisticSchema.FEATURE_DIM) return

    // 1. Project shoulder-centered 16:9 coordinates onto viewport with true anatomical proportions
    val shoulderPx = size.width * 0.35f
    val yAspectCorrection = 9f / 16f
    val anchorX = size.width * 0.50f
    val anchorY = size.height * 0.40f

    fun rawPoint(idx: Int): Offset? {
        val b = idx * 3
        val x = landmarks240[b]
        val y = landmarks240[b + 1]
        val z = landmarks240[b + 2]
        if (abs(x) < 1e-4f && abs(y) < 1e-4f && abs(z) < 1e-4f) return null
        return Offset(
            x = anchorX + x * shoulderPx,
            y = anchorY + y * yAspectCorrection * shoulderPx
        )
    }

    // Snap pose wrists (47=L, 48=R) onto hand wrists (0=L, 21=R) so arms flow seamlessly into palms
    fun pointOf(idx: Int): Offset? = when (idx) {
        47 -> rawPoint(0) ?: rawPoint(47)
        48 -> rawPoint(21) ?: rawPoint(48)
        else -> rawPoint(idx)
    }

    fun zOf(idx: Int): Float = landmarks240[idx * 3 + 2]

    // Sleek futuristic AR hologram palette: deep frosted glass body + bright luminous hands for maximum clarity
    val bodyHighlight = if (useLightStage) Color(0xFFDCE6F2) else Color(0xFF1F4B66)
    val bodyMid = if (useLightStage) Color(0xFFBCCCE0) else Color(0xFF133349)
    val bodyFade = if (useLightStage) Color(0x00BCCCE0) else Color(0x000D2233)
    val bodyRim = if (useLightStage) Color(0xFF475569) else ElectricCyan
    val armStart = if (useLightStage) Color(0xFF94ADC8) else Color(0xFF19455F)
    val armEnd = if (useLightStage) Color(0xFFC8DCF0) else Color(0xFF2B6F91)
    val armOutline = if (useLightStage) Color(0xFF334155) else ElectricCyanLight
    val handLight = if (useLightStage) Color(0xFFFFFFFF) else Color(0xFFEAF9FF)
    val handMid = if (useLightStage) Color(0xFFE0F2FE) else Color(0xFFB5ECFF)
    val handShadow = if (useLightStage) Color(0xFFBAE6FD) else Color(0xFF67D4F5)
    val handOutline = if (useLightStage) Color(0xFF0369A1) else Color(0xFF0C4A6E)
    val nmmColor = if (useLightStage) Color(0xFF0284C7) else ElectricCyanLight
    val shadowInk = Color(0xFF060A12)

    // Helper: draw one continuous tapered limb segment (used inside 2-pass rendering so joints have zero seams)
    fun drawTaperedFill(
        start: Offset,
        end: Offset,
        startRadius: Float,
        endRadius: Float,
        brush: Brush
    ) {
        val dx = end.x - start.x
        val dy = end.y - start.y
        val len = hypot(dx, dy)
        if (len < 1f) {
            drawCircle(brush = brush, radius = max(startRadius, endRadius), center = start)
            return
        }
        val nx = -dy / len
        val ny = dx / len
        val quad = Path().apply {
            moveTo(start.x + nx * startRadius, start.y + ny * startRadius)
            lineTo(end.x + nx * endRadius, end.y + ny * endRadius)
            lineTo(end.x - nx * endRadius, end.y - ny * endRadius)
            lineTo(start.x - nx * startRadius, start.y - ny * startRadius)
            close()
        }
        drawCircle(brush = brush, radius = startRadius, center = start)
        drawCircle(brush = brush, radius = endRadius, center = end)
        drawPath(quad, brush = brush)
    }

    fun drawTaperedColor(start: Offset, end: Offset, startRadius: Float, endRadius: Float, color: Color) {
        drawTaperedFill(start, end, startRadius, endRadius, Brush.linearGradient(listOf(color, color)))
    }

    // Helper: draw one continuous 2-pass arm + 3-pass luminous anatomical hand (zero sleeve overlap or joint seams)
    fun drawHologramArmAndHand(shIdx: Int, elbowIdx: Int, wristIdx: Int, handOffset: Int) {
        val sh = pointOf(shIdx)
        val el = pointOf(elbowIdx)
        val wr = pointOf(wristIdx)

        // 1. Continuous frosted arm (shoulder -> elbow -> wrist) in 2 passes (outline first, gradient fill on top)
        if (sh != null && el != null) {
            val rSh = shoulderPx * 0.088f
            val rEl = shoulderPx * 0.072f
            val rWr = shoulderPx * 0.052f
            val rimPad = 1.1.dp.toPx()

            drawTaperedColor(sh, el, rSh + rimPad, rEl + rimPad, armOutline.copy(alpha = 0.34f))
            if (wr != null) {
                drawTaperedColor(el, wr, rEl + rimPad, rWr + rimPad, armOutline.copy(alpha = 0.40f))
            }
            drawTaperedFill(sh, el, rSh, rEl, Brush.linearGradient(listOf(armStart, armEnd), start = sh, end = el))
            if (wr != null) {
                drawTaperedFill(el, wr, rEl, rWr, Brush.linearGradient(listOf(armEnd, handShadow), start = el, end = wr))
            }
        }

        // 2. Seamless 3-pass luminous anatomical hand (drop shadow -> crisp outline -> bright frosted fill)
        val wrist = pointOf(handOffset) ?: return
        val palmIndices = listOf(0, 1, 2, 5, 9, 13, 17)
        val palmPts = palmIndices.mapNotNull { pointOf(handOffset + it) }

        var zSum = 0f
        var zCount = 0
        for (i in 0 until 21) {
            if (pointOf(handOffset + i) != null) {
                zSum += zOf(handOffset + i)
                zCount++
            }
        }
        val avgZ = if (zCount > 0) zSum / zCount else 0f
        val depthScale = (1f - avgZ * 0.16f).coerceIn(0.86f, 1.20f)
        val shadowShift = Offset(1.8.dp.toPx(), 3.5.dp.toPx())

        val palmPath = if (palmPts.size >= 4) {
            Path().apply {
                moveTo(palmPts[0].x, palmPts[0].y)
                for (i in 1 until palmPts.size) lineTo(palmPts[i].x, palmPts[i].y)
                close()
            }
        } else {
            null
        }

        val fingerBaseScale = floatArrayOf(1.16f, 0.98f, 1.02f, 0.94f, 0.82f)
        val baseWidth = 5.4.dp.toPx() * depthScale
        val outlineStroke = 1.6.dp.toPx()

        val segments = ArrayList<AvatarFingerSegment>(20)
        HolisticSchema.FINGER_CHAINS.forEachIndexed { fingerIdx, chain ->
            val fScale = fingerBaseScale[fingerIdx]
            for (seg in 0 until chain.lastIndex) {
                val p1 = pointOf(handOffset + chain[seg]) ?: continue
                val p2 = pointOf(handOffset + chain[seg + 1]) ?: continue
                if (hypot(p2.x - p1.x, p2.y - p1.y) > shoulderPx * 1.2f) continue
                val w = (baseWidth * fScale * (1f - seg * 0.13f)).coerceAtLeast(2.6.dp.toPx())
                segments.add(AvatarFingerSegment(p1, p2, w, seg == chain.lastIndex - 1))
            }
        }

        // Pass 1: soft drop shadow so fingers stand out sharply over the torso and face
        if (palmPts.size >= 4) {
            val shadowPalm = Path().apply {
                moveTo(palmPts[0].x + shadowShift.x, palmPts[0].y + shadowShift.y)
                for (i in 1 until palmPts.size) lineTo(palmPts[i].x + shadowShift.x, palmPts[i].y + shadowShift.y)
                close()
            }
            drawPath(shadowPalm, color = shadowInk.copy(alpha = 0.24f))
        }
        for (s in segments) {
            drawLine(shadowInk.copy(alpha = 0.18f), s.p1 + shadowShift * 0.6f, s.p2 + shadowShift * 0.6f, s.width + outlineStroke, StrokeCap.Round)
        }

        // Pass 2: crisp outer contour around palm + fingers
        if (palmPath != null) {
            drawPath(palmPath, color = handOutline.copy(alpha = 0.65f), style = Stroke(width = outlineStroke, join = StrokeJoin.Round))
        }
        for (s in segments) {
            drawLine(handOutline.copy(alpha = 0.68f), s.p1, s.p2, s.width + outlineStroke, StrokeCap.Round)
        }

        // Pass 3: smooth luminous fill merging palm and fingers seamlessly
        if (palmPath != null) {
            val palmCenter = Offset(
                palmPts.map { it.x }.average().toFloat(),
                palmPts.map { it.y }.average().toFloat()
            )
            val palmRadius = max(shoulderPx * 0.16f, hypot(palmCenter.x - wrist.x, palmCenter.y - wrist.y) * 1.4f)
            drawPath(
                path = palmPath,
                brush = Brush.radialGradient(colors = listOf(handLight, handMid, handShadow), center = palmCenter, radius = palmRadius)
            )
        }
        for (s in segments) {
            drawLine(if (s.isTip) handLight else handMid, s.p1, s.p2, s.width, StrokeCap.Round)
        }
    }

    val lSh = pointOf(43)
    val rSh = pointOf(44)
    val lHip = pointOf(49)
    val rHip = pointOf(50)
    val neck = pointOf(51) ?: if (lSh != null && rSh != null) {
        Offset((lSh.x + rSh.x) * 0.5f, (lSh.y + rSh.y) * 0.5f)
    } else {
        null
    }
    val nose = pointOf(77) ?: pointOf(42)
    val chin = pointOf(79)

    val headHeight = if (nose != null && chin != null) {
        (abs(chin.y - nose.y) * 2.40f).coerceIn(shoulderPx * 0.54f, shoulderPx * 0.68f)
    } else {
        shoulderPx * 0.60f
    }
    val headWidth = headHeight * 0.76f
    val headCenter = if (nose != null) {
        val rawCenter = Offset(nose.x, nose.y - headHeight * 0.04f)
        if (neck != null) {
            val blendedX = neck.x + (rawCenter.x - neck.x) * 0.35f
            val clampedY = rawCenter.y.coerceIn(neck.y - headHeight * 0.68f, neck.y - headHeight * 0.54f)
            Offset(blendedX, clampedY)
        } else {
            rawCenter
        }
    } else {
        null
    }

    // 2. Draw sleek frosted mannequin bust & neck (smooth shoulders fading softly at bottom)
    if (lSh != null && rSh != null && neck != null) {
        val torsoBottomY = if (lHip != null && rHip != null) {
            min((lHip.y + rHip.y) * 0.5f, neck.y + shoulderPx * 1.12f)
        } else {
            neck.y + shoulderPx * 1.08f
        }
        val waistHalfW = shoulderPx * 0.40f
        val leftWaist = Offset(neck.x + waistHalfW, torsoBottomY)
        val rightWaist = Offset(neck.x - waistHalfW, torsoBottomY)
        val collarY = neck.y - shoulderPx * 0.06f

        // Smooth sculptural neck seamlessly bridging head and collar
        if (headCenter != null) {
            val neckHalfW = shoulderPx * 0.11f
            val neckTopY = headCenter.y + headHeight * 0.32f
            val neckPath = Path().apply {
                moveTo(headCenter.x - neckHalfW * 0.85f, neckTopY)
                lineTo(headCenter.x + neckHalfW * 0.85f, neckTopY)
                lineTo(neck.x + neckHalfW * 1.10f, collarY + shoulderPx * 0.08f)
                lineTo(neck.x - neckHalfW * 1.10f, collarY + shoulderPx * 0.08f)
                close()
            }
            drawPath(
                path = neckPath,
                brush = Brush.verticalGradient(colors = listOf(bodyMid, bodyHighlight), startY = neckTopY, endY = collarY + shoulderPx * 0.08f)
            )
        }

        val bustPath = Path().apply {
            moveTo(neck.x, collarY)
            cubicTo(
                neck.x + shoulderPx * 0.24f, collarY,
                lSh.x - shoulderPx * 0.05f, lSh.y - shoulderPx * 0.02f,
                lSh.x + shoulderPx * 0.04f, lSh.y + shoulderPx * 0.10f
            )
            cubicTo(
                lSh.x + shoulderPx * 0.01f, (lSh.y + torsoBottomY) * 0.52f,
                leftWaist.x + shoulderPx * 0.04f, torsoBottomY - shoulderPx * 0.18f,
                leftWaist.x, leftWaist.y
            )
            lineTo(rightWaist.x, rightWaist.y)
            cubicTo(
                rightWaist.x - shoulderPx * 0.04f, torsoBottomY - shoulderPx * 0.18f,
                rSh.x - shoulderPx * 0.01f, (rSh.y + torsoBottomY) * 0.52f,
                rSh.x - shoulderPx * 0.04f, rSh.y + shoulderPx * 0.10f
            )
            cubicTo(
                rSh.x + shoulderPx * 0.05f, rSh.y - shoulderPx * 0.02f,
                neck.x - shoulderPx * 0.24f, collarY,
                neck.x, collarY
            )
            close()
        }

        drawPath(
            path = bustPath,
            brush = Brush.verticalGradient(
                colors = listOf(bodyHighlight, bodyMid, bodyFade),
                startY = collarY,
                endY = torsoBottomY
            )
        )

        // Subtle luminous rim along the upper shoulder arc only
        val shoulderRim = Path().apply {
            moveTo(rSh.x - shoulderPx * 0.03f, rSh.y + shoulderPx * 0.09f)
            cubicTo(
                rSh.x + shoulderPx * 0.04f, rSh.y - shoulderPx * 0.02f,
                neck.x - shoulderPx * 0.24f, collarY,
                neck.x, collarY
            )
            cubicTo(
                neck.x + shoulderPx * 0.24f, collarY,
                lSh.x - shoulderPx * 0.04f, lSh.y - shoulderPx * 0.02f,
                lSh.x + shoulderPx * 0.03f, lSh.y + shoulderPx * 0.09f
            )
        }
        drawPath(
            path = shoulderRim,
            color = bodyRim.copy(alpha = if (useLightStage) 0.35f else 0.50f),
            style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round)
        )
    }

    // 3. Draw sleek minimalist sculpted mannequin head + subtle live brow/mouth NMM motion curves (zero cartoon eyes/hair)
    if (nose != null && headCenter != null) {
        drawOval(
            brush = Brush.radialGradient(
                colors = listOf(bodyHighlight, bodyMid),
                center = Offset(headCenter.x - headWidth * 0.12f, headCenter.y - headHeight * 0.14f),
                radius = headHeight * 0.65f
            ),
            topLeft = Offset(headCenter.x - headWidth * 0.50f, headCenter.y - headHeight * 0.50f),
            size = Size(headWidth, headHeight)
        )
        drawOval(
            color = bodyRim.copy(alpha = if (useLightStage) 0.38f else 0.52f),
            topLeft = Offset(headCenter.x - headWidth * 0.50f, headCenter.y - headHeight * 0.50f),
            size = Size(headWidth, headHeight),
            style = Stroke(width = 1.5.dp.toPx())
        )

        // Subtle live facial NMM curves (eyebrows + mouth only — clean futuristic look, zero uncanny valley)
        val faceDx = headCenter.x - nose.x
        val faceDy = headCenter.y - (nose.y - headHeight * 0.04f)
        fun facePt(idx: Int): Offset? = pointOf(idx)?.let { Offset(it.x + faceDx, it.y + faceDy) }

        fun drawNmmArc(indices: List<Int>, strokeDp: Float) {
            val pts = indices.mapNotNull { facePt(it) }
            if (pts.size < 3) return
            val p = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                quadraticTo(pts[pts.size / 2].x, pts[pts.size / 2].y, pts.last().x, pts.last().y)
            }
            drawPath(p, color = nmmColor.copy(alpha = 0.72f), style = Stroke(width = strokeDp.dp.toPx(), cap = StrokeCap.Round))
        }
        drawNmmArc(listOf(53, 54, 55, 56, 57), 1.8f)
        drawNmmArc(listOf(58, 59, 60, 61, 62), 1.8f)

        val mLeft = facePt(69)
        val mRight = facePt(70)
        val mTop = facePt(71)
        val mBot = facePt(72)
        if (mLeft != null && mRight != null && mTop != null && mBot != null) {
            val mouthMidY = (mTop.y + mBot.y) * 0.5f
            val mouthPath = Path().apply {
                moveTo(mLeft.x, mLeft.y)
                quadraticTo((mLeft.x + mRight.x) * 0.5f, mouthMidY, mRight.x, mRight.y)
            }
            drawPath(mouthPath, color = nmmColor.copy(alpha = 0.65f), style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))
        }
    }

    // 4. Draw continuous frosted arms + bright luminous anatomical hands sorted by Z depth (closer arm/hand on top)
    val leftHandZ = if (pointOf(0) != null) zOf(0) else 0f
    val rightHandZ = if (pointOf(21) != null) zOf(21) else 0f
    val drawLeftFirst = leftHandZ >= rightHandZ

    if (drawLeftFirst) {
        drawHologramArmAndHand(43, 45, 47, 0)
        drawHologramArmAndHand(44, 46, 48, 21)
    } else {
        drawHologramArmAndHand(44, 46, 48, 21)
        drawHologramArmAndHand(43, 45, 47, 0)
    }
}

/**
 * Clean, minimal live hand-tracking HUD over the camera feed in Sign -> Text mode:
 * translucent palm glow + smooth rounded finger contours + crisp fingertip rings (zero face/body clutter).
 */
private fun DrawScope.drawLiveHandOverlay(
    landmarks240: FloatArray,
    frameSize: IntSize,
    isRecording: Boolean
) {
    if (landmarks240.size < HolisticSchema.FEATURE_DIM) return

    // Match PreviewView.ScaleType.FILL_CENTER scaling and centering
    val frameW = if (frameSize.width > 0) frameSize.width.toFloat() else size.width
    val frameH = if (frameSize.height > 0) frameSize.height.toFloat() else size.height
    val fillScale = max(size.width / frameW, size.height / frameH)
    val offsetX = (size.width - frameW * fillScale) * 0.5f
    val offsetY = (size.height - frameH * fillScale) * 0.5f

    fun toScreen(idx: Int): Offset? {
        val base = idx * 3
        val x = landmarks240[base]
        val y = landmarks240[base + 1]
        if (abs(x) < 1e-4f && abs(y) < 1e-4f) return null
        return Offset(x * frameW * fillScale + offsetX, y * frameH * fillScale + offsetY)
    }

    val accent = if (isRecording) JointActiveGreen else ElectricCyan
    val palmIndices = listOf(0, 1, 5, 9, 13, 17)
    val fingerTips = intArrayOf(4, 8, 12, 16, 20)
    val fingerWidth = 3.2.dp.toPx()

    for (handOffset in intArrayOf(0, 21)) {
        val palmPts = palmIndices.mapNotNull { toScreen(handOffset + it) }
        if (palmPts.size >= 4) {
            val palmPath = Path().apply {
                moveTo(palmPts[0].x, palmPts[0].y)
                for (i in 1 until palmPts.size) lineTo(palmPts[i].x, palmPts[i].y)
                close()
            }
            drawPath(palmPath, color = accent.copy(alpha = 0.16f))
            drawPath(
                palmPath,
                color = accent.copy(alpha = 0.45f),
                style = Stroke(width = 1.4.dp.toPx(), join = StrokeJoin.Round)
            )
        }

        // Smooth rounded finger strokes with soft outer glow
        for (chain in HolisticSchema.FINGER_CHAINS) {
            for (i in 0 until chain.lastIndex) {
                val p1 = toScreen(handOffset + chain[i]) ?: continue
                val p2 = toScreen(handOffset + chain[i + 1]) ?: continue
                drawLine(accent.copy(alpha = 0.24f), p1, p2, strokeWidth = fingerWidth * 2.2f, cap = StrokeCap.Round)
                drawLine(accent.copy(alpha = 0.85f), p1, p2, strokeWidth = fingerWidth, cap = StrokeCap.Round)
            }
        }

        // Crisp subtle fingertip accent dots
        for (tip in fingerTips) {
            val pt = toScreen(handOffset + tip) ?: continue
            drawCircle(color = accent.copy(alpha = 0.35f), radius = 5.5.dp.toPx(), center = pt)
            drawCircle(color = Color.White.copy(alpha = 0.92f), radius = 2.6.dp.toPx(), center = pt)
        }
    }
}

/** Clean studio stage backdrop for Text/Speech -> Sign adapting smoothly to Dark and Light themes. */
private fun DrawScope.drawHologramStageBackdrop(
    isDarkTheme: Boolean,
    hasActiveSign: Boolean
) {
    val bgColors = if (isDarkTheme) {
        listOf(Color(0xFF070B12), Color(0xFF0E1624), Color(0xFF080C14))
    } else {
        listOf(Color(0xFFEAF0F7), Color(0xFFF6F9FC), Color(0xFFE2EAF4))
    }
    drawRect(brush = Brush.verticalGradient(colors = bgColors))

    val glowAlpha = if (hasActiveSign) 0.12f else 0.06f
    val glowColor = if (isDarkTheme) ElectricCyan else SpeechBlue
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(glowColor.copy(alpha = glowAlpha), Color.Transparent),
            center = Offset(size.width * 0.50f, size.height * 0.40f),
            radius = size.minDimension * 0.65f
        ),
        radius = size.minDimension * 0.65f,
        center = Offset(size.width * 0.50f, size.height * 0.40f)
    )

    val horizonY = size.height * 0.58f
    val floorBottomY = size.height * 0.86f
    val vanishX = size.width * 0.50f
    val gridColor = if (isDarkTheme) ElectricCyan.copy(alpha = 0.07f) else Color(0x1A0F172A)

    for (row in 0..5) {
        val t = (row / 5f) * (row / 5f)
        val y = horizonY + t * (floorBottomY - horizonY)
        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
    }
    for (col in -4..4) {
        val bottomX = vanishX + col * (size.width * 0.22f)
        val topX = vanishX + col * (size.width * 0.05f)
        drawLine(gridColor, Offset(topX, horizonY), Offset(bottomX, floorBottomY), strokeWidth = 1.dp.toPx())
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

private fun DrawScope.drawViewfinderReticle(
    accentColor: Color,
    alpha: Float = 0.35f,
    strokeWidthDp: Float = 2.dp.toPx()
) {
    val left = size.width * 0.12f
    val right = size.width * 0.88f
    val top = size.height * 0.22f
    val bottom = size.height * 0.62f
    val cornerLen = 28.dp.toPx()
    val stroke = strokeWidthDp
    val color = accentColor.copy(alpha = alpha)

    // Top-left
    drawLine(color, Offset(left, top), Offset(left + cornerLen, top), stroke, StrokeCap.Round)
    drawLine(color, Offset(left, top), Offset(left, top + cornerLen), stroke, StrokeCap.Round)

    // Top-right
    drawLine(color, Offset(right, top), Offset(right - cornerLen, top), stroke, StrokeCap.Round)
    drawLine(color, Offset(right, top), Offset(right, top + cornerLen), stroke, StrokeCap.Round)

    // Bottom-left
    drawLine(color, Offset(left, bottom), Offset(left + cornerLen, bottom), stroke, StrokeCap.Round)
    drawLine(color, Offset(left, bottom), Offset(left, bottom - cornerLen), stroke, StrokeCap.Round)

    // Bottom-right
    drawLine(color, Offset(right, bottom), Offset(right - cornerLen, bottom), stroke, StrokeCap.Round)
    drawLine(color, Offset(right, bottom), Offset(right, bottom - cornerLen), stroke, StrokeCap.Round)
}
