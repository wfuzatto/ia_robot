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

    @Test fun learnsFamilyAndDifferentPetNamesFromLifeStories() {
        val facts = MemoryLearning.extract("Minha mãe se chama Lúcia. Meu irmão é Caio. Minha gata chama Pipoca.")
        assertEquals("Lúcia", facts.first { it.key == "mãe" }.value)
        assertEquals("Caio", facts.first { it.key == "irmão" }.value)
        assertEquals("Pipoca", facts.first { it.key == "pet" }.value)
    }

    @Test fun learnsExplicitCallAndResponseCatchphrases() {
        val phrase = MemoryLearning.extractCatchphrase("""Quando eu disser "banana", responda "macaco".""")
        assertEquals("banana", phrase?.trigger)
        assertEquals("macaco", phrase?.reply)
    }

    @Test fun normalizesAccentsAndPunctuationForExactCatchphraseMatching() {
        assertEquals(MemoryLearning.normalizePhrase("Açaí, não!"), MemoryLearning.normalizePhrase("acai nao"))
        assertEquals("responda com cafe", MemoryLearning.normalizePhrase("Responda com café!"))
    }

    @Test fun ignoresAmbiguousCatchphraseInstructions() {
        assertEquals(null, MemoryLearning.extractCatchphrase("Gosto de uma piada sobre banana."))
    }

    @Test fun longLifeStoriesCanBeRecalledAroundTheMatchingDetail() {
        val story = "Quando eu era criança, passei muitos verões na casa da minha avó em Campinas e aprendi a fazer pão com ela."
        val excerpt = MemoryLearning.excerptAround(story, setOf("campinas"), maxChars = 48)

        assertTrue(excerpt.contains("Campinas", ignoreCase = true))
        assertTrue(excerpt.length <= 48)
        assertEquals(story, MemoryLearning.excerptAround(story, emptySet(), story.length))
    }

    @Test fun oldLifeStoriesRemainSearchableAcrossTheFullRetainedJournal() {
        val exchanges = (0 until 1_000).map { index ->
            "Conversa $index" to "Assunto sem relação com família ou receitas."
        }.toMutableList()
        val story = "Quando eu era criança, aprendi a fazer pão com minha avó em Campinas."
        exchanges[900] = "Uma lembrança da minha infância" to story

        val selected = MemoryLearning.selectRelevantExchanges(
            "O que eu aprendi com minha avo em Campinas?",
            exchanges
        )

        assertTrue(selected.contains(exchanges[900]))
        assertEquals(3, selected.size)
    }

    @Test fun storyExcerptsMatchAccentedWordsFromPlainTextQuestions() {
        val story = "Quando eu era criança, passei muitos verões na casa da minha avó em Campinas e aprendi a fazer pão com ela."

        val excerpt = MemoryLearning.excerptAround(story, setOf("avo"), maxChars = 48)

        assertTrue(excerpt.contains("avó", ignoreCase = true))
        assertTrue(excerpt.length <= 48)
    }

    @Test fun stronglyMatchedPersonalHistoryQuestionsQuoteTheOriginalStoryAcrossTheFullJournal() {
        val exchanges = (0 until 1_000).map { index ->
            "Conversa $index" to "Assunto sem relação com família ou receitas."
        }.toMutableList()
        val story = "Quando eu era criança minha avó me ensinou a fazer pão de queijo em Campinas."
        exchanges[900] = story to "Resposta vaga do robô."
        exchanges[1] = "O que minha avo me ensinou a fazer em Campinas" to "Resposta imprecisa."

        val answer = MemoryLearning.recallStory(
            "O que minha avo me ensinou a fazer em Campinas?",
            exchanges
        )

        assertEquals("Achei no nosso diário: “$story”.", answer)
    }

    @Test fun storyRecallRequiresPersonalIntentAndAtLeastTwoMatchingDetails() {
        val story = "Minha avó me ensinou a fazer pão de queijo em Campinas."

        assertEquals(null, MemoryLearning.recallStory("Como fazer pão de queijo em Campinas?", listOf(story to "")))
        assertEquals(null, MemoryLearning.recallStory("O que minha avó disse?", listOf(story to "")))
    }

    @Test fun directPersonalQuestionsUseSavedFactsWithoutDependingOnTheLlm() {
        val facts = mapOf("nome" to "Ana", "cidade" to "Santos", "mãe" to "Lúcia", "gostos" to "samba")

        assertEquals("Você me contou que mora em Santos.",
            MemoryFactAnswers.answer("Qual cidade eu disse que moro?", facts))
        assertEquals("Sua mãe se chama Lúcia.",
            MemoryFactAnswers.answer("Qual é o nome da minha mãe?", facts))
        val summary = MemoryFactAnswers.answer("O que você lembra sobre mim?", facts).orEmpty()
        assertTrue(summary.contains("Ana"))
        assertTrue(summary.contains("Santos"))
        assertTrue(summary.contains("samba"))
        assertEquals(null, MemoryFactAnswers.answer("Qual é a capital da França?", facts))
    }
}


