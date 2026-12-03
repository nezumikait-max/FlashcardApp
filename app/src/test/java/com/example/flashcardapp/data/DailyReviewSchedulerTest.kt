package com.example.flashcardapp.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyReviewSchedulerTest {
    @Test fun newCardsGetIncreasingIntervals() {
        val delays = ReviewRating.entries.map { reviewTiming(null, it).delayMillis }
        assertEquals(listOf(600_000L, 86_400_000L, 172_800_000L, 345_600_000L), delays)
    }

    @Test fun strongerRecallGrowsTheInterval() {
        val intervals = ReviewRating.entries.map { reviewTiming(10, it).intervalDays }
        assertEquals(listOf(0, 12, 20, 30), intervals)
        assertTrue(reviewTiming(1, ReviewRating.HARD).intervalDays < reviewTiming(1, ReviewRating.GOOD).intervalDays)
    }

    @Test fun customIntervalsApplyOnlyToTheirRatings() {
        val overrides = ReviewIntervals(againMinutes = 5, hardMinutes = 360, easyMinutes = 1440)
        assertEquals("5 min", reviewTiming(7, ReviewRating.AGAIN, overrides).label)
        assertEquals("6 h", reviewTiming(7, ReviewRating.HARD, overrides).label)
        assertEquals("1 d", reviewTiming(7, ReviewRating.EASY, overrides).label)
        assertEquals(7, reviewTiming(7, ReviewRating.HARD, overrides).intervalDays)
        assertEquals(reviewTiming(7, ReviewRating.GOOD), reviewTiming(7, ReviewRating.GOOD, overrides))
        assertEquals(reviewTiming(7, ReviewRating.HARD), reviewTiming(7, ReviewRating.HARD, ReviewIntervals(hardMinutes = 0)))
    }

    @Test fun goodCanUseItsOwnOverrideWithoutChangingOtherRatings() {
        val goodOverride = ReviewIntervals(goodMinutes = 360)
        assertEquals("6 h", reviewTiming(7, ReviewRating.GOOD, goodOverride).label)
        assertEquals(7, reviewTiming(7, ReviewRating.GOOD, goodOverride).intervalDays)
        assertEquals(reviewTiming(7, ReviewRating.EASY), reviewTiming(7, ReviewRating.EASY, goodOverride))
        assertEquals(reviewTiming(7, ReviewRating.GOOD), reviewTiming(7, ReviewRating.GOOD, ReviewIntervals()))
    }

    @Test fun parsesAndValidatesUserIntervals() {
        assertEquals(15, parseReviewMinutes("15"))
        assertEquals(360, parseReviewMinutes(" 6 H "))
        assertEquals(2880, parseReviewMinutes("2d"))
        for (bad in listOf("", "0m", "-1h", "2.5h", "1w", "3651d", "99999999999d")) {
            assertEquals(null, parseReviewMinutes(bad))
        }
        assertEquals("6h", reviewMinutesInput(360))
        assertEquals("", reviewMinutesInput(null))
    }

    @Test fun failedReviewRestartsAndVeryLargeIntervalsAreCapped() {
        assertEquals(reviewTiming(null, ReviewRating.GOOD), reviewTiming(0, ReviewRating.GOOD))
        assertEquals("10 min", reviewTiming(30, ReviewRating.AGAIN).label)
        assertEquals("3650 d", reviewTiming(Int.MAX_VALUE, ReviewRating.EASY).label)
    }
}