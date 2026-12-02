package com.geminikeyboard.ime

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class ClipboardItem(
    val id: String,
    val text: String,
    val pinned: Boolean,
    val timestamp: Long
)

class ClipboardStore(context: Context) {

    private val prefs = context.getSharedPreferences("gemini_clipboard_store", Context.MODE_PRIVATE)
    private val settings = PrefsManager(context)

    fun getAll(): List<ClipboardItem> {
        val raw = prefs.getString(KEY_ITEMS, "[]") ?: "[]"
        val out = ArrayList<ClipboardItem>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                out.add(
                    ClipboardItem(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        text = obj.optString("text", ""),
                        pinned = obj.optBoolean("pinned", false),
                        timestamp = obj.optLong("timestamp", 0L)
                    )
                )
            }
        } catch (_: Exception) {
        }
        return out.sortedWith(compareByDescending<ClipboardItem> { it.pinned }.thenByDescending { it.timestamp })
    }

    fun addCopy(text: String, pinned: Boolean = false) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val list = getAll().toMutableList()
        val existing = list.firstOrNull { it.text == clean }
        val keepPinned = pinned || (existing?.pinned == true)
        list.removeAll { it.text == clean }
        list.add(
            0,
            ClipboardItem(
                id = existing?.id ?: UUID.randomUUID().toString(),
                text = clean,
                pinned = keepPinned,
                timestamp = System.currentTimeMillis()
            )
        )
        saveTrimmed(list)
    }

    fun togglePin(id: String) {
        val list = getAll().map {
            if (it.id == id) it.copy(pinned = !it.pinned, timestamp = System.currentTimeMillis()) else it
        }
        saveTrimmed(list)
    }

    fun updateText(id: String, newText: String) {
        val clean = newText.trim()
        if (clean.isEmpty()) return
        val list = getAll().map {
            if (it.id == id) it.copy(text = clean, timestamp = System.currentTimeMillis()) else it
        }
        saveTrimmed(list)
    }

    fun delete(id: String) {
        val list = getAll().filterNot { it.id == id }
        saveTrimmed(list)
    }

    fun clearUnpinned() {
        val list = getAll().filter { it.pinned }
        saveTrimmed(list)
    }

    fun trimToLimit() {
        saveTrimmed(getAll())
    }

    private fun saveTrimmed(items: List<ClipboardItem>) {
        val maxUnpinned = settings.clipboardMaxItems
        val pinned = items.filter { it.pinned }.sortedByDescending { it.timestamp }
        val unpinned = items.filterNot { it.pinned }.sortedByDescending { it.timestamp }.take(maxUnpinned)
        val merged = pinned + unpinned

        val arr = JSONArray()
        for (item in merged) {
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("text", item.text)
                    .put("pinned", item.pinned)
                    .put("timestamp", item.timestamp)
            )
        }
        prefs.edit().putString(KEY_ITEMS, arr.toString()).apply()
    }

    companion object {
        private const val KEY_ITEMS = "clipboard_items_json"
    }
}
