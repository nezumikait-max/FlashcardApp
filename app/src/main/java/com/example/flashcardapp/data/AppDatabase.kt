package com.example.flashcardapp.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import android.util.Log
import org.json.JSONArray

@Database(entities = [Flashcard::class, DailyReview::class], version = 4, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun flashcardDao(): FlashcardDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "flashcard_database",
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                    .addCallback(formulaCardsCallback(context.applicationContext))
                    .build()
                INSTANCE = instance
                instance
            }
        }

        // Match the v1/v2 source schemas; defaults preserve every existing row.
        internal val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE flashcards ADD COLUMN category TEXT NOT NULL DEFAULT 'General'")
            }
        }

        internal val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE flashcards ADD COLUMN isInTrash INTEGER NOT NULL DEFAULT 0")
            }
        }

        internal val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """CREATE TABLE IF NOT EXISTS daily_reviews (
                        id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        cardId INTEGER NOT NULL,
                        rating TEXT NOT NULL,
                        reviewedAt INTEGER NOT NULL,
                        dueAt INTEGER NOT NULL,
                        intervalDays INTEGER NOT NULL,
                        FOREIGN KEY(cardId) REFERENCES flashcards(id) ON UPDATE NO ACTION ON DELETE CASCADE
                    )""".trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_daily_reviews_cardId_id ON daily_reviews (cardId, id)")
            }
        }

        private fun formulaCardsCallback(context: Context) = object : RoomDatabase.Callback() {
            override fun onOpen(db: SupportSQLiteDatabase) {
                super.onOpen(db)
                val preferences = context.getSharedPreferences("builtin_flashcards", Context.MODE_PRIVATE)
                val importedKey = "formula_app_cards_v1"
                if (preferences.getBoolean(importedKey, false)) return

                try {
                    val cards = context.assets.open("formula_app_cards.json")
                        .bufferedReader(Charsets.UTF_8).use { JSONArray(it.readText()) }
                    db.beginTransaction()
                    try {
                        db.compileStatement(
                            """
                            INSERT INTO flashcards (question, answer, category, isInTrash)
                            SELECT ?, ?, ?, 0
                            WHERE NOT EXISTS (
                                SELECT 1 FROM flashcards WHERE question = ? AND category = ?
                            )
                            """.trimIndent(),
                        ).use { statement ->
                            for (i in 0 until cards.length()) {
                                val card = cards.getJSONObject(i)
                                val question = card.getString("question")
                                val category = card.getString("category")
                                statement.bindString(1, question)
                                statement.bindString(2, card.getString("answer"))
                                statement.bindString(3, category)
                                statement.bindString(4, question)
                                statement.bindString(5, category)
                                statement.executeInsert()
                            }
                        }
                        db.setTransactionSuccessful()
                    } finally {
                        db.endTransaction()
                    }
                    // A failed preference write is safe: the insert is idempotent.
                    preferences.edit().putBoolean(importedKey, true).commit()
                } catch (error: Exception) {
                    Log.e("FlashcardDatabase", "Could not add bundled formula cards", error)
                }
            }
        }
    }
}
