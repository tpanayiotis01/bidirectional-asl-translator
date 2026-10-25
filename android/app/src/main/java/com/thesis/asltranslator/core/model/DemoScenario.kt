package com.thesis.asltranslator.core.model

import androidx.compose.runtime.Immutable

@Immutable
enum class DemoScenario(
    val shortName: String,
    val recognizedSentence: String,
    val glossSequence: List<String>,
    val confidencePct: Int,
    val latencyMs: Int,
    val fps: Int,
    val activeGlossBadge: String
) {
    CLINIC_ASSISTANCE(
        shortName = "Clinic Assist",
        recognizedSentence = "Hello, I need assistance finding the clinic.",
        glossSequence = listOf("HELLO", "NEED", "ASSISTANCE", "CLINIC"),
        confidencePct = 98,
        latencyMs = 14,
        fps = 30,
        activeGlossBadge = "ASL • ASSISTANCE (98%)"
    ),
    DIRECTIONS_EXIT(
        shortName = "Exit Query",
        recognizedSentence = "Where is the exit? Thank you.",
        glossSequence = listOf("WHERE", "EXIT", "THANK YOU"),
        confidencePct = 95,
        latencyMs = 15,
        fps = 29,
        activeGlossBadge = "ASL • EXIT (95%)"
    ),
    MEDICAL_HELP(
        shortName = "Medical Help",
        recognizedSentence = "Please help me, I have pain and need a doctor.",
        glossSequence = listOf("PLEASE", "HELP", "PAIN", "NEED", "DOCTOR"),
        confidencePct = 97,
        latencyMs = 13,
        fps = 30,
        activeGlossBadge = "ASL • DOCTOR (97%)"
    ),
    LOW_CONFIDENCE(
        shortName = "Low Confidence",
        recognizedSentence = "Hand partially occluded — move hand into AR frame.",
        glossSequence = listOf("HELLO", "WAIT"),
        confidencePct = 54,
        latencyMs = 21,
        fps = 24,
        activeGlossBadge = "LOW CONFIDENCE • 54%"
    )
}
