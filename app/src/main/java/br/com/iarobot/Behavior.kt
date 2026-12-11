package br.com.iarobot

enum class Expression { NORMAL, HAPPY, CURIOUS, LISTENING, THINKING, SPEAKING, SLEEP, SURPRISED, SAD, ANGRY }
object Behavior {
    private val jokeIndex = java.util.concurrent.atomic.AtomicInteger()
    fun scriptedReply(question:String):String {
        val text=question.lowercase(java.util.Locale.ROOT)
        return when {
            Regex("\\b(oi|olá|ola|bom dia|boa noite)\\b").containsMatchIn(text) -> "Oi! Tô aqui. Qual é a bagunça de hoje?"
            Regex("\\b(obrigad[oa]|valeu)\\b").containsMatchIn(text) -> "Valeu! Carinho verbal também conta."
            Regex("\\b(como vai|tudo bem)\\b").containsMatchIn(text) -> "Tudo ótimo, se ninguém cutucar meu olho!"
            else -> "Ainda não saquei essa, mas tô aqui. Me pede uma piada ou me ensina um bordão!"
        }
    }
    /** Instant offline banter keeps the companion responsive while a large GGUF warms up. */
    fun quickReply(question: String): String? {
        val text = question.lowercase(java.util.Locale.ROOT)
        if (!Regex("\\b(piadas?|me faz rir|me faça rir|algo engra[cç]ado)\\b").containsMatchIn(text)) return null
        val jokes = listOf(
            "Por que o computador foi ao médico? Porque estava com um vírus e uma memória péssima!",
            "O que o zero disse para o oito? Belo cinto!",
            "Por que o livro de matemática ficou triste? Tinha muitos problemas.",
            "Qual é o café mais perigoso do mundo? O ex-presso!",
            "O que o tomate foi fazer no banco? Tirar extrato!",
            "Por que o papagaio foi ao advogado? Porque queria dar a última palavra!"
        )
        return jokes[jokeIndex.getAndIncrement().let { (it and Int.MAX_VALUE) % jokes.size }]
    }

    fun idle(seconds: Long, facePresent: Boolean): Expression =
        if (facePresent) Expression.CURIOUS else Expression.NORMAL
    fun prompt(name: String, style: String, memory: String, history: String, question: String, thinkingPrefix: Boolean, moodHint: String = ""): String {
        fun clean(s: String) = s.replace("<|","").replace("|>","").replace("<think>","").replace("</think>","")
        return "<|im_start|>system\nVocê é " + clean(name).take(32) + ", " + clean(style).take(180) +
            ". Responda em português brasileiro, em até duas frases curtas. Consulte fatos e conversas relevantes para lembrar da pessoa; se não encontrar, diga que não lembra. Não invente. /no_think\nHumor atual: " + clean(moodHint).take(180) + "\nMemória declarada: " +
            clean(memory).takeLast(160) + "\nHistórico e fatos locais: " + clean(history).takeLast(320) + "<|im_end|>\n<|im_start|>user\n" + clean(question).take(320) +
            "<|im_end|>\n<|im_start|>assistant\n" + if (thinkingPrefix) "<think>\n\n</think>\n\n" else ""
    }

    fun commandAfterWakeWord(transcript: String, robotName: String): String? {
        val name = robotName.trim().ifEmpty { "Nilo" }
        val greeting = Regex("(?i)^\\s*(?:(?:ei|hey|oi|olá|ola)\\s*[,;:!?-]?\\s*)?")
        val withoutGreeting = transcript.trim().replaceFirst(greeting, "")
        val match = Regex("(?i)^${Regex.escape(name)}(?=$|[^\\p{L}\\p{N}])").find(withoutGreeting)
            ?: return null
        return withoutGreeting.substring(match.range.last + 1).trim().trimStart(',', '.', ':', ';', '!', '?', '-').trim()
    }

    private fun recoverExplicitJokeAfterWakeMiss(transcript: String, robotName: String): String? {
        // Vosk may hear “Ei” as “em”, or mistake Nilo for “Nino”/“Milo”. Recover only
        // an explicit short joke request; ordinary background speech still needs the exact name.
        val nameGuess = if (robotName.trim().equals("Nilo", ignoreCase = true)) "(?:nino|milo)" else "(?!)"
        val greetingPrefix = "(?:em|ei|hey|oi)\\s*[,;:!?-]?\\s+"
        val nameGuessPrefix = "$nameGuess\\s*[,;:!?-]?\\s+"
        val nearMiss = Regex("(?i)^\\s*(?:$greetingPrefix(?:$nameGuessPrefix)?|$nameGuessPrefix)(.+?)\\s*[.!?]*\\s*$").matchEntire(transcript)
            ?: return null
        val command = nearMiss.groupValues[1].trim()
        val normalized = java.text.Normalizer.normalize(command.lowercase(java.util.Locale.ROOT), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
            .trim()
        val explicitJokeRequests = setOf(
            "me faz rir", "me faca rir", "conta uma piada", "conta uma piada curta",
            "me conta uma piada", "me conta uma piada curta", "conte uma piada",
            "conte uma piada curta", "manda uma piada", "manda uma piada curta",
            "fala uma piada", "fala uma piada curta", "uma piada", "uma piada curta",
            "piada curta", "algo engracado"
        )
        return command.takeIf { normalized in explicitJokeRequests }
    }

    fun commandForListening(transcript: String, robotName: String, direct: Boolean): String? {
        if (direct) return transcript.trim().takeIf { it.isNotEmpty() }
        return commandAfterWakeWord(transcript, robotName) ?: recoverExplicitJokeAfterWakeMiss(transcript, robotName)
    }

    fun isInsult(text: String): Boolean = Regex("(?i)(?<![\\p{L}\\p{N}])(burro|burra|idiota|imbecil|inutil|lixo|babaca|otario|retardado|desgracado)(?![\\p{L}\\p{N}])").containsMatchIn(text)
}
