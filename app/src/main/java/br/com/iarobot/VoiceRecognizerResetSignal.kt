package br.com.iarobot

import java.util.concurrent.atomic.AtomicBoolean

/** Transfers a recognizer reset request to the thread that owns Vosk calls. */
internal class VoiceRecognizerResetSignal {
    private val pending = AtomicBoolean(false)

    fun request() {
        pending.set(true)
    }

    fun consume(reset: () -> Unit): Boolean {
        if (!pending.getAndSet(false)) return false
        reset()
        return true
    }
}

