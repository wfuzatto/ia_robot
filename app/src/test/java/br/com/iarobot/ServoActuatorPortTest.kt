package br.com.iarobot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServoActuatorPortTest {
    private class FakeTransport : ServoTransport {
        var sent: ServoFrame? = null
        var stopped = false
        override fun send(frame: ServoFrame) { sent = frame }
        override fun stopAll() { stopped = true }
    }

    @Test fun sendsOnlyValidServoFrames() {
        val transport = FakeTransport()
        val frame = ServoFrame(listOf(ServoPosition(0, 90), ServoPosition(15, 180)), 500)

        ServoActuatorPort(transport).move(frame)

        assertEquals(frame, transport.sent)
        assertFalse(transport.stopped)
    }

    @Test fun rejectsInvalidChannelsAnglesDurationsAndDuplicateChannels() {
        val port = ServoActuatorPort(FakeTransport())
        val invalidFrames = listOf(
            ServoFrame(listOf(ServoPosition(-1, 90)), 500),
            ServoFrame(listOf(ServoPosition(16, 90)), 500),
            ServoFrame(listOf(ServoPosition(0, -1)), 500),
            ServoFrame(listOf(ServoPosition(0, 181)), 500),
            ServoFrame(listOf(ServoPosition(0, 40), ServoPosition(0, 140)), 500),
            ServoFrame(listOf(ServoPosition(0, 90)), 19),
            ServoFrame(listOf(ServoPosition(0, 90)), 3_001),
            ServoFrame(emptyList(), 500)
        )

        invalidFrames.forEach { frame ->
            assertTrue(runCatching { port.move(frame) }.isFailure)
        }
    }

    @Test fun exposesEmergencyStopThroughTheTransportBoundary() {
        val transport = FakeTransport()

        ServoActuatorPort(transport).emergencyStop()

        assertTrue(transport.stopped)
    }
}
