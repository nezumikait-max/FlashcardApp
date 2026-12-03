package com.example.flashcardapp.data

enum class ReviewRating(val title: String) {
    AGAIN("Again"), HARD("Hard"), GOOD("Good"), EASY("Easy"),
}

data class ReviewIntervals(
    val againMinutes: Int? = null,
    val hardMinutes: Int? = null,
    val easyMinutes: Int? = null,
    val goodMinutes: Int? = null,
) {
    fun overrideFor(rating: ReviewRating): Int? = when (rating) {
        ReviewRating.AGAIN -> againMinutes
        ReviewRating.HARD -> hardMinutes
        ReviewRating.EASY -> easyMinutes
        ReviewRating.GOOD -> goodMinutes
    }?.takeIf { it in 1..MAX_REVIEW_MINUTES }
}

private const val MINUTES_PER_DAY = 24 * 60
const val MAX_REVIEW_MINUTES = 3650 * MINUTES_PER_DAY

// Accept a whole number followed by m, h or d. Bare numbers are minutes.
fun parseReviewMinutes(input: String): Int? {
    val match = Regex("""([0-9]+)\s*([mhd]?)""", RegexOption.IGNORE_CASE)
        .matchEntire(input.trim()) ?: return null
    val amount = match.groupValues[1].toIntOrNull() ?: return null
    val multiplier = when (match.groupValues[2].lowercase()) {
        "h" -> 60
        "d" -> MINUTES_PER_DAY
        else -> 1
    }
    return (amount.toLong() * multiplier).takeIf { it in 1..MAX_REVIEW_MINUTES.toLong() }?.toInt()
}

fun reviewMinutesInput(minutes: Int?): String = when {
    minutes == null -> ""
    minutes % MINUTES_PER_DAY == 0 -> "${minutes / MINUTES_PER_DAY}d"
    minutes % 60 == 0 -> "${minutes / 60}h"
    else -> "${minutes}m"
}

data class ReviewTiming(val delayMillis: Long, val intervalDays: Int) {
    val label: String
        get() {
            val minutes = delayMillis / MINUTE_MILLIS
            val days = minutes / MINUTES_PER_DAY
            val hours = minutes % MINUTES_PER_DAY / 60
            val remainder = minutes % 60
            return listOfNotNull(
                if (days > 0) "$days d" else null,
                if (hours > 0) "$hours h" else null,
                if (remainder > 0) "$remainder min" else null,
            ).joinToString(" ")
        }
}

private const val MINUTE_MILLIS = 60_000L
private const val DAY_MILLIS = 24 * 60 * MINUTE_MILLIS
private const val MAX_INTERVAL_DAYS = 3650

// A simple, deterministic offline scheduler, not FSRS.
fun reviewTiming(
    previousDays: Int?, rating: ReviewRating, intervals: ReviewIntervals = ReviewIntervals(),
): ReviewTiming {
    val previous = (previousDays ?: 0).coerceIn(0, MAX_INTERVAL_DAYS)
    intervals.overrideFor(rating)?.let { minutes ->
        val days = when {
            rating == ReviewRating.AGAIN -> 0
            minutes < MINUTES_PER_DAY -> previous
            else -> minutes / MINUTES_PER_DAY
        }
        return ReviewTiming(minutes * MINUTE_MILLIS, days)
    }
    if (rating == ReviewRating.AGAIN) return ReviewTiming(10 * MINUTE_MILLIS, 0)
    val days = if (previous == 0) {
        when (rating) {
            ReviewRating.HARD -> 1
            ReviewRating.GOOD -> 2
            ReviewRating.EASY -> 4
            ReviewRating.AGAIN -> error("Already handled")
        }
    } else {
        when (rating) {
            ReviewRating.HARD -> maxOf(previous + 1, (previous * 12 + 9) / 10)
            ReviewRating.GOOD -> maxOf(previous + 2, previous * 2)
            ReviewRating.EASY -> maxOf(previous + 3, previous * 3)
            ReviewRating.AGAIN -> error("Already handled")
        }
    }.coerceAtMost(MAX_INTERVAL_DAYS)
    return ReviewTiming(days * DAY_MILLIS, days)
}