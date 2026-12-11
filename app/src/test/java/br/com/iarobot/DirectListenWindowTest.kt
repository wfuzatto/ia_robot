package br.com.iarobot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DirectListenWindowTest {
    @Test fun manualListenIsOpenUntilFifteenSecondsAfterCaptureIsReady() {
        val window = DirectListenWindow(15_000L)
        window.arm()
        assertTrue(window.isOpen(1_000L))
        window.start(2_000L)
        window.start(3_000L) // Duplicate READY events must not extend the window.
        assertTrue(window.isOpen(16_999L))
        assertEquals(1L, window.remainingMs(16_999L))
        assertFalse(window.expire(16_999L))
        assertTrue(window.expire(17_000L))
        assertFalse(window.isOpen(17_000L))
    }

    @Test fun recognizedCommandClosesManualListenWindowImmediately() {
        val window = DirectListenWindow()
        window.arm()
        window.start(50L)
        window.close()
        assertFalse(window.isOpen(51L))
        assertFalse(window.expire(20_000L))
    }
}
