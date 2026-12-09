package br.com.iarobot

enum class Expression { NORMAL, HAPPY, CURIOUS, LISTENING, THINKING, SPEAKING, SLEEP, SURPRISED, SAD }
object Behavior {
    fun idle(seconds: Long, facePresent: Boolean): Expression = when {
        facePresent -> Expression.CURIOUS
        seconds >= 45 -> Expression.SLEEP
        else -> Expression.NORMAL
    }
    fun prompt(name: String, memory: String, history: String, question: String, thinkingPrefix: Boolean): String {
        fun clean(s: String) = s.replace("<|","").replace("|>","").replace("<think>","").replace("</think>","")
        return "<|im_start|>system\nVocê é " + clean(name).take(32) +
            ", um robô de companhia amigável e brincalhão. Responda em português brasileiro, em até duas frases curtas. Não invente fatos. Não finja ver ou ouvir o que não percebeu. Use o histórico abaixo apenas como lembranças de conversas anteriores.\nMemória declarada: " +
            clean(memory).takeLast(240) + "\nHistórico local: " + clean(history).takeLast(320) + "<|im_end|>\n<|im_start|>user\n" + clean(question).take(480) +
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
}
