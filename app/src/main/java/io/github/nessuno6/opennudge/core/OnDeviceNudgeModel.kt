package io.github.nessuno6.opennudge.core

import android.content.Context
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.exp
import kotlin.math.sqrt

/**
 * Pure-Kotlin INT8 quantized inference runtime for **OpenNudge Nano-Net v1**.
 *
 * - Trained offline on bilingual (EN + IT) messages with multi-intent combinations,
 *   typos/slang, and prompt-injection/OTP negative suppression (`ml/train_nudge_model.py`).
 * - Sparse signed-hash input projection executes ~12K ops per message (<1 ms on phone CPU),
 *   zero external ML runtime bloat, 100% offline.
 */
object OnDeviceNudgeModel {

    const val ASSET_NAME = "opennudge_nanonet_v1.bin"
    const val MODEL_NAME = "OpenNudge Nano-Net v1"

    private const val EXPECTED_MAGIC = 0x314E4E4F // "ONN1" little-endian
    private val WORD_REGEX = Regex("[a-z0-9àèéìòóù']+")
    private val TIME_REGEX = Regex("""\b(\d{1,2}:\d{2}|\d{1,2}\s*(am|pm)|alle\s+\d{1,2})\b""")
    private val DIGIT_REGEX = Regex("""\d""")

    enum class IntentClass(val index: Int) {
        CALENDAR_EVENT(0),
        OPEN_MAPS(1),
        PICK_PHOTOS(2),
        AUTOFILL_EMAIL(3),
        AUTOFILL_PHONE(4),
        AUTOFILL_ADDRESS(5),
        REPLY_CONFIRM(6),
        REPLY_RESCHEDULE(7),
        REPLY_CHECK(8),
        NOISE_OR_INJECTION(9),
    }

    data class Prediction(
        val scores: FloatArray,
        val latencyMicros: Long,
        val fromNeuralModel: Boolean,
    ) {
        fun score(intent: IntentClass): Float = scores.getOrElse(intent.index) { 0f }
        val isNoiseOrInjection: Boolean get() = score(IntentClass.NOISE_OR_INJECTION) >= 0.65f
    }

    data class ModelTelemetry(
        val loaded: Boolean = false,
        val modelName: String = MODEL_NAME,
        val paramCount: Int = 0,
        val sizeBytes: Int = 0,
        val lastLatencyMicros: Long = 0L,
        val totalInferences: Long = 0L,
    )

    private class Weights(
        val numBuckets: Int,
        val hidden1: Int,
        val hidden2: Int,
        val numClasses: Int,
        val scales1: FloatArray,
        val b1: FloatArray,
        val qW1: ByteArray,
        val scales2: FloatArray,
        val b2: FloatArray,
        val qW2: ByteArray,
        val scales3: FloatArray,
        val b3: FloatArray,
        val qW3: ByteArray,
        val sizeBytes: Int,
    ) {
        val paramCount: Int =
            numBuckets * hidden1 + hidden1 +
                hidden1 * hidden2 + hidden2 +
                hidden2 * numClasses + numClasses
    }

    @Volatile
    private var weights: Weights? = null

    @Volatile
    private var lastLatencyMicros: Long = 0L

    @Volatile
    private var totalInferences: Long = 0L

    fun loadFromAssets(context: Context): Boolean {
        if (weights != null) return true
        return runCatching {
            context.applicationContext.assets.open(ASSET_NAME).use { loadFromStream(it) }
        }.getOrDefault(false)
    }

    fun loadFromStream(stream: InputStream): Boolean {
        val raw = stream.readBytes()
        if (raw.size < 24) return false
        val buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        val magic = buf.int
        if (magic != EXPECTED_MAGIC) return false
        val version = buf.int
        if (version != 1) return false
        val numBuckets = buf.int
        val hidden1 = buf.int
        val hidden2 = buf.int
        val numClasses = buf.int
        if (numBuckets <= 0 || hidden1 <= 0 || hidden2 <= 0 || numClasses != IntentClass.entries.size) {
            return false
        }

        fun readFloats(n: Int): FloatArray = FloatArray(n) { buf.float }
        fun readBytes(n: Int): ByteArray = ByteArray(n).also { buf.get(it) }

        val scales1 = readFloats(hidden1)
        val b1 = readFloats(hidden1)
        val qW1 = readBytes(numBuckets * hidden1)

        val scales2 = readFloats(hidden2)
        val b2 = readFloats(hidden2)
        val qW2 = readBytes(hidden1 * hidden2)

        val scales3 = readFloats(numClasses)
        val b3 = readFloats(numClasses)
        val qW3 = readBytes(hidden2 * numClasses)

        weights = Weights(
            numBuckets = numBuckets,
            hidden1 = hidden1,
            hidden2 = hidden2,
            numClasses = numClasses,
            scales1 = scales1,
            b1 = b1,
            qW1 = qW1,
            scales2 = scales2,
            b2 = b2,
            qW2 = qW2,
            scales3 = scales3,
            b3 = b3,
            qW3 = qW3,
            sizeBytes = raw.size,
        )
        return true
    }

