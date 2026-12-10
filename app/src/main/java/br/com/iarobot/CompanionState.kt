package br.com.iarobot

import kotlin.math.ceil
import kotlin.math.roundToInt

enum class Feeling(val label: String, val expression: Expression) {
    CALM("Tranquilo", Expression.NORMAL),
    HAPPY("Curtindo", Expression.HAPPY),
    ANGRY("Bravo", Expression.ANGRY),
    SURPRISED("Surpreso", Expression.SURPRISED),
    STRESSED("Carente", Expression.SAD),
    SLEEPING("Dormindo", Expression.SLEEP)
}

data class FeelingView(val feeling: Feeling, val intensity: Int, val ignores: Boolean)
object FaceMood {
    /** Always returns a face so a one-shot expression cannot remain stuck on screen. */
    fun expression(
        feeling: Feeling,
        busy: Boolean,
        listening: Boolean,
        speaking: Boolean,
        idleExpression: Expression
    ): Expression = when {
        busy -> Expression.THINKING
        feeling != Feeling.CALM -> feeling.expression
        speaking -> Expression.SPEAKING
        listening -> Expression.LISTENING
        else -> idleExpression
    }
}

data class DailyMoodView(val score: Int, val annoyances: Int, val label: String) {
    /** A compact personality hint lets the persistent mood affect replies without changing the model. */
    val personalityHint: String
        get() = when {
            annoyances > 10 -> "Você está bravo e desconfiado; se responder, seja bem curto e rabugento, sem insultar a pessoa."
            score < 20 -> "Você está muito emburrado; responda de modo seco e curto, sem insultar a pessoa."
            score < 40 -> "Você está meio rabugento; faça uma reclamação brincalhona e responda curto, sem insultar a pessoa."
            score >= 80 -> "Você está feliz e carinhoso; seja animado, brincalhão e use uma expressão divertida de vez em quando."
            score >= 60 -> "Você está de bom humor; seja brincalhão e caloroso, sem exagerar."
            else -> "Você está tranquilo; mantenha seu jeito de papagaio brincalhão."
        }
}
data class DailyMoodSnapshot(
    val score: Int,
    val annoyances: Int,
    val updatedAt: Long,
    val eventLedger: String,
    val lastConversationAt: Long
)

