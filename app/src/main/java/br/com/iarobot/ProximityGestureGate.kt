package br.com.iarobot

/** Debounces a deliberate near gesture and limits repeats while the sensor stays covered. */
internal class ProximityGestureGate(
    private val holdDurationMs: Long = 650L,
    private val cooldownMs: Long = 15_000L
) {
    private var nearSince: Long? = null
    private var lastTriggeredAt: Long? = null

    fun beginNear(now: Long, eligible: Boolean): Boolean {
        if (!eligible) {
            nearSince = null
            return false
        }
        if (nearSince != null) return false
        nearSince = now
        return true
    }

    fun endNear() {
        nearSince = null
    }

    fun confirm(now: Long, eligible: Boolean): Boolean {
        val startedAt = nearSince ?: return false
        if (!eligible || now < startedAt || now - startedAt < holdDurationMs) {
            nearSince = null
            return false
        }
        val previous = lastTriggeredAt
        if (previous != null && (now < previous || now - previous < cooldownMs)) {
            nearSince = null
            return false
        }
        nearSince = null
        lastTriggeredAt = now
        return true
    }
}
