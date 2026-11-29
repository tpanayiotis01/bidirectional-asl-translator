package com.thesis.asltranslator.data.sign2text

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.util.Log
import org.json.JSONObject
import java.nio.FloatBuffer
import java.nio.LongBuffer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class SignTranslationResult(
    val sentence: String,
    val keywords: List<String>,
    val confidencePct: Int,
    val latencyMs: Long
)

/**
 * Offline ONNX Runtime translator executing `asl_encoder.onnx` and `asl_decoder_step.onnx`
 * with 16:9 aspect-corrected 80-landmark preprocessing and motion-based active window trimming.
 */
class OnnxSignTranslator(context: Context) : AutoCloseable {

    private val ortEnv: OrtEnvironment = OrtEnvironment.getEnvironment()
    private val encoderSession: OrtSession
    private val decoderSession: OrtSession

    private val idToToken: List<String>

    private val padId = 0
    private val bosId = 1
    private val eosId = 2
    private val unkId = 3

    init {
        // 1. Load token vocabulary exported from Notebook 03
        val vocabJson = context.assets.open("vocab.json").bufferedReader().use { it.readText() }
        val jsonArray = JSONObject(vocabJson).getJSONArray("id_to_token")
        idToToken = List(jsonArray.length()) { i -> jsonArray.getString(i) }

        // 2. Initialize ONNX Runtime sessions for the lightweight encoder and decoder step
        val encBytes = context.assets.open("asl_encoder.onnx").readBytes()
        val decBytes = context.assets.open("asl_decoder_step.onnx").readBytes()
        encoderSession = ortEnv.createSession(encBytes, OrtSession.SessionOptions())
        decoderSession = ortEnv.createSession(decBytes, OrtSession.SessionOptions())
    }

    /** Translate a captured sequence of raw `[240]` landmark frames into an English sentence. */
    fun translate(
        rawFrames: List<FloatArray>,
        frameAspectRatioWH: Float = LANDSCAPE_ASPECT_16_9
    ): SignTranslationResult {
        if (rawFrames.size < 4) {
            return SignTranslationResult("", emptyList(), 0, 0L)
        }
        val t0 = System.nanoTime()

        // 1. Normalize landmarks to shoulder-centered 16:9 geometry and trim stationary hold frames
        val normPts = normalizeHolisticLandmarks(
            frames = rawFrames,
            cleanNoise = true,
            frameAspectRatioWH = frameAspectRatioWH
        )
        val clipSeq = trimAndResampleClip(normPts)

        // 2. Encode sequence (mirroring single-hand left-only clips to right-hand-dominant space)
        val (encOut, usedMirror) = ensureRightHandDominant(clipSeq, runEncoder(clipSeq))
        logClipTelemetry(
            frameCount = rawFrames.size,
            trimmedFrames = clipSeq.size,
            aspectRatioWH = frameAspectRatioWH,
            lhVis = sliceVisibility(clipSeq, 0, 21),
            rhVis = sliceVisibility(clipSeq, 21, 42),
            shVis = shoulderVisibility(rawFrames),
            faceVis = sliceVisibility(clipSeq, 53, 80),
            usedMirror = usedMirror,
            bowLogits = encOut.bowLogits
        )

        // 3. Autoregressively decode token IDs and compute mean token confidence (%)
        val keywords = extractTopKeywords(encOut.bowLogits)
        val (generated, confidencePct) = greedyDecode(encOut.memoryFlat, encOut.numFrames, encOut.bowLogits)
        val sentence = decodeTokenIds(generated)
        val latencyMs = ((System.nanoTime() - t0) / 1_000_000L).coerceAtLeast(1L)

        Log.i(TAG, "Result: \"$sentence\" ($confidencePct%) | keywords=$keywords | latency=${latencyMs}ms")
        return SignTranslationResult(
            sentence = sentence,
            keywords = keywords,
            confidencePct = confidencePct,
            latencyMs = latencyMs
        )
    }

    private data class EncoderOutput(
        val memoryFlat: FloatArray,
        val numFrames: Int,
        val bowLogits: FloatArray
    )

    private fun ensureRightHandDominant(
        clipSeq: Array<FloatArray>,
        initial: EncoderOutput
    ): Pair<EncoderOutput, Boolean> {
        val lhVis = sliceVisibility(clipSeq, 0, 21)
        val rhVis = sliceVisibility(clipSeq, 21, 42)
        // Unconditionally mirror single-handed clips in the Left Hand slot so RH is never 0%
        if (lhVis > 0.25f && rhVis < 0.10f) {
            return runEncoder(mirrorHands(clipSeq)) to true
        }
        if (lhVis > 0.25f && lhVis > rhVis + 0.15f) {
            val mirroredOut = runEncoder(mirrorHands(clipSeq))
            if (maxVocabLogit(mirroredOut.bowLogits) > maxVocabLogit(initial.bowLogits)) {
                return mirroredOut to true
            }
        }
        return initial to false
    }