/** Reactions last ten seconds. Daily mood changes are separate events that fade over 24 hours. */
class CompanionState(
    private val createdAt: Long,
    initialDailyMood: Int = 65,
    initialAnnoyances: Int = 0,
    initialMoodUpdatedAt: Long = System.currentTimeMillis(),
    initialEventLedger: String = "",
    initialLastConversationAt: Long = System.currentTimeMillis(),
    private val wallClock: () -> Long = System::currentTimeMillis
) {
    private data class MoodEvent(val at: Long, val score: Double, val annoyances: Double)

    private var feeling = Feeling.CALM
    private var expiresAt = 0L
    private var lastConversationWall = initialLastConversationAt.takeIf { it > 0L } ?: wallClock()
    private val events = mutableListOf<MoodEvent>().apply {
        if (initialEventLedger.isNotBlank()) addAll(decode(initialEventLedger))
        else if (initialDailyMood != 50 || initialAnnoyances > 0) {
            add(MoodEvent(initialMoodUpdatedAt, (initialDailyMood - 50).toDouble(), initialAnnoyances.toDouble()))
        }
    }

    fun insult(now: Long) {
        react(Feeling.ANGRY, now)
        addDailyEvent(-10.0, 1.0)
    }

    fun pokeEye(now: Long) {
        react(Feeling.ANGRY, now)
        addDailyEvent(-8.0, 1.0)
    }

    fun affection(now: Long) {
        markConversation(now)
        react(Feeling.HAPPY, now)
        addDailyEvent(12.0, -1.0)
    }

    fun conversation(now: Long) {
        if (ignores(now)) return
        markConversation(now)
        react(Feeling.HAPPY, now)
        addDailyEvent(3.0, -0.25)
    }

    fun wake(now: Long) {
        react(Feeling.SURPRISED, now)
        addDailyEvent(2.0, 0.0)
    }

    /** A completed sleep cycle clears grudges and starts a fresh, happy 24-hour mood. */
    fun wakeHappy(now: Long) {
        react(Feeling.HAPPY, now)
        val wallNow = wallClock()
        events.clear()
        events += MoodEvent(wallNow, 30.0, 0.0) // baseline 50 + 30 = 80%
        lastConversationWall = wallNow
    }

    fun ignores(now: Long): Boolean {
        val shortTermAnger = feeling == Feeling.ANGRY && now < expiresAt
        // Persistent daily grumpiness changes the reply's tone, but must never
        // make the companion appear to have a dead microphone for hours.
        return shortTermAnger
    }

    fun view(now: Long, sleeping: Boolean): FeelingView {
        if (sleeping) return FeelingView(Feeling.SLEEPING, 100, false)
        if (now >= expiresAt && feeling != Feeling.CALM) feeling = Feeling.CALM
        if (feeling == Feeling.CALM) {
            val minutesWithoutChat = ((wallClock() - lastConversationWall - 30 * 60_000L)
                .coerceAtLeast(0L) / 60_000L).toInt()
            val socialStress = minutesWithoutChat.coerceIn(0, 100)
            if (socialStress >= 70) return FeelingView(Feeling.STRESSED, socialStress, false)
            return FeelingView(Feeling.CALM, socialStress, false)
        }
        val intensity = (((expiresAt - now).coerceAtLeast(0L) * 100) / 10_000L).toInt().coerceIn(0, 100)
        return FeelingView(feeling, intensity, ignores(now))
    }

    fun dailyView(now: Long = wallClock()): DailyMoodView {
        val mood = calculateMood(now)
        val score = mood.first.roundToInt().coerceIn(0, 100)
        val annoyanceCount = ceil(mood.second).toInt().coerceAtLeast(0)
        val label = when {
            mood.second > 10.0 -> "Bravo"
            score < 20 -> "Emburrado"
            score < 40 -> "De mal humor"
            score < 60 -> "De boa"
            score < 80 -> "Feliz"
            else -> "Radiante"
        }
        return DailyMoodView(score, annoyanceCount, label)
    }

    fun snapshot(now: Long = wallClock()): DailyMoodSnapshot {
        discardExpired(now)
        val mood = calculateMood(now)
        return DailyMoodSnapshot(
            mood.first.roundToInt().coerceIn(0, 100),
            ceil(mood.second).toInt().coerceAtLeast(0),
            now,
            encode(events),
            lastConversationWall
        )
    }

    private fun markConversation(@Suppress("UNUSED_PARAMETER") elapsedNow: Long) {
        lastConversationWall = wallClock()
    }

    private fun addDailyEvent(scoreDelta: Double, annoyanceDelta: Double) {
        val now = wallClock()
        discardExpired(now)
        events += MoodEvent(now, scoreDelta, annoyanceDelta)
        // Keep a hard bound even if the robot gets an absurd number of interactions in one day.
        if (events.size > 512) {
            val merged = events.take(events.size - 511)
            events.subList(0, merged.size).clear()
            events.add(0, MoodEvent(
                merged.minOf { it.at },
                merged.sumOf { it.score },
                merged.sumOf { it.annoyances }
            ))
        }
    }

    private fun calculateMood(now: Long): Pair<Double, Double> {
        val ageWindow = DAY_MS.toDouble()
        var score = 50.0
        var annoyances = 0.0
        events.forEach { event ->
            val remaining = (1.0 - (now - event.at).coerceAtLeast(0L) / ageWindow).coerceIn(0.0, 1.0)
            score += event.score * remaining
            annoyances += event.annoyances * remaining
        }
        // Long stretches without interaction make the daily mood sag, capped so it stays playful.
        val unattendedMinutes = ((now - lastConversationWall).coerceAtLeast(0L) / 60_000L)
        val neglectPenalty = ((unattendedMinutes - 30).coerceAtLeast(0L) / 30L).coerceAtMost(20L)
        score = (score - neglectPenalty).coerceIn(0.0, 100.0)
        if (annoyances > 10.0) score = minOf(score, 15.0)
        return score to annoyances.coerceAtLeast(0.0)
    }

    private fun discardExpired(now: Long) {
        events.removeAll { now - it.at >= DAY_MS }
    }

    private fun encode(items: List<MoodEvent>): String = items.joinToString("|") {
        "${it.at},${it.score},${it.annoyances}"
    }

    private fun decode(value: String): List<MoodEvent> = value.split('|').mapNotNull { item ->
        val fields = item.split(',')
        if (fields.size != 3) null else runCatching {
            MoodEvent(fields[0].toLong(), fields[1].toDouble(), fields[2].toDouble())
        }.getOrNull()
    }

    private fun react(next: Feeling, now: Long) {
        feeling = next
        expiresAt = now + 10_000L
    }

    private companion object { const val DAY_MS = 86_400_000L }
}

