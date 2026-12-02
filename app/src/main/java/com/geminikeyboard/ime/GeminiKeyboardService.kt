package com.geminikeyboard.ime

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PointF
import android.graphics.RectF
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.ViewGroup
import android.view.inputmethod.ExtractedTextRequest
import android.os.VibrationEffect
import android.os.Vibrator
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.abs

class GeminiKeyboardService : InputMethodService() {

    private lateinit var prefs: PrefsManager
    private lateinit var clipboardStore: ClipboardStore
    private var sysClipboard: ClipboardManager? = null
    private val clipListener = ClipboardManager.OnPrimaryClipChangedListener {
        val txt = sysClipboard?.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()
        if (!txt.isNullOrBlank()) {
            clipboardStore.addCopy(txt)
            if (isClipboardOpen) populateClipboardPanel()
        }
    }
    private val recorder = AudioRecorderHelper()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val liveCommitMutex = Mutex()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var rootLayout: LinearLayout? = null
    private var keysWrapper: FrameLayout? = null
    private var keysContainer: LinearLayout? = null
    private val swipePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#CC4C8DF6")
        strokeWidth = 14f
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val swipeDrawPath = Path()
    private var speechRecognizer: SpeechRecognizer? = null
    private var isLiveListening = false
    private var lastCommittedWord = ""
    private var voicePanelContainer: LinearLayout? = null
    private var emojiPanelContainer: LinearLayout? = null
    private var clipboardPanelContainer: LinearLayout? = null
    private var clipboardListContainer: LinearLayout? = null
    private var longPressBar: HorizontalScrollView? = null
    private var modePickerBar: HorizontalScrollView? = null
    private var isClipboardOpen = false
    private var lastLivePartial = ""
    private var isKeyboardVisible = false
    private var lastConnectionStatusText = "در حال بررسی اتصال..."
    private var lastRewriteOriginalText: String? = null
    private var lastRewriteResultText: String? = null
    private val undoStack = ArrayDeque<String>()
    private val redoStack = ArrayDeque<String>()
    private val connectivityRunnable = object : Runnable {
        override fun run() {
            if (!isKeyboardVisible) return
            refreshConnectivityStatus()
            mainHandler.postDelayed(this, 12000L)
        }
    }
    private var suggestionBar: LinearLayout? = null
    private var cursorZoomBar: TextView? = null

    private var statusText: TextView? = null
    private var modeChipBtn: TextView? = null
    private var micToolbarBtn: TextView? = null
    private var cancelVoiceBtn: TextView? = null
    private var bigMicBtn: TextView? = null

    private var currentLanguagePersian = true
    private var currentMode = KeyboardMode.PERSIAN
    private var isEmojiOpen = false
    private var isEmojiSearching = false
    private var isModePickerOpen = false
    private var isProcessingVoice = false
    private var forceShowFullKeyboard = false
    private var recordingSeconds = 0
    private var currentWordBuffer = StringBuilder()

    // Emoji panel state
    private var activeEmojiCatId = "smileys"
    private var emojiSearchQuery = ""
    private var emojiGrid: GridLayout? = null
    private var skinToneBar: LinearLayout? = null
    private var emojiSearchBar: LinearLayout? = null
    private var emojiSearchDisplay: TextView? = null
    private var emojiSearchResultsRow: LinearLayout? = null

    // Gesture typing state
    private val keyHitBoxes = ArrayList<KeyHitBox>()
    private val gesturePath = ArrayList<PointF>()
    private var isSwiping = false
    private var swipeStartX = 0f
    private var swipeStartY = 0f