    fun telemetry(): ModelTelemetry {
        val w = weights
        return ModelTelemetry(
            loaded = w != null,
            modelName = MODEL_NAME,
            paramCount = w?.paramCount ?: 0,
            sizeBytes = w?.sizeBytes ?: 0,
            lastLatencyMicros = lastLatencyMicros,
            totalInferences = totalInferences,
        )
    }

    fun predict(text: String): Prediction? {
        val w = weights ?: return null
        val t0 = System.nanoTime()
        val features = extractHashedFeatures(text, w.numBuckets)
        if (features.isEmpty()) {
            return Prediction(FloatArray(w.numClasses), 0L, true)
        }

        // Layer 1: sparse dot against row-major INT8 qW1[bucket * hidden1 + j]
        val h1 = FloatArray(w.hidden1)
        for ((bucket, value) in features) {
            val rowOffset = bucket * w.hidden1
            for (j in 0 until w.hidden1) {
                h1[j] += value * w.qW1[rowOffset + j].toFloat()
            }
        }
        for (j in 0 until w.hidden1) {
            val v = h1[j] * w.scales1[j] + w.b1[j]
            h1[j] = if (v > 0f) v else 0f
        }

        // Layer 2: dense h1 -> h2 (skip zeroed ReLU units)
        val h2 = FloatArray(w.hidden2)
        for (i in 0 until w.hidden1) {
            val act = h1[i]
            if (act == 0f) continue
            val rowOffset = i * w.hidden2
            for (j in 0 until w.hidden2) {
                h2[j] += act * w.qW2[rowOffset + j].toFloat()
            }
        }
        for (j in 0 until w.hidden2) {
            val v = h2[j] * w.scales2[j] + w.b2[j]
            h2[j] = if (v > 0f) v else 0f
        }

        // Layer 3: dense h2 -> numClasses + sigmoid
        val out = FloatArray(w.numClasses)
        for (i in 0 until w.hidden2) {
            val act = h2[i]
            if (act == 0f) continue
            val rowOffset = i * w.numClasses
            for (j in 0 until w.numClasses) {
                out[j] += act * w.qW3[rowOffset + j].toFloat()
            }
        }
        for (j in 0 until w.numClasses) {
            val logit = (out[j] * w.scales3[j] + w.b3[j]).coerceIn(-30f, 30f)
            out[j] = (1.0 / (1.0 + exp(-logit.toDouble()))).toFloat()
        }

        val micros = ((System.nanoTime() - t0) / 1_000L).coerceAtLeast(1L)
        lastLatencyMicros = micros
        totalInferences += 1L
        return Prediction(out, micros, true)
    }

    /** Exact 32-bit unsigned FNV-1a matching ml/train_nudge_model.py bit-for-bit. */
    internal fun fnv1a32(text: String): Int {
        var h = 0x811C9DC5.toInt()
        val bytes = text.toByteArray(Charsets.UTF_8)
        for (b in bytes) {
            h = h xor (b.toInt() and 0xFF)
            h *= 0x01000193
        }
        return h
    }

    private fun extractHashedFeatures(text: String, numBuckets: Int): HashMap<Int, Float> {
        val clean = text.trim().lowercase(Locale.ROOT).split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
        val counts = HashMap<Int, Float>(128)
        if (clean.isEmpty()) return counts

        val mask = numBuckets - 1
        fun addFeat(feat: String, weight: Float) {
            val h = fnv1a32(feat)
            val idx = h and mask
            val sign = if ((h ushr 31) == 0) 1f else -1f
            counts[idx] = (counts[idx] ?: 0f) + sign * weight
        }

        val words = WORD_REGEX.findAll(clean).map { it.value }.toList()
        for (i in words.indices) {
            addFeat("w:${words[i]}", 1.4f)
            if (i + 1 < words.size) {
                addFeat("b:${words[i]}_${words[i + 1]}", 1.2f)
            }
        }

        val capped = if (clean.length > 220) clean.substring(0, 220) else clean
        val padded = "^$capped$"
        val n = padded.length
        for (i in 0 until n - 2) {
            addFeat("c3:${padded.substring(i, i + 3)}", 0.55f)
        }
        for (i in 0 until n - 3) {
            addFeat("c4:${padded.substring(i, i + 4)}", 0.65f)
        }

        if (clean.contains('?')) addFeat("s:qmark", 1.5f)
        if (TIME_REGEX.containsMatchIn(clean)) addFeat("s:time", 1.5f)
        if (DIGIT_REGEX.containsMatchIn(clean)) addFeat("s:digit", 0.9f)
        if (clean.contains('@')) addFeat("s:at", 1.1f)
        if (words.size <= 4) addFeat("s:short", 0.8f) else if (words.size >= 14) addFeat("s:long", 0.6f)

        var normSq = 0.0
        for (v in counts.values) normSq += v.toDouble() * v.toDouble()
        val norm = sqrt(normSq).toFloat()
        if (norm > 1e-8f) {
            val inv = 1f / norm
            for (entry in counts.entries) {
                entry.setValue(entry.value * inv)
            }
        }
        return counts
    }
}
