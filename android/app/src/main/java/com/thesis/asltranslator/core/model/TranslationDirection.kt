package com.thesis.asltranslator.core.model

import androidx.compose.runtime.Immutable

@Immutable
enum class TranslationDirection(val label: String) {
    SIGN_TO_TEXT("Sign → Text"),
    TEXT_TO_SIGN("Text → Sign")
}
