package br.com.iarobot

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceCaptureGenerationTest {
    @Test fun callbacksFromPausedOrReplacedCapturesBecomeStale() {
        val guard = VoiceCaptureGeneration()
        val first = guard.begin()
        assertTrue(guard.isCurrent(first))

        guard.invalidate()
        assertFalse(guard.isCurrent(first))

        val second = guard.begin()
        assertTrue(guard.isCurrent(second))
        assertFalse(guard.isCurrent(first))
    }
}
