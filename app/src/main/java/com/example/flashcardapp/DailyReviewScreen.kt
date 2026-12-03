package com.example.flashcardapp

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.flashcardapp.data.DailyReviewCard
import com.example.flashcardapp.data.ReviewRating
import com.example.flashcardapp.data.ReviewIntervals
import com.example.flashcardapp.data.reviewTiming
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import com.example.flashcardapp.viewmodel.FlashcardViewModel

@Composable
fun DailyReviewScreen(viewModel: FlashcardViewModel = viewModel(), onExit: () -> Unit) {
    val category by viewModel.selectedCategory.collectAsState()
    val cards by viewModel.dailyReviewCards.collectAsState(initial = null as List<DailyReviewCard>?)
    val savedIntervals by viewModel.reviewIntervals.collectAsState(initial = null as ReviewIntervals?)
    val scope = rememberCoroutineScope()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var undoCardId by rememberSaveable { mutableStateOf<Int?>(null) }
    var undoReviewId by rememberSaveable { mutableStateOf<Long?>(null) }
    var preferredCardId by rememberSaveable { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1_000)
        }
    }
    BackHandler { if (!busy) onExit() }

    val selected = cards.orEmpty().filter { category == null || it.card.category == category }
    val due = selected.filter { it.lastReview?.dueAt?.let { dueAt -> dueAt <= now } ?: true }
    // Prioritize previously reviewed cards so a new deck doesn't bury scheduled reviews.
    val current = due.firstOrNull { it.card.id == preferredCardId }
        ?: due.minWithOrNull(compareBy<DailyReviewCard> { it.lastReview?.dueAt ?: Long.MAX_VALUE }
            .thenBy { it.card.id })
    var revealed by rememberSaveable(current?.card?.id, current?.lastReview?.id) {
        mutableStateOf(false)
    }
    LaunchedEffect(current?.card?.id) {
        if (current != null) preferredCardId = current.card.id
    }

    Column(
        modifier = Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        TextButton(onClick = onExit, enabled = !busy) { Text("Back") }
        Text("Daily Review", style = MaterialTheme.typography.headlineMedium)
        Text(category ?: "All study groups", style = MaterialTheme.typography.titleMedium)
        if (cards != null) Text("${due.size} ready now")
        when {
            cards == null -> CircularProgressIndicator()
            selected.isEmpty() -> Text("No cards in this study group.")
            current == null -> {
                Text("You're caught up for now.", style = MaterialTheme.typography.titleLarge)
                val next = selected.mapNotNull { it.lastReview?.dueAt }.minOrNull()
                if (next != null) {
                    val formatted = java.text.DateFormat.getDateTimeInstance(
                        java.text.DateFormat.MEDIUM, java.text.DateFormat.SHORT
                    ).format(java.util.Date(next))
                    Text("Next review: $formatted")
                }
            }
            else -> {
                OutlinedCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(current.card.category, style = MaterialTheme.typography.labelLarge)
                        Text(current.card.question, style = MaterialTheme.typography.titleLarge)
                        if (revealed) {
                            HorizontalDivider()
                            Text(current.card.answer, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
                if (!revealed) {
                    Button(onClick = { revealed = true }, enabled = !busy) { Text("Show answer") }
                } else if (savedIntervals == null) {
                    CircularProgressIndicator()
                } else {
                    val intervals = checkNotNull(savedIntervals)
                    Text("How well did you remember it?")
                    ReviewRating.entries.toList().chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            row.forEach { rating ->
                                val timing = reviewTiming(current.lastReview?.intervalDays, rating, intervals)
                                OutlinedButton(
                                    modifier = Modifier.weight(1f),
                                    enabled = !busy,
                                    onClick = {
                                        if (!busy) {
                                            busy = true
                                            error = null
                                            scope.launch {
                                                try {
                                                    val id = viewModel.rateCard(current.card.id, current.lastReview?.id, rating, intervals)
                                                    if (id == null) error = "This card changed before the rating could be saved."
                                                    else {
                                                        undoCardId = current.card.id
                                                        undoReviewId = id
                                                        revealed = false
                                                        preferredCardId = null
                                                        withTimeout(3_000) {
                                                            viewModel.dailyReviewCards.first { rows ->
                                                                rows.none { it.card.id == current.card.id && it.lastReview?.id != id }
                                                            }
                                                        }
                                                    }
                                                } catch (failure: kotlinx.coroutines.TimeoutCancellationException) {
                                                    error = "Saved. The review list is taking longer than expected to refresh."
                                                } catch (failure: CancellationException) {
                                                    throw failure
                                                } catch (failure: Exception) {
                                                    error = "Couldn't save the rating. Try again."
                                                } finally {
                                                    busy = false
                                                }
                                            }
                                        }
                                    }
                                ) { Text("${rating.title} · ${timing.label}") }
                            }
                        }
                    }
                }
            }
        }
        val cardToUndo = undoCardId
        val reviewToUndo = undoReviewId
        if (cardToUndo != null && reviewToUndo != null) {
            TextButton(enabled = !busy, onClick = {
                if (!busy) {
                    busy = true
                    error = null
                    scope.launch {
                        try {
                            if (viewModel.undoReview(cardToUndo, reviewToUndo)) {
                                preferredCardId = cardToUndo
                                revealed = false
                            } else error = "That rating is no longer available to undo."
                            undoCardId = null
                            undoReviewId = null
                        } catch (failure: CancellationException) {
                            throw failure
                        } catch (failure: Exception) {
                            error = "Couldn't undo the rating. Try again."
                        } finally {
                            busy = false
                        }
                    }
                }
            }) { Text("Undo last rating") }
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    }
}