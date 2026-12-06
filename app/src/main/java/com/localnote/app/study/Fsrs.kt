package com.localnote.app.study

import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong

internal enum class Rating { Again, Hard, Good, Easy }

internal data class Schedule(
    val stability: Double,
    val difficulty: Double,
    val reviewedAt: Long,
    val dueAt: Long,
)

internal object Fsrs {
    private val weights = doubleArrayOf(
        0.4872, 1.4003, 3.7145, 13.8206, 5.1618, 1.2298, 0.8975, 0.031,
        1.6474, 0.1367, 1.0461, 2.1072, 0.0793, 0.3246, 1.587, 0.2272, 2.8755,
    )
    private const val DECAY = -0.5
    private const val FACTOR = 19.0 / 81.0
    private const val DAY_MS = 86_400_000L

    fun review(previous: Schedule?, rating: Rating, now: Long): Schedule {
        val grade = rating.ordinal + 1
        val (stability, difficulty) = if (previous == null) {
            weights[grade - 1] to initialDifficulty(grade)
        } else {
            val elapsed = (now - previous.reviewedAt).coerceAtLeast(0L).toDouble() / DAY_MS
            val recalled = (1 + FACTOR * elapsed / previous.stability).pow(DECAY)
            val d = previous.difficulty
            val s = previous.stability
            val shifted = (d - weights[6] * (grade - 3)).coerceIn(1.0, 10.0)
            val nextDifficulty = (weights[7] * initialDifficulty(3) + (1 - weights[7]) * shifted)
                .coerceIn(1.0, 10.0)
            val nextStability = if (rating == Rating.Again) {
                min(s, weights[11] * d.pow(-weights[12]) * ((s + 1).pow(weights[13]) - 1) *
                    exp(weights[14] * (1 - recalled)))
            } else {
                val modifier = when (rating) {
                    Rating.Hard -> weights[15]
                    Rating.Easy -> weights[16]
                    else -> 1.0
                }
                s * (1 + exp(weights[8]) * (11 - d) * s.pow(-weights[9]) *
                    (exp(weights[10] * (1 - recalled)) - 1) * modifier)
            }
            max(0.01, nextStability) to nextDifficulty
        }
        val interval = (stability / FACTOR * (0.9.pow(1 / DECAY) - 1)).roundToLong().coerceIn(1L, 36_500L)
        val due = now + if (rating == Rating.Again) 10 * 60_000L else interval * DAY_MS
        return Schedule(stability, difficulty, now, due)
    }

    private fun initialDifficulty(grade: Int): Double =
        (weights[4] - weights[5] * (grade - 3)).coerceIn(1.0, 10.0)
}
