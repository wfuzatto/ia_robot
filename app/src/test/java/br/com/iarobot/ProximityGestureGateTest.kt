package br.com.iarobot

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProximityGestureGateTest {
    @Test fun requiresAStableNearGesture() {
        val gate = ProximityGestureGate(holdDurationMs = 650L, cooldownMs = 15_000L)
        assertTrue(gate.beginNear(1_000L, eligible = true))
        assertFalse(gate.confirm(1_649L, eligible = true))
        assertTrue(gate.beginNear(2_000L, eligible = true))
        assertTrue(gate.confirm(2_650L, eligible = true))
    }

    @Test fun rejectsNearEventsWhilePocketGuardOrSleepMakesItIneligible() {
        val gate = ProximityGestureGate()
        assertFalse(gate.beginNear(1_000L, eligible = false))
        assertFalse(gate.confirm(2_000L, eligible = true))

        assertTrue(gate.beginNear(3_000L, eligible = true))
        assertFalse(gate.confirm(3_650L, eligible = false))
    }

    @Test fun requiresFarThenNearAndHonorsCooldown() {
        val gate = ProximityGestureGate(holdDurationMs = 500L, cooldownMs = 5_000L)
        assertTrue(gate.beginNear(1_000L, true))
        assertTrue(gate.confirm(1_500L, true))

        gate.endNear()
        assertTrue(gate.beginNear(2_000L, true))
        assertFalse(gate.confirm(2_500L, true))

        gate.endNear()
        assertTrue(gate.beginNear(6_500L, true))
        assertTrue(gate.confirm(7_000L, true))
    }
}
