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
data class DailyMoodView(val score: Int, val annoyances: Int, val label: String)
data class DailyMoodSnapshot(val score: Int, val annoyances: Int, val updatedAt: Long)

/** Fast reactions fade in ten seconds; the separate daily mood persists locally for up to 24 hours. */
class CompanionState(
    private val createdAt: Long,
    initialDailyMood: Int = 65,
    initialAnnoyances: Int = 0,
    initialMoodUpdatedAt: Long = System.currentTimeMillis()
) {
    private var feeling = Feeling.CALM
    private var expiresAt = 0L
    private var lastConversationAt = createdAt
    private var dailyScore = initialDailyMood.coerceIn(0, 100).toDouble()
    private var dailyAnnoyances = initialAnnoyances.coerceAtLeast(0).toDouble()
    private var dailyUpdatedAt = initialMoodUpdatedAt

    fun insult(now: Long) {
        react(Feeling.ANGRY, now)
        changeDaily(-10, 1.0)
    }

    fun pokeEye(now: Long) {
        react(Feeling.ANGRY, now)
        changeDaily(-8, 1.0)
    }

    fun affection(now: Long) {
        lastConversationAt = now
        react(Feeling.HAPPY, now)
        changeDaily(12, -1.0)
    }

    fun conversation(now: Long) {
        if (ignores(now)) return
        lastConversationAt = now
        react(Feeling.HAPPY, now)
        changeDaily(3, -0.25)
    }

    fun wake(now: Long) = react(Feeling.SURPRISED, now)

    /** A full sleep cycle is a fresh start: wake up cheerful and let go of today's grudges. */
    fun wakeHappy(now: Long) {
        react(Feeling.HAPPY, now)
        dailyScore = 80.0
        dailyAnnoyances = 0.0
        dailyUpdatedAt = System.currentTimeMillis()
    }

    fun ignores(now: Long): Boolean {
        val (score, annoyances) = decayedDaily(System.currentTimeMillis())
        val shortTermAnger = feeling == Feeling.ANGRY && now < expiresAt
        val dailyAnger = annoyances > 10.0 && score < 20.0
        return shortTermAnger || dailyAnger
    }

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

    fun dailyView(now: Long = System.currentTimeMillis()): DailyMoodView {
        val (scoreValue, annoyanceValue) = decayedDaily(now)
        val score = scoreValue.toInt().coerceIn(0, 100)
        val label = when {
            annoyanceValue > 10.0 || score < 20 -> "Bravo"
            score < 40 -> "Emburrado"
            score < 60 -> "De boa"
            score < 80 -> "Feliz"
            else -> "Radiante"
        }
        return DailyMoodView(score, annoyanceValue.toInt().coerceAtLeast(0), label)
    }

    fun snapshot(now: Long = System.currentTimeMillis()): DailyMoodSnapshot {
        val (score, annoyances) = decayedDaily(now)
        return DailyMoodSnapshot(score.toInt().coerceIn(0, 100), annoyances.toInt().coerceAtLeast(0), now)
    }

    private fun changeDaily(scoreDelta: Int, annoyanceDelta: Double) {
        val now = System.currentTimeMillis()
        materializeDaily(now)
        dailyScore = (dailyScore + scoreDelta).coerceIn(0.0, 100.0)
        dailyAnnoyances = (dailyAnnoyances + annoyanceDelta).coerceAtLeast(0.0)
        if (dailyAnnoyances > 10.0) dailyScore = minOf(dailyScore, 15.0)
    }

    private fun materializeDaily(now: Long) {
        val (score, annoyances) = decayedDaily(now)
        dailyScore = score
        dailyAnnoyances = annoyances
        dailyUpdatedAt = now
    }

    private fun decayedDaily(now: Long): Pair<Double, Double> {
        val elapsed = (now - dailyUpdatedAt).coerceAtLeast(0L)
        val remaining = (1.0 - elapsed.toDouble() / 86_400_000.0).coerceIn(0.0, 1.0)
        return (50.0 + (dailyScore - 50.0) * remaining) to (dailyAnnoyances * remaining)
    }

    private fun react(next: Feeling, now: Long) {
        feeling = next
        expiresAt = now + 10_000L
    }
}
