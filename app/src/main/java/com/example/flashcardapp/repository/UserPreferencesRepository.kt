package com.example.flashcardapp.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import com.example.flashcardapp.data.ReviewIntervals
import com.example.flashcardapp.data.ReviewRating
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject

val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

class UserPreferencesRepository @Inject constructor(
    @ApplicationContext private val context: Context
) {
    object PreferencesKeys {
        val REVIEW_AGAIN = intPreferencesKey("review_again_minutes")
        val REVIEW_HARD = intPreferencesKey("review_hard_minutes")
        val REVIEW_EASY = intPreferencesKey("review_easy_minutes")
        val REVIEW_GOOD = intPreferencesKey("review_good_minutes")
        val SELECTED_CATEGORY = stringPreferencesKey("selected_category")
        val AUTO_CLOSE_SECONDS = intPreferencesKey("auto_close_seconds")
        val APPEARANCE_INTERVAL_MINUTES = intPreferencesKey("appearance_interval_minutes")
        val SIDEBAR_SIDE = stringPreferencesKey("sidebar_side")
        val SIDEBAR_HEIGHT = intPreferencesKey("sidebar_height")
        val SIDEBAR_VERTICAL_OFFSET = intPreferencesKey("sidebar_vertical_offset")
        val SIDEBAR_ENABLED = booleanPreferencesKey("sidebar_enabled")
        val SIDEBAR_OPACITY = floatPreferencesKey("sidebar_opacity")
    }

    val reviewIntervalsFlow: Flow<ReviewIntervals> by lazy {
        context.dataStore.data.map { prefs ->
            ReviewIntervals(
                againMinutes = prefs[PreferencesKeys.REVIEW_AGAIN],
                hardMinutes = prefs[PreferencesKeys.REVIEW_HARD],
                goodMinutes = prefs[PreferencesKeys.REVIEW_GOOD],
                easyMinutes = prefs[PreferencesKeys.REVIEW_EASY],
            )
        }
    }

    suspend fun saveReviewIntervals(intervals: ReviewIntervals) {
        context.dataStore.edit { prefs ->
            for ((rating, key) in listOf(
                ReviewRating.AGAIN to PreferencesKeys.REVIEW_AGAIN,
                ReviewRating.HARD to PreferencesKeys.REVIEW_HARD,
                ReviewRating.EASY to PreferencesKeys.REVIEW_EASY,
                ReviewRating.GOOD to PreferencesKeys.REVIEW_GOOD,
            )) {
                val minutes = intervals.overrideFor(rating)
                if (minutes == null) prefs.remove(key) else prefs[key] = minutes
            }
        }
    }

    val selectedCategoryFlow: Flow<String?> = context.dataStore.data
        .map { preferences ->
            preferences[PreferencesKeys.SELECTED_CATEGORY]
        }

    val autoCloseSecondsFlow: Flow<Int> = context.dataStore.data
        .map { preferences -> 
            preferences[PreferencesKeys.AUTO_CLOSE_SECONDS] ?: 30 
        }

    val appearanceIntervalMinutesFlow: Flow<Int> = context.dataStore.data
        .map { preferences -> 
            preferences[PreferencesKeys.APPEARANCE_INTERVAL_MINUTES] ?: 1 
        }

    val sidebarSideFlow: Flow<String> = context.dataStore.data
        .map { preferences -> 
            preferences[PreferencesKeys.SIDEBAR_SIDE] ?: "Right" 
        }

    val sidebarHeightFlow: Flow<Int> = context.dataStore.data
        .map { preferences -> 
            preferences[PreferencesKeys.SIDEBAR_HEIGHT] ?: 100 
        }

    val sidebarVerticalOffsetFlow: Flow<Int> = context.dataStore.data
        .map { preferences -> 
            preferences[PreferencesKeys.SIDEBAR_VERTICAL_OFFSET] ?: 0 
        }

    val sidebarEnabledFlow: Flow<Boolean> = context.dataStore.data
        .map { preferences -> 
            preferences[PreferencesKeys.SIDEBAR_ENABLED] ?: false
        }

    val sidebarOpacityFlow: Flow<Float> = context.dataStore.data
        .map { preferences -> 
            preferences[PreferencesKeys.SIDEBAR_OPACITY] ?: 0.5f
        }

    suspend fun saveSelectedCategory(category: String?) {
        context.dataStore.edit { preferences ->
            if (category == null) {
                preferences.remove(PreferencesKeys.SELECTED_CATEGORY)
            } else {
                preferences[PreferencesKeys.SELECTED_CATEGORY] = category
            }
        }
    }

    suspend fun saveAutoCloseSeconds(seconds: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.AUTO_CLOSE_SECONDS] = seconds
        }
    }

    suspend fun saveAppearanceIntervalMinutes(minutes: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.APPEARANCE_INTERVAL_MINUTES] = minutes
        }
    }

    suspend fun saveSidebarSide(side: String) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SIDEBAR_SIDE] = side
        }
    }

    suspend fun saveSidebarHeight(height: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SIDEBAR_HEIGHT] = height
        }
    }

    suspend fun saveSidebarVerticalOffset(offset: Int) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SIDEBAR_VERTICAL_OFFSET] = offset
        }
    }

    suspend fun saveSidebarEnabled(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SIDEBAR_ENABLED] = enabled
        }
    }

    suspend fun saveSidebarOpacity(opacity: Float) {
        context.dataStore.edit { preferences ->
            preferences[PreferencesKeys.SIDEBAR_OPACITY] = opacity
        }
    }
}
