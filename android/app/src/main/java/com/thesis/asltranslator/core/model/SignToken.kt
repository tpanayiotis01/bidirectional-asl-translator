package com.thesis.asltranslator.core.model

import androidx.compose.runtime.Immutable

@Immutable
enum class TokenSupportStatus {
    SUPPORTED,
    OUT_OF_VOCABULARY
}

@Immutable
data class SignToken(
    val rawText: String,
    val gloss: String,
    val status: TokenSupportStatus,
    val category: String = "Core",
    val handshapeSummary: String = "Standard dynamic sign",
    val posePresetIndex: Int = 0
)

@Immutable
data class VocabularyEntry(
    val gloss: String,
    val displayPhrase: String,
    val category: String,
    val handshapeSummary: String,
    val isTwoHanded: Boolean,
    val posePresetIndex: Int
)
