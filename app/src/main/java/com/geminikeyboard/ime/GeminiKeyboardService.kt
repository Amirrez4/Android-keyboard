package com.geminikeyboard.ime

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class GeminiKeyboardService : InputMethodService() {

    private lateinit var prefs: PrefsManager
    private val recorder = AudioRecorderHelper()
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val mainHandler = Handler(Looper.getMainLooper())

    private var rootLayout: LinearLayout? = null
    private var keysContainer: LinearLayout? = null
    private var voicePanelContainer: LinearLayout? = null
    private var statusText: TextView? = null
    private var micToolbarBtn: TextView? = null
    private var cancelVoiceBtn: TextView? = null
    private var bigMicBtn: TextView? = null

    private var currentLanguagePersian = true
    private var currentMode = KeyboardMode.PERSIAN
    private var isProcessingVoice = false
    private var forceShowFullKeyboard = false
    private var recordingSeconds = 0

    private val timerRunnable = object : Runnable {
        override fun run() {
            if (recorder.isRecording) {
                recordingSeconds++
                val mins = recordingSeconds / 60
                val secs = recordingSeconds % 60
                statusText?.text = String.format("🎙️ در حال ضبط %02d:%02d — برای ارسال دوباره لمس کنید", mins, secs)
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
    }

    override fun onCreateInputView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@GeminiKeyboardService, R.color.kb_bg))
            setPadding(dp(4), dp(4), dp(4), dp(8))
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        rootLayout = root

        root.addView(buildToolbar())

        val keysBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        keysContainer = keysBox
        root.addView(keysBox)

        val voiceBox = buildVoiceOnlyPanel()
        voicePanelContainer = voiceBox
        root.addView(voiceBox)

        refreshUiMode()
        return root
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        forceShowFullKeyboard = false
        refreshUiMode()
    }

    override fun onDestroy() {
        super.onDestroy()
        mainHandler.removeCallbacksAndMessages(null)
        recorder.cancel()
        serviceScope.cancel()
    }

    private fun buildToolbar(): View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(ContextCompat.getColor(this@GeminiKeyboardService, R.color.kb_toolbar_bg))
            setPadding(dp(6), dp(6), dp(6), dp(6))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = dp(4)
            }
        }

        // Settings button
        bar.addView(createToolbarButton("⚙️") { openSettings() })

        // Switch keyboard button (back to Gboard / system picker)
        bar.addView(createToolbarButton("⌨️") { switchKeyboard() })

        // Emoji button
        bar.addView(createToolbarButton("😀") {
            forceShowFullKeyboard = true
            currentMode = if (currentMode == KeyboardMode.EMOJI) {
                if (currentLanguagePersian) KeyboardMode.PERSIAN else KeyboardMode.ENGLISH
            } else {
                KeyboardMode.EMOJI
            }
            refreshUiMode()
        })

        // Status label
        val status = TextView(this).apply {
            text = "Gemini آماده"
            setTextColor(Color.parseColor("#B0B8C4"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            gravity = Gravity.CENTER
            maxLines = 1
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4)
                marginEnd = dp(4)
            }
        }
        statusText = status
        bar.addView(status)

        // Cancel recording button (hidden unless recording)
        val cancelBtn = createToolbarButton("✖️") { cancelVoiceRecording() }.apply {
            visibility = View.GONE
        }
        cancelVoiceBtn = cancelBtn
        bar.addView(cancelBtn)

        // Gemini Mic Button
        val micBtn = TextView(this).apply {
            text = "🎙️ Gemini"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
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

    private fun buildVoiceOnlyPanel(): LinearLayout {
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(22), dp(16), dp(22))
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
                ).apply { topMargin = dp(14) }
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
            setPadding(dp(12), dp(8), dp(12), dp(8))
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
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(8), dp(4))
            setOnClickListener {
                performHaptic()
                onClick()
            }
        }
    }

    private fun refreshUiMode() {
        val voiceOnly = prefs.voiceOnlyMode && !forceShowFullKeyboard
        if (voiceOnly) {
            keysContainer?.visibility = View.GONE
            voicePanelContainer?.visibility = View.VISIBLE
        } else {
            voicePanelContainer?.visibility = View.GONE
            keysContainer?.visibility = View.VISIBLE
            renderKeys()
        }
        updateVoiceButtonsUi()
    }

    private fun renderKeys() {
        val container = keysContainer ?: return
        container.removeAllViews()

        val rows = KeyboardLayouts.rowsFor(currentMode)
        for (row in rows) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    dp(46)
                ).apply {
                    bottomMargin = dp(5)
                }
            }

            for (spec in row) {
                val keyView = TextView(this).apply {
                    text = if (spec.type == KeyType.ZWNJ) "‌" else spec.label
                    if (spec.type == KeyType.ZWNJ) text = "نیم‌ف"
                    setTextColor(ContextCompat.getColor(this@GeminiKeyboardService, R.color.kb_key_text))
                    setTextSize(
                        TypedValue.COMPLEX_UNIT_SP,
                        when (spec.type) {
                            KeyType.ZWNJ -> 10f
                            KeyType.SYMBOLS, KeyType.SPACE -> 13f
                            else -> 18f
                        }
                    )
                    gravity = Gravity.CENTER
                    setBackgroundResource(
                        if (spec.type == KeyType.CHAR || spec.type == KeyType.SPACE) {
                            R.drawable.key_bg
                        } else {
                            R.drawable.key_special_bg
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

                if (spec.type == KeyType.BACKSPACE) {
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
                } else {
                    keyView.setOnClickListener {
                        performHaptic()
                        handleKeyClick(spec)
                    }
                    if (spec.type == KeyType.SPACE || spec.type == KeyType.LANG) {
                        keyView.setOnLongClickListener {
                            switchKeyboard()
                            true
                        }
                    }
                }

                rowLayout.addView(keyView)
            }
            container.addView(rowLayout)
        }
    }

    private fun handleKeyClick(spec: KeySpec) {
        val ic = currentInputConnection ?: return
        when (spec.type) {
            KeyType.CHAR, KeyType.SPACE, KeyType.ZWNJ -> {
                ic.commitText(spec.output, 1)
                if (currentMode == KeyboardMode.ENGLISH_SHIFT) {
                    currentMode = KeyboardMode.ENGLISH
                    renderKeys()
                } else if (currentMode == KeyboardMode.PERSIAN_SHIFT) {
                    currentMode = KeyboardMode.PERSIAN
                    renderKeys()
                }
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
                    KeyboardMode.EMOJI -> KeyboardMode.EMOJI
                }
                renderKeys()
            }
            KeyType.SYMBOLS -> {
                currentMode = when (currentMode) {
                    KeyboardMode.SYMBOLS_1, KeyboardMode.SYMBOLS_2, KeyboardMode.EMOJI -> {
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
                val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION)
                    ?: EditorInfo.IME_ACTION_UNSPECIFIED
                if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
                    ic.performEditorAction(action)
                } else {
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
                    ic.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
                }
            }
        }
    }

    private fun deleteBackward() {
        val ic = currentInputConnection ?: return
        val selected = ic.getSelectedText(0)
        if (!selected.isNullOrEmpty()) {
            ic.commitText("", 1)
        } else {
            ic.deleteSurroundingText(1, 0)
        }
    }

    private fun toggleVoiceRecording() {
        performHaptic()
        if (isProcessingVoice) return

        if (recorder.isRecording) {
            stopAndTranscribe()
            return
        }

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            statusText?.text = "مجوز میکروفون نیاز است — تنظیمات باز شد"
            openSettings()
            return
        }

        if (prefs.apiKey.isBlank()) {
            statusText?.text = "ابتدا کلید API گوگل استودیو را وارد کنید"
            openSettings()
            return
        }

        recordingSeconds = 0
        val started = recorder.start(
            scope = serviceScope,
            onError = { err ->
                mainHandler.post {
                    statusText?.text = err
                    updateVoiceButtonsUi()
                }
            }
        )
        if (started) {
            statusText?.text = "🎙️ در حال ضبط 00:00 — برای ارسال دوباره لمس کنید"
            mainHandler.postDelayed(timerRunnable, 1000)
            updateVoiceButtonsUi()
        }
    }

    private fun cancelVoiceRecording() {
        mainHandler.removeCallbacks(timerRunnable)
        recorder.cancel()
        isProcessingVoice = false
        statusText?.text = "ضبط لغو شد"
        updateVoiceButtonsUi()
    }

    private fun stopAndTranscribe() {
        mainHandler.removeCallbacks(timerRunnable)
        val wavBytes = recorder.stopAndGetWav()
        if (wavBytes.size <= 44) {
            statusText?.text = "صدایی ضبط نشد"
            updateVoiceButtonsUi()
            return
        }

        isProcessingVoice = true
        statusText?.text = "⏳ در حال تبدیل صدا با ${prefs.modelId}..."
        updateVoiceButtonsUi()

        serviceScope.launch {
            val result = GeminiApiClient.transcribeAudio(
                apiKey = prefs.apiKey,
                modelId = prefs.modelId,
                baseUrl = prefs.baseUrl,
                prompt = prefs.resolvePrompt(),
                wavBytes = wavBytes
            )
            isProcessingVoice = false
            when (result) {
                is TranscriptionResult.Success -> {
                    currentInputConnection?.commitText(result.text + " ", 1)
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
            recorder.isRecording -> {
                micToolbarBtn?.text = "⏹️ ارسال"
                micToolbarBtn?.setBackgroundColor(ContextCompat.getColor(this, R.color.kb_recording))
                bigMicBtn?.text = "⏹️ توقف و ارسال به Gemini"
                bigMicBtn?.setBackgroundColor(ContextCompat.getColor(this, R.color.kb_recording))
                cancelVoiceBtn?.visibility = View.VISIBLE
            }
            isProcessingVoice -> {
                micToolbarBtn?.text = "⏳ صبر..."
                micToolbarBtn?.setBackgroundColor(ContextCompat.getColor(this, R.color.kb_processing))
                bigMicBtn?.text = "⏳ در حال پردازش با Gemini..."
                bigMicBtn?.setBackgroundColor(ContextCompat.getColor(this, R.color.kb_processing))
                cancelVoiceBtn?.visibility = View.GONE
            }
            else -> {
                micToolbarBtn?.text = "🎙️ Gemini"
                micToolbarBtn?.setBackgroundResource(R.drawable.key_accent_bg)
                bigMicBtn?.text = "🎙️ لمس برای شروع تایپ صوتی با Gemini"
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
            if (!switchToPreviousInputMethod()) {
                switchKeyboard()
            }
        } else {
            switchKeyboard()
        }
    }

    private fun openSettings() {
        val intent = Intent(this, SettingsActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        startActivity(intent)
    }

    private fun performHaptic() {
        if (!prefs.hapticFeedback) return
        val vibrator = getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(18)
        }
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            resources.displayMetrics
        ).toInt()
}
