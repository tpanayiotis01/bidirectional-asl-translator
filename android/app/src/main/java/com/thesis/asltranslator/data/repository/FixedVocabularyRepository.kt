package com.thesis.asltranslator.data.repository

/**
 * Repository for the fixed ASL vocabulary supported by the research prototype.
 * Populated with demonstration vocabulary in Phase 2 and model-backed labels in Phase 4.
 */
object FixedVocabularyRepository {
    val supportedGlosses: Set<String> = setOf(
        "HELLO",
        "ASSISTANCE",
        "CLINIC",
        "STRAIGHT AHEAD",
        "RIGHT",
        "THANK YOU",
        "YES",
        "FOLLOW ME",
        "EXIT"
    )
}
