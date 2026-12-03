package com.example.flashcardapp.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "daily_reviews",
    foreignKeys = [ForeignKey(
        entity = Flashcard::class,
        parentColumns = ["id"],
        childColumns = ["cardId"],
        onDelete = ForeignKey.CASCADE,
    )],
    indices = [Index(value = ["cardId", "id"])],
)
data class DailyReview(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val cardId: Int,
    val rating: String,
    val reviewedAt: Long,
    val dueAt: Long,
    val intervalDays: Int,
)

data class DailyReviewCard(
    @Embedded val card: Flashcard,
    @Embedded(prefix = "review_") val lastReview: DailyReview?,
)