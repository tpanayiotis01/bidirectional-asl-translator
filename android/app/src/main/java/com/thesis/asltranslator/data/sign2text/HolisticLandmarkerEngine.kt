package com.thesis.asltranslator.data.sign2text

import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.holisticlandmarker.HolisticLandmarker

/**
 * Extracts 80 normalized 3D landmarks (240 floats) per camera frame using MediaPipe Holistic.
 */
class HolisticLandmarkerEngine(context: Context) : AutoCloseable {

    private val landmarker: HolisticLandmarker

    init {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath("holistic_landmarker.task")
            .build()
        val options = HolisticLandmarker.HolisticLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.IMAGE)
            .build()
        landmarker = HolisticLandmarker.createFromOptions(context, options)
    }

    /** Detect pose, hands, and facial NMMs on an upright camera bitmap. */
    fun detectFrame(bitmap: Bitmap): FloatArray {
        val mpImage = BitmapImageBuilder(bitmap).build()
        val result = landmarker.detect(mpImage)
        val pts = FloatArray(HolisticSchema.FEATURE_DIM)

        val leftHand = result.leftHandLandmarks()
        for (i in 0 until minOf(21, leftHand.size)) {
            writeLandmark(pts, i, leftHand[i])
        }

        val rightHand = result.rightHandLandmarks()
        for (i in 0 until minOf(21, rightHand.size)) {
            writeLandmark(pts, 21 + i, rightHand[i])
        }

        val pose = result.poseLandmarks()
        if (pose.size > 24) {
            HolisticSchema.UPPER_BODY_POSE_INDICES.forEachIndexed { offset, mpIdx ->
                writeLandmark(pts, 42 + offset, pose[mpIdx])
            }
            // Derived neck midpoint (index 51) and chest anchor (index 52)
            for (c in 0..2) {
                val shMid = 0.5f * (pts[43 * 3 + c] + pts[44 * 3 + c])
                val hipMid = 0.5f * (pts[49 * 3 + c] + pts[50 * 3 + c])
                pts[51 * 3 + c] = shMid
                pts[52 * 3 + c] = 0.7f * shMid + 0.3f * hipMid
            }
        }

        val face = result.faceLandmarks()
        if (face.size > 386) {
            HolisticSchema.FACIAL_NMM_INDICES.forEachIndexed { offset, mpIdx ->
                writeLandmark(pts, 53 + offset, face[mpIdx])
            }
        }

        return pts
    }

    private fun writeLandmark(out: FloatArray, landmarkIdx: Int, lm: NormalizedLandmark) {
        val base = landmarkIdx * 3
        out[base] = lm.x()
        out[base + 1] = lm.y()
        out[base + 2] = lm.z()
    }

    override fun close() {
        landmarker.close()
    }
}
