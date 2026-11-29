package com.thesis.asltranslator.data.sign2text

/**
 * Shared 80-landmark MediaPipe Holistic schema matching `ai/notebooks/helpers.py`.
 * Layout per frame (240 floats): 21 Left Hand (0..20) + 21 Right Hand (21..41) +
 * 11 Upper Body (42..52) + 27 Facial Non-Manual Markers (53..79).
 */
object HolisticSchema {
    const val NUM_HOLISTIC_LANDMARKS = 80
    const val FEATURE_DIM = NUM_HOLISTIC_LANDMARKS * 3

    const val IDX_LEFT_SHOULDER = 43
    const val IDX_RIGHT_SHOULDER = 44

    val UPPER_BODY_POSE_INDICES = intArrayOf(0, 11, 12, 13, 14, 15, 16, 23, 24)

    val FACIAL_NMM_INDICES = intArrayOf(
        70, 63, 105, 66, 107,
        336, 296, 334, 293, 300,
        33, 159, 133,
        362, 386, 263,
        61, 291, 0, 17, 78, 308, 13, 14,
        1, 4, 152
    )

    // 5 finger chains from wrist/MCP to fingertip (used for anatomical hand rendering)
    val FINGER_CHAINS: List<IntArray> = listOf(
        intArrayOf(0, 1, 2, 3, 4),      // Thumb
        intArrayOf(5, 6, 7, 8),         // Index
        intArrayOf(9, 10, 11, 12),      // Middle
        intArrayOf(13, 14, 15, 16),     // Ring
        intArrayOf(17, 18, 19, 20)      // Pinky
    )
}
