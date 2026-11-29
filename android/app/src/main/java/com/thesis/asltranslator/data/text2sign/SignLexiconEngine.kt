package com.thesis.asltranslator.data.text2sign

import android.content.Context
import com.thesis.asltranslator.data.sign2text.HolisticSchema
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale

data class SignTrajectoryResult(
    val frames: List<FloatArray>,
    val frameLabels: List<String>,
    val matchedGlosses: List<String>,
    val unmatchedWords: List<String>
)

/**
 * Offline Text/Speech -> Sign lexicon engine backed by `sign_lexicon_index.json`
 * and `sign_lexicon_80.bin` (little-endian float32 `[24, 240]` clips per entry).
 */
class SignLexiconEngine(context: Context) {

    private val entries: Map<String, Array<FloatArray>>
    private val transitionFrames: Int
    private val maxPhraseWords: Int

    init {
        // 1. Read JSON manifest and binary float32 buffer from app assets
        val indexText = context.assets.open("sign_lexicon_index.json").bufferedReader().use { it.readText() }
        val manifest = JSONObject(indexText)
        transitionFrames = manifest.optInt("transition_frames", 6)

        val binBytes = context.assets.open("sign_lexicon_80.bin").readBytes()
        val buffer = ByteBuffer.wrap(binBytes).order(ByteOrder.LITTLE_ENDIAN)

        // 2. Unpack each entry's `[numFrames, 240]` normalized 80-landmark trajectory
        val entriesJson = manifest.getJSONObject("entries")
        val loaded = LinkedHashMap<String, Array<FloatArray>>(entriesJson.length())
        var longestSpan = 1

        val keys = entriesJson.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val meta = entriesJson.getJSONObject(key)
            val byteOffset = meta.getInt("byte_offset")
            val numFrames = meta.getInt("num_frames")
            val clip = Array(numFrames) { frameIdx ->
                val frameOffset = byteOffset + frameIdx * HolisticSchema.FEATURE_DIM * Float.SIZE_BYTES
                FloatArray(HolisticSchema.FEATURE_DIM) { dim ->
                    buffer.getFloat(frameOffset + dim * Float.SIZE_BYTES)
                }
            }
            loaded[key] = clip
            longestSpan = maxOf(longestSpan, key.split(" ").size)
        }

        entries = loaded
        maxPhraseWords = longestSpan
    }

    /**
     * Map an English sentence to its matched ASL lexicon entries via greedy longest-match
     * and stitch them into one continuous 80-landmark trajectory with linear transitions.
     */
    fun translateToTrajectory(sentence: String): SignTrajectoryResult {
        // 1. Expand spoken digits ('1234' -> 'one two three four') and normalize into lowercase tokens
        val expanded = buildString(sentence.length * 2) {
            for (ch in sentence.lowercase(Locale.US)) {
                when (ch) {
                    '0' -> append(" zero ")
                    '1' -> append(" one ")
                    '2' -> append(" two ")
                    '3' -> append(" three ")
                    '4' -> append(" four ")
                    '5' -> append(" five ")
                    '6' -> append(" six ")
                    '7' -> append(" seven ")
                    '8' -> append(" eight ")
                    '9' -> append(" nine ")
                    else -> append(ch)
                }
            }
        }
        val tokens = expanded
            .replace(Regex("[^a-z\\s]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotEmpty() }

        if (tokens.isEmpty()) {
            return SignTrajectoryResult(emptyList(), emptyList(), emptyList(), emptyList())
        }

        // 2. Greedily match longest available phrase (maxPhraseWords down to 1) from left to right
        val matched = ArrayList<String>()
        val unmatched = ArrayList<String>()
        var i = 0
        while (i < tokens.size) {
            var found: String? = null
            val maxSpan = minOf(maxPhraseWords, tokens.size - i)
            for (span in maxSpan downTo 1) {
                val candidate = tokens.subList(i, i + span).joinToString(" ")
                if (entries.containsKey(candidate)) {
                    found = candidate
                    i += span
                    break
                }
            }
            if (found != null) {
                if (matched.lastOrNull() != found) matched.add(found)
            } else {
                unmatched.add(tokens[i])
                i++
            }
        }

        if (matched.isEmpty()) {
            return SignTrajectoryResult(emptyList(), emptyList(), emptyList(), unmatched)
        }

        // 3. Stitch matched clips with smooth linear transition frames between consecutive signs
        val stitchedFrames = ArrayList<FloatArray>()
        val frameLabels = ArrayList<String>()

        for (idx in matched.indices) {
            val gloss = matched[idx]
            val clip = entries.getValue(gloss)
            val label = gloss.uppercase(Locale.US)

            for (frame in clip) {
                stitchedFrames.add(frame)
                frameLabels.add(label)
            }

            if (idx < matched.lastIndex && transitionFrames > 0) {
                val startPose = clip.last()
                val endPose = entries.getValue(matched[idx + 1]).first()
                for (step in 1..transitionFrames) {
                    val alpha = step.toFloat() / (transitionFrames + 1)
                    val blended = FloatArray(HolisticSchema.FEATURE_DIM) { d ->
                        (1f - alpha) * startPose[d] + alpha * endPose[d]
                    }
                    stitchedFrames.add(blended)
                    frameLabels.add("→")
                }
            }
        }

        return SignTrajectoryResult(
            frames = stitchedFrames,
            frameLabels = frameLabels,
            matchedGlosses = matched.map { it.uppercase(Locale.US) },
            unmatchedWords = unmatched
        )
    }
}
