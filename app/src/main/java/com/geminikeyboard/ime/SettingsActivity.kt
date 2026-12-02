package com.geminikeyboard.ime

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: PrefsManager
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var micStatusLabel: TextView
    private lateinit var apiKeyInput: TextInputEditText
    private lateinit var modelInput: TextInputEditText
    private lateinit var baseUrlInput: TextInputEditText
    private lateinit var customPromptInput: TextInputEditText
    private lateinit var testResultLabel: TextView

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        updateMicStatus()
        Toast.makeText(this, if (granted) "مجوز میکروفون تایید شد." else "مجوز میکروفون رد شد.", Toast.LENGTH_SHORT).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsManager(this)
        window.statusBarColor = Color.rgb(12, 16, 27)
        window.navigationBarColor = Color.rgb(12, 16, 27)
        window.decorView.systemUiVisibility = 0
        setContentView(buildUi())
        updateMicStatus()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }

    private fun buildUi(): View {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(CANVAS)
            isFillViewport = true
            clipToPadding = false
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(18), dp(18), dp(18), dp(32))
        }

        // Hero
        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(22), dp(24), dp(22), dp(22))
            background = roundedGradient(intArrayOf(Color.rgb(32, 54, 105), Color.rgb(75, 58, 150)), 26)
        }
        val brandRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher_foreground)
            scaleType = ImageView.ScaleType.CENTER_CROP
            setPadding(dp(4), dp(4), dp(4), dp(4))
            background = rounded(Color.argb(55, 255, 255, 255), 16, Color.argb(95, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams(dp(50), dp(50)).apply { marginStart = dp(12) }
        }
        brandRow.addView(logo)
        val brandText = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brandText.addView(text("GEMINI KEYBOARD", 11, Color.rgb(208, 218, 255), true))
        brandText.addView(text("تنظیمات هوشمند", 22, Color.WHITE, true))
        brandRow.addView(brandText)
        hero.addView(brandRow)
        hero.addView(text("تجربه تایپ فارسی و انگلیسی، با قدرت Gemini", 13, Color.rgb(228, 232, 255), false).apply {
            setPadding(0, dp(18), 0, dp(12))
        })
        hero.addView(text("نسخه ۲.۲  •  صوت، تصویر، کلیپ‌بورد و هوش مصنوعی", 11, Color.rgb(208, 218, 255), false))
        content.addView(hero, matchWrap().apply { bottomMargin = dp(22) })

        // Activation
        section(content, "شروع به کار", "01", "مجوزها و فعال‌سازی کیبورد")
        val permissionCard = card()
        val permissionBody = column()
        val permissionHeader = row()
        permissionHeader.addView(text("دسترسی میکروفون", 15, INK, true), LinearLayout.LayoutParams(0, dp(28), 1f))
        permissionHeader.addView(statusPill())
        permissionBody.addView(permissionHeader)
        micStatusLabel = text("", 12, MUTED, false).apply { setPadding(0, dp(6), 0, dp(12)) }
        permissionBody.addView(micStatusLabel)
        permissionBody.addView(primaryButton("فعال‌سازی میکروفون", "🎙") {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        })
        permissionBody.addView(secondaryButton("باز کردن تنظیمات کیبورد اندروید", "⌨") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        permissionBody.addView(secondaryButton("انتخاب Gemini Keyboard", "✓") {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        })
        permissionBody.addView(secondaryButton("ابزار استخراج متن از تصویر", "📷") {
            startActivity(Intent(this, OcrActivity::class.java))
        })
        permissionBody.addView(secondaryButton("مدیریت کلیپ‌بورد اختصاصی و پین‌ها", "📋") {
            startActivity(Intent(this, ClipboardActivity::class.java))
        })
        permissionCard.addView(permissionBody)
        content.addView(permissionCard)

        // API
        section(content, "اتصال هوش مصنوعی", "02", "پیکربندی Gemini API")
        val apiCard = card()
        val apiBody = column()
        apiBody.addView(fieldLabel("کلید API گوگل"))
        val (apiKeyLayout, apiKeyField) = inputField("کلید API را وارد کنید", prefs.apiKey, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        apiKeyInput = apiKeyField
        apiBody.addView(apiKeyLayout)
        apiBody.addView(text("کلید شما فقط برای اتصال این برنامه به سرویس Gemini استفاده می‌شود.", 11, MUTED, false).apply {
            setPadding(0, dp(4), 0, dp(12))
        })
        apiBody.addView(secondaryButton("دریافت کلید از Google AI Studio", "↗") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
        })
        apiCard.addView(apiBody)
        content.addView(apiCard)

        // Model
        val modelCard = card()
        val modelBody = column()
        modelBody.addView(fieldLabel("مدل مورد استفاده"))
        val presets = PrefsManager.RECOMMENDED_MODELS + "مدل دلخواه..."
        val modelSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, presets).also {
                it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            background = rounded(SURFACE_ALT, 12, 0)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            val currentIdx = PrefsManager.RECOMMENDED_MODELS.indexOf(prefs.modelId)
            setSelection(if (currentIdx >= 0) currentIdx else presets.lastIndex)
        }
        modelBody.addView(modelSpinner, matchWrap().apply { bottomMargin = dp(12) })
        val (modelLayout, modelField) = inputField("شناسه مدل، مانند gemini-...", prefs.modelId)
        modelInput = modelField
        modelBody.addView(modelLayout)
        modelSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (pos < PrefsManager.RECOMMENDED_MODELS.size) modelInput.setText(PrefsManager.RECOMMENDED_MODELS[pos])
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        modelCard.addView(modelBody)
        content.addView(modelCard)

        // Voice mode
        section(content, "تجربه تایپ صوتی", "03", "انتخاب رفتار پیش‌فرض دستیار")
        val voiceCard = card()
        val voiceBody = column()
        voiceBody.addView(fieldLabel("مود پیش‌فرض"))
        val modes = AiVoiceMode.entries
        val modeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item,
                modes.map { "${it.shortLabel}  —  ${it.fullLabel}" })
            background = rounded(SURFACE_ALT, 12, 0)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            setSelection(modes.indexOf(prefs.voiceMode).coerceAtLeast(0))
        }
        voiceBody.addView(modeSpinner, matchWrap().apply { bottomMargin = dp(12) })
        val (customPromptLayout, customPromptField) = inputField("دستور دلخواه خود را بنویسید...", prefs.customPrompt)
        customPromptInput = customPromptField
        customPromptInput.minLines = 3
        customPromptInput.maxLines = 5
        customPromptInput.gravity = Gravity.TOP or Gravity.START
        customPromptLayout.visibility = if (prefs.voiceMode == AiVoiceMode.CUSTOM) View.VISIBLE else View.GONE
        voiceBody.addView(customPromptLayout)
        modeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val chosen = modes[pos]
                prefs.voiceMode = chosen
                customPromptLayout.visibility = if (chosen == AiVoiceMode.CUSTOM) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
        voiceCard.addView(voiceBody)
        content.addView(voiceCard)

        // Behavior
        section(content, "شخصی‌سازی", "04", "رفتار و قابلیت‌های کیبورد")
        val behaviorCard = card()
        val behaviorBody = column()
        behaviorBody.addView(switchRow("اینتر در چت فقط خط جدید بزند", "از ارسال ناخواسته پیام جلوگیری می‌کند", prefs.enterAlwaysNewlineInChats) { prefs.enterAlwaysNewlineInChats = it })
        behaviorBody.addView(divider())
        behaviorBody.addView(switchRow("تایپ با کشیدن انگشت", "نوشتن کلمات با حرکت روی حروف", prefs.gestureTypingEnabled) { prefs.gestureTypingEnabled = it })
        behaviorBody.addView(divider())
        behaviorBody.addView(switchRow("حالت فقط صوتی", "استفاده در کنار کیبورد پیش‌فرض گوشی", prefs.voiceOnlyMode) { prefs.voiceOnlyMode = it })
        behaviorBody.addView(divider())
        behaviorBody.addView(switchRow("بازگشت خودکار به کیبورد قبلی", "پس از پایان تایپ صوتی", prefs.autoSwitchBackAfterVoice) { prefs.autoSwitchBackAfterVoice = it })
        behaviorBody.addView(divider())
        behaviorBody.addView(switchRow("پیشنهاد کلمه بعدی و اصلاح املا", "پیشنهاد خودکار هنگام تایپ و اصلاح کلمات غلط", prefs.wordPredictionsEnabled) { prefs.wordPredictionsEnabled = it })
        behaviorBody.addView(divider())
        behaviorBody.addView(switchRow("بازخورد لرزشی کلیدها", "لرزش ملایم هنگام لمس", prefs.hapticFeedback) { prefs.hapticFeedback = it })
        behaviorBody.addView(divider())
        behaviorBody.addView(fieldLabel("تعداد کپی‌های نگهداری‌شده در کلیپ‌بورد").apply { setPadding(0, dp(10), 0, dp(6)) })
        val clipCounts = listOf(5, 10, 15, 20, 30, 50)
        val clipSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, clipCounts.map { "$it مورد اخیر (غیر از پین‌شده‌ها)" })
            background = rounded(SURFACE_ALT, 12, 0)
            setPadding(dp(12), dp(4), dp(12), dp(4))
            val idx = clipCounts.indexOf(prefs.clipboardMaxItems)
            setSelection(if (idx >= 0) idx else 1)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                    prefs.clipboardMaxItems = clipCounts[pos]
                    ClipboardStore(this@SettingsActivity).trimToLimit()
                }
                override fun onNothingSelected(parent: AdapterView<*>?) {}
            }
        }
        behaviorBody.addView(clipSpinner, matchWrap().apply { bottomMargin = dp(4) })
        behaviorCard.addView(behaviorBody)
        content.addView(behaviorCard)

        // Proxy
        section(content, "اتصال پیشرفته", "05", "آدرس پایه API")
        val proxyCard = card()
        val proxyBody = column()
        proxyBody.addView(text("در صورت استفاده از پراکسی یا درگاه واسط، آدرس پایه را اینجا وارد کنید.", 12, MUTED, false))
        val (baseUrlLayout, baseUrlField) = inputField("آدرس پایه API", prefs.baseUrl)
        baseUrlInput = baseUrlField
        proxyBody.addView(baseUrlLayout)
        proxyCard.addView(proxyBody)
        content.addView(proxyCard)

        // Save / test
        val actions = card().apply { setCardBackgroundColor(Color.rgb(24, 31, 49)) }
        val actionBody = column()
        actionBody.addView(text("همه‌چیز آماده است؟", 18, Color.WHITE, true))
        actionBody.addView(text("تغییرات را ذخیره کنید یا اتصال به Gemini را بررسی کنید.", 12, Color.rgb(190, 201, 224), false).apply {
            setPadding(0, dp(5), 0, dp(14))
        })
        actionBody.addView(primaryButton("ذخیره تنظیمات", "✓") {
            saveInputs()
            Toast.makeText(this, "تنظیمات ذخیره شد.", Toast.LENGTH_SHORT).show()
        })
        actionBody.addView(secondaryButton("تست اتصال به Gemini", "⌁") {
            saveInputs()
            testResultLabel.text = "در حال بررسی اتصال..."
            testResultLabel.visibility = View.VISIBLE
            uiScope.launch {
                val res = GeminiApiClient.testConnection(prefs.apiKey, prefs.modelId, prefs.baseUrl)
                testResultLabel.text = when (res) {
                    is TranscriptionResult.Success -> "اتصال برقرار است\n${res.text}"
                    is TranscriptionResult.Error -> "خطا در اتصال\n${res.message}"
                }
                testResultLabel.setTextColor(if (res is TranscriptionResult.Success) Color.rgb(124, 230, 177) else Color.rgb(255, 157, 157))
            }
        })
        testResultLabel = text("", 12, Color.WHITE, false).apply {
            visibility = View.GONE
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(Color.rgb(34, 43, 62), 12, 0)
        }
        actionBody.addView(testResultLabel, matchWrap().apply { topMargin = dp(10) })
        actions.addView(actionBody)
        content.addView(actions, matchWrap().apply { topMargin = dp(18) })

        content.addView(text("ساخته‌شده برای تایپ روان‌تر ✦", 11, MUTED, false).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(22), 0, 0)
        })
        scroll.addView(content)
        return scroll
    }

    private fun section(parent: LinearLayout, eyebrow: String, number: String, title: String) {
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(2), dp(20), dp(2), dp(10))
        }
        val top = row()
        top.addView(text(number, 11, ACCENT, true).apply {
            gravity = Gravity.CENTER
            background = rounded(ACCENT_SOFT, 9, 0)
        }, LinearLayout.LayoutParams(dp(34), dp(26)).apply { marginStart = dp(8) })
        top.addView(text(eyebrow.uppercase(), 10, MUTED, true).apply { gravity = Gravity.CENTER_VERTICAL })
        wrap.addView(top)
        wrap.addView(text(title, 18, INK, true).apply { setPadding(0, dp(5), 0, 0) })
        parent.addView(wrap)
    }

    private fun card(): MaterialCardView = MaterialCardView(this).apply {
        radius = dp(20).toFloat()
        cardElevation = dp(1).toFloat()
        setCardBackgroundColor(SURFACE)
        strokeWidth = dp(1)
        setStrokeColor(BORDER)
        useCompatPadding = false
        layoutParams = matchWrap().apply { bottomMargin = dp(10) }
    }

    private fun column() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
        setPadding(dp(16), dp(16), dp(16), dp(16))
    }

    private fun row() = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        layoutDirection = View.LAYOUT_DIRECTION_RTL
    }

    private fun fieldLabel(value: String) = text(value, 13, INK, true).apply {
        setPadding(0, 0, 0, dp(7))
    }

    private fun inputField(hintText: String, value: String, type: Int = InputType.TYPE_CLASS_TEXT): Pair<TextInputLayout, TextInputEditText> {
        val layout = TextInputLayout(this).apply {
            boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
            val r = dp(13).toFloat()
            setBoxCornerRadii(r, r, r, r)
            boxStrokeColor = ACCENT
            setBoxBackgroundColor(SURFACE)
            hint = hintText
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            layoutParams = matchWrap().apply { bottomMargin = dp(8) }
        }
        val edit = TextInputEditText(this).apply {
            setText(value)
            inputType = type
            textSize = 14f
            setTextColor(INK)
            setHintTextColor(MUTED)
            setPadding(dp(12), dp(14), dp(12), dp(14))
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            textDirection = View.TEXT_DIRECTION_FIRST_STRONG
        }
        layout.addView(edit)
        return Pair(layout, edit)
    }

    private fun switchRow(title: String, description: String, checked: Boolean, onChange: (Boolean) -> Unit): View {
        val wrap = row().apply { setPadding(0, dp(9), 0, dp(9)) }
        val labels = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        labels.addView(text(title, 13, INK, true))
        labels.addView(text(description, 10, MUTED, false).apply { setPadding(0, dp(3), 0, 0) })
        wrap.addView(labels, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        wrap.addView(MaterialSwitch(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, value -> onChange(value) }
        })
        return wrap
    }

    private fun statusPill() = TextView(this).apply {
        text = "وضعیت"
        textSize = 10f
        setTextColor(ACCENT)
        gravity = Gravity.CENTER
        setPadding(dp(10), dp(5), dp(10), dp(5))
        background = rounded(ACCENT_SOFT, 30, 0)
    }

    private fun primaryButton(label: String, symbol: String, onClick: () -> Unit) =
        MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "$symbol   $label"
            textSize = 13f
            isAllCaps = false
            cornerRadius = dp(13)
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(ACCENT)
            strokeWidth = 0
            minHeight = dp(50)
            setOnClickListener { onClick() }
            layoutParams = matchWrap().apply { bottomMargin = dp(8) }
        }

    private fun secondaryButton(label: String, symbol: String, onClick: () -> Unit) =
        MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = "$symbol   $label"
            textSize = 12f
            isAllCaps = false
            cornerRadius = dp(13)
            setTextColor(INK)
            backgroundTintList = android.content.res.ColorStateList.valueOf(SURFACE_ALT)
            strokeWidth = 0
            minHeight = dp(46)
            setOnClickListener { onClick() }
            layoutParams = matchWrap().apply { bottomMargin = dp(7) }
        }

    private fun divider() = View(this).apply {
        setBackgroundColor(BORDER)
        layoutParams = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(1))
    }

    private fun text(value: String, size: Int, color: Int, bold: Boolean) = TextView(this).apply {
        text = value
        textSize = size.toFloat()
        setTextColor(color)
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        gravity = Gravity.CENTER_VERTICAL
        includeFontPadding = true
    }

    private fun rounded(color: Int, radius: Int, stroke: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        if (stroke > 0) setStroke(dp(1), stroke)
    }

    private fun roundedGradient(colors: IntArray, radius: Int) = GradientDrawable(
        GradientDrawable.Orientation.TL_BR, colors
    ).apply { cornerRadius = dp(radius).toFloat() }

    private fun matchWrap() = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    )

    private fun saveInputs() {
        prefs.apiKey = apiKeyInput.text?.toString().orEmpty()
        prefs.modelId = modelInput.text?.toString().orEmpty()
        prefs.baseUrl = baseUrlInput.text?.toString().orEmpty()
        prefs.customPrompt = customPromptInput.text?.toString().orEmpty()
    }

    private fun updateMicStatus() {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        micStatusLabel.text = if (granted) "دسترسی میکروفون فعال است؛ تایپ صوتی آماده استفاده است." else "برای استفاده از تایپ صوتی، دسترسی میکروفون را فعال کنید."
        micStatusLabel.setTextColor(if (granted) Color.rgb(31, 145, 105) else Color.rgb(194, 111, 44))
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private val CANVAS = Color.rgb(244, 246, 251)
        private val SURFACE = Color.WHITE
        private val SURFACE_ALT = Color.rgb(242, 245, 251)
        private val INK = Color.rgb(25, 32, 49)
        private val MUTED = Color.rgb(112, 122, 143)
        private val ACCENT = Color.rgb(81, 100, 230)
        private val ACCENT_SOFT = Color.rgb(235, 238, 255)
        private val BORDER = Color.rgb(229, 233, 242)
    }
}
