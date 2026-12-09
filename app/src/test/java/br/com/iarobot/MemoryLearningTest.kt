package br.com.iarobot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryLearningTest {
    @Test fun learnsSeveralClearFirstPersonFactsFromOneStory() {
        val facts = MemoryLearning.extract("Me chamo Ana. Moro em Santos. Gosto de samba. Prefiro café.")
        assertEquals("Ana", facts.first { it.key == "nome" }.value)
        assertEquals("Santos", facts.first { it.key == "cidade" }.value)
        assertEquals("samba", facts.first { it.key == "gostos" }.value)
        assertEquals("café", facts.first { it.key == "preferência" }.value)
    }

    @Test fun doesNotGuessFactsWhenTheUserDidNotStateOne() {
        assertTrue(MemoryLearning.extract("Conte uma piada sobre um gato").isEmpty())
    }
}
