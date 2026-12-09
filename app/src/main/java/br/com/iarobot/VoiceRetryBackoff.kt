package br.com.iarobot

/** Avoids a rapid microphone restart loop when the audio device or recognizer reports an error. */
class VoiceRetryBackoff(
    private val initialDelayMs: Long = 1_000L,
    private val maximumDelayMs: Long = 30_000L
) {
    private var nextMs = initialDelayMs

    fun nextDelayMs(): Long {
        val delay = nextMs
        nextMs = (nextMs * 2L).coerceAtMost(maximumDelayMs)
        return delay
    }

    fun reset() {
        nextMs = initialDelayMs
    }
}
