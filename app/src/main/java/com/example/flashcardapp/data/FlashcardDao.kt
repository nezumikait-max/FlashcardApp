package com.example.flashcardapp.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface FlashcardDao {
    @Query("SELECT * FROM flashcards WHERE isInTrash = 0")
    fun getAllFlashcards(): Flow<List<Flashcard>>

    @Query("SELECT * FROM flashcards WHERE isInTrash = 1")
    fun getTrashedFlashcards(): Flow<List<Flashcard>>

    @Query("SELECT DISTINCT category FROM flashcards WHERE isInTrash = 0")
    fun getCategories(): Flow<List<String>>

    @Query("SELECT * FROM flashcards WHERE category = :category AND isInTrash = 0")
    fun getFlashcardsByCategory(category: String): Flow<List<Flashcard>>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertFlashcard(flashcard: Flashcard)

    @Update
    suspend fun updateFlashcard(flashcard: Flashcard)

    @Query("""
        SELECT f.*, r.id AS review_id, r.cardId AS review_cardId,
            r.rating AS review_rating, r.reviewedAt AS review_reviewedAt,
            r.dueAt AS review_dueAt, r.intervalDays AS review_intervalDays
        FROM flashcards f LEFT JOIN daily_reviews r ON r.id = (
            SELECT MAX(id) FROM daily_reviews WHERE cardId = f.id
        )
        WHERE f.isInTrash = 0
    """)
    fun observeDailyReviewCards(): Flow<List<DailyReviewCard>>

    @Query("SELECT EXISTS(SELECT 1 FROM flashcards WHERE id = :cardId AND isInTrash = 0)")
    suspend fun isActive(cardId: Int): Boolean

    @Query("SELECT * FROM daily_reviews WHERE cardId = :cardId ORDER BY id DESC LIMIT 1")
    suspend fun latestReview(cardId: Int): DailyReview?

    @Insert
    suspend fun insertReview(review: DailyReview): Long

    @Transaction
    suspend fun rateCard(cardId: Int, expectedReviewId: Long?, rating: ReviewRating, now: Long, intervals: ReviewIntervals): Long? {
        if (!isActive(cardId)) return null
        val previous = latestReview(cardId)
        if (previous?.id != expectedReviewId || (previous != null && previous.dueAt > now)) return null
        val timing = reviewTiming(previous?.intervalDays, rating, intervals)
        return insertReview(DailyReview(
            cardId = cardId, rating = rating.name, reviewedAt = now,
            dueAt = now + timing.delayMillis, intervalDays = timing.intervalDays,
        ))
    }

    @Query("""
        DELETE FROM daily_reviews WHERE id = :reviewId
        AND id = (SELECT MAX(id) FROM daily_reviews WHERE cardId = :cardId)
        AND cardId = :cardId
    """)
    suspend fun undoReview(cardId: Int, reviewId: Long): Int

    @Query("UPDATE flashcards SET isInTrash = 1 WHERE id = :id")
    suspend fun moveToTrash(id: Int)

    @Query("UPDATE flashcards SET isInTrash = 0 WHERE id = :id")
    suspend fun restoreFromTrash(id: Int)

    @Delete
    suspend fun deleteFlashcard(flashcard: Flashcard)

    @Query("DELETE FROM flashcards WHERE isInTrash = 1")
    suspend fun emptyTrash()
}
