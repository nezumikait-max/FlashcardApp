package com.example.flashcardapp

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.example.flashcardapp.data.ReviewIntervals
import com.example.flashcardapp.data.parseReviewMinutes
import com.example.flashcardapp.data.reviewMinutesInput
import com.example.flashcardapp.viewmodel.FlashcardViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
fun ReviewIntervalSettings(viewModel: FlashcardViewModel) {
    val saved by viewModel.reviewIntervals.collectAsState(initial = null as ReviewIntervals?)
    val scope = rememberCoroutineScope()
    var again by rememberSaveable { mutableStateOf("") }
    var hard by rememberSaveable { mutableStateOf("") }
    var easy by rememberSaveable { mutableStateOf("") }
    var good by rememberSaveable { mutableStateOf("") }
    var ready by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var message by rememberSaveable { mutableStateOf<String?>(null) }
    var failed by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(saved, ready) {
        val initial = saved
        if (!ready && initial != null) {
            again = reviewMinutesInput(initial.againMinutes)
            hard = reviewMinutesInput(initial.hardMinutes)
            easy = reviewMinutesInput(initial.easyMinutes)
            good = reviewMinutesInput(initial.goodMinutes)
            ready = true
        }
    }
    val custom = ReviewIntervals(
        againMinutes = parseReviewMinutes(again), hardMinutes = parseReviewMinutes(hard),
        goodMinutes = parseReviewMinutes(good), easyMinutes = parseReviewMinutes(easy),
    )
    val valid = (again.isBlank() || custom.againMinutes != null) &&
        (hard.isBlank() || custom.hardMinutes != null) &&
        (good.isBlank() || custom.goodMinutes != null) && (easy.isBlank() || custom.easyMinutes != null)
    OutlinedCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Review intervals", style = MaterialTheme.typography.titleMedium)
            Text("Use minutes, hours, or days: 5m, 6h, or 1d. Leave a field blank to keep automatic timing.")
            Text("New ratings only. Existing review dates stay as they are.")
            if (!ready) {
                CircularProgressIndicator()
                return@Column
            }
            ReviewIntervalField("Again", again, "Auto: 10 min", !busy) { again = it; message = null }
            ReviewIntervalField("Hard", hard, "Auto: starts at 1 day", !busy) { hard = it; message = null }
            ReviewIntervalField("Good", good, "Auto: starts at 2 days", !busy) { good = it; message = null }
            ReviewIntervalField("Easy", easy, "Auto: starts at 4 days", !busy) { easy = it; message = null }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !busy && saved != null && valid && custom != saved,
                    onClick = {
                        busy = true
                        scope.launch {
                            try {
                                viewModel.saveReviewIntervals(custom)
                                again = reviewMinutesInput(custom.againMinutes)
                                hard = reviewMinutesInput(custom.hardMinutes)
                                easy = reviewMinutesInput(custom.easyMinutes)
                                good = reviewMinutesInput(custom.goodMinutes)
                                failed = false
                                message = "Saved."
                            } catch (failure: CancellationException) {
                                throw failure
                            } catch (failure: Exception) {
                                failed = true
                                message = "Couldn't save. Try again."
                            } finally {
                                busy = false
                            }
                        }
                    },
                ) { Text("Save intervals") }
                TextButton(
                    enabled = !busy && listOf(again, hard, good, easy).any { it.isNotBlank() },
                    onClick = {
                        again = ""; hard = ""; good = ""; easy = ""
                        message = if (saved != ReviewIntervals()) "Tap Save intervals to restore automatic timing." else null
                        failed = false
                    },
                ) { Text("Clear fields") }
            }
            message?.let { Text(it, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface) }
        }
    }
}

@Composable
private fun ReviewIntervalField(
    title: String, value: String, hint: String, enabled: Boolean, onChange: (String) -> Unit,
) {
    val invalid = value.isNotBlank() && parseReviewMinutes(value) == null
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= 20) onChange(it) },
        label = { Text(title) },
        placeholder = { Text(hint) },
        supportingText = if (invalid) { { Text("Enter 1m to 3650d, or leave blank.") } } else null,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        singleLine = true,
        isError = invalid,
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )
}