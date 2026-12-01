package com.example.flashcardapp.service

import android.content.Intent
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.speech.tts.TextToSpeech
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import android.widget.Toast
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.collectLatest
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.example.flashcardapp.data.Flashcard
import com.example.flashcardapp.repository.FlashcardRepository
import com.example.flashcardapp.repository.UserPreferencesRepository
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale
import javax.inject.Inject

@AndroidEntryPoint
class FloatingFlashcardService : LifecycleService(), SavedStateRegistryOwner, ViewModelStoreOwner, TextToSpeech.OnInitListener {

    companion object {
        const val ACTION_SHOW_CARDS = "ACTION_SHOW_CARDS"
        const val ACTION_STOP_CARDS = "ACTION_STOP_CARDS"
        const val ACTION_START_SIDEBAR = "ACTION_START_SIDEBAR"
        const val EXTRA_SETTINGS_MODE = "EXTRA_SETTINGS_MODE"
    }

    @Inject
    lateinit var repository: FlashcardRepository

    @Inject
    lateinit var userPreferencesRepository: UserPreferencesRepository

    private lateinit var windowManager: WindowManager
    private var composeView: ComposeView? = null
    private var sidebarView: ComposeView? = null
    private var quickCreateView: ComposeView? = null
    private var tts: TextToSpeech? = null

    private val isSettingsModeFlow = MutableStateFlow(false)
    private val isInAppFlow = MutableStateFlow(false)

    private val darkColorScheme = darkColorScheme(
        primary = Color(0xFF60A5FA),
        secondary = Color(0xFF8B5CF6),
        tertiary = Color(0xFF34D399),
        background = Color(0xFF09090B),
        surface = Color(0xFF0F172A),
        onPrimary = Color.White,
        onSecondary = Color.White,
        onBackground = Color(0xFFF8FAFC),
        onSurface = Color(0xFFF8FAFC),
        onSurfaceVariant = Color(0xFF94A3B8),
        outline = Color(0xFF1E293B)
    )

    private val savedStateRegistryController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedStateRegistryController.savedStateRegistry
    
    private val store = ViewModelStore()
    override val viewModelStore: ViewModelStore get() = store

    private var appearanceJob: Job? = null
    private var isViewAdded = false

