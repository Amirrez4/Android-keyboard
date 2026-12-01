package com.geminikeyboard.ime

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File

class OcrActivity : AppCompatActivity() {

    private lateinit var prefs: PrefsManager
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    private lateinit var cropView: CropOverlayView
    private lateinit var statusLabel: TextView
    private lateinit var resultEdit: EditText
    private lateinit var extractBtn: Button
    private lateinit var insertBtn: Button

    private var cameraOutputUri: Uri? = null

    private val cameraPermLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) launchCameraInternal()
        else Toast.makeText(this, "مجوز دوربین رد شد.", Toast.LENGTH_SHORT).show()
    }

    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = cameraOutputUri
        if (success && uri != null) {
            loadBitmapFromUri(uri)
        }
    }

    private val pickGalleryLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            loadBitmapFromUri(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = PrefsManager(this)
        setContentView(buildUi())
    }

    override fun onDestroy() {
        super.onDestroy()
        uiScope.cancel()
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Color.rgb(15, 21, 34))
            setPadding(dp(16), dp(18), dp(16), dp(18))
        }

        val header = TextView(this).apply {
            text = "استخراج متن از تصویر"
            setTextColor(Color.WHITE)
            textSize = 21f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setPadding(0, 0, 0, dp(5))
        }
        root.addView(header)
        root.addView(TextView(this).apply {
            text = "با کمک Gemini، متن داخل عکس را دقیق انتخاب و استخراج کنید."
            setTextColor(Color.rgb(164, 178, 205))
            textSize = 12f
            setPadding(0, 0, 0, dp(16))
        })

        // Source buttons row
        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }
        btnRow.addView(Button(this).apply {
            text = "📸 دوربین"
            styleActionButton(true)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { openCamera() }
        })
        btnRow.addView(Button(this).apply {
            text = "🖼️ گالری"
            styleActionButton(false)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { pickGalleryLauncher.launch("image/*") }
        })
        root.addView(btnRow)

        statusLabel = TextView(this).apply {
            text = "عکس بگیرید یا از گالری انتخاب کنید، سپس کادر آبی را روی بخش مورد نظر تنظیم کنید."
            setTextColor(Color.parseColor("#B0B8C4"))
            textSize = 12f
            setPadding(0, dp(12), 0, dp(12))
        }
        root.addView(statusLabel)

        cropView = CropOverlayView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        root.addView(cropView)

        extractBtn = Button(this).apply {
            text = "✦  استخراج متن انتخاب‌شده"
            styleActionButton(true)
            isEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
            setOnClickListener { runOcr() }
        }
        root.addView(extractBtn)

        resultEdit = EditText(this).apply {
            hint = "متن استخراج‌شده اینجا نمایش داده می‌شود..."
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#7A8494"))
            background = roundedBox(Color.rgb(29, 38, 57), 16)
            setPadding(dp(14), dp(12), dp(14), dp(12))
            minLines = 3
            maxLines = 6
            gravity = Gravity.TOP or Gravity.START
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        root.addView(resultEdit)

        insertBtn = Button(this).apply {
            text = "✓  درج متن و بازگشت به کیبورد"
            styleActionButton(true)
            isEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
            setOnClickListener {
                val txt = resultEdit.text.toString().trim()
                if (txt.isNotEmpty()) {
                    prefs.pendingOcrText = txt
                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Gemini OCR", txt))
                    Toast.makeText(this@OcrActivity, "متن آماده درج در کیبورد (و کپی‌شده در کلیپ‌بورد) شد.", Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
        }
        root.addView(insertBtn)

        return root
    }

    private fun openCamera() {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            launchCameraInternal()
        } else {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun launchCameraInternal() {
        val dir = File(cacheDir, "ocr").apply { mkdirs() }
        val photoFile = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(this, "${packageName}.fileprovider", photoFile)
        cameraOutputUri = uri
        takePictureLauncher.launch(uri)
    }

    private fun loadBitmapFromUri(uri: Uri) {
        try {
            val stream = contentResolver.openInputStream(uri) ?: return
            val decoded = BitmapFactory.decodeStream(stream)
            stream.close()
            if (decoded == null) {
                Toast.makeText(this, "خواندن تصویر ناموفق بود.", Toast.LENGTH_SHORT).show()
                return
            }
            val scaled = scaleDown(decoded, 1600)
            cropView.setBitmap(scaled)
            extractBtn.isEnabled = true
            statusLabel.text = "کادر آبی را روی متن دلخواه بکشید و دکمه استخراج را بزنید."
        } catch (e: Exception) {
            Toast.makeText(this, "خطا در بارگذاری تصویر: ${e.localizedMessage}", Toast.LENGTH_LONG).show()
        }
    }

    private fun runOcr() {
        val cropped = cropView.getCroppedBitmap() ?: return
        extractBtn.isEnabled = false
        statusLabel.text = "⏳ در حال استخراج متن با ${prefs.modelId}..."

        val out = ByteArrayOutputStream()
        cropped.compress(Bitmap.CompressFormat.JPEG, 88, out)
        val jpegBytes = out.toByteArray()

        uiScope.launch {
            val res = GeminiApiClient.extractTextFromImage(
                apiKey = prefs.apiKey,
                modelId = prefs.modelId,
                baseUrl = prefs.baseUrl,
                jpegBytes = jpegBytes
            )
            extractBtn.isEnabled = true
            when (res) {
                is TranscriptionResult.Success -> {
                    resultEdit.setText(res.text)
                    insertBtn.isEnabled = true
                    statusLabel.text = "✅ متن استخراج شد. می‌توانید ویرایش کرده و دکمه درج را بزنید."
                }
                is TranscriptionResult.Error -> {
                    statusLabel.text = "⚠️ ${res.message}"
                    Toast.makeText(this@OcrActivity, res.message, Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun Button.styleActionButton(primary: Boolean) {
        setTextColor(Color.WHITE)
        textSize = 13f
        isAllCaps = false
        minHeight = dp(50)
        backgroundTintList = android.content.res.ColorStateList.valueOf(
            if (primary) Color.rgb(91, 108, 239) else Color.rgb(43, 56, 81)
        )
        if (android.os.Build.VERSION.SDK_INT >= 21) stateListAnimator = null
    }

    private fun roundedBox(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), Color.rgb(48, 62, 88))
    }

    private fun scaleDown(bmp: Bitmap, maxDim: Int): Bitmap {
        val w = bmp.width
        val h = bmp.height
        if (w <= maxDim && h <= maxDim) return bmp
        val ratio = maxDim.toFloat() / maxOf(w, h)
        return Bitmap.createScaledBitmap(bmp, (w * ratio).toInt(), (h * ratio).toInt(), true)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
