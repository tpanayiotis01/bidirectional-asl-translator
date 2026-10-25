package com.thesis.asltranslator.data.repository

import com.thesis.asltranslator.core.model.SessionLogEntry
import com.thesis.asltranslator.core.model.SignToken
import com.thesis.asltranslator.core.model.TokenSupportStatus
import com.thesis.asltranslator.core.model.TranslationDirection
import com.thesis.asltranslator.core.model.VocabularyEntry

/**
 * Fixed-vocabulary repository for the Master's thesis prototype.
 * Defines the 20 supported ASL signs, conversational quick phrases from Google Stitch,
 * and deterministic English-to-ASL gloss tokenization with transparent OOV detection.
 */
object FixedVocabularyRepository {

    val vocabularyEntries: List<VocabularyEntry> = listOf(
        VocabularyEntry(
            gloss = "HELLO",
            displayPhrase = "Hello",
            category = "Greeting",
            handshapeSummary = "Open B-hand salute from temple outward",
            isTwoHanded = false,
            posePresetIndex = 0
        ),
        VocabularyEntry(
            gloss = "THANK YOU",
            displayPhrase = "Thank you",
            category = "Greeting",
            handshapeSummary = "Flat hand from chin moving forward",
            isTwoHanded = false,
            posePresetIndex = 1
        ),
        VocabularyEntry(
            gloss = "PLEASE",
            displayPhrase = "Please",
            category = "Greeting",
            handshapeSummary = "Flat palm circular motion on chest",
            isTwoHanded = false,
            posePresetIndex = 2
        ),
        VocabularyEntry(
            gloss = "YES",
            displayPhrase = "Yes",
            category = "Core",
            handshapeSummary = "S-fist nodding movement at wrist",
            isTwoHanded = false,
            posePresetIndex = 3
        ),
        VocabularyEntry(
            gloss = "NO",
            displayPhrase = "No",
            category = "Core",
            handshapeSummary = "Index & middle fingers tap thumb",
            isTwoHanded = false,
            posePresetIndex = 4
        ),
        VocabularyEntry(
            gloss = "ASSISTANCE",
            displayPhrase = "Assistance",
            category = "Medical",
            handshapeSummary = "A-hand lifted upward by flat base palm",
            isTwoHanded = true,
            posePresetIndex = 0
        ),
        VocabularyEntry(
            gloss = "HELP",
            displayPhrase = "Help",
            category = "Medical",
            handshapeSummary = "Thumbs-up fist supported on flat palm",
            isTwoHanded = true,
            posePresetIndex = 1
        ),
        VocabularyEntry(
            gloss = "NEED",
            displayPhrase = "Need",
            category = "Core",
            handshapeSummary = "Bent X-hand downward wrist flex",
            isTwoHanded = false,
            posePresetIndex = 2
        ),
        VocabularyEntry(
            gloss = "CLINIC",
            displayPhrase = "The clinic",
            category = "Medical",
            handshapeSummary = "H-hand draws cross on upper arm",
            isTwoHanded = false,
            posePresetIndex = 3
        ),
        VocabularyEntry(
            gloss = "DOCTOR",
            displayPhrase = "Doctor",
            category = "Medical",
            handshapeSummary = "D/M-hand taps inner wrist pulse point",
            isTwoHanded = true,
            posePresetIndex = 4
        ),
        VocabularyEntry(
            gloss = "PAIN",
            displayPhrase = "Pain / Hurt",
            category = "Medical",
            handshapeSummary = "Dual index fingers jabbing toward each other",
            isTwoHanded = true,
            posePresetIndex = 0
        ),
        VocabularyEntry(
            gloss = "WATER",
            displayPhrase = "Water",
            category = "Medical",
            handshapeSummary = "W-handshape index finger taps chin twice",
            isTwoHanded = false,
            posePresetIndex = 1
        ),
        VocabularyEntry(
            gloss = "STRAIGHT AHEAD",
            displayPhrase = "Straight ahead",
            category = "Navigation",
            handshapeSummary = "Flat B-hand blade extends forward from shoulder",
            isTwoHanded = false,
            posePresetIndex = 2
        ),
        VocabularyEntry(
            gloss = "SECOND DOOR",
            displayPhrase = "Second door",
            category = "Navigation",
            handshapeSummary = "Two-finger numeral twist + B-hands hinge open",
            isTwoHanded = true,
            posePresetIndex = 3
        ),
        VocabularyEntry(
            gloss = "RIGHT",
            displayPhrase = "Right",
            category = "Navigation",
            handshapeSummary = "R-handshape sweeps laterally to right",
            isTwoHanded = false,
            posePresetIndex = 4
        ),
        VocabularyEntry(
            gloss = "LEFT",
            displayPhrase = "Left",
            category = "Navigation",
            handshapeSummary = "L-handshape sweeps laterally to left",
            isTwoHanded = false,
            posePresetIndex = 0
        ),
        VocabularyEntry(
            gloss = "FOLLOW ME",
            displayPhrase = "Follow me",
            category = "Navigation",
            handshapeSummary = "Dual A-hands with thumbs up moving in tandem",
            isTwoHanded = true,
            posePresetIndex = 1
        ),
        VocabularyEntry(
            gloss = "WHERE",
            displayPhrase = "Where",
            category = "Navigation",
            handshapeSummary = "Index finger raised wagging side to side",
            isTwoHanded = false,
            posePresetIndex = 2
        ),
        VocabularyEntry(
            gloss = "EXIT",
            displayPhrase = "Exit",
            category = "Navigation",
            handshapeSummary = "Pointing hand retreating outward through doorway",
            isTwoHanded = true,
            posePresetIndex = 3
        ),
        VocabularyEntry(
            gloss = "WAIT",
            displayPhrase = "Wait",
            category = "Core",
            handshapeSummary = "Open 5-hands palms up wiggling fingers",
            isTwoHanded = true,
            posePresetIndex = 4
        )
    )

