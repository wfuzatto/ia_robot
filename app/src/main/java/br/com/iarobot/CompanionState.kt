package br.com.iarobot

enum class Feeling(val label: String, val expression: Expression) {
    CALM("Tranquilo", Expression.NORMAL),
    HAPPY("Curtindo", Expression.HAPPY),
    ANGRY("Bravo", Expression.ANGRY),
    SURPRISED("Surpreso", Expression.SURPRISED),
    STRESSED("Carente", Expression.SAD),
    SLEEPING("Dormindo", Expression.SLEEP)
}

data class FeelingView(val feeling: Feeling, val intensity: Int, val ignores: Boolean)

/** Lightweight tamagotchi-style emotions; no model call and no background work. */
class CompanionState(private val createdAt: Long) {
    private var feeling = Feeling.CALM
    private var expiresAt = 0L
    private var lastConversationAt = createdAt

    fun insult(now: Long) = react(Feeling.ANGRY, now)
    fun pokeEye(now: Long) = react(Feeling.ANGRY, now)
    fun affection(now: Long) {
        lastConversationAt = now
        react(Feeling.HAPPY, now)
    }
    fun conversation(now: Long) {
        if (ignores(now)) return
        lastConversationAt = now
        react(Feeling.HAPPY, now)
    }
    fun wake(now: Long) = react(Feeling.SURPRISED, now)

    fun ignores(now: Long) = feeling == Feeling.ANGRY && now < expiresAt

    fun view(now: Long, sleeping: Boolean): FeelingView {
        if (sleeping) return FeelingView(Feeling.SLEEPING, 100, false)
        if (now >= expiresAt && feeling != Feeling.CALM) feeling = Feeling.CALM
        if (feeling == Feeling.CALM) {
            val socialStress = (((now - lastConversationAt - 60_000L).coerceAtLeast(0L) / 1_800L).toInt()).coerceIn(0, 100)
            if (socialStress >= 70) return FeelingView(Feeling.STRESSED, socialStress, false)
            return FeelingView(Feeling.CALM, socialStress, false)
        }
        val intensity = (((expiresAt - now).coerceAtLeast(0L) * 100) / 10_000L).toInt().coerceIn(0, 100)
        return FeelingView(feeling, intensity, ignores(now))
    }

    private fun react(next: Feeling, now: Long) {
        feeling = next
        expiresAt = now + 10_000L
    }
}