    // Spacebar cursor glide state
    private var isSpaceCursorActive = false
    private var spaceLastRawX = 0f
    private var spaceMoved = false
    private val spaceHoldRunnable = Runnable {
        isSpaceCursorActive = true
        spaceMoved = true
        performHaptic()
        showCursorZoomPreview()
    }

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (recorder.isRecording) {
                recordingSeconds++
                val mins = recordingSeconds / 60
                val secs = recordingSeconds % 60
                val modeTag = if (prefs.voiceMode.isLiveStreaming) "⚡ زنده" else prefs.voiceMode.shortLabel
                statusText?.text = String.format("🎙️ %s %02d:%02d", modeTag, mins, secs)
                mainHandler.postDelayed(this, 1000)
            }
        }
    }

    private val repeatDeleteRunnable = object : Runnable {
        override fun run() {
            deleteBackward()
            mainHandler.postDelayed(this, 60)
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = PrefsManager(this)
        clipboardStore = ClipboardStore(this)
        sysClipboard = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        sysClipboard?.addPrimaryClipChangedListener(clipListener)
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setBackgroundColor(ContextCompat.getColor(this@GeminiKeyboardService, R.color.kb_bg))
            setPadding(dp(4), dp(4), dp(4), dp(8))
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        rootLayout = root

        // 1. Top Toolbar
        root.addView(buildToolbar())

        // 2. Inline AI Mode Picker Bar (expandable)
        val pickerBar = buildModePickerBar()
        modePickerBar = pickerBar
        root.addView(pickerBar)

        // 3. Cursor Magnified Preview Bar (shown while gliding on Spacebar)
        val zoomBar = TextView(this).apply {
            visibility = View.GONE
            setBackgroundColor(Color.parseColor("#263550"))
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dp(12), dp(8), dp(12), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(4) }
        }
        cursorZoomBar = zoomBar
        root.addView(zoomBar)

        // 4. Gesture / Suggestion Strip
        val sugBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(ContextCompat.getColor(this@GeminiKeyboardService, R.color.kb_strip_bg))
            visibility = View.GONE
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(4) }
        }
        suggestionBar = sugBar
        root.addView(sugBar)

        // 4a. Long-press alternate character strip
        val lpBar = HorizontalScrollView(this).apply {
            visibility = View.GONE
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#232B3B"))
            setPadding(dp(6), dp(5), dp(6), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(4) }
        }
        longPressBar = lpBar
        root.addView(lpBar)

        // 4b. Live Emoji Search Strip (active when searching emojis using the keyboard keys)
        val eSearchBar = buildEmojiSearchStrip()
        emojiSearchBar = eSearchBar
        root.addView(eSearchBar)

        // 5. Keys container wrapped with SwipeTrailView for gesture typing
        val wrapper = object : FrameLayout(this) {
            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                if (!prefs.gestureTypingEnabled || isEmojiOpen) return false
                if (currentMode !in listOf(
                        KeyboardMode.PERSIAN, KeyboardMode.PERSIAN_SHIFT,
                        KeyboardMode.ENGLISH, KeyboardMode.ENGLISH_SHIFT
                    )
                ) return false

                when (ev.action) {
                    MotionEvent.ACTION_DOWN -> {
                        // Only start swipe tracking if touch starts on an alphabet key
                        if (findHitKey(ev.x, ev.y) != null) {
                            swipeStartX = ev.x
                            swipeStartY = ev.y
                            gesturePath.clear()
                            gesturePath.add(PointF(ev.x, ev.y))
                            isSwiping = false
                        }
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (gesturePath.isNotEmpty()) {
                            val dist = kotlin.math.hypot(ev.x - swipeStartX, ev.y - swipeStartY)
                            if (dist > dp(22)) {
                                isSwiping = true
                                gesturePath.add(PointF(ev.x, ev.y))
                                updateSwipeTrail()
                                return true
                            }
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        isSwiping = false
                        gesturePath.clear()
                        clearSwipeTrail()
                    }
                }
                return false
            }

            override fun onTouchEvent(event: MotionEvent): Boolean {
                if (!isSwiping) return super.onTouchEvent(event)
                when (event.action) {
                    MotionEvent.ACTION_MOVE -> {
                        gesturePath.add(PointF(event.x, event.y))
                        updateSwipeTrail()
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        gesturePath.add(PointF(event.x, event.y))
                        finishGestureSwipe()
                        isSwiping = false
                        gesturePath.clear()
                        clearSwipeTrail()
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        isSwiping = false
                        gesturePath.clear()
                        clearSwipeTrail()
                        return true
                    }
                }
                return super.onTouchEvent(event)
            }
            override fun dispatchDraw(canvas: Canvas) {
                super.dispatchDraw(canvas)
                if (isSwiping && gesturePath.size >= 2) {
                    canvas.drawPath(swipeDrawPath, swipePaint)
                }
            }
        }.apply {
            setWillNotDraw(false)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        keysWrapper = wrapper

        val keysBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        keysContainer = keysBox
        wrapper.addView(keysBox)
        root.addView(wrapper)

        // 6. Rich Emoji Panel (Telegram-style with search + skin tone)
        val emojiBox = buildEmojiPanel()
        emojiPanelContainer = emojiBox
        root.addView(emojiBox)

        // 6b. Dedicated Clipboard Panel
        val clipBox = buildClipboardPanel()
        clipboardPanelContainer = clipBox
        root.addView(clipBox)

        // 7. Voice-Only Panel
        val voiceBox = buildVoiceOnlyPanel()
        voicePanelContainer = voiceBox
        root.addView(voiceBox)

        refreshUiMode()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        isKeyboardVisible = true
        forceShowFullKeyboard = false
        isEmojiOpen = false
        isClipboardOpen = false
        isEmojiSearching = false
        emojiSearchQuery = ""
        longPressBar?.visibility = View.GONE
        currentWordBuffer.clear()
        refreshUiMode()
        mainHandler.removeCallbacks(connectivityRunnable)
        mainHandler.post(connectivityRunnable)

        // If user just returned from Gemini OCR with extracted text, commit it automatically!
        val ocrText = prefs.pendingOcrText
        if (!ocrText.isNullOrBlank()) {
            prefs.pendingOcrText = null
            currentInputConnection?.commitText(ocrText, 1)
            statusText?.text = "✅ متن تصویر درج شد"
        }
    }


    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        isKeyboardVisible = false
        mainHandler.removeCallbacks(connectivityRunnable)
    }

    override fun onUpdateSelection(
        oldSelStart: Int,
        oldSelEnd: Int,
        newSelStart: Int,
        newSelEnd: Int,
        candidatesStart: Int,
        candidatesEnd: Int
    ) {
        super.onUpdateSelection(oldSelStart, oldSelEnd, newSelStart, newSelEnd, candidatesStart, candidatesEnd)
        // If user was in Emoji Search and tapped back into the host text field, exit Emoji Search immediately!
        if (isEmojiSearching && (oldSelStart != newSelStart || oldSelEnd != newSelEnd)) {
            isEmojiSearching = false
            emojiSearchQuery = ""
            refreshUiMode()
        }
        // If user selected text, hint that they can apply any AI mode to it
        val hasSelection = newSelEnd > newSelStart
        if (hasSelection && !recorder.isRecording && !isLiveListening && !isProcessingVoice) {
            statusText?.text = "✨ متن انتخاب شد — مود را لمس کنید"
        } else if (!hasSelection && prefs.wordPredictionsEnabled && !isEmojiOpen && !isClipboardOpen && !isEmojiSearching) {
            // Check word under/before cursor for spell correction
            val before = currentInputConnection?.getTextBeforeCursor(28, 0)?.toString() ?: ""
            val after = currentInputConnection?.getTextAfterCursor(28, 0)?.toString() ?: ""
            val leftPart = before.takeLastWhile { !it.isWhitespace() }
            val rightPart = after.takeWhile { !it.isWhitespace() }
            val wordAround = leftPart + rightPart
            if (wordAround.length >= 2 && rightPart.isEmpty()) {
                val corrections = WordPredictionEngine.spellCorrect(wordAround, currentLanguagePersian, prefs)
                if (corrections.isNotEmpty()) {
                    showSpellSuggestions(wordAround, corrections)
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        isKeyboardVisible = false
        sysClipboard?.removePrimaryClipChangedListener(clipListener)
        mainHandler.removeCallbacksAndMessages(null)
        stopGoogleLiveSpeech(commitPartial = false)
        recorder.cancel()
        serviceScope.cancel()
    }

    private fun buildToolbar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@GeminiKeyboardService, R.color.kb_toolbar_bg))
            setPadding(dp(4), dp(5), dp(4), dp(5))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(4) }
        }

        // Settings
        bar.addView(createToolbarButton("⚙️") { openSettings() })
        // Camera / Gallery OCR
        bar.addView(createToolbarButton("📷") { openOcrActivity() })
        // Clipboard panel toggle
        bar.addView(createToolbarButton("📋") {
            forceShowFullKeyboard = true
            isEmojiOpen = false
            isEmojiSearching = false
            isClipboardOpen = !isClipboardOpen
            refreshUiMode()
        })
        // Emoji panel toggle
        bar.addView(createToolbarButton("😀") {
            forceShowFullKeyboard = true
            isClipboardOpen = false
            isEmojiOpen = !isEmojiOpen
            refreshUiMode()
        })
        // Undo & Redo
        bar.addView(createToolbarButton("↶") { performUndo() })
        bar.addView(createToolbarButton("↷") { performRedo() })

        // Mode switcher chip
        val modeBtn = TextView(this).apply {
            text = prefs.voiceMode.shortLabel
            setTextColor(Color.parseColor("#E3ECFF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            setTypeface(null, Typeface.BOLD)
            setPadding(dp(8), dp(5), dp(8), dp(5))
            setBackgroundResource(R.drawable.mode_pill_bg)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(4) }
            setOnClickListener {
                performHaptic()
                isModePickerOpen = !isModePickerOpen
                modePickerBar?.visibility = if (isModePickerOpen) View.VISIBLE else View.GONE
            }
        }
        modeChipBtn = modeBtn
        bar.addView(modeBtn)

        // Status text
        val status = TextView(this).apply {
            text = "آماده"
            setTextColor(Color.parseColor("#B0B8C4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f)
            gravity = Gravity.CENTER
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
        }
        statusText = status
        bar.addView(status)

        // Cancel recording
        val cancelBtn = createToolbarButton("✖️") { cancelVoiceRecording() }.apply {
            visibility = View.GONE
        }
        cancelVoiceBtn = cancelBtn
        bar.addView(cancelBtn)

        // Gemini Mic Button
        val micBtn = TextView(this).apply {
            text = "🎙️"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(6), dp(12), dp(6))
            setBackgroundResource(R.drawable.key_accent_bg)
            setOnClickListener { toggleVoiceRecording() }
        }
        micToolbarBtn = micBtn
        bar.addView(micBtn)

        return bar
    }

    private fun buildModePickerBar(): HorizontalScrollView {
        val scroll = HorizontalScrollView(this).apply {
            visibility = View.GONE
            isHorizontalScrollBarEnabled = false
            setBackgroundColor(Color.parseColor("#182237"))
            setPadding(dp(4), dp(4), dp(4), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(4) }
        }
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        for (mode in AiVoiceMode.entries) {
            val pill = TextView(this).apply {
                text = mode.shortLabel
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dp(10), dp(6), dp(10), dp(6))
                setBackgroundResource(R.drawable.key_special_bg)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = dp(3)
                    marginEnd = dp(3)
                }
                setOnClickListener {
                    performHaptic()
                    prefs.voiceMode = mode
                    modeChipBtn?.text = mode.shortLabel
                    isModePickerOpen = false
                    modePickerBar?.visibility = View.GONE
                    refreshConnectivityStatus()

                    val ic = currentInputConnection
                    val selected = ic?.getSelectedText(0)?.toString()?.trim()
                    if (!selected.isNullOrEmpty() && !mode.isLiveStreaming) {
                        applyModeToSelectedText(mode, selected)
                    } else if (!mode.isLiveStreaming && canReapplyOnLastRewrite()) {
                        reapplyModeOnOriginalText(mode)
                    } else {
                        statusText?.text = mode.fullLabel
                    }
                }
            }
            row.addView(pill)
        }
        scroll.addView(row)
        return scroll
    }

    private fun buildEmojiSearchStrip(): LinearLayout {
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setBackgroundColor(Color.parseColor("#1D2940"))
            setPadding(dp(6), dp(4), dp(6), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(4) }
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val queryLabel = TextView(this).apply {
            text = "🔍 تایپ کنید (مثلاً: قلب، خنده، fire)..."
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        emojiSearchDisplay = queryLabel
        topRow.addView(queryLabel)
        topRow.addView(createToolbarButton("✖️") {
            isEmojiSearching = false
            emojiSearchQuery = ""
            refreshUiMode()
        })
        wrapper.addView(topRow)

        val scroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
        }
        val resRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(4), 0, dp(2))
        }
        emojiSearchResultsRow = resRow
        scroll.addView(resRow)
        wrapper.addView(scroll)
        return wrapper
    }

    private fun updateEmojiSearchResults() {
        emojiSearchDisplay?.text = if (emojiSearchQuery.isBlank()) {
            "🔍 تایپ کنید (مثلاً: قلب، خنده، آتش، fire)..."
        } else {
            "🔍 جستجو: $emojiSearchQuery"
        }
        val row = emojiSearchResultsRow ?: return
        row.removeAllViews()
        val matches = EmojiData.search(emojiSearchQuery).take(24)
        for (item in matches) {
            val em = if (item.supportsSkinTone) prefs.getPreferredSkinTone(item.emoji) else item.emoji
            val tv = TextView(this).apply {
                text = em
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                setPadding(dp(8), dp(2), dp(8), dp(2))
                setOnClickListener {
                    performHaptic()
                    currentInputConnection?.commitText(em, 1)
                    prefs.addRecentEmoji(em)
                }
            }
            row.addView(tv)
        }
    }

    private fun buildEmojiPanel(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setBackgroundColor(ContextCompat.getColor(this@GeminiKeyboardService, R.color.kb_bg))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(235)
            )
        }

        // Top search trigger + close row (opens live IME-native emoji search above keys)
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(4))
        }
        val searchBox = TextView(this).apply {
            text = "🔍 جستجوی ایموجی (فارسی یا انگلیسی: قلب، خنده، fire...)"
            setTextColor(Color.parseColor("#B7C4DA"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setSingleLine(true)
            setBackgroundColor(Color.parseColor("#202D43"))
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                performHaptic()
                isEmojiOpen = false
                isEmojiSearching = true
                emojiSearchQuery = ""
                refreshUiMode()
            }
        }
        searchRow.addView(searchBox)
        searchRow.addView(createToolbarButton("🎨") { showGlobalSkinTonePicker() })
        searchRow.addView(createToolbarButton("⌫") { deleteBackward() })
        searchRow.addView(createToolbarButton("ABC") {
            isEmojiOpen = false
            refreshUiMode()
        })
        panel.addView(searchRow)

        // Skin tone selector bar (shown on long-press of tone-capable emojis)
        val toneBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            visibility = View.GONE
            setBackgroundColor(Color.parseColor("#273751"))
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }
        skinToneBar = toneBar
        panel.addView(toneBar)

        // Category tabs (including Recent)
        val catRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(ContextCompat.getColor(this@GeminiKeyboardService, R.color.kb_toolbar_bg))
            setPadding(dp(2), dp(3), dp(2), dp(3))
        }
        catRow.addView(createEmojiTab("🕒", "recent"))
        for (cat in EmojiData.categories) {
            catRow.addView(createEmojiTab(cat.icon, cat.id))
        }
        val categoryScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            isFillViewport = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
            addView(catRow)
        }
        panel.addView(categoryScroll)

        // Scrollable emoji grid
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val grid = GridLayout(this).apply {
            columnCount = 8
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        emojiGrid = grid
        scroll.addView(grid)
        panel.addView(scroll)

        return panel
    }

    private fun createEmojiTab(icon: String, catId: String): TextView {
        return TextView(this).apply {
            text = icon
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(8), dp(4))
            layoutParams = LinearLayout.LayoutParams(dp(46), dp(40))
            setOnClickListener {
                performHaptic()
                activeEmojiCatId = catId
                emojiSearchQuery = ""
                skinToneBar?.visibility = View.GONE
                populateEmojiGrid()
            }
        }
    }

    private fun populateEmojiGrid() {
        val grid = emojiGrid ?: return
        grid.removeAllViews()

        val items: List<EmojiItem> = when {
            emojiSearchQuery.isNotBlank() -> EmojiData.search(emojiSearchQuery)
            activeEmojiCatId == "recent" -> {
                val recents = prefs.recentEmojis
                if (recents.isEmpty()) EmojiData.categories.first().items
                else recents.map { EmojiItem(it, "") }
            }
            else -> EmojiData.categories.firstOrNull { it.id == activeEmojiCatId }?.items ?: emptyList()
        }

        for (item in items) {
            val displayEmoji = if (item.supportsSkinTone) {
                val saved = prefs.getPreferredSkinTone(item.emoji)
                if (saved != item.emoji) saved else EmojiData.applySkinTone(item.emoji, prefs.defaultSkinTone)
            } else {
                item.emoji
            }

            val cell = TextView(this).apply {
                text = displayEmoji
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(6), dp(2), dp(6))
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
                setOnClickListener {
                    performHaptic()
                    currentInputConnection?.commitText(displayEmoji, 1)
                    prefs.addRecentEmoji(displayEmoji)
                    skinToneBar?.visibility = View.GONE
                }
                if (item.supportsSkinTone) {
                    setOnLongClickListener {
                        performHaptic()
                        showSkinTonePicker(item.emoji)
                        true
                    }
                }
            }
            grid.addView(cell)
        }
    }

    private fun showGlobalSkinTonePicker() {
        val bar = skinToneBar ?: return
        bar.removeAllViews()
        for ((modifier, label) in EmojiData.SKIN_TONES) {
            val sample = if (modifier.isEmpty()) "😀" else EmojiData.applySkinTone("👋", modifier)
            val tv = TextView(this).apply {
                text = sample
                contentDescription = label
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
                gravity = Gravity.CENTER
                setPadding(dp(9), dp(5), dp(9), dp(5))
                setOnClickListener {
                    performHaptic()
                    prefs.defaultSkinTone = modifier
                    bar.visibility = View.GONE
                    populateEmojiGrid()
                    Toast.makeText(this@GeminiKeyboardService, "رنگ پوست پیش‌فرض: $label", Toast.LENGTH_SHORT).show()
                }
            }
            bar.addView(tv)
        }
        bar.visibility = View.VISIBLE
    }

    private fun showSkinTonePicker(baseEmoji: String) {
        val bar = skinToneBar ?: return
        bar.removeAllViews()
        for ((mod, _) in EmojiData.SKIN_TONES) {
            val variant = EmojiData.applySkinTone(baseEmoji, mod)
            val tv = TextView(this).apply {
                text = variant
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 24f)
                setPadding(dp(10), dp(4), dp(10), dp(4))
                setOnClickListener {
                    performHaptic()
                    prefs.setPreferredSkinTone(baseEmoji, variant)
                    prefs.addRecentEmoji(variant)
                    currentInputConnection?.commitText(variant, 1)
                    bar.visibility = View.GONE
                    populateEmojiGrid()
                }
            }
            bar.addView(tv)
        }
        bar.visibility = View.VISIBLE
    }

    private fun buildVoiceOnlyPanel(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(20), dp(16), dp(20))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )

            val mic = TextView(this@GeminiKeyboardService).apply {
                text = "🎙️ لمس برای شروع تایپ صوتی با Gemini"
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                setPadding(dp(24), dp(18), dp(24), dp(18))
                setBackgroundResource(R.drawable.key_accent_bg)
                setOnClickListener { toggleVoiceRecording() }
            }
            bigMicBtn = mic
            addView(mic)

            val actionsRow = LinearLayout(this@GeminiKeyboardService).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(12) }
            }

            actionsRow.addView(createSmallPill("بازگشت به کیبورد قبلی") { switchToPreviousKeyboard() })
            actionsRow.addView(createSmallPill("نمایش کیبورد کامل") {
                forceShowFullKeyboard = true
                refreshUiMode()
            })
            actionsRow.addView(createSmallPill("⌫ پاک کردن") { deleteBackward() })
            addView(actionsRow)
        }
    }

    private fun createSmallPill(label: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = label
            setTextColor(ContextCompat.getColor(this@GeminiKeyboardService, R.color.kb_key_text))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            setPadding(dp(10), dp(8), dp(10), dp(8))
            setBackgroundResource(R.drawable.key_special_bg)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
            setOnClickListener {
                performHaptic()
                onClick()
            }
        }
    }

    private fun createToolbarButton(symbol: String, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = symbol
            setTextColor(ContextCompat.getColor(this@GeminiKeyboardService, R.color.kb_key_text))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            setPadding(dp(5), dp(4), dp(5), dp(4))
            setOnClickListener {
                performHaptic()
                onClick()
            }
        }
    }

    private fun refreshUiMode() {
        modeChipBtn?.text = prefs.voiceMode.shortLabel
        emojiSearchBar?.visibility = if (isEmojiSearching) View.VISIBLE else View.GONE
        if (isEmojiSearching) updateEmojiSearchResults()
        val voiceOnly = prefs.voiceOnlyMode && !forceShowFullKeyboard && !isEmojiOpen && !isEmojiSearching && !isClipboardOpen
        when {
            voiceOnly -> {
                keysWrapper?.visibility = View.GONE
                emojiPanelContainer?.visibility = View.GONE
                clipboardPanelContainer?.visibility = View.GONE
                voicePanelContainer?.visibility = View.VISIBLE
            }
            isClipboardOpen -> {
                keysWrapper?.visibility = View.GONE
                emojiPanelContainer?.visibility = View.GONE
                voicePanelContainer?.visibility = View.GONE
                clipboardPanelContainer?.visibility = View.VISIBLE
                populateClipboardPanel()
            }
            isEmojiOpen -> {
                keysWrapper?.visibility = View.GONE
                voicePanelContainer?.visibility = View.GONE
                clipboardPanelContainer?.visibility = View.GONE
                emojiPanelContainer?.visibility = View.VISIBLE
                populateEmojiGrid()
            }
            else -> {
                voicePanelContainer?.visibility = View.GONE
                emojiPanelContainer?.visibility = View.GONE
                clipboardPanelContainer?.visibility = View.GONE
                keysWrapper?.visibility = View.VISIBLE
                renderKeys()
            }
        }
        updateVoiceButtonsUi()
    }

    private fun renderKeys() {
        val container = keysContainer ?: return
        container.removeAllViews()
        keyHitBoxes.clear()

        val rows = KeyboardLayouts.rowsFor(currentMode, currentLanguagePersian)
        val trackedViews = ArrayList<Pair<String, View>>()

        for (row in rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(46)
                ).apply { bottomMargin = dp(5) }
            }

            for (spec in row) {
                val isShiftActive = spec.type == KeyType.SHIFT &&
                    (currentMode == KeyboardMode.PERSIAN_SHIFT || currentMode == KeyboardMode.ENGLISH_SHIFT)

                val keyView = TextView(this).apply {
                    text = if (isShiftActive) "⬆" else spec.label
                    setTextColor(
                        if (isShiftActive) Color.WHITE
                        else ContextCompat.getColor(this@GeminiKeyboardService, R.color.kb_key_text)
                    )
                    if (isShiftActive) setTypeface(null, Typeface.BOLD)
                    setTextSize(
                        TypedValue.COMPLEX_UNIT_SP,
                        when {
                            isShiftActive -> 22f
                            spec.type == KeyType.ZWNJ -> 10f
                            spec.type == KeyType.SYMBOLS || spec.type == KeyType.SPACE || spec.type == KeyType.UNICODE_PAGE -> 12.5f
                            else -> 18f
                        }
                    )
                    gravity = Gravity.CENTER
                    setBackgroundResource(
                        when {
                            isShiftActive -> R.drawable.key_accent_bg
                            spec.type == KeyType.CHAR || spec.type == KeyType.SPACE -> R.drawable.key_bg
                            else -> R.drawable.key_special_bg
                        }
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        0,
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        spec.weight
                    ).apply {
                        marginStart = dp(2)
                        marginEnd = dp(2)
                    }
                }

                when (spec.type) {
                    KeyType.BACKSPACE -> {
                        keyView.setOnTouchListener { v, event ->
                            when (event.action) {
                                MotionEvent.ACTION_DOWN -> {
                                    v.isPressed = true
                                    performHaptic()
                                    deleteBackward()
                                    mainHandler.postDelayed(repeatDeleteRunnable, 380)
                                    true
                                }
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                    v.isPressed = false
                                    mainHandler.removeCallbacks(repeatDeleteRunnable)
                                    true
                                }
                                else -> false
                            }
                        }
                    }
                    KeyType.SPACE -> {
                        // Hold or swipe left/right on Spacebar to glide cursor + show magnified preview strip
                        keyView.setOnTouchListener { v, event ->
                            when (event.action) {
                                MotionEvent.ACTION_DOWN -> {
                                    v.parent?.requestDisallowInterceptTouchEvent(true)
                                    v.isPressed = true
                                    spaceLastRawX = event.rawX
                                    spaceMoved = false
                                    isSpaceCursorActive = false
                                    mainHandler.postDelayed(spaceHoldRunnable, 240)
                                    true
                                }
                                MotionEvent.ACTION_MOVE -> {
                                    val dx = event.rawX - spaceLastRawX
                                    val threshold = dp(11)
                                    if (abs(dx) >= threshold) {
                                        mainHandler.removeCallbacks(spaceHoldRunnable)
                                        isSpaceCursorActive = true
                                        spaceMoved = true
                                        val steps = (dx / threshold).toInt()
                                        if (steps != 0) {
                                            moveCursorBy(steps)
                                            spaceLastRawX = event.rawX
                                            showCursorZoomPreview()
                                        }
                                    }
                                    true
                                }
                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                    mainHandler.removeCallbacks(spaceHoldRunnable)
                                    v.parent?.requestDisallowInterceptTouchEvent(false)
                                    v.isPressed = false
                                    cursorZoomBar?.visibility = View.GONE
                                    if (!spaceMoved && !isSpaceCursorActive && event.action == MotionEvent.ACTION_UP) {
                                        performHaptic()
                                        handleKeyClick(spec)
                                    }
                                    isSpaceCursorActive = false
                                    spaceMoved = false
                                    true
                                }
                                else -> false
                            }
                        }
                    }
                    else -> {
                        keyView.setOnClickListener {
                            performHaptic()
                            longPressBar?.visibility = View.GONE
                            handleKeyClick(spec)
                        }
                        if (spec.type == KeyType.LANG) {
                            keyView.setOnLongClickListener {
                                switchKeyboard()
                                true
                            }
                        } else if (spec.type == KeyType.CHAR) {
                            val alts = KeyboardLayouts.longPressAlternates(spec.output, currentLanguagePersian)
                            if (alts.isNotEmpty()) {
                                keyView.setOnLongClickListener {
                                    performHaptic()
                                    showLongPressAlternates(alts)
                                    true
                                }
                            }
                        }
                    }
                }

                if (spec.type == KeyType.CHAR && spec.output.length == 1) {
                    trackedViews.add(spec.output to keyView)
                }

                rowLayout.addView(keyView)
            }
            container.addView(rowLayout)
        }

        // Capture key hit boxes after layout for gesture typing
        container.post {
            keyHitBoxes.clear()
            val wrapperLoc = IntArray(2)
            keysWrapper?.getLocationOnScreen(wrapperLoc) ?: return@post
            val loc = IntArray(2)
            for ((ch, v) in trackedViews) {
                v.getLocationOnScreen(loc)
                val left = (loc[0] - wrapperLoc[0]).toFloat()
                val top = (loc[1] - wrapperLoc[1]).toFloat()
                keyHitBoxes.add(KeyHitBox(ch, RectF(left, top, left + v.width, top + v.height)))
            }
        }
    }

    private fun findHitKey(x: Float, y: Float): KeyHitBox? {
        return keyHitBoxes.firstOrNull { it.rect.contains(x, y) }
    }

    private fun finishGestureSwipe() {
        val candidates = GestureTypingEngine.decode(
            path = gesturePath,
            keyBoxes = keyHitBoxes,
            isPersian = currentLanguagePersian,
            extraWords = prefs.getUserLearnedWords()
        )
        if (candidates.isEmpty()) return

        val topWord = candidates.first()
        currentInputConnection?.commitText("$topWord ", 1)
        performHaptic()
        showGestureSuggestions(candidates, topWord)
    }

    private fun showGestureSuggestions(candidates: List<String>, committedWord: String) {
        val bar = suggestionBar ?: return
        bar.removeAllViews()
        if (candidates.size <= 1) {
            bar.visibility = View.GONE
            return
        }
        bar.visibility = View.VISIBLE
        for (word in candidates) {
            val chip = TextView(this).apply {
                text = word
                setTextColor(if (word == committedWord) Color.parseColor("#A9B6FF") else Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(6), dp(12), dp(6))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    performHaptic()
                    if (word != committedWord) {
                        currentInputConnection?.deleteSurroundingText(committedWord.length + 1, 0)
                        currentInputConnection?.commitText("$word ", 1)
                    }
                    bar.visibility = View.GONE
                }
            }
            bar.addView(chip)
        }
    }

    private fun updateSwipeTrail() {
        swipeDrawPath.reset()
        if (gesturePath.size >= 2) {
            swipeDrawPath.moveTo(gesturePath[0].x, gesturePath[0].y)
            for (i in 1 until gesturePath.size) {
                swipeDrawPath.lineTo(gesturePath[i].x, gesturePath[i].y)
            }
        }
        keysWrapper?.invalidate()
    }

    private fun clearSwipeTrail() {
        swipeDrawPath.reset()
        keysWrapper?.invalidate()
    }

    private fun moveCursorBy(steps: Int) {
        val ic = currentInputConnection ?: return
        val extracted = ic.getExtractedText(ExtractedTextRequest(), 0)
        if (extracted != null && extracted.text != null) {
            val fullText = extracted.text.toString()
            val curPos = extracted.selectionStart.coerceIn(0, fullText.length)
            // Detect whether surrounding text is RTL (Persian/Arabic) so visual drag direction matches
            val sampleStart = (curPos - 10).coerceAtLeast(0)
            val sampleEnd = (curPos + 10).coerceAtMost(fullText.length)
            val sample = fullText.substring(sampleStart, sampleEnd)
            val isRtlContext = sample.any { it in '؀'..'ۿ' } || (sample.isBlank() && currentLanguagePersian)
            val delta = if (isRtlContext) -steps else steps
            val newPos = (curPos + delta).coerceIn(0, fullText.length)
            if (newPos != curPos) {
                ic.setSelection(newPos, newPos)
                performHaptic()
            }
            return
        }
        // Fallback if app doesn't expose ExtractedText
        val keyCode = if (steps > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
        repeat(abs(steps)) {
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        }
        performHaptic()
    }

    private fun showCursorZoomPreview() {
        val ic = currentInputConnection ?: return
        val before = ic.getTextBeforeCursor(16, 0)?.toString()?.replace("\n", "↵") ?: ""
        val after = ic.getTextAfterCursor(16, 0)?.toString()?.replace("\n", "↵") ?: ""
        cursorZoomBar?.text = "🔍  $before│$after"
        cursorZoomBar?.visibility = View.VISIBLE
    }

    private fun updateWordPredictions() {
        val bar = suggestionBar ?: return
        if (!prefs.wordPredictionsEnabled || isEmojiOpen || isEmojiSearching || isClipboardOpen) {
            bar.visibility = View.GONE
            return
        }
        val prefix = currentWordBuffer.toString()
        val suggestions: List<String>
        val isPrefixMode: Boolean

        if (prefix.isNotEmpty()) {
            val prefMatches = WordPredictionEngine.predictPrefix(prefix, currentLanguagePersian, prefs)
            suggestions = if (prefMatches.isNotEmpty()) prefMatches
                          else WordPredictionEngine.spellCorrect(prefix, currentLanguagePersian, prefs)
            isPrefixMode = true
        } else if (lastCommittedWord.isNotEmpty()) {
            suggestions = WordPredictionEngine.predictNextWords(lastCommittedWord, currentLanguagePersian, prefs)
            isPrefixMode = false
        } else {
            bar.visibility = View.GONE
            return
        }

        if (suggestions.isEmpty()) {
            bar.visibility = View.GONE
            return
        }

        bar.removeAllViews()
        bar.visibility = View.VISIBLE
        for (word in suggestions) {
            val chip = TextView(this).apply {
                text = word
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(6), dp(10), dp(6))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    performHaptic()
                    val ic = currentInputConnection ?: return@setOnClickListener
                    if (isPrefixMode && prefix.isNotEmpty()) {
                        ic.deleteSurroundingText(prefix.length, 0)
                    }
                    ic.commitText("$word ", 1)
                    if (lastCommittedWord.isNotEmpty()) {
                        prefs.learnBigram(lastCommittedWord, word)
                    }
                    prefs.learnWord(word)
                    lastCommittedWord = word
                    currentWordBuffer.clear()
                    updateWordPredictions()
                }
            }
            bar.addView(chip)
        }
    }

    private fun handleKeyClick(spec: KeySpec) {
        val ic = currentInputConnection ?: return
        when (spec.type) {
            KeyType.CHAR -> {
                if (isEmojiSearching) {
                    emojiSearchQuery += spec.output
                    updateEmojiSearchResults()
                    return
                }
                lastRewriteOriginalText = null
                lastRewriteResultText = null
                ic.commitText(spec.output, 1)
                currentWordBuffer.append(spec.output)
                if (currentMode == KeyboardMode.ENGLISH_SHIFT) {
                    currentMode = KeyboardMode.ENGLISH
                    renderKeys()
                } else if (currentMode == KeyboardMode.PERSIAN_SHIFT) {
                    currentMode = KeyboardMode.PERSIAN
                    renderKeys()
                }
                updateWordPredictions()
            }
            KeyType.SPACE -> {
                val finishedWord = currentWordBuffer.toString().trim()
                if (finishedWord.length >= 2) {
                    prefs.learnWord(finishedWord)
                    if (lastCommittedWord.isNotEmpty()) {
                        prefs.learnBigram(lastCommittedWord, finishedWord)
                    }
                    lastCommittedWord = finishedWord
                }
                pushUndoSnapshot()
                currentWordBuffer.clear()
                ic.commitText(" ", 1)
                updateWordPredictions()
            }
            KeyType.ZWNJ -> {
                ic.commitText("\u200C", 1)
            }
            KeyType.BACKSPACE -> deleteBackward()
            KeyType.SHIFT -> {
                currentMode = when (currentMode) {
                    KeyboardMode.PERSIAN -> KeyboardMode.PERSIAN_SHIFT
                    KeyboardMode.PERSIAN_SHIFT -> KeyboardMode.PERSIAN
                    KeyboardMode.ENGLISH -> KeyboardMode.ENGLISH_SHIFT
                    KeyboardMode.ENGLISH_SHIFT -> KeyboardMode.ENGLISH
                    KeyboardMode.SYMBOLS_1 -> KeyboardMode.SYMBOLS_2
                    KeyboardMode.SYMBOLS_2 -> KeyboardMode.SYMBOLS_1
                    KeyboardMode.UNICODE_SYMBOLS -> KeyboardMode.SYMBOLS_1
                }
                renderKeys()
            }
            KeyType.UNICODE_PAGE -> {
                currentMode = KeyboardMode.UNICODE_SYMBOLS
                renderKeys()
            }
            KeyType.SYMBOLS -> {
                currentMode = when (currentMode) {
                    KeyboardMode.SYMBOLS_1, KeyboardMode.SYMBOLS_2, KeyboardMode.UNICODE_SYMBOLS -> {
                        if (currentLanguagePersian) KeyboardMode.PERSIAN else KeyboardMode.ENGLISH
                    }
                    else -> KeyboardMode.SYMBOLS_1
                }
                renderKeys()
            }
            KeyType.LANG -> {
                currentLanguagePersian = !currentLanguagePersian
                currentMode = if (currentLanguagePersian) KeyboardMode.PERSIAN else KeyboardMode.ENGLISH
                renderKeys()
            }
            KeyType.ENTER -> {
                currentWordBuffer.clear()
                val editorInfo = currentInputEditorInfo
                val imeOpts = editorInfo?.imeOptions ?: 0
                val action = imeOpts and EditorInfo.IME_MASK_ACTION
                val inputType = editorInfo?.inputType ?: 0
                val isMultiLine = (inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0

                // In chats / multi-line fields, always insert newline (\n) instead of sending!
                if (prefs.enterAlwaysNewlineInChats && (isMultiLine || action == EditorInfo.IME_ACTION_SEND || action == EditorInfo.IME_ACTION_NONE || action == EditorInfo.IME_ACTION_UNSPECIFIED)) {
                    ic.commitText("\n", 1)
                } else if (action == EditorInfo.IME_ACTION_SEARCH || action == EditorInfo.IME_ACTION_GO || action == EditorInfo.IME_ACTION_NEXT || action == EditorInfo.IME_ACTION_DONE) {
                    ic.performEditorAction(action)
                } else {
                    ic.commitText("\n", 1)
                }
            }
        }
    }

    private fun deleteBackward() {
        if (isEmojiSearching) {
            if (emojiSearchQuery.isNotEmpty()) {
                emojiSearchQuery = emojiSearchQuery.dropLast(1)
                updateEmojiSearchResults()
            }
            return
        }
        val ic = currentInputConnection ?: return
        if (currentWordBuffer.isNotEmpty()) {
            currentWordBuffer.deleteCharAt(currentWordBuffer.length - 1)
        }
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
    }

    private fun toggleVoiceRecording() {
        performHaptic()

        // If Google Live Speech is currently active, stop it cleanly
        if (isLiveListening) {
            stopGoogleLiveSpeech(commitPartial = true)
            statusText?.text = "✅ پایان تایپ زنده"
            updateVoiceButtonsUi()
            return
        }

        if (isProcessingVoice && !recorder.isRecording) return

        if (recorder.isRecording) {
            stopAndTranscribe()
            return
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            statusText?.text = "مجوز میکروفون نیاز است"
            openSettings()
            return
        }

        val activeMode = prefs.voiceMode

        // LIVE MODE -> Use Android/Google native SpeechRecognizer for true real-time dictation!
        if (activeMode.isLiveStreaming) {
            if (SpeechRecognizer.isRecognitionAvailable(this)) {
                startGoogleLiveSpeech()
                return
            } else {
                statusText?.text = "موتور گفتار گوگل یافت نشد؛ استفاده از Gemini..."
            }
        }

        if (prefs.apiKey.isBlank()) {
            statusText?.text = "کلید API را در تنظیمات وارد کنید"
            openSettings()
            return
        }

        recordingSeconds = 0
        val started = recorder.start(
            scope = serviceScope,
            liveChunkCallback = null,
            onError = { err ->
                mainHandler.post {
                    statusText?.text = err
                    updateVoiceButtonsUi()
                }
            }
        )
        if (started) {
            statusText?.text = "🎙️ ${activeMode.shortLabel} 00:00"
            mainHandler.postDelayed(timerRunnable, 1000)
            updateVoiceButtonsUi()
        }
    }

    private fun startGoogleLiveSpeech() {
        stopGoogleLiveSpeech(commitPartial = false)
        isLiveListening = true
        statusText?.text = "⚡ در حال گوش دادن (زنده)..."
        updateVoiceButtonsUi()

        val sr = SpeechRecognizer.createSpeechRecognizer(this)
        speechRecognizer = sr
        sr.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                statusText?.text = "⚡ صحبت کنید..."
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                if (!isLiveListening) return
                when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                        // Preserve any partial words so nothing is dropped across silence timeout
                        if (lastLivePartial.isNotBlank()) {
                            currentInputConnection?.commitText("$lastLivePartial ", 1)
                            lastLivePartial = ""
                        } else {
                            currentInputConnection?.finishComposingText()
                        }
                        mainHandler.postDelayed({ if (isLiveListening) launchLiveIntent() }, 60)
                    }
                    else -> {
                        stopGoogleLiveSpeech(commitPartial = lastLivePartial.isNotBlank())
                        statusText?.text = "⚠️ خطای موتور گفتار گوگل ($error)"
                        updateVoiceButtonsUi()
                    }
                }
            }
            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val finalText = matches?.firstOrNull()?.trim().orEmpty().ifEmpty { lastLivePartial }
                lastLivePartial = ""
                if (finalText.isNotEmpty()) {
                    pushUndoSnapshot()
                    currentInputConnection?.commitText("$finalText ", 1)
                } else {
                    currentInputConnection?.finishComposingText()
                }
                if (isLiveListening) {
                    mainHandler.postDelayed({ if (isLiveListening) launchLiveIntent() }, 60)
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                if (!partial.isNullOrEmpty()) {
                    lastLivePartial = partial
                    currentInputConnection?.setComposingText(partial, 1)
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        launchLiveIntent()
    }

    private fun launchLiveIntent() {
        lastLivePartial = ""
        val lang = if (currentLanguagePersian) "fa-IR" else "en-US"
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, lang)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, lang)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 6000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 4500L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 15000L)
        }
        try {
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            stopGoogleLiveSpeech(commitPartial = false)
            statusText?.text = "⚠️ خطا در شروع تایپ زنده"
            updateVoiceButtonsUi()
        }
    }

    private fun stopGoogleLiveSpeech(commitPartial: Boolean) {
        isLiveListening = false
        if (commitPartial) {
            currentInputConnection?.finishComposingText()
        } else {
            currentInputConnection?.setComposingText("", 1)
        }
        try { speechRecognizer?.stopListening() } catch (_: Exception) {}
        try { speechRecognizer?.cancel() } catch (_: Exception) {}
        try { speechRecognizer?.destroy() } catch (_: Exception) {}
        speechRecognizer = null
    }

    private fun cancelVoiceRecording() {
        mainHandler.removeCallbacks(timerRunnable)
        stopGoogleLiveSpeech(commitPartial = false)
        recorder.cancel()
        isProcessingVoice = false
        statusText?.text = "ضبط لغو شد"
        updateVoiceButtonsUi()
    }

    private fun stopAndTranscribe() {
        mainHandler.removeCallbacks(timerRunnable)
        val wavBytes = recorder.stopAndGetWav()
        val activeMode = prefs.voiceMode

        if (wavBytes.size <= 44 || !recorder.hasValidSpeech()) {
            statusText?.text = "صدایی تشخیص داده نشد"
            updateVoiceButtonsUi()
            return
        }

        isProcessingVoice = true
        statusText?.text = "⏳ پردازش (${activeMode.shortLabel})..."
        updateVoiceButtonsUi()

        serviceScope.launch {
            val result = GeminiApiClient.transcribeAudio(
                apiKey = prefs.apiKey,
                modelId = prefs.modelId,
                baseUrl = prefs.baseUrl,
                prompt = prefs.resolvePrompt(activeMode),
                wavBytes = wavBytes
            )
            isProcessingVoice = false
            when (result) {
                is TranscriptionResult.Success -> {
                    pushUndoSnapshot()
                    liveCommitMutex.withLock {
                        currentInputConnection?.commitText(result.text + " ", 1)
                    }
                    statusText?.text = "✅ انجام شد"
                    if (prefs.autoSwitchBackAfterVoice) {
                        switchToPreviousKeyboard()
                    }
                }
                is TranscriptionResult.Error -> {
                    statusText?.text = "⚠️ ${result.message}"
                    Toast.makeText(this@GeminiKeyboardService, result.message, Toast.LENGTH_LONG).show()
                }
            }
            updateVoiceButtonsUi()
        }
    }

    private fun updateVoiceButtonsUi() {
        when {
            recorder.isRecording || isLiveListening -> {
                micToolbarBtn?.text = "⏹️"
                micToolbarBtn?.setBackgroundColor(ContextCompat.getColor(this, R.color.kb_recording))
                bigMicBtn?.text = "⏹️ توقف و ارسال (${prefs.voiceMode.shortLabel})"
                bigMicBtn?.setBackgroundColor(ContextCompat.getColor(this, R.color.kb_recording))
                cancelVoiceBtn?.visibility = View.VISIBLE
            }
            isProcessingVoice -> {
                micToolbarBtn?.text = "⏳"
                micToolbarBtn?.setBackgroundColor(ContextCompat.getColor(this, R.color.kb_processing))
                bigMicBtn?.text = "⏳ در حال پردازش با Gemini..."
                bigMicBtn?.setBackgroundColor(ContextCompat.getColor(this, R.color.kb_processing))
                cancelVoiceBtn?.visibility = View.GONE
            }
            else -> {
                micToolbarBtn?.text = "🎙️"
                micToolbarBtn?.setBackgroundResource(R.drawable.key_accent_bg)
                bigMicBtn?.text = "🎙️ شروع تایپ صوتی (${prefs.voiceMode.shortLabel})"
                bigMicBtn?.setBackgroundResource(R.drawable.key_accent_bg)
                cancelVoiceBtn?.visibility = View.GONE
            }
        }
    }

    private fun switchKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showInputMethodPicker()
    }

    private fun switchToPreviousKeyboard() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (!switchToPreviousInputMethod()) switchKeyboard()
        } else {
            switchKeyboard()
        }
    }

    private fun openSettings() {
        startActivity(Intent(this, SettingsActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    private fun openOcrActivity() {
        startActivity(Intent(this, OcrActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
    }

    private fun performHaptic() {
        if (!prefs.hapticFeedback) return
        val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(16, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(16)
        }
    }


    private fun showLongPressAlternates(alts: List<String>) {
        val bar = longPressBar ?: return
        bar.removeAllViews()
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        for (ch in alts) {
            val tv = TextView(this).apply {
                text = ch
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
                gravity = Gravity.CENTER
                setPadding(dp(14), dp(6), dp(14), dp(6))
                setBackgroundResource(R.drawable.key_bg)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = dp(5) }
                setOnClickListener {
                    performHaptic()
                    currentInputConnection?.commitText(ch, 1)
                    bar.visibility = View.GONE
                }
            }
            row.addView(tv)
        }
        row.addView(createToolbarButton("✖️") { bar.visibility = View.GONE })
        bar.addView(row)
        bar.visibility = View.VISIBLE
    }

    private fun showSpellSuggestions(misspelled: String, corrections: List<String>) {
        val bar = suggestionBar ?: return
        bar.removeAllViews()
        bar.visibility = View.VISIBLE
        for (word in corrections) {
            val chip = TextView(this).apply {
                text = "✓ $word"
                setTextColor(Color.parseColor("#8CE0A8"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
                gravity = Gravity.CENTER
                setPadding(dp(10), dp(6), dp(10), dp(6))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    performHaptic()
                    pushUndoSnapshot()
                    val ic = currentInputConnection ?: return@setOnClickListener
                    ic.deleteSurroundingText(misspelled.length, 0)
                    ic.commitText(word, 1)
                    bar.visibility = View.GONE
                }
            }
            bar.addView(chip)
        }
    }

    private fun buildClipboardPanel(): LinearLayout {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setBackgroundColor(ContextCompat.getColor(this@GeminiKeyboardService, R.color.kb_bg))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(235)
            )
        }
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@GeminiKeyboardService, R.color.kb_toolbar_bg))
            setPadding(dp(8), dp(4), dp(8), dp(4))
        }
        topRow.addView(TextView(this).apply {
            text = "📋 کلیپ‌بورد اختصاصی"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        })
        topRow.addView(createSmallPill("⚙️ مدیریت") {
            startActivity(Intent(this, ClipboardActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        })
        topRow.addView(createToolbarButton("✖️") {
            isClipboardOpen = false
            refreshUiMode()
        })
        panel.addView(topRow)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        val list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        clipboardListContainer = list
        scroll.addView(list)
        panel.addView(scroll)
        return panel
    }

    private fun populateClipboardPanel() {
        val list = clipboardListContainer ?: return
        list.removeAllViews()
        val items = clipboardStore.getAll()
        if (items.isEmpty()) {
            list.addView(TextView(this).apply {
                text = "کلیپ‌بورد خالی است. هر متنی را کپی کنید اینجا ذخیره می‌شود."
                setTextColor(Color.parseColor("#8A93A2"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(28), dp(12), dp(28))
            })
            return
        }
        for (item in items) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setBackgroundResource(if (item.pinned) R.drawable.mode_pill_bg else R.drawable.key_special_bg)
                setPadding(dp(10), dp(8), dp(8), dp(8))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(5) }
            }
            row.addView(TextView(this).apply {
                text = (if (item.pinned) "📌 " else "") + item.text
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                maxLines = 2
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    performHaptic()
                    pushUndoSnapshot()
                    currentInputConnection?.commitText(item.text, 1)
                    isClipboardOpen = false
                    refreshUiMode()
                }
            })
            row.addView(createToolbarButton(if (item.pinned) "📍" else "📌") {
                clipboardStore.togglePin(item.id)
                populateClipboardPanel()
            })
            row.addView(createToolbarButton("🗑️") {
                clipboardStore.delete(item.id)
                populateClipboardPanel()
            })
            list.addView(row)
        }
    }

    private fun canReapplyOnLastRewrite(): Boolean {
        val orig = lastRewriteOriginalText ?: return false
        val res = lastRewriteResultText ?: return false
        if (orig.isBlank() || res.isBlank()) return false
        val before = currentInputConnection?.getTextBeforeCursor(res.length + 2, 0)?.toString() ?: return false
        return before.trimEnd().endsWith(res.trimEnd())
    }

    private fun applyModeToSelectedText(mode: AiVoiceMode, selectedText: String) {
        if (isProcessingVoice) return
        val sourceText = if (lastRewriteResultText != null && selectedText.trim() == lastRewriteResultText?.trim()) {
            lastRewriteOriginalText ?: selectedText
        } else {
            lastRewriteOriginalText = selectedText
            selectedText
        }
        isProcessingVoice = true
        statusText?.text = "⏳ اعمال ${mode.shortLabel} روی متن..."
        updateVoiceButtonsUi()

        serviceScope.launch {
            val res = GeminiApiClient.transformText(
                apiKey = prefs.apiKey,
                modelId = prefs.modelId,
                baseUrl = prefs.baseUrl,
                prompt = prefs.resolveTextTransformPrompt(mode),
                inputText = sourceText
            )
            isProcessingVoice = false
            when (res) {
                is TranscriptionResult.Success -> {
                    pushUndoSnapshot()
                    currentInputConnection?.commitText(res.text, 1)
                    lastRewriteResultText = res.text
                    statusText?.text = "✅ ${mode.shortLabel} اعمال شد (تغییر مود = روی متن اصلی)"
                }
                is TranscriptionResult.Error -> {
                    statusText?.text = "⚠️ ${res.message}"
                    Toast.makeText(this@GeminiKeyboardService, res.message, Toast.LENGTH_LONG).show()
                }
            }
            updateVoiceButtonsUi()
        }
    }

    private fun reapplyModeOnOriginalText(mode: AiVoiceMode) {
        val orig = lastRewriteOriginalText ?: return
        val prevResult = lastRewriteResultText ?: return
        if (isProcessingVoice) return

        isProcessingVoice = true
        statusText?.text = "⏳ اعمال ${mode.shortLabel} روی متن اصلی..."
        updateVoiceButtonsUi()

        serviceScope.launch {
            val res = GeminiApiClient.transformText(
                apiKey = prefs.apiKey,
                modelId = prefs.modelId,
                baseUrl = prefs.baseUrl,
                prompt = prefs.resolveTextTransformPrompt(mode),
                inputText = orig
            )
            isProcessingVoice = false
            when (res) {
                is TranscriptionResult.Success -> {
                    pushUndoSnapshot()
                    val ic = currentInputConnection
                    val before = ic?.getTextBeforeCursor(prevResult.length + 2, 0)?.toString() ?: ""
                    val trimLen = if (before.endsWith("$prevResult ")) prevResult.length + 1 else prevResult.length
                    ic?.deleteSurroundingText(trimLen, 0)
                    ic?.commitText(res.text, 1)
                    lastRewriteResultText = res.text
                    statusText?.text = "✅ ${mode.shortLabel} روی متن اصلی اعمال شد"
                }
                is TranscriptionResult.Error -> {
                    statusText?.text = "⚠️ ${res.message}"
                }
            }
            updateVoiceButtonsUi()
        }
    }

    private fun getFullEditorText(): String? {
        val extracted = currentInputConnection?.getExtractedText(ExtractedTextRequest(), 0)
        return extracted?.text?.toString()
    }

    private fun pushUndoSnapshot() {
        val current = getFullEditorText() ?: return
        if (undoStack.lastOrNull() == current) return
        undoStack.addLast(current)
        if (undoStack.size > 25) undoStack.removeFirst()
        redoStack.clear()
    }

    private fun replaceAllEditorText(newText: String) {
        val ic = currentInputConnection ?: return
        val current = getFullEditorText()
        if (current != null) {
            ic.beginBatchEdit()
            ic.setSelection(0, current.length)
            ic.commitText(newText, 1)
            ic.endBatchEdit()
        }
    }

    private fun performUndo() {
        val ic = currentInputConnection ?: return
        if (undoStack.isNotEmpty()) {
            val current = getFullEditorText()
            if (current != null) redoStack.addLast(current)
            val prev = undoStack.removeLast()
            replaceAllEditorText(prev)
            statusText?.text = "↶ بازگشت انجام شد"
        } else {
            ic.performContextMenuAction(android.R.id.undo)
        }
    }

    private fun performRedo() {
        val ic = currentInputConnection ?: return
        if (redoStack.isNotEmpty()) {
            val current = getFullEditorText()
            if (current != null) undoStack.addLast(current)
            val next = redoStack.removeLast()
            replaceAllEditorText(next)
            statusText?.text = "↷ تکرار انجام شد"
        } else {
            ic.performContextMenuAction(android.R.id.redo)
        }
    }

    private fun refreshConnectivityStatus() {
        val mode = prefs.voiceMode
        serviceScope.launch {
            val statusMsg = if (mode.isLiveStreaming) {
                val ok = GeminiApiClient.checkGoogleServerReachable()
                if (ok) "🟢 گفتار گوگل آماده" else "🔴 بدون اتصال به اینترنت"
            } else {
                val ok = GeminiApiClient.checkApiReachable(prefs.apiKey, prefs.baseUrl)
                if (ok) "🟢 API متصل" else "🔴 API قطع • از «⚡ زنده» استفاده کنید"
            }
            lastConnectionStatusText = statusMsg
            if (!recorder.isRecording && !isLiveListening && !isProcessingVoice) {
                val hasSelection = !currentInputConnection?.getSelectedText(0).isNullOrEmpty()
                if (!hasSelection) {
                    statusText?.text = statusMsg
                }
            }
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
}
