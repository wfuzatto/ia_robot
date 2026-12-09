package br.com.iarobot

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceRetryBackoffTest {
    @Test fun waitsLongerAfterRepeatedCaptureErrorsAndResetsAfterRecovery() {
        val retry = VoiceRetryBackoff(initialDelayMs = 1_000L, maximumDelayMs = 8_000L)
        assertEquals(1_000L, retry.nextDelayMs())
        assertEquals(2_000L, retry.nextDelayMs())
        assertEquals(4_000L, retry.nextDelayMs())
        assertEquals(8_000L, retry.nextDelayMs())
        assertEquals(8_000L, retry.nextDelayMs())
        retry.reset()
        assertEquals(1_000L, retry.nextDelayMs())
    }
}
