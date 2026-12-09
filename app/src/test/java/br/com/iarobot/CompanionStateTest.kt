package br.com.iarobot

import org.junit.Assert.*
import org.junit.Test

class CompanionStateTest {
    @Test fun angerFadesAndBrieflyIgnoresRequests() {
        val state=CompanionState(0)
        state.insult(1_000)
        assertTrue(state.ignores(5_000))
        assertEquals(100,state.view(1_000,false).intensity)
        assertFalse(state.ignores(11_000))
        assertEquals(0,state.view(11_000,false).intensity)
    }

    @Test fun affectionMakesItHappyForTenSeconds() {
        val state=CompanionState(0)
        state.affection(2_000)
        assertEquals(Feeling.HAPPY,state.view(2_000,false).feeling)
        assertTrue(state.view(7_000,false).intensity in 49..51)
        assertEquals(Feeling.CALM,state.view(12_000,false).feeling)
    }

    @Test fun sleepOverridesTheVisibleMood() {
        val state=CompanionState(0)
        state.affection(1_000)
        assertEquals(Feeling.SLEEPING,state.view(2_000,true).feeling)
    }
}