    private val flashcardParams = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP or Gravity.START
        x = 100
        y = 100
    }

    private val quickCreateParams = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.CENTER
        softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts?.language = Locale.US
        }
    }

    private fun speak(text: String, category: String) {
        tts?.apply {
            if (category.equals("French", ignoreCase = true)) {
                language = Locale.FRENCH
                setPitch(1.0f)
                setSpeechRate(1.0f)
            } else {
                language = Locale.US
                setPitch(1.2f)
            }
            speak(text, TextToSpeech.QUEUE_FLUSH, null, null)
        }
    }

    @Suppress("DEPRECATION")
    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this)
        savedStateRegistryController.performRestore(null)
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        
        startSidebarCollector()
    }

    private fun setupSidebarTrigger() {
        if (appearanceJob?.isActive == true && isViewAdded) {
            // Logic to prevent multiple collectors if called again
            // However, we need a better way to manage long-running collectors.
            // Let's use a dedicated scope or job for the sidebar trigger.
        }
    }
    
    private var sidebarCollectorJob: Job? = null

    private fun startSidebarCollector() {
        sidebarCollectorJob?.cancel()
        sidebarCollectorJob = lifecycleScope.launch {
            val sidebarPropsFlow = combine(
                userPreferencesRepository.sidebarSideFlow,
                userPreferencesRepository.sidebarHeightFlow,
                userPreferencesRepository.sidebarVerticalOffsetFlow,
                userPreferencesRepository.sidebarEnabledFlow
            ) { side, height, offset, enabled ->
                SidebarProps(side, height, offset, enabled)
            }

            combine(
                sidebarPropsFlow,
                isSettingsModeFlow,
                isInAppFlow
            ) { props, settingsMode, inApp ->
                DataBundle(props.side, props.height, props.offset, props.enabled, settingsMode, inApp)
            }.collectLatest { data ->
                if (data.enabled) {
                    updateSidebarPosition(data.side, data.height, data.offset, data.settingsMode, data.inApp)
                } else {
                    removeSidebar()
                }
            }
        }
    }

    private data class SidebarProps(val side: String, val height: Int, val offset: Int, val enabled: Boolean)
    private data class DataBundle(val side: String, val height: Int, val offset: Int, val enabled: Boolean, val settingsMode: Boolean, val inApp: Boolean)

    private fun removeSidebar() {
        sidebarView?.let {
            try {
                windowManager.removeView(it)
            } catch (e: Exception) {}
        }
        sidebarView = null
    }

    private fun updateSidebarPosition(side: String, height: Int, offset: Int, settingsMode: Boolean, inApp: Boolean) {
        sidebarView?.let { 
            try {
                windowManager.removeViewImmediate(it)
                it.disposeComposition()
            } catch (e: Exception) {}
        }
        
        val sidebarParams = WindowManager.LayoutParams(
            40.toPx(), 
            height.toPx(),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY else WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = (if (side == "Left") Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
            y = offset.toPx()
        }

        sidebarView = ComposeView(this).apply {
            setContent {
                val darkTheme = isSystemInDarkTheme()
                val color = if (darkTheme) Color(0xFF60A5FA) else Color(0xFF2563EB)
                
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(vertical = 4.dp)
                        .clip(
                            if (side == "Left") RoundedCornerShape(topEnd = 16.dp, bottomEnd = 16.dp)
                            else RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)
                        )
                        .background(
                            if (settingsMode || inApp) {
                                Brush.horizontalGradient(
                                    colors = if (side == "Left") listOf(color, color.copy(alpha = 0.2f))
                                             else listOf(color.copy(alpha = 0.2f), color)
                                )
                            } else {
                                SolidColor(Color.Transparent)
                            }
                        )
                        .clickable { showQuickCreateDialog() }
                        .pointerInput(side) {
                            detectHorizontalDragGestures { _, dragAmount ->
                                val threshold = 5f
                                if (side == "Left" && dragAmount > threshold) {
                                    showQuickCreateDialog()
                                } else if (side == "Right" && dragAmount < -threshold) {
                                    showQuickCreateDialog()
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    if (settingsMode || inApp) {
                        Icon(
                            imageVector = if (side == "Left") Icons.Default.ChevronRight else Icons.Default.ChevronLeft,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
        
        sidebarView?.setViewTreeLifecycleOwner(this)
        sidebarView?.setViewTreeSavedStateRegistryOwner(this)
        sidebarView?.setViewTreeViewModelStoreOwner(this)
        
        try {
            windowManager.addView(sidebarView, sidebarParams)
        } catch (e: Exception) {}
    }

    private fun showQuickCreateDialog() {
        if (quickCreateView != null) return

        quickCreateView = ComposeView(this).apply {
            isFocusable = true
            isFocusableInTouchMode = true
            setContent {
                MaterialTheme(colorScheme = darkColorScheme) {
                    val categories by repository.getCategories().collectAsState(initial = emptyList())
                    
                    QuickCreateCard(
                        categories = categories,
                        onSave = { q, a, cat ->
                            lifecycleScope.launch {
                                repository.insertFlashcard(Flashcard(question = q, answer = a, category = cat))
                            }
                            hideQuickCreateDialog()
                        },
                        onClose = { hideQuickCreateDialog() }
                    )
                }
            }
        }
        
        quickCreateView?.setViewTreeLifecycleOwner(this)
        quickCreateView?.setViewTreeSavedStateRegistryOwner(this)
        quickCreateView?.setViewTreeViewModelStoreOwner(this)
        
        try {
            windowManager.addView(quickCreateView, quickCreateParams)
            quickCreateView?.post {
                quickCreateView?.requestFocus()
            }
        } catch (e: Exception) {}
    }

    private fun hideQuickCreateDialog() {
        quickCreateView?.let {
            windowManager.removeView(it)
            it.disposeComposition()
        }
        quickCreateView = null
    }

    private fun Int.toPx(): Int = (this * resources.displayMetrics.density).toInt()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val result = super.onStartCommand(intent, flags, startId)
        
        val settingsMode = intent?.getBooleanExtra(EXTRA_SETTINGS_MODE, false) ?: false
        isSettingsModeFlow.value = settingsMode

        val inApp = intent?.getBooleanExtra("EXTRA_IN_APP", false) ?: false
        isInAppFlow.value = inApp
        
        when (intent?.action) {
            ACTION_SHOW_CARDS -> startAppearanceTimer()
            ACTION_STOP_CARDS -> stopFloatingCards()
        }

        return result
    }

    private fun stopFloatingCards() {
        appearanceJob?.cancel()
        appearanceJob = null
        hideFloatingCard()
        Toast.makeText(this, "Floating cards stopped", Toast.LENGTH_SHORT).show()
    }

    private fun startAppearanceTimer() {
        appearanceJob?.cancel()
        appearanceJob = lifecycleScope.launch {
            val intervalMinutes = userPreferencesRepository.appearanceIntervalMinutesFlow.first()
            Toast.makeText(this@FloatingFlashcardService, "Floating cards will appear every $intervalMinutes min(s)", Toast.LENGTH_SHORT).show()
            
            while (isActive) {
                showFloatingCard()
                while (isViewAdded) {
                    delay(1000)
                }
                delay(intervalMinutes * 60 * 1000L)
            }
        }
    }

    private fun showFloatingCard() {
        if (isViewAdded) return

        composeView = ComposeView(this).apply {
            setContent {
                MaterialTheme(colorScheme = darkColorScheme) {
                    val allFlashcards by repository.getAllFlashcards().collectAsState(initial = emptyList())
                    val selectedCategory by userPreferencesRepository.selectedCategoryFlow.collectAsState(initial = null)
                    val autoCloseSeconds by userPreferencesRepository.autoCloseSecondsFlow.collectAsState(initial = 30)
                    
                    val filteredFlashcards = remember(allFlashcards, selectedCategory) {
                        if (selectedCategory == null) allFlashcards else allFlashcards.filter { it.category == selectedCategory }
                    }
                    
                    var isMinimized by remember { mutableStateOf(false) }

                    FloatingCard(
                        flashcards = filteredFlashcards,
                        currentGroupName = selectedCategory ?: "All Groups",
                        isMinimized = isMinimized,
                        autoCloseSeconds = autoCloseSeconds,
                        onMinimizeToggle = { isMinimized = !isMinimized },
                        onClose = { hideFloatingCard() },
                        onMove = { dx, dy ->
                            flashcardParams.x += dx.toInt()
                            flashcardParams.y += dy.toInt()
                            windowManager.updateViewLayout(this@apply, flashcardParams)
                        }
                    )
                }
            }
        }

        composeView?.setViewTreeLifecycleOwner(this)
        composeView?.setViewTreeSavedStateRegistryOwner(this)
        composeView?.setViewTreeViewModelStoreOwner(this)

        windowManager.addView(composeView, flashcardParams)
        isViewAdded = true
    }

    private fun hideFloatingCard() {
        if (!isViewAdded) return
        
        composeView?.let {
            windowManager.removeView(it)
            it.disposeComposition()
        }
        composeView = null
        isViewAdded = false
    }

    override fun onDestroy() {
        super.onDestroy()
        tts?.stop()
        tts?.shutdown()
        hideFloatingCard()
        hideQuickCreateDialog()
        sidebarView?.let { windowManager.removeView(it) }
        appearanceJob?.cancel()
        store.clear()
    }
}

@Composable
fun QuickCreateCard(
    categories: List<String>,
    onSave: (String, String, String) -> Unit,
    onClose: () -> Unit
) {
    var question by remember { mutableStateOf("") }
    var answer by remember { mutableStateOf("") }
    var categoryText by remember { mutableStateOf("General") }
    var categoryExpanded by remember { mutableStateOf(false) }

    Card(
        modifier = Modifier
            .width(280.dp)
            .padding(16.dp),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color(0xFF0F172A).copy(alpha = 0.95f)
        ),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 12.dp)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "QUICK CREATE",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary
                )
                IconButton(onClick = onClose, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                }
            }
            
            Spacer(modifier = Modifier.height(16.dp))
            
            OutlinedTextField(
                value = question,
                onValueChange = { question = it },
                placeholder = { Text("Question", color = Color(0xFF94A3B8)) },
                modifier = Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp)),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.15f),
                    focusedTextColor = Color(0xFFF8FAFC),
                    unfocusedTextColor = Color(0xFFF8FAFC),
                    cursorColor = MaterialTheme.colorScheme.primary
                ),
                textStyle = MaterialTheme.typography.bodyMedium
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            OutlinedTextField(
                value = answer,
                onValueChange = { answer = it },
                placeholder = { Text("Answer", color = Color(0xFF94A3B8)) },
                modifier = Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp)),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = MaterialTheme.colorScheme.primary,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.15f),
                    focusedTextColor = Color(0xFFF8FAFC),
                    unfocusedTextColor = Color(0xFFF8FAFC),
                    cursorColor = MaterialTheme.colorScheme.primary
                ),
                textStyle = MaterialTheme.typography.bodyMedium
            )
            
            Spacer(modifier = Modifier.height(8.dp))
            
            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(
                    value = categoryText,
                    onValueChange = { categoryText = it; categoryExpanded = true },
                    placeholder = { Text("Category", color = Color(0xFF94A3B8)) },
                    modifier = Modifier.fillMaxWidth().background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp)),
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = Color.White.copy(alpha = 0.15f),
                        focusedTextColor = Color(0xFFF8FAFC),
                        unfocusedTextColor = Color(0xFFF8FAFC),
                        cursorColor = MaterialTheme.colorScheme.primary
                    ),
                    textStyle = MaterialTheme.typography.bodyMedium
                )
                
                val filtered = categories.filter { it.contains(categoryText, true) }
                if (categoryExpanded && filtered.isNotEmpty()) {
                    DropdownMenu(
                        expanded = categoryExpanded,
                        onDismissRequest = { categoryExpanded = false },
                        modifier = Modifier
                            .width(200.dp)
                            .background(Color(0xFF1E293B))
                    ) {
                        filtered.forEach { cat ->
                            DropdownMenuItem(
                                text = { Text(cat, color = Color.White) },
                                onClick = { categoryText = cat; categoryExpanded = false }
                            )
                        }
                    }
                }
            }
            
            Spacer(modifier = Modifier.height(20.dp))
            
            Button(
                onClick = { if (question.isNotBlank() && answer.isNotBlank()) onSave(question, answer, categoryText) },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("SAVE CARD", fontWeight = FontWeight.Bold, color = Color.White)
            }
        }
    }
}

