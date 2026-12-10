package com.example.audio

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Self-contained IMA-ADPCM 4:1 audio codec for 16kHz mono 16-bit PCM voice streaming.
 * Each encoded packet begins with a 4-byte state header (predictor Int16 LE, stepIndex Byte, sampleCountHigh/reserved)
 * so every frame decodes independently without cumulative packet-loss drift.
 */
object ImaAdpcmCodec {

    private val INDEX_TABLE = intArrayOf(
        -1, -1, -1, -1, 2, 4, 6, 8,
        -1, -1, -1, -1, 2, 4, 6, 8
    )

    private val STEP_TABLE = intArrayOf(
        7, 8, 9, 10, 11, 12, 13, 14, 16, 17,
        19, 21, 23, 25, 28, 31, 34, 37, 41, 45,
        50, 55, 60, 66, 73, 80, 88, 97, 107, 118,
        130, 143, 157, 173, 190, 209, 230, 253, 279, 307,
        337, 371, 408, 449, 494, 544, 598, 658, 724, 796,
        876, 963, 1060, 1166, 1282, 1411, 1552, 1707, 1878, 2066,
        2272, 2499, 2749, 3024, 3327, 3660, 4026, 4428, 4871, 5358,
        5894, 6484, 7132, 7845, 8630, 9493, 10442, 11487, 12635, 13899,
        15289, 16818, 18500, 20350, 22385, 24623, 27086, 29794, 32767
    )

    fun encode(pcm: ShortArray, sampleCount: Int = pcm.size): ByteArray {
        if (sampleCount <= 0) return ByteArray(0)
        var predictor = pcm[0].toInt()
        var stepIndex = 0

        val remaining = sampleCount - 1
        val payloadBytes = (remaining + 1) / 2
        val out = ByteArray(4 + payloadBytes)

        // 4-byte header: initial predictor (2 bytes LE), stepIndex (1 byte), oddFlag (1 byte)
        out[0] = (predictor and 0xFF).toByte()
        out[1] = ((predictor shr 8) and 0xFF).toByte()
        out[2] = stepIndex.toByte()
        out[3] = if (remaining % 2 == 1) 1.toByte() else 0.toByte()

        var outPos = 4
        var highNibble = false
        var currentByte = 0

        for (i in 1 until sampleCount) {
            val sample = pcm[i].toInt()
            var diff = sample - predictor
            var nibble = 0
            if (diff < 0) {
                nibble = 8
                diff = -diff
            }

            val step = STEP_TABLE[stepIndex]
            var delta = step shr 3

            if (diff >= step) {
                nibble = nibble or 4
                diff -= step
                delta += step
            }
            if (diff >= (step shr 1)) {
                nibble = nibble or 2
                diff -= (step shr 1)
                delta += (step shr 1)
            }
            if (diff >= (step shr 2)) {
                nibble = nibble or 1
                delta += (step shr 2)
            }

            predictor = if ((nibble and 8) != 0) predictor - delta else predictor + delta
            predictor = predictor.coerceIn(-32768, 32767)

            stepIndex = (stepIndex + INDEX_TABLE[nibble]).coerceIn(0, 88)

            if (!highNibble) {
                currentByte = nibble and 0x0F
                highNibble = true
            } else {
                currentByte = currentByte or ((nibble and 0x0F) shl 4)
                out[outPos++] = currentByte.toByte()
                highNibble = false
            }
        }
        if (highNibble && outPos < out.size) {
            out[outPos] = currentByte.toByte()
        }
        return out
    }

    fun decode(encoded: ByteArray): ShortArray {
        if (encoded.size < 4) return ShortArray(0)
        var predictor = ((encoded[1].toInt() shl 8) or (encoded[0].toInt() and 0xFF)).toShort().toInt()
        var stepIndex = (encoded[2].toInt() and 0xFF).coerceIn(0, 88)
        val hasOddTail = encoded[3].toInt() == 1

        val payloadBytes = encoded.size - 4
        val nibbleCount = payloadBytes * 2 - (if (hasOddTail && payloadBytes > 0) 1 else 0)
        val out = ShortArray(1 + nibbleCount)
        out[0] = predictor.toShort()

        var outIndex = 1
        for (byteIdx in 4 until encoded.size) {
            val b = encoded[byteIdx].toInt() and 0xFF
            val lowNibble = b and 0x0F
            val highNibble = (b shr 4) and 0x0F

            if (outIndex < out.size) {
                val (p1, idx1) = decodeNibble(lowNibble, predictor, stepIndex)
                predictor = p1
                stepIndex = idx1
                out[outIndex++] = predictor.toShort()
            }
            if (outIndex < out.size) {
                val (p2, idx2) = decodeNibble(highNibble, predictor, stepIndex)
                predictor = p2
                stepIndex = idx2
                out[outIndex++] = predictor.toShort()
            }
        }
        return out
    }

    private fun decodeNibble(nibble: Int, predictorIn: Int, stepIndexIn: Int): Pair<Int, Int> {
        val step = STEP_TABLE[stepIndexIn]
        var delta = step shr 3
        if ((nibble and 4) != 0) delta += step
        if ((nibble and 2) != 0) delta += step shr 1
        if ((nibble and 1) != 0) delta += step shr 2

        val predictor = (if ((nibble and 8) != 0) predictorIn - delta else predictorIn + delta)
            .coerceIn(-32768, 32767)
        val stepIndex = (stepIndexIn + INDEX_TABLE[nibble]).coerceIn(0, 88)
        return predictor to stepIndex
    }

    fun computeRmsLevel(pcm: ShortArray, count: Int = pcm.size): Int {
        if (count <= 0) return 0
        var sumSquares = 0.0
        for (i in 0 until count) {
            val normalized = pcm[i] / 32768.0
            sumSquares += normalized * normalized
        }
        val rms = sqrt(sumSquares / count)
        // Boost speech sensitivity curves nicely for 0..100 visual meter
        return (rms * 320.0).roundToInt().coerceIn(0, 100)
    }

    fun generateTonePcm(
        sampleRate: Int,
        freqHz: Double,
        durationMs: Int,
        amplitude: Double = 0.25
    ): ShortArray {
        val totalSamples = (sampleRate * durationMs) / 1000
        val out = ShortArray(totalSamples)
        val fadeSamples = (totalSamples / 6).coerceAtLeast(1)
        for (i in 0 until totalSamples) {
            val env = when {
                i < fadeSamples -> i.toDouble() / fadeSamples
                i > totalSamples - fadeSamples -> (totalSamples - i).toDouble() / fadeSamples
                else -> 1.0
            }
            val wave = sin(2.0 * PI * freqHz * i / sampleRate)
            out[i] = (wave * amplitude * env * Short.MAX_VALUE).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return out
    }
}