    val supportedGlossMap: Map<String, VocabularyEntry> =
        vocabularyEntries.associateBy { it.gloss }

    val quickActionPhrases: List<String> = listOf(
        "The clinic is straight ahead, second door on the right",
        "Yes, please",
        "Follow me",
        "Where is the exit?",
        "Thank you"
    )

    private val grammarStopWords: Set<String> = setOf(
        "THE", "IS", "ARE", "AM", "ON", "IN", "AT", "TO", "A", "AN", "OF", "FOR", "I", "ME", "MY"
    )

    private val phraseAliasMap: List<Pair<String, String>> = listOf(
        "STRAIGHT AHEAD" to "STRAIGHT AHEAD",
        "SECOND DOOR" to "SECOND DOOR",
        "THANK YOU" to "THANK YOU",
        "FOLLOW ME" to "FOLLOW ME"
    )

    private val wordAliasMap: Map<String, String> = mapOf(
        "HI" to "HELLO",
        "THANKS" to "THANK YOU",
        "ASSIST" to "ASSISTANCE",
        "HOSPITAL" to "CLINIC",
        "STRAIGHT" to "STRAIGHT AHEAD",
        "AHEAD" to "STRAIGHT AHEAD",
        "DOOR" to "SECOND DOOR",
        "FOLLOW" to "FOLLOW ME",
        "HURT" to "PAIN"
    )

    fun tokenizeToSignSequence(input: String): List<SignToken> {
        val cleaned = input.uppercase()
            .replace(Regex("[^A-Z0-9\\s]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        if (cleaned.isEmpty()) return emptyList()

        val words = cleaned.split(" ")
        val result = mutableListOf<SignToken>()
        var i = 0

        while (i < words.size) {
            // Check 2-word multi-token phrase first
            if (i + 1 < words.size) {
                val twoWord = "${words[i]} ${words[i + 1]}"
                val matchedPhrase = phraseAliasMap.firstOrNull { it.first == twoWord }
                if (matchedPhrase != null) {
                    val entry = supportedGlossMap[matchedPhrase.second]
                    result.add(
                        SignToken(
                            rawText = twoWord,
                            gloss = matchedPhrase.second,
                            status = TokenSupportStatus.SUPPORTED,
                            category = entry?.category ?: "Core",
                            handshapeSummary = entry?.handshapeSummary ?: "",
                            posePresetIndex = entry?.posePresetIndex ?: 0
                        )
                    )
                    i += 2
                    continue
                }
            }

            val word = words[i]
            if (word in grammarStopWords) {
                i++
                continue
            }

            val resolvedGloss = when {
                word in supportedGlossMap -> word
                word in wordAliasMap -> wordAliasMap.getValue(word)
                else -> null
            }

            if (resolvedGloss != null) {
                val entry = supportedGlossMap[resolvedGloss]
                result.add(
                    SignToken(
                        rawText = word,
                        gloss = resolvedGloss,
                        status = TokenSupportStatus.SUPPORTED,
                        category = entry?.category ?: "Core",
                        handshapeSummary = entry?.handshapeSummary ?: "",
                        posePresetIndex = entry?.posePresetIndex ?: 0
                    )
                )
            } else {
                result.add(
                    SignToken(
                        rawText = word,
                        gloss = word,
                        status = TokenSupportStatus.OUT_OF_VOCABULARY,
                        category = "Unsupported (OOV)",
                        handshapeSummary = "Word outside fixed 20-sign prototype vocabulary",
                        posePresetIndex = 0
                    )
                )
            }
            i++
        }

        return result
    }

    fun initialSessionLogs(): List<SessionLogEntry> = listOf(
        SessionLogEntry(
            id = "turn-1",
            timestamp = "18:30:12",
            direction = TranslationDirection.SIGN_TO_TEXT,
            primaryText = "Hello, I need assistance finding the clinic.",
            glossSequence = listOf("HELLO", "NEED", "ASSISTANCE", "CLINIC"),
            confidencePct = 98,
            hasOovWarning = false
        ),
        SessionLogEntry(
            id = "turn-2",
            timestamp = "18:31:04",
            direction = TranslationDirection.TEXT_TO_SIGN,
            primaryText = "The clinic is straight ahead, second door on the right",
            glossSequence = listOf("CLINIC", "STRAIGHT AHEAD", "SECOND DOOR", "RIGHT"),
            confidencePct = null,
            hasOovWarning = false
        )
    )
}
