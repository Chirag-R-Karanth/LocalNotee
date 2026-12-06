package com.localnote.app.study

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FsrsTest {
    @Test fun initialGradesScheduleDifferentIntervals() {
        val again = Fsrs.review(null, Rating.Again, 0L)
        val hard = Fsrs.review(null, Rating.Hard, 0L)
        val good = Fsrs.review(null, Rating.Good, 0L)
        val easy = Fsrs.review(null, Rating.Easy, 0L)
        assertEquals(600_000L, again.dueAt)
        assertEquals(3.7145, good.stability, 0.00001)
        assertEquals(5.1618, good.difficulty, 0.00001)
        assertTrue(again.dueAt < hard.dueAt && hard.dueAt < good.dueAt && good.dueAt < easy.dueAt)
    }

    @Test fun recallRaisesStabilityWhileFailureLowersIt() {
        val card = Fsrs.review(null, Rating.Good, 0L)
        val failed = Fsrs.review(card, Rating.Again, card.dueAt)
        val recalled = Fsrs.review(card, Rating.Good, card.dueAt)
        assertTrue(failed.stability < card.stability)
        assertTrue(recalled.stability > card.stability)
        assertTrue(recalled.difficulty in 1.0..10.0)
    }
}
