package br.com.iarobot

import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Raises quiet speech in place, keeps the measured input untouched for diagnostics, and never stores audio. */
internal class AdaptivePcmGain(
    private val noiseGateRms: Double = NOISE_GATE_RMS,
    private val targetRms: Double = TARGET_RMS,
    private val maximumGain: Double = MAXIMUM_GAIN,
    private val attackSmoothing: Double = ATTACK_SMOOTHING,
    private val releaseSmoothing: Double = RELEASE_SMOOTHING
) {
    private var smoothedGain = 1.0

    /** Returns the gain applied to this block (1.0 means unchanged). */
    fun process(samples: ShortArray, count: Int): Double {
        val usable = count.coerceIn(0, samples.size)
        if (usable == 0) return 1.0

        var sumSquares = 0.0
        var peak = 0.0
        for (index in 0 until usable) {
            val value = samples[index].toDouble()
            sumSquares += value * value
            peak = maxOf(peak, kotlin.math.abs(value))
        }
        val rms = sqrt(sumSquares / usable)
        val hasSignal = rms >= noiseGateRms
        val desiredGain = if (hasSignal) {
            (targetRms / rms).coerceIn(1.0, maximumGain)
        } else 1.0
        val smoothing = if (desiredGain > smoothedGain) attackSmoothing else releaseSmoothing
        smoothedGain += (desiredGain - smoothedGain) * smoothing

        // Leave silence/noise below the gate untouched. Limit each block before scaling so
        // sudden loud sounds after a quiet block cannot wrap or clip the PCM samples.
        val peakLimitedGain = if (peak > 0.0) (Short.MAX_VALUE * 0.98 / peak).coerceAtLeast(1.0) else 1.0
        val appliedGain = if (hasSignal) minOf(smoothedGain, peakLimitedGain) else 1.0
        if (appliedGain == 1.0) return 1.0

        for (index in 0 until usable) {
            samples[index] = (samples[index] * appliedGain).roundToInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        return appliedGain
    }

    companion object {
        const val NOISE_GATE_RMS = 20.0
        const val TARGET_RMS = 2_048.0
        const val MAXIMUM_GAIN = 8.0
        private const val ATTACK_SMOOTHING = 0.8
        private const val RELEASE_SMOOTHING = 0.65
    }
}
