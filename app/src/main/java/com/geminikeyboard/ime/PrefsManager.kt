package com.geminikeyboard.ime

import android.content.Context
import android.content.SharedPreferences

class PrefsManager(context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("gemini_keyboard_prefs", Context.MODE_PRIVATE)

    var apiKey: String
        get() = prefs.getString(KEY_API_KEY, "") ?: ""
        set(value) = prefs.edit().putString(KEY_API_KEY, value.trim()).apply()

    var modelId: String
        get() = prefs.getString(KEY_MODEL_ID, DEFAULT_MODEL) ?: DEFAULT_MODEL
        set(value) = prefs.edit().putString(KEY_MODEL_ID, value.trim().ifEmpty { DEFAULT_MODEL }).apply()

    var baseUrl: String
        get() = prefs.getString(KEY_BASE_URL, DEFAULT_BASE_URL) ?: DEFAULT_BASE_URL
        set(value) = prefs.edit().putString(
            KEY_BASE_URL,
            value.trim().trimEnd('/').ifEmpty { DEFAULT_BASE_URL }
        ).apply()

    var promptMode: String
        get() = prefs.getString(KEY_PROMPT_MODE, MODE_SMART) ?: MODE_SMART
        set(value) = prefs.edit().putString(KEY_PROMPT_MODE, value).apply()

    var customPrompt: String
        get() = prefs.getString(KEY_CUSTOM_PROMPT, DEFAULT_SMART_PROMPT) ?: DEFAULT_SMART_PROMPT
        set(value) = prefs.edit().putString(KEY_CUSTOM_PROMPT, value.trim()).apply()

    var voiceOnlyMode: Boolean
        get() = prefs.getBoolean(KEY_VOICE_ONLY, false)
        set(value) = prefs.edit().putBoolean(KEY_VOICE_ONLY, value).apply()

    var autoSwitchBackAfterVoice: Boolean
        get() = prefs.getBoolean(KEY_AUTO_SWITCH_BACK, false)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_SWITCH_BACK, value).apply()

    var hapticFeedback: Boolean
        get() = prefs.getBoolean(KEY_HAPTIC, true)
        set(value) = prefs.edit().putBoolean(KEY_HAPTIC, value).apply()

    fun resolvePrompt(): String {
        return when (promptMode) {
            MODE_VERBATIM -> DEFAULT_VERBATIM_PROMPT
            MODE_TRANSLATE_EN -> DEFAULT_TRANSLATE_EN_PROMPT
            MODE_CUSTOM -> customPrompt.ifBlank { DEFAULT_SMART_PROMPT }
            else -> DEFAULT_SMART_PROMPT
        }
    }

    companion object {
        private const val KEY_API_KEY = "api_key"
        private const val KEY_MODEL_ID = "model_id"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_PROMPT_MODE = "prompt_mode"
        private const val KEY_CUSTOM_PROMPT = "custom_prompt"
        private const val KEY_VOICE_ONLY = "voice_only_mode"
        private const val KEY_AUTO_SWITCH_BACK = "auto_switch_back"
        private const val KEY_HAPTIC = "haptic_feedback"

        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"

        const val MODE_SMART = "smart"
        const val MODE_VERBATIM = "verbatim"
        const val MODE_TRANSLATE_EN = "translate_en"
        const val MODE_CUSTOM = "custom"

        val RECOMMENDED_MODELS = listOf(
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-3.6-flash",
            "gemini-3.1-flash-lite",
            "gemini-3.5-transcribe"
        )

        const val DEFAULT_SMART_PROMPT =
            "Transcribe this audio accurately. Support Persian (Farsi) and English seamlessly, including mixed Persian-English technical terms. " +
            "Remove filler words and stutters, fix Persian half-spaces (ZWNJ) and punctuation naturally. " +
            "Output ONLY the final transcribed text with no explanations, quotes, or extra commentary."

        const val DEFAULT_VERBATIM_PROMPT =
            "Transcribe this audio word-for-word in its original language (Persian/English) with proper punctuation. " +
            "Output ONLY the transcribed text without any introduction or explanation."

        const val DEFAULT_TRANSLATE_EN_PROMPT =
            "Listen to this audio and translate it into natural, clear English. " +
            "Output ONLY the final English text with no explanations or quotes."
    }
}
