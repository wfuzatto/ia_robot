package br.com.iarobot

import org.junit.Assert.*
import org.junit.Test

class CompanionStateTest {
    @Test fun dailyMoodPersistsAcrossReloadAndEachInteractionFadesAcross24Hours() {
        var wall = 1_000_000L
        val clock = { wall }
        val state = CompanionState(0, initialDailyMood = 50, initialMoodUpdatedAt = wall,
            initialLastConversationAt = wall, wallClock = clock)

        state.affection(1_000)
        assertEquals(62, state.dailyView(wall).score)
        val saved = state.snapshot(wall)
        val restored = CompanionState(0, saved.score, saved.annoyances, saved.updatedAt,
            saved.eventLedger, saved.lastConversationAt, clock)
        assertEquals(62, restored.dailyView(wall).score)

        wall += 12 * 60 * 60 * 1_000L
        assertEquals(36, restored.dailyView(wall).score)
        wall += 12 * 60 * 60 * 1_000L
        assertEquals(30, restored.dailyView(wall).score)
    }

    @Test fun moreThanTenAnnoyancesChangesDailyMoodWithoutDisablingListening() {
        var wall = 10_000L
        val state = CompanionState(0, initialDailyMood = 50, initialMoodUpdatedAt = wall,
            initialLastConversationAt = wall, wallClock = { wall })
        repeat(11) { index -> state.insult(index * 11_000L) }
        assertFalse(state.ignores(11 * 11_000L))
        assertEquals("Bravo", state.dailyView(wall).label)
        assertTrue(state.dailyView(wall).score <= 15)

        repeat(2) { state.affection(200_000L + it * 11_000L) }
        assertFalse(state.ignores(300_000L))

        state.insult(400_000L)
        state.wakeHappy(500_000L)
        assertEquals(80, state.dailyView(wall).score)
        assertEquals(0, state.dailyView(wall).annoyances)
    }

    @Test fun angerFadesAndBrieflyIgnoresRequests() {
        val state=CompanionState(0)
        state.insult(1_000)
        assertTrue(state.ignores(5_000))
        assertEquals(100,state.view(1_000,false).intensity)
        assertFalse(state.ignores(11_000))
        assertEquals(0,state.view(11_000,false).intensity)
    }

    @Test fun expiredAngerReturnsToListeningFaceEvenWhenDailyMoodStaysLow() {
        val state=CompanionState(0, initialDailyMood=10)
        state.insult(1_000)
        assertEquals(Expression.ANGRY,FaceMood.expression(state.view(1_000,false).feeling,false,true,false,Expression.NORMAL))
        assertEquals(Expression.ANGRY,FaceMood.expression(state.view(1_000,false).feeling,false,false,true,Expression.NORMAL))
        val afterExpiry=state.view(11_000,false)
        assertEquals(Feeling.CALM,afterExpiry.feeling)
        assertEquals(Expression.LISTENING,FaceMood.expression(afterExpiry.feeling,false,true,false,Expression.NORMAL))
        assertEquals(Expression.THINKING,FaceMood.expression(afterExpiry.feeling,true,true,false,Expression.NORMAL))
    }

    @Test fun dailyAngryLabelDoesNotLockFaceIntoAngryExpression() {
        val state=CompanionState(0,initialDailyMood=10,initialAnnoyances=11)
        state.insult(1_000)
        val afterExpiry=state.view(11_000,false)
        assertEquals("Bravo",state.dailyView().label)
        assertEquals(Expression.LISTENING,FaceMood.expression(afterExpiry.feeling,false,true,false,Expression.NORMAL))
    }

    @Test fun idleFaceAlwaysReplacesAnOldAngryExpression() {
        assertEquals(Expression.NORMAL,FaceMood.expression(Feeling.CALM,false,false,false,Expression.NORMAL))
        assertEquals(Expression.SPEAKING,FaceMood.expression(Feeling.CALM,false,false,true,Expression.NORMAL))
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

    @Test fun socialStressBuildsAfterHalfAnHourWithoutConversation() {
        var wall = 1_000_000L
        val state = CompanionState(0, initialDailyMood = 50, initialMoodUpdatedAt = wall,
            initialLastConversationAt = wall, wallClock = { wall })
        assertEquals(Feeling.CALM, state.view(1_000L, false).feeling)

        wall += 100L * 60_000L
        val stressed = state.view(2_000L, false)
        assertEquals(Feeling.STRESSED, stressed.feeling)
        assertEquals(70, stressed.intensity)

        state.conversation(3_000L)
        assertEquals(Feeling.HAPPY, state.view(3_000L, false).feeling)
    }
}

