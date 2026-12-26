package com.prosperity.soundtrack.data

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Serializable
data class SongBeatFingerprint(
    val key: String,
    val durationSec: Int,
    val starts: List<Int>,
    val envelopes: List<List<Int>>,
    val code: String,
)

object BeatMath {
    const val SAMPLE_RATE = 100
    const val SEGMENT_SEC = 10
    const val APPROVE_THRESHOLD = 65

    fun pickSegmentStarts(durationSec: Int, attempt: Int): List<Int> {
        val usableStart = 10
        val usableEnd = (durationSec - 10 - SEGMENT_SEC).coerceAtLeast(usableStart + 10)
        val span = (usableEnd - usableStart).coerceAtLeast(1)
        val fractions = if (attempt % 2 == 0) {
            listOf(0.20, 0.50, 0.78)
        } else {
            listOf(0.08, 0.36, 0.65)
        }
        return fractions.map { f ->
            (usableStart + (span * f).roundToInt()).coerceIn(usableStart, usableEnd)
        }.distinct()
    }

    fun slidingCorrelation(a: FloatArray, b: FloatArray, maxLagFrames: Int = 250): Float =
        slidingCorrelationWithLag(a, b, maxLagFrames).first

    fun slidingCorrelationWithLag(a: FloatArray, b: FloatArray, maxLagFrames: Int = 250): Pair<Float, Int> {
        val n = minOf(a.size, b.size)
        if (n < 100) return 0f to 0
        var best = 0f
        var bestLag = 0
        for (lag in -maxLagFrames..maxLagFrames step 2) {
            val start = maxOf(0, -lag)
            val end = minOf(n, n - lag)
            if (end - start < 100) continue
            var sumA = 0.0
            var sumB = 0.0
            var count = 0
            for (i in start until end) {
                sumA += a[i]
                sumB += b[i + lag]
                count++
            }
            val meanA = sumA / count
            val meanB = sumB / count
            var num = 0.0
            var denA = 0.0
            var denB = 0.0
            for (i in start until end) {
                val da = a[i] - meanA
                val db = b[i + lag] - meanB
                num += da * db
                denA += da * da
                denB += db * db
            }
            val den = sqrt(denA * denB)
            if (den > 1e-9) {
                val corr = (num / den).toFloat().coerceIn(0f, 1f)
                if (corr > best) {
                    best = corr
                    bestLag = lag
                }
            }
        }
        return best to bestLag
    }

    fun scoreFingerprints(
        fpA: SongBeatFingerprint,
        fpB: SongBeatFingerprint,
        durA: Int,
        durB: Int,
    ): Triple<Int, Int, Int> {
        val durDiff = if (durA > 0 && durB > 0) abs(durA - durB) else 0
        if (durDiff > 15) return Triple(12, fpA.starts.firstOrNull() ?: 30, fpA.starts.firstOrNull() ?: 30)
        val count = minOf(fpA.envelopes.size, fpB.envelopes.size)
        if (count == 0) return Triple(0, 30, 30)
        val segResults = (0 until count).map { i ->
            val envA = FloatArray(fpA.envelopes[i].size) { fpA.envelopes[i][it] / 255f }
            val envB = FloatArray(fpB.envelopes[i].size) { fpB.envelopes[i][it] / 255f }
            val (corr, lag) = slidingCorrelationWithLag(envA, envB)
            Triple(fpA.starts.getOrElse(i) { 30 }, corr, lag)
        }
        val avgCorr = segResults.map { it.second }.average().toFloat()
        val maxCorr = segResults.maxOf { it.second }
        val rawScore = avgCorr * 0.6f + maxCorr * 0.4f
        val durBonus = if (durDiff <= 4) 12 else if (durDiff <= 8) 5 else -15
        val pct = ((rawScore * 165f) + durBonus).roundToInt().coerceIn(5, 99)
        val bestSeg = segResults.maxByOrNull { it.second }
        val bestStart = bestSeg?.first ?: 30
        val targetHook = (bestStart + ((bestSeg?.third ?: 0) / SAMPLE_RATE.toFloat()).roundToInt()).coerceAtLeast(0)
        return Triple(pct, bestStart, targetHook)
    }
}
