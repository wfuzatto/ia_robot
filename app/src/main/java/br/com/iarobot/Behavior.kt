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
            else -> "Ainda não sei responder isso sem o cérebro local. Posso contar uma piada ou fazer companhia."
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

    fun idle(seconds: Long, facePresent: Boolean): Expression = when {
        facePresent -> Expression.CURIOUS
        seconds >= 45 -> Expression.SLEEP
        else -> Expression.NORMAL
    }
    fun prompt(name: String, style: String, memory: String, history: String, question: String, thinkingPrefix: Boolean, moodHint: String = ""): String {
        fun clean(s: String) = s.replace("<|","").replace("|>","").replace("<think>","").replace("</think>","")
        return "<|im_start|>system\nVocê é " + clean(name).take(32) + ", " + clean(style).take(180) +
            ". Responda em português brasileiro, em até duas frases curtas. Não invente fatos; use o histórico apenas como lembrança. /no_think\nHumor atual: " + clean(moodHint).take(180) + "\nMemória declarada: " +
            clean(memory).takeLast(160) + "\nHistórico e fatos locais: " + clean(history).takeLast(320) + "<|im_end|>\n<|im_start|>user\n" + clean(question).take(320) +
            "<|im_end|>\n<|im_start|>assistant\n" + if (thinkingPrefix) "<think>\n\n</think>\n\n" else ""
    }

    fun commandAfterWakeWord(transcript: String, robotName: String): String? {
        val name = robotName.trim().ifEmpty { "Nilo" }
        val match = Regex("(?i)(?<![\\p{L}\\p{N}])${Regex.escape(name)}(?![\\p{L}\\p{N}])").find(transcript)
            ?: return null
        return transcript.substring(match.range.last + 1).trim().trimStart(',', '.', ':', ';', '!', '?', '-').trim()
    }

    fun commandForListening(transcript: String, robotName: String, direct: Boolean): String? =
        if (direct) transcript.trim().takeIf { it.isNotEmpty() }
        else commandAfterWakeWord(transcript, robotName)

    fun isInsult(text: String): Boolean = Regex("(?i)(?<![\\p{L}\\p{N}])(burro|burra|idiota|imbecil|inutil|lixo|babaca|otario|retardado|desgracado)(?![\\p{L}\\p{N}])").containsMatchIn(text)
}
