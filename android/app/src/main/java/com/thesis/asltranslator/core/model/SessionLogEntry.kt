package com.thesis.asltranslator.core.model

import androidx.compose.runtime.Immutable

@Immutable
data class SessionLogEntry(
    val id: String,
    val timestamp: String,
    val direction: TranslationDirection,
    val primaryText: String,
    val glossSequence: List<String>,
    val confidencePct: Int? = null,
    val hasOovWarning: Boolean = false
)
