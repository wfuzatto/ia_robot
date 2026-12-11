package br.com.iarobot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptivePcmGainTest {
    @Test fun silenceAndMeasuredNoiseBelowGateRemainUnchanged() {
        val gain = AdaptivePcmGain()
        val silence = shortArrayOf(0, 0, 0)
        val noise = shortArrayOf(10, -10, 12, -12)

        assertEquals(1.0, gain.process(silence, silence.size), 0.001)
        assertEquals(1.0, gain.process(noise, noise.size), 0.001)
        assertEquals(shortArrayOf(10, -10, 12, -12).toList(), noise.toList())
    }

    @Test fun quietSpeechIsRaisedWithoutExceedingTheEightTimesLimit() {
        val gain = AdaptivePcmGain()
        val speech = shortArrayOf(100, -100, 120, -120)
        val applied = gain.process(speech, speech.size)

        assertTrue(applied > 1.0)
        assertTrue(applied <= AdaptivePcmGain.MAXIMUM_GAIN)
        assertTrue(kotlin.math.abs(speech[0].toInt()) > 100)
    }

    @Test fun loudTransientCannotOverflowAndSilenceIsNeverAmplified() {
        val gain = AdaptivePcmGain()
        gain.process(shortArrayOf(100, -100, 100, -100), 4)
        val loud = shortArrayOf(30_000, -30_000)
        gain.process(loud, loud.size)

        assertTrue(loud.all { it.toInt() in Short.MIN_VALUE.toInt()..Short.MAX_VALUE.toInt() })
        val silence = shortArrayOf(0, 0, 0)
        assertEquals(1.0, gain.process(silence, silence.size), 0.001)
        assertEquals(listOf<Short>(0, 0, 0), silence.toList())
    }

    @Test fun samplesPastTheAudioRecordReadLengthAreUntouched() {
        val gain = AdaptivePcmGain()
        val buffer = shortArrayOf(100, -100, 777, -888)
        gain.process(buffer, 2)

        assertEquals(777, buffer[2].toInt())
        assertEquals(-888, buffer[3].toInt())
    }

    @Test fun gainWindowKeepsOnlyTheRecentPeakFactor() {
        val window = AudioGainWindow(windowMs = 5_000L)
        window.record(3.0, 1_000L)
        window.record(7.5, 2_000L)
        window.record(2.0, 4_000L)

        assertEquals(7.5, window.recentPeak(6_000L), 0.001)
        assertEquals(2.0, window.recentPeak(7_001L), 0.001)
    }
}
