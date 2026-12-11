package br.com.iarobot

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceStandbyStatusTest {
    @Test fun replyReturnsVisibleStatusToContinuousListening() {
        assertEquals(
            "Escutando — diga Ei, Nilo",
            VoiceStandbyStatus.text("Nilo", CompanionMode.IA, false, true, true, false, 0L)
        )
    }

    @Test fun directSpeakWindowRemainsVisibleAfterAcknowledgement() {
        assertEquals(
            "Fale agora · 12 s",
            VoiceStandbyStatus.text("Nilo", CompanionMode.IA, false, true, true, true, 11_250L)
        )
    }

    @Test fun sleepAndTamagotchiTakePrecedenceOverVoiceState() {
        assertEquals(
            "Dormindo",
            VoiceStandbyStatus.text("Nilo", CompanionMode.IA, true, true, true, false, 0L)
        )
        assertEquals(
            "Tamagotchi · toque para brincar",
            VoiceStandbyStatus.text("Nilo", CompanionMode.TAMAGOTCHI, false, false, false, false, 0L)
        )
    }

    @Test fun androidSilencingIsVisibleInsteadOfClaimingToListen() {
        assertEquals(
            "Microfone silenciado pelo Android",
            VoiceStandbyStatus.text("Nilo", CompanionMode.IA, false, true, false, false, 0L, true)
        )
    }
}
