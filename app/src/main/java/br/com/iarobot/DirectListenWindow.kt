package br.com.iarobot

/** Lets the manual “Falar” action bypass the wake word briefly, then restores wake-only listening. */
class DirectListenWindow(private val durationMs: Long = 15_000L) {
    private var armed = false
    private var expiresAt = 0L

    fun arm() {
        armed = true
        expiresAt = 0L
    }

    fun start(now: Long) {
        if (armed && expiresAt == 0L) expiresAt = now + durationMs
    }

    fun isOpen(now: Long): Boolean = armed && (expiresAt == 0L || now < expiresAt)

    fun remainingMs(now: Long): Long = if (expiresAt == 0L) durationMs else (expiresAt - now).coerceAtLeast(0L)

    fun expire(now: Long): Boolean {
        if (!armed || expiresAt == 0L || now < expiresAt) return false
        close()
        return true
    }

    fun close() {
        armed = false
        expiresAt = 0L
    }
}
