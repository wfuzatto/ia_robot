package br.com.iarobot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceRecognizerResetSignalTest {
    @Test fun requestsAreCoalescedAndConsumedOnce() {
        val signal = VoiceRecognizerResetSignal()
        var resetCount = 0

        assertFalse(signal.consume { resetCount++ })
        signal.request()
        signal.request()

        assertTrue(signal.consume { resetCount++ })
        assertFalse(signal.consume { resetCount++ })
        assertEquals(1, resetCount)
    }

    @Test fun requestCanBeTransferredFromAnotherThread() {
        val signal = VoiceRecognizerResetSignal()
        val producer = Thread { signal.request() }
        producer.start()
        producer.join(1_000L)

        assertFalse(producer.isAlive)
        var resetCount = 0
        assertTrue(signal.consume { resetCount++ })
        assertEquals(1, resetCount)
    }
}

