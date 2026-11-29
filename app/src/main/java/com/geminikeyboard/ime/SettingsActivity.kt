package com.geminikeyboard.ime

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class SettingsActivity : AppCompatActivity() {

    private lateinit var prefs: PrefsManager
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var micStatusLabel: TextView
    private lateinit var apiKeyInput: EditText
    private lateinit var modelInput: EditText
    private lateinit var baseUrlInput: EditText
    private lateinit var customPromptInput: EditText
    private lateinit var testResultLabel: TextView

    private val micPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        updateMicStatus()
        Toast.makeText(
            this,
            if (granted) "مجوز میکروفون تایید شد." else "مجوز میکروفون رد شد.",
            Toast.LENGTH_SHORT
        ).show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsManager(this)
        setContentView(buildUi())
        updateMicStatus()
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }

    private fun buildUi(): View {
        val scroll = ScrollView(this)
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setPadding(dp(20), dp(24), dp(20), dp(36))
        }

        container.addView(titleText("تنظیمات کیبورد صوتی Gemini"))
        container.addView(subtitleText("تبدیل گفتار به متن فارسی و انگلیسی با API گوگل استودیو"))

        // Step 1: Microphone Permission
        container.addView(sectionHeader("۱. مجوز میکروفون و فعال‌سازی کیبورد"))
        micStatusLabel = subtitleText("")
        container.addView(micStatusLabel)

        container.addView(actionButton("اعطای مجوز میکروفون") {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        })
        container.addView(actionButton("فعال‌سازی کیبورد در تنظیمات اندروید") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        container.addView(actionButton("انتخاب Gemini Keyboard به عنوان کیبورد فعال") {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        })

        // Step 2: Google AI Studio API Key
        container.addView(sectionHeader("۲. کلید API گوگل استودیو"))
        apiKeyInput = EditText(this).apply {
            hint = "AIza..."
            setText(prefs.apiKey)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        container.addView(apiKeyInput)

        container.addView(actionButton("دریافت کلید API از Google AI Studio") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
        })

        // Step 3: Model Selection
        container.addView(sectionHeader("۳. انتخاب مدل Gemini"))
        val modelSpinner = Spinner(this)
        val presets = PrefsManager.RECOMMENDED_MODELS + "مدل دلخواه..."
        modelSpinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, presets)
        val currentIdx = PrefsManager.RECOMMENDED_MODELS.indexOf(prefs.modelId)
        modelSpinner.setSelection(if (currentIdx >= 0) currentIdx else presets.lastIndex)
        container.addView(modelSpinner)

        modelInput = EditText(this).apply {
            hint = "نام مدل (مثلاً gemini-3.5-flash-lite)"
            setText(prefs.modelId)
        }
        container.addView(modelInput)

        modelSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (pos < PrefsManager.RECOMMENDED_MODELS.size) {
                    modelInput.setText(PrefsManager.RECOMMENDED_MODELS[pos])
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // Step 4: Transcription Mode
        container.addView(sectionHeader("۴. حالت تبدیل گفتار به متن"))
        val modeLabels = listOf(
            "هوشمند (اصلاح نگارش و نیم‌فاصله)",
            "دقیق (کلمه‌به‌کلمه)",
            "ترجمه همزمان به انگلیسی",
            "پرامپت دلخواه"
        )
        val modeKeys = listOf(
            PrefsManager.MODE_SMART,
            PrefsManager.MODE_VERBATIM,
            PrefsManager.MODE_TRANSLATE_EN,
            PrefsManager.MODE_CUSTOM
        )
        val modeSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@SettingsActivity, android.R.layout.simple_spinner_dropdown_item, modeLabels)
            setSelection(modeKeys.indexOf(prefs.promptMode).coerceAtLeast(0))
        }
        container.addView(modeSpinner)

        customPromptInput = EditText(this).apply {
            hint = "پرامپت دلخواه برای Gemini..."
            setText(prefs.customPrompt)
            visibility = if (prefs.promptMode == PrefsManager.MODE_CUSTOM) View.VISIBLE else View.GONE
        }
        container.addView(customPromptInput)

        modeSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                val selectedKey = modeKeys[pos]
                prefs.promptMode = selectedKey
                customPromptInput.visibility =
                    if (selectedKey == PrefsManager.MODE_CUSTOM) View.VISIBLE else View.GONE
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        // Step 5: Voice-only & Behavior Switches
        container.addView(sectionHeader("۵. نحوه کارکرد کیبورد"))
        val voiceOnlySwitch = Switch(this).apply {
            text = "حالت فقط صوتی (استفاده کنار کیبورد دیفالت گوشی)"
            isChecked = prefs.voiceOnlyMode
            setOnCheckedChangeListener { _, checked -> prefs.voiceOnlyMode = checked }
        }
        container.addView(voiceOnlySwitch)

        val autoBackSwitch = Switch(this).apply {
            text = "بازگشت خودکار به کیبورد قبلی بعد از تایپ صوتی"
            isChecked = prefs.autoSwitchBackAfterVoice
            setOnCheckedChangeListener { _, checked -> prefs.autoSwitchBackAfterVoice = checked }
        }
        container.addView(autoBackSwitch)

        val hapticSwitch = Switch(this).apply {
            text = "لرزش ملایم هنگام لمس کلیدها"
            isChecked = prefs.hapticFeedback
            setOnCheckedChangeListener { _, checked -> prefs.hapticFeedback = checked }
        }
        container.addView(hapticSwitch)

        // Step 6: Optional Base URL / Proxy
        container.addView(sectionHeader("۶. آدرس پایه API (اختیاری برای پروکسی)"))
        baseUrlInput = EditText(this).apply {
            hint = PrefsManager.DEFAULT_BASE_URL
            setText(prefs.baseUrl)
        }
        container.addView(baseUrlInput)

        // Save & Test buttons
        container.addView(actionButton("ذخیره تنظیمات") {
            saveInputs()
            Toast.makeText(this, "تنظیمات ذخیره شد.", Toast.LENGTH_SHORT).show()
        })

        testResultLabel = subtitleText("")
        container.addView(actionButton("تست اتصال به Gemini API") {
            saveInputs()
            testResultLabel.text = "در حال تست اتصال..."
            uiScope.launch {
                val res = GeminiApiClient.testConnection(prefs.apiKey, prefs.modelId, prefs.baseUrl)
                testResultLabel.text = when (res) {
                    is TranscriptionResult.Success -> "✅ اتصال برقرار است! پاسخ مدل: ${res.text}"
                    is TranscriptionResult.Error -> "❌ ${res.message}"
                }
            }
        })
        container.addView(testResultLabel)

        scroll.addView(container)
        return scroll
    }

    private fun saveInputs() {
        prefs.apiKey = apiKeyInput.text.toString()
        prefs.modelId = modelInput.text.toString()
        prefs.baseUrl = baseUrlInput.text.toString()
        prefs.customPrompt = customPromptInput.text.toString()
    }

    private fun updateMicStatus() {
        val granted = ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        micStatusLabel.text = if (granted) {
            "وضعیت مجوز میکروفون: ✅ فعال"
        } else {
            "وضعیت مجوز میکروفون: ❌ غیرفعال (برای تایپ صوتی الزامی است)"
        }
    }

    private fun titleText(text: String) = TextView(this).apply {
        this.text = text
        textSize = 22f
        setPadding(0, 0, 0, dp(4))
    }

    private fun subtitleText(text: String) = TextView(this).apply {
        this.text = text
        textSize = 13f
        setPadding(0, dp(2), 0, dp(10))
    }

    private fun sectionHeader(text: String) = TextView(this).apply {
        this.text = text
        textSize = 16f
        setPadding(0, dp(16), 0, dp(6))
    }

    private fun actionButton(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        setOnClickListener { onClick() }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
