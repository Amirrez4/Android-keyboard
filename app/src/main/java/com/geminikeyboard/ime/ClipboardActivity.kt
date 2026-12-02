package com.geminikeyboard.ime

import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class ClipboardActivity : AppCompatActivity() {

    private lateinit var store: ClipboardStore
    private lateinit var prefs: PrefsManager
    private lateinit var listContainer: LinearLayout
    private lateinit var countInfo: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = ClipboardStore(this)
        prefs = PrefsManager(this)
        setContentView(buildUi())
        refreshList()
    }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = View.LAYOUT_DIRECTION_RTL
            setBackgroundColor(Color.parseColor("#121417"))
            setPadding(dp(16), dp(18), dp(16), dp(16))
        }

        root.addView(TextView(this).apply {
            text = "📋 مدیریت کلیپ‌بورد اختصاصی"
            setTextColor(Color.WHITE)
            textSize = 20f
            setPadding(0, 0, 0, dp(4))
        })

        countInfo = TextView(this).apply {
            setTextColor(Color.parseColor("#A4B0C2"))
            textSize = 12.5f
            setPadding(0, 0, 0, dp(10))
        }
        root.addView(countInfo)

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { bottomMargin = dp(10) }
        }
        actions.addView(Button(this).apply {
            text = "➕ افزودن متن جدید (پین)"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(6)
            }
            setOnClickListener { showAddOrEditDialog(null) }
        })
        actions.addView(Button(this).apply {
            text = "🧹 پاک‌سازی غیرپین‌ها"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                store.clearUnpinned()
                refreshList()
                Toast.makeText(this@ClipboardActivity, "موارد غیرپین‌شده پاک شدند.", Toast.LENGTH_SHORT).show()
            }
        })
        root.addView(actions)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        }
        listContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        scroll.addView(listContainer)
        root.addView(scroll)

        return root
    }

    private fun refreshList() {
        val items = store.getAll()
        val pinnedCount = items.count { it.pinned }
        val recentCount = items.size - pinnedCount
        countInfo.text = "پین‌شده: $pinnedCount  •  تاریخچه اخیر: $recentCount از حداکثر ${prefs.clipboardMaxItems} مورد"

        listContainer.removeAllViews()
        if (items.isEmpty()) {
            listContainer.addView(TextView(this).apply {
                text = "کلیپ‌بورد خالی است. هر متنی که کپی کنید خودکار اینجا ذخیره می‌شود یا با دکمه بالا متن دلخواه اضافه کنید."
                setTextColor(Color.parseColor("#8A95A5"))
                textSize = 13.5f
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(36), dp(12), dp(36))
            })
            return
        }

        for (item in items) {
            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply {
                    setColor(if (item.pinned) Color.parseColor("#1E283A") else Color.parseColor("#1A1E26"))
                    cornerRadius = dp(12).toFloat()
                    setStroke(dp(1), if (item.pinned) Color.parseColor("#4C8DF6") else Color.parseColor("#2A303C"))
                }
                setPadding(dp(12), dp(10), dp(12), dp(10))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
            }

            card.addView(TextView(this).apply {
                text = (if (item.pinned) "📌 " else "") + item.text
                setTextColor(Color.WHITE)
                textSize = 14f
                maxLines = 5
            })

            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.END
                setPadding(0, dp(8), 0, 0)
            }
            row.addView(smallBtn(if (item.pinned) "برداشتن پین" else "📌 پین") {
                store.togglePin(item.id)
                refreshList()
            })
            row.addView(smallBtn("✏️ ویرایش") {
                showAddOrEditDialog(item)
            })
            row.addView(smallBtn("🗑️ حذف") {
                store.delete(item.id)
                refreshList()
            })
            card.addView(row)
            listContainer.addView(card)
        }
    }

    private fun smallBtn(label: String, onClick: () -> Unit): TextView = TextView(this).apply {
        text = label
        setTextColor(Color.parseColor("#D8E2F2"))
        textSize = 12f
        setPadding(dp(10), dp(5), dp(10), dp(5))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#2A3140"))
            cornerRadius = dp(8).toFloat()
        }
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginStart = dp(6) }
        setOnClickListener { onClick() }
    }

    private fun showAddOrEditDialog(existing: ClipboardItem?) {
        val input = EditText(this).apply {
            hint = "متن دلخواه (مثلاً شماره کارت، آدرس، امضا...)"
            setText(existing?.text ?: "")
            minLines = 3
        }
        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "افزودن متن جدید" else "ویرایش متن")
            .setView(input)
            .setPositiveButton("ذخیره") { _, _ ->
                val txt = input.text.toString().trim()
                if (txt.isNotEmpty()) {
                    if (existing == null) store.addCopy(txt, pinned = true)
                    else store.updateText(existing.id, txt)
                    refreshList()
                }
            }
            .setNegativeButton("لغو", null)
            .show()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