    @Suppress("UNCHECKED_CAST")
    private fun runEncoder(frames: Array<FloatArray>): EncoderOutput {
        val t = frames.size
        val flatInput = FloatArray(t * HolisticSchema.FEATURE_DIM)
        for (i in 0 until t) {
            System.arraycopy(frames[i], 0, flatInput, i * HolisticSchema.FEATURE_DIM, HolisticSchema.FEATURE_DIM)
        }
        val shape = longArrayOf(1L, t.toLong(), HolisticSchema.FEATURE_DIM.toLong())
        OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(flatInput), shape).use { inputTensor ->
            encoderSession.run(mapOf("src_features" to inputTensor)).use { results ->
                val mem3d = results[0].value as Array<Array<FloatArray>>
                val mem2d = mem3d[0]
                val dModel = mem2d[0].size
                val flatMem = FloatArray(t * dModel)
                for (f in 0 until t) {
                    System.arraycopy(mem2d[f], 0, flatMem, f * dModel, dModel)
                }
                val bow2d = results[1].value as Array<FloatArray>
                return EncoderOutput(flatMem, t, bow2d[0].copyOf())
            }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun greedyDecode(
        memoryFlat: FloatArray,
        numFrames: Int,
        bowLogits: FloatArray
    ): Pair<List<Int>, Int> {
        val vocabSize = idToToken.size
        val dModel = memoryFlat.size / numFrames
        val memShape = longArrayOf(1L, numFrames.toLong(), dModel.toLong())

        val generated = ArrayList<Int>(14)
        val tokenProbs = ArrayList<Float>(13)
        generated.add(bosId)

        // Autoregressively decode tokens until <EOS> or max length, tracking per-token softmax confidence
        OnnxTensor.createTensor(ortEnv, FloatBuffer.wrap(memoryFlat), memShape).use { memTensor ->
            for (step in 0 until 13) {
                val tgtArr = LongArray(generated.size) { generated[it].toLong() }
                val tgtShape = longArrayOf(1L, tgtArr.size.toLong())

                val decLogits = OnnxTensor.createTensor(ortEnv, LongBuffer.wrap(tgtArr), tgtShape).use { tgtTensor ->
                    decoderSession.run(mapOf("tgt_ids" to tgtTensor, "memory" to memTensor)).use { res ->
                        (res[0].value as Array<FloatArray>)[0].copyOf()
                    }
                }

                // Combine decoder logits with Visual BoW guidance (matches Python BOW_FUSION_WEIGHT = 0.25)
                val nextLogits = FloatArray(vocabSize) { i ->
                    decLogits[i] + 0.25f * bowLogits[i]
                }
                nextLogits[padId] = -1e9f
                nextLogits[bosId] = -1e9f
                nextLogits[unkId] = -1e9f

                for (i in 1 until generated.size) {
                    val prevId = generated[i]
                    if (prevId >= 4) nextLogits[prevId] -= 5.0f
                }

                val topCandidates = (0 until vocabSize)
                    .filter { nextLogits[it] > -1e8f }
                    .sortedByDescending { nextLogits[it] }
                    .take(3)
                val bestId = topCandidates.firstOrNull() ?: eosId
                val bestProb = softmaxProbAt(nextLogits, bestId)

                val topDesc = topCandidates.joinToString(", ") { idx ->
                    "${idToToken[idx]}=${fmt(nextLogits[idx])}"
                }
                Log.i(TAG, "Decode step $step: picked='${idToToken[bestId]}' (${pct(bestProb)}%) | top3=[$topDesc]")

                generated.add(bestId)
                if (bestId == eosId) break
                tokenProbs.add(bestProb)
            }
        }

        val confidencePct = if (tokenProbs.isNotEmpty()) {
            (tokenProbs.average() * 100.0).roundToInt().coerceIn(0, 100)
        } else {
            0
        }
        return generated to confidencePct
    }

    /** Compute numerically stable softmax probability for `targetIndex` over valid logits. */
    private fun softmaxProbAt(logits: FloatArray, targetIndex: Int): Float {
        var maxVal = Float.NEGATIVE_INFINITY
        for (v in logits) {
            if (v > -1e8f && v > maxVal) maxVal = v
        }
        if (maxVal == Float.NEGATIVE_INFINITY) return 0f
        var sumExp = 0.0
        for (v in logits) {
            if (v > -1e8f) sumExp += exp((v - maxVal).toDouble())
        }
        return (exp((logits[targetIndex] - maxVal).toDouble()) / sumExp).toFloat()
    }

    private fun extractTopKeywords(bowLogits: FloatArray): List<String> =
        (4 until bowLogits.size)
            .sortedByDescending { bowLogits[it] }
            .take(3)
            .map { idToToken[it] }

    private fun decodeTokenIds(ids: List<Int>): String {
        val words = ArrayList<String>(ids.size)
        for (id in ids) {
            if (id == eosId) break
            if (id in 4 until idToToken.size) words.add(idToToken[id])
        }
        return words.joinToString(" ")
    }

    private fun logClipTelemetry(
        frameCount: Int,
        trimmedFrames: Int,
        aspectRatioWH: Float,
        lhVis: Float,
        rhVis: Float,
        shVis: Float,
        faceVis: Float,
        usedMirror: Boolean,
        bowLogits: FloatArray
    ) {
        Log.i(
            TAG,
            "Clip frames=$frameCount, trimmed=$trimmedFrames, aspect=${fmt(aspectRatioWH)}, " +
                "vis(LH=${pct(lhVis)}%, RH=${pct(rhVis)}%, Sh=${pct(shVis)}%, Face=${pct(faceVis)}%), " +
                "mirror=$usedMirror"
        )

        val top5Bow = (4 until bowLogits.size)
            .sortedByDescending { bowLogits[it] }
            .take(5)
            .joinToString(", ") { "${idToToken[it]}=${fmt(bowLogits[it])}" }
        Log.i(TAG, "Top-5 BoW logits: [$top5Bow]")
    }

    override fun close() {
        encoderSession.close()
        decoderSession.close()
    }

    companion object {
        private const val TAG = "ASL_TRANSLATOR"
        const val LANDSCAPE_ASPECT_16_9 = 16f / 9f

        /**
         * Center on shoulder midpoint, rescale Y from camera aspect ratio into How2Sign 16:9 geometry,
         * and scale by shoulder width.
         */
        fun normalizeHolisticLandmarks(
            frames: List<FloatArray>,
            cleanNoise: Boolean = true,
            frameAspectRatioWH: Float = LANDSCAPE_ASPECT_16_9
        ): Array<FloatArray> {
            val t = frames.size
            val pts = Array(t) { frames[it].copyOf() }
            if (cleanNoise && t >= 3) {
                interpolateShortGaps(pts, maxGap = 5)
            }

            // Map portrait/other aspect Y displacements into the unscaled 16:9 training coordinate system
            val yAspectScale = LANDSCAPE_ASPECT_16_9 / frameAspectRatioWH.coerceIn(0.45f, 1.85f)

            val leftSh = Array(t) { f -> copyPoint(pts[f], HolisticSchema.IDX_LEFT_SHOULDER) }
            val rightSh = Array(t) { f -> copyPoint(pts[f], HolisticSchema.IDX_RIGHT_SHOULDER) }
            val goodIdx = ArrayList<Int>(t)
            for (f in 0 until t) {
                if (hasPoint(leftSh[f]) && hasPoint(rightSh[f]) && dist3(leftSh[f], rightSh[f]) > 0.08f) {
                    goodIdx.add(f)
                }
            }

            if (goodIdx.isNotEmpty() && goodIdx.size < t) {
                val medL = medianPoint(goodIdx.map { leftSh[it] })
                val medR = medianPoint(goodIdx.map { rightSh[it] })
                for (f in 0 until t) {
                    if (!hasPoint(leftSh[f]) || !hasPoint(rightSh[f]) || dist3(leftSh[f], rightSh[f]) <= 0.08f) {
                        leftSh[f] = medL.copyOf()
                        rightSh[f] = medR.copyOf()
                    }
                }
            }

            val out = Array(t) { FloatArray(HolisticSchema.FEATURE_DIM) }
            for (f in 0 until t) {
                val cx = 0.5f * (leftSh[f][0] + rightSh[f][0])
                val cy = 0.5f * (leftSh[f][1] + rightSh[f][1])
                val cz = 0.5f * (leftSh[f][2] + rightSh[f][2])
                val scale = max(dist3(leftSh[f], rightSh[f]), 0.15f)

                for (j in 0 until HolisticSchema.NUM_HOLISTIC_LANDMARKS) {
                    val base = j * 3
                    val x = pts[f][base]
                    val y = pts[f][base + 1]
                    val z = pts[f][base + 2]
                    if (norm3(x, y, z) > 1e-6f) {
                        out[f][base] = ((x - cx) / scale).coerceIn(-3.5f, 3.5f)
                        out[f][base + 1] = (((y - cy) * yAspectScale) / scale).coerceIn(-3.5f, 3.5f)
                        out[f][base + 2] = ((z - cz) / scale).coerceIn(-3.5f, 3.5f)
                    }
                }
            }

            return if (cleanNoise && t >= 3) smoothLandmarksTemporal(out) else out
        }

        /**
         * Trim leading/trailing stationary hold frames using smoothed hand motion energy,
         * and map active frames onto How2Sign's frame-length distribution.
         */
        fun trimAndResampleClip(normalized: Array<FloatArray>): Array<FloatArray> {
            val n = normalized.size
            if (n == 0) return normalized

            val rawMotion = FloatArray(n)
            for (f in 1 until n) {
                val curr = normalized[f]
                val prev = normalized[f - 1]
                var motionSum = 0f
                var motionCount = 0

                for (j in 0 until 42) {
                    val b = j * 3
                    if (norm3(curr[b], curr[b + 1], curr[b + 2]) > 1e-4f &&
                        norm3(prev[b], prev[b + 1], prev[b + 2]) > 1e-4f
                    ) {
                        motionSum += norm3(
                            curr[b] - prev[b],
                            curr[b + 1] - prev[b + 1],
                            curr[b + 2] - prev[b + 2]
                        )
                        motionCount++
                    }
                }

                if (motionCount > 0) {
                    rawMotion[f] = motionSum / motionCount
                }
            }

            // 3-frame moving average to suppress single-frame landmark jitter during holds
            val motion = FloatArray(n) { f ->
                val startK = (f - 1).coerceAtLeast(0)
                val endK = (f + 1).coerceAtMost(n - 1)
                var sum = 0f
                for (k in startK..endK) sum += rawMotion[k]
                sum / (endK - startK + 1)
            }

            var trimmed = normalized
            val peakMotion = motion.maxOrNull() ?: 0f
            if (peakMotion > 0.015f && n > 12) {
                val threshold = max(0.018f, 0.22f * peakMotion)
                val firstActive = motion.indexOfFirst { it >= threshold }
                val lastActive = motion.indexOfLast { it >= threshold }
                if (firstActive in 0..lastActive) {
                    var start = (firstActive - 1).coerceAtLeast(0)
                    var end = (lastActive + 2).coerceAtMost(n)
                    while (end - start < 12 && (start > 0 || end < n)) {
                        if (start > 0) start--
                        if (end - start < 12 && end < n) end++
                    }
                    trimmed = normalized.copyOfRange(start, end)
                }
            }

            return resampleTrajectoryLerp(trimmed, targetFrames = trimmed.size.coerceIn(16, 64))
        }

        fun resampleTrajectoryLerp(
            features: Array<FloatArray>,
            targetFrames: Int
        ): Array<FloatArray> {
            val srcLen = features.size
            if (srcLen == 0) return Array(targetFrames) { FloatArray(HolisticSchema.FEATURE_DIM) }
            if (srcLen == 1) return Array(targetFrames) { features[0].copyOf() }
            if (srcLen == targetFrames) return Array(srcLen) { features[it].copyOf() }

            return Array(targetFrames) { tgtIdx ->
                val pos = tgtIdx.toFloat() * (srcLen - 1) / (targetFrames - 1)
                val left = pos.toInt().coerceIn(0, srcLen - 2)
                val right = left + 1
                val alpha = (pos - left).coerceIn(0f, 1f)
                FloatArray(HolisticSchema.FEATURE_DIM) { d ->
                    (1f - alpha) * features[left][d] + alpha * features[right][d]
                }
            }
        }

        private fun interpolateShortGaps(pts: Array<FloatArray>, maxGap: Int) {
            val t = pts.size
            for (j in 0 until HolisticSchema.NUM_HOLISTIC_LANDMARKS) {
                val base = j * 3
                val valid = ArrayList<Int>(t)
                for (f in 0 until t) {
                    if (norm3(pts[f][base], pts[f][base + 1], pts[f][base + 2]) > 1e-6f) valid.add(f)
                }
                for (k in 0 until valid.size - 1) {
                    val s = valid[k]
                    val e = valid[k + 1]
                    val gap = e - s - 1
                    if (gap in 1..maxGap) {
                        for (f in (s + 1) until e) {
                            val a = (f - s).toFloat() / (e - s)
                            for (c in 0..2) {
                                pts[f][base + c] = (1f - a) * pts[s][base + c] + a * pts[e][base + c]
                            }
                        }
                    }
                }
            }
        }

        private fun smoothLandmarksTemporal(pts: Array<FloatArray>): Array<FloatArray> {
            val t = pts.size
            val out = Array(t) { pts[it].copyOf() }
            for (f in 1 until t - 1) {
                for (j in 0 until HolisticSchema.NUM_HOLISTIC_LANDMARKS) {
                    val b = j * 3
                    val okPrev = norm3(pts[f - 1][b], pts[f - 1][b + 1], pts[f - 1][b + 2]) > 1e-6f
                    val okCurr = norm3(pts[f][b], pts[f][b + 1], pts[f][b + 2]) > 1e-6f
                    val okNext = norm3(pts[f + 1][b], pts[f + 1][b + 1], pts[f + 1][b + 2]) > 1e-6f
                    if (okPrev && okCurr && okNext) {
                        for (c in 0..2) {
                            out[f][b + c] = 0.25f * pts[f - 1][b + c] + 0.50f * pts[f][b + c] + 0.25f * pts[f + 1][b + c]
                        }
                    }
                }
            }
            return out
        }

        private fun mirrorHands(pts: Array<FloatArray>): Array<FloatArray> {
            val swapPairs = buildList {
                for (j in 0 until 21) add(j to (21 + j))
                add(43 to 44)
                add(45 to 46)
                add(47 to 48)
                add(49 to 50)
                for (k in 0 until 5) add((53 + k) to (62 - k))
                for (k in 0 until 3) add((63 + k) to (68 - k))
                add(69 to 70)
                add(73 to 74)
            }
            return Array(pts.size) { f ->
                val out = pts[f].copyOf()
                for (j in 0 until HolisticSchema.NUM_HOLISTIC_LANDMARKS) {
                    val b = j * 3
                    if (norm3(out[b], out[b + 1], out[b + 2]) > 1e-6f) {
                        out[b] = -out[b]
                    }
                }
                for ((a, b) in swapPairs) {
                    val aBase = a * 3
                    val bBase = b * 3
                    for (c in 0..2) {
                        val tmp = out[aBase + c]
                        out[aBase + c] = out[bBase + c]
                        out[bBase + c] = tmp
                    }
                }
                out
            }
        }

        private fun sliceVisibility(pts: Array<FloatArray>, startLm: Int, endLm: Int): Float {
            var count = 0
            val total = pts.size * (endLm - startLm) * 3
            for (f in pts.indices) {
                for (i in startLm * 3 until endLm * 3) {
                    if (abs(pts[f][i]) > 1e-4f) count++
                }
            }
            return if (total > 0) count.toFloat() / total else 0f
        }

        private fun shoulderVisibility(rawFrames: List<FloatArray>): Float {
            var valid = 0
            for (f in rawFrames.indices) {
                val lSh = copyPoint(rawFrames[f], HolisticSchema.IDX_LEFT_SHOULDER)
                val rSh = copyPoint(rawFrames[f], HolisticSchema.IDX_RIGHT_SHOULDER)
                if (hasPoint(lSh) && hasPoint(rSh) && dist3(lSh, rSh) > 0.08f) valid++
            }
            return if (rawFrames.isNotEmpty()) valid.toFloat() / rawFrames.size else 0f
        }

        private fun maxVocabLogit(logits: FloatArray): Float {
            var m = Float.NEGATIVE_INFINITY
            for (i in 4 until logits.size) if (logits[i] > m) m = logits[i]
            return m
        }

        private fun copyPoint(frame: FloatArray, lmIdx: Int): FloatArray =
            floatArrayOf(frame[lmIdx * 3], frame[lmIdx * 3 + 1], frame[lmIdx * 3 + 2])

        private fun hasPoint(pt: FloatArray): Boolean = norm3(pt[0], pt[1], pt[2]) > 1e-4f

        private fun medianPoint(points: List<FloatArray>): FloatArray {
            val xs = points.map { it[0] }.sorted()
            val ys = points.map { it[1] }.sorted()
            val zs = points.map { it[2] }.sorted()
            val mid = points.size / 2
            return floatArrayOf(xs[mid], ys[mid], zs[mid])
        }

        private fun dist3(a: FloatArray, b: FloatArray): Float =
            norm3(a[0] - b[0], a[1] - b[1], a[2] - b[2])

        private fun norm3(x: Float, y: Float, z: Float): Float =
            sqrt(x * x + y * y + z * z)

        private fun pct(v: Float): Int = (v * 100f).toInt()
        private fun fmt(v: Float): String = String.format(Locale.US, "%.2f", v)
    }
}