@Composable
fun FloatingCard(
    flashcards: List<Flashcard>, 
    currentGroupName: String, 
    isMinimized: Boolean,
    autoCloseSeconds: Int,
    onMinimizeToggle: () -> Unit,
    onClose: () -> Unit,
    onMove: (Float, Float) -> Unit
) {
    var currentIndex by remember { mutableIntStateOf(0) }
    var showAnswer by remember { mutableStateOf(false) }
    
    var lastInteractionTime by remember { mutableLongStateOf(System.currentTimeMillis()) }
    
    var cardWidth by remember { mutableStateOf(200.dp) }
    var cardHeight by remember { mutableStateOf(140.dp) }
    
    val density = LocalDensity.current

    LaunchedEffect(flashcards.size) {
        currentIndex = 0
        showAnswer = false
    }
    
    // Auto-close logic
    LaunchedEffect(lastInteractionTime, autoCloseSeconds, isMinimized) {
        if (autoCloseSeconds > 0 && !isMinimized) {
            delay(autoCloseSeconds * 1000L)
            onClose()
        }
    }

    if (isMinimized) {
        Box(
            modifier = Modifier
                .size(50.dp)
                .clip(CircleShape)
                .background(Color(0xFF0F172A).copy(alpha = 0.9f))
                .border(BorderStroke(1.5.dp, Color(0xFF60A5FA).copy(alpha = 0.6f)), CircleShape)
                .pointerInput(Unit) {
                    detectTapGestures(onTap = { 
                        lastInteractionTime = System.currentTimeMillis()
                        onMinimizeToggle() 
                    })
                }
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        lastInteractionTime = System.currentTimeMillis()
                        onMove(dragAmount.x, dragAmount.y)
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.FlashOn,
                contentDescription = "Show Flashcard",
                tint = Color(0xFF60A5FA)
            )
        }
    } else {
        Card(
            modifier = Modifier
                .padding(8.dp)
                .size(cardWidth, cardHeight),
            elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = Color(0xFF0F172A).copy(alpha = 0.92f)
            ),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.15f))
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp)
                ) {
                    // Header / Drag Area
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                            .background(Color.White.copy(alpha = 0.08f), RoundedCornerShape(8.dp))
                            .pointerInput(Unit) {
                                detectDragGestures { change, dragAmount ->
                                    change.consume()
                                    lastInteractionTime = System.currentTimeMillis()
                                    onMove(dragAmount.x, dragAmount.y)
                                }
                            }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = currentGroupName,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF60A5FA),
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        
                        val context = LocalContext.current
                        IconButton(
                            onClick = {
                                val intent = Intent(context, FloatingFlashcardService::class.java).apply {
                                    action = FloatingFlashcardService.ACTION_STOP_CARDS
                                }
                                context.startService(intent)
                            },
                            modifier = Modifier.size(16.dp)
                        ) {
                            Icon(
                                Icons.Default.Stop, 
                                contentDescription = "Stop Floating Cards",
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.9f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        IconButton(
                            onClick = onClose,
                            modifier = Modifier.size(16.dp)
                        ) {
                            Icon(
                                Icons.Default.Close, 
                                contentDescription = "Close",
                                tint = Color.White.copy(alpha = 0.7f),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                    
                    Spacer(modifier = Modifier.height(8.dp))
                    
                    // Card Content
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color(0xFF09090B).copy(alpha = 0.65f))
                            .pointerInput(flashcards.size) {
                                detectTapGestures(
                                    onTap = { 
                                        lastInteractionTime = System.currentTimeMillis()
                                        if (flashcards.isNotEmpty()) showAnswer = !showAnswer 
                                    },
                                    onDoubleTap = { 
                                        lastInteractionTime = System.currentTimeMillis()
                                        onMinimizeToggle() 
                                    }
                                )
                            }
                            .pointerInput(flashcards.size) {
                                var totalDrag = 0f
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        lastInteractionTime = System.currentTimeMillis()
                                        if (totalDrag > 50) {
                                            if (currentIndex > 0) currentIndex--
                                            showAnswer = false
                                        } else if (totalDrag < -50) {
                                            currentIndex++
                                            showAnswer = false
                                        }
                                        totalDrag = 0f
                                    },
                                    onHorizontalDrag = { change, dragAmount ->
                                        change.consume()
                                        totalDrag += dragAmount
                                    }
                                )
                            }
                            .padding(12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        if (flashcards.isEmpty()) {
                            Text(
                                "No cards.", 
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF94A3B8)
                            )
                        } else {
                            val currentCard = flashcards[currentIndex % flashcards.size]
                            Text(
                                text = if (showAnswer) currentCard.answer else currentCard.question,
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                fontWeight = FontWeight.Medium,
                                color = if (showAnswer) Color(0xFF60A5FA) else Color(0xFFF8FAFC)
                            )
                        }
                    }
                }
                
                // Resize Handle
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(20.dp)
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                lastInteractionTime = System.currentTimeMillis()
                                val deltaW = with(density) { dragAmount.x.toDp() }
                                val deltaH = with(density) { dragAmount.y.toDp() }
                                cardWidth = (cardWidth + deltaW).coerceIn(150.dp, 400.dp)
                                cardHeight = (cardHeight + deltaH).coerceIn(100.dp, 400.dp)
                            }
                        },
                    contentAlignment = Alignment.BottomEnd
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenInFull,
                        contentDescription = "Resize",
                        modifier = Modifier.size(12.dp).graphicsLayer(rotationZ = 90f),
                        tint = Color(0xFF60A5FA).copy(alpha = 0.7f)
                    )
                }
            }
        }
    }
}
