package br.com.iarobot

import org.junit.Assert.assertEquals
import org.junit.Test

class AudioSignalLevelTest {
    @Test fun silenceHasZeroLevel() {
        assertEquals(0, AudioSignalLevel.rmsPercent(shortArrayOf(0, 0, 0), 3))
    }

    @Test fun fullScaleSignalIsClampedToOneHundredPercent() {
        assertEquals(100, AudioSignalLevel.rmsPercent(shortArrayOf(Short.MAX_VALUE, Short.MIN_VALUE), 2))
    }

    @Test fun halfScaleSignalMeasuresAboutFiftyPercent() {
        assertEquals(50, AudioSignalLevel.rmsPercent(shortArrayOf(16_384, -16_384), 2))
    }

    @Test fun ignoresSamplesBeyondTheReadLength() {
        assertEquals(0, AudioSignalLevel.rmsPercent(shortArrayOf(0, Short.MAX_VALUE), 1))
    }

    @Test fun retainsRecentPeakForFiveSecondsThenDropsIt() {
        val window = AudioPeakWindow(5_000L)
        window.record(12, 1_000L)
        window.record(68, 2_000L)
        window.record(4, 4_000L)

        assertEquals(68, window.recentPeakPercent(6_000L))
        assertEquals(4, window.recentPeakPercent(7_001L))
    }

    @Test fun watchdogWaitsFromTheLatestAudioRead() {
        assertEquals(false, AudioCaptureHealth.isStale(1_000L, 9_000L, 14_000L, 5_000L))
        assertEquals(true, AudioCaptureHealth.isStale(1_000L, 9_000L, 14_001L, 5_000L))
    }

    @Test fun watchdogUsesRequestTimeBeforeTheFirstAudioRead() {
        assertEquals(true, AudioCaptureHealth.isStale(1_000L, 0L, 6_001L, 5_000L))
        assertEquals(false, AudioCaptureHealth.isStale(0L, 0L, 6_001L, 5_000L))
    }

    @Test fun watchdogDoesNotTreatAClockChangeAsStaleAudio() {
        assertEquals(false, AudioCaptureHealth.isStale(5_000L, 0L, 4_000L, 1_000L))
    }
}

