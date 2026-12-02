package com.geminikeyboard.ime

import android.content.Context
import android.content.SharedPreferences

enum class AiVoiceMode(
    val key: String,
    val shortLabel: String,
    val fullLabel: String,
    val isLiveStreaming: Boolean = false
) {
    LIVE("live", "⚡ زنده", "تایپ زنده (موتور گفتار گوگل)", isLiveStreaming = true),
    STANDARD("smart", "🎙️ عادی", "تایپ صوتی استاندارد (Gemini)"),
    TYPING_ASSISTANT("assistant", "🤖 دستیار تایپ", "دستیار تایپ (توضیح بده چه پیامی بنویسم)"),
    PROMPT_ENGINEER("prompt", "✨ پرامپت", "پرامپت‌نویسی حرفه‌ای هوش مصنوعی"),
    FORMAL("formal", "📜 رسمی", "تبدیل محاوره به نامه رسمی اداری"),
    FUN("fun", "🎉 صمیمی", "صمیمی و شاد با ایموجی و لحن جذاب"),
    TRANSLATE_EN("translate_en", "🌐 ترجمه", "ترجمه دقیق و طبیعی به انگلیسی"),
    BULLETS("bullets", "📋 خلاصه", "ساختاردهی به صورت بولت‌پوینت"),
    CUSTOM("custom", "✍️ دلخواه", "پرامپت دلخواه شما");

    companion object {
        fun fromKey(key: String?): AiVoiceMode =
            entries.firstOrNull { it.key == key } ?: STANDARD
    }
}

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

    var voiceMode: AiVoiceMode
        get() = AiVoiceMode.fromKey(prefs.getString(KEY_VOICE_MODE, AiVoiceMode.STANDARD.key))
        set(value) = prefs.edit().putString(KEY_VOICE_MODE, value.key).apply()

    var customPrompt: String
        get() = prefs.getString(KEY_CUSTOM_PROMPT, DEFAULT_STANDARD_PROMPT) ?: DEFAULT_STANDARD_PROMPT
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

    var gestureTypingEnabled: Boolean
        get() = prefs.getBoolean(KEY_GESTURE_TYPING, true)
        set(value) = prefs.edit().putBoolean(KEY_GESTURE_TYPING, value).apply()

    var wordPredictionsEnabled: Boolean
        get() = prefs.getBoolean(KEY_WORD_PREDICTIONS, true)
        set(value) = prefs.edit().putBoolean(KEY_WORD_PREDICTIONS, value).apply()

    var enterAlwaysNewlineInChats: Boolean
        get() = prefs.getBoolean(KEY_ENTER_NEWLINE, true)
        set(value) = prefs.edit().putBoolean(KEY_ENTER_NEWLINE, value).apply()

    var clipboardMaxItems: Int
        get() = prefs.getInt(KEY_CLIPBOARD_MAX, 10).coerceIn(3, 50)
        set(value) = prefs.edit().putInt(KEY_CLIPBOARD_MAX, value.coerceIn(3, 50)).apply()

    var pendingOcrText: String?
        get() = prefs.getString(KEY_PENDING_OCR, null)
        set(value) {
            if (value == null) prefs.edit().remove(KEY_PENDING_OCR).apply()
            else prefs.edit().putString(KEY_PENDING_OCR, value).apply()
        }

    var recentEmojis: List<String>
        get() {
            val raw = prefs.getString(KEY_RECENT_EMOJIS, "") ?: ""
            return if (raw.isBlank()) emptyList() else raw.split("|").filter { it.isNotBlank() }
        }
        set(value) {
            prefs.edit().putString(KEY_RECENT_EMOJIS, value.take(24).joinToString("|")).apply()
        }

    fun addRecentEmoji(emoji: String) {
        val list = recentEmojis.toMutableList()
        list.remove(emoji)
        list.add(0, emoji)
        recentEmojis = list
    }

    fun getPreferredSkinTone(baseEmoji: String): String {
        return prefs.getString("skin_$baseEmoji", baseEmoji) ?: baseEmoji
    }

    fun setPreferredSkinTone(baseEmoji: String, tonedEmoji: String) {
        prefs.edit().putString("skin_$baseEmoji", tonedEmoji).apply()
    }

    var defaultSkinTone: String
        get() = prefs.getString("default_skin_tone", "") ?: ""
        set(value) { prefs.edit().putString("default_skin_tone", value).apply() }

    fun getUserLearnedWords(): Set<String> {
        return prefs.getStringSet(KEY_LEARNED_WORDS, emptySet()) ?: emptySet()
    }

    fun learnWord(word: String) {
        val clean = word.trim()
        if (clean.length < 2 || clean.length > 24) return
        val updated = getUserLearnedWords().toMutableSet()
        if (updated.size < 500 && updated.add(clean)) {
            prefs.edit().putStringSet(KEY_LEARNED_WORDS, updated).apply()
        }
    }

    fun learnBigram(prevWord: String, nextWord: String) {
        val p = prevWord.trim().lowercase()
        val n = nextWord.trim()
        if (p.length < 2 || n.length < 2 || p.length > 24 || n.length > 24) return
        val key = "bg_$p"
        val current = (prefs.getString(key, "") ?: "")
            .split("|")
            .filter { it.isNotBlank() }
            .toMutableList()
        current.remove(n)
        current.add(0, n)
        prefs.edit().putString(key, current.take(5).joinToString("|")).apply()
    }

    fun getLearnedNextWords(prevWord: String): List<String> {
        val p = prevWord.trim().lowercase()
        if (p.isEmpty()) return emptyList()
        val raw = prefs.getString("bg_$p", "") ?: ""
        return if (raw.isBlank()) emptyList() else raw.split("|").filter { it.isNotBlank() }
    }

    fun resolvePrompt(mode: AiVoiceMode = voiceMode): String {
        val core = when (mode) {
            AiVoiceMode.LIVE -> DEFAULT_STANDARD_PROMPT
            AiVoiceMode.STANDARD -> DEFAULT_STANDARD_PROMPT
            AiVoiceMode.TYPING_ASSISTANT -> DEFAULT_TYPING_ASSISTANT_PROMPT
            AiVoiceMode.PROMPT_ENGINEER -> DEFAULT_PROMPT_ENGINEER
            AiVoiceMode.FORMAL -> DEFAULT_FORMAL_PROMPT
            AiVoiceMode.FUN -> DEFAULT_FUN_PROMPT
            AiVoiceMode.TRANSLATE_EN -> DEFAULT_TRANSLATE_EN_PROMPT
            AiVoiceMode.BULLETS -> DEFAULT_BULLETS_PROMPT
            AiVoiceMode.CUSTOM -> customPrompt.ifBlank { DEFAULT_STANDARD_PROMPT }
        }
        return "$core $NO_SPEECH_RULE"
    }

    fun resolveTextTransformPrompt(mode: AiVoiceMode): String {
        return when (mode) {
            AiVoiceMode.LIVE, AiVoiceMode.STANDARD ->
                "Proofread and polish the following text cleanly: fix spelling, Persian half-spaces (ZWNJ), and punctuation without changing the meaning or tone. Output ONLY the polished text."
            AiVoiceMode.TYPING_ASSISTANT ->
                "The user wrote a casual description of what message they want to send and to whom. Do NOT repeat their description. Write ONLY the ready-to-send message in natural, emotionally appropriate Persian (or English if input is English) matching the relationship and intent."
            AiVoiceMode.PROMPT_ENGINEER ->
                "Transform the user's rough request below into a clear, structured, high-impact engineered AI prompt (role, objective, constraints, output format) in the same language. Do NOT answer the request. Output ONLY the ready-to-paste prompt."
            AiVoiceMode.FORMAL ->
                "Rewrite the following text into a polite, formal, well-structured official/administrative Persian message (با رعایت نیم‌فاصله و ساختار رسمی و محترمانه). Preserve all facts, names, and dates. Output ONLY the rewritten text."
            AiVoiceMode.FUN ->
                "Rewrite the following text with a warm, friendly, cheerful tone by adding well-matched emojis and expressive punctuation based on its meaning, without changing the core message. Output ONLY the enhanced text."
            AiVoiceMode.TRANSLATE_EN ->
                "First mentally fix any incomplete phrasing, typos, or colloquial ambiguities in the input text so no word is mistranslated. Then translate it into natural, clear English. IMPORTANT: Do NOT translate proper nouns, personal names, brand names, or technical identifiers (transliterate them naturally if needed). Output ONLY the final English translation."
            AiVoiceMode.BULLETS ->
                "Organize the following text into concise, clean bullet points in the same language, preserving all key information. Output ONLY the bulleted list."
            AiVoiceMode.CUSTOM ->
                customPrompt.ifBlank { "Improve and polish the following text. Output ONLY the result." }
        }
    }

    companion object {
        private const val KEY_API_KEY = "api_key"
        private const val KEY_MODEL_ID = "model_id"
        private const val KEY_BASE_URL = "base_url"
        private const val KEY_VOICE_MODE = "voice_mode"
        private const val KEY_CUSTOM_PROMPT = "custom_prompt"
        private const val KEY_VOICE_ONLY = "voice_only_mode"
        private const val KEY_AUTO_SWITCH_BACK = "auto_switch_back"
        private const val KEY_HAPTIC = "haptic_feedback"
        private const val KEY_GESTURE_TYPING = "gesture_typing"
        private const val KEY_WORD_PREDICTIONS = "word_predictions_enabled"
        private const val KEY_ENTER_NEWLINE = "enter_newline_chats"
        private const val KEY_CLIPBOARD_MAX = "clipboard_max_items"
        private const val KEY_PENDING_OCR = "pending_ocr_text"
        private const val KEY_RECENT_EMOJIS = "recent_emojis"
        private const val KEY_LEARNED_WORDS = "learned_words"

        const val DEFAULT_MODEL = "gemini-3.5-flash-lite"
        const val DEFAULT_BASE_URL = "https://generativelanguage.googleapis.com"

        val RECOMMENDED_MODELS = listOf(
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-3.6-flash",
            "gemini-3.1-flash-lite",
            "gemini-3.5-transcribe"
        )

        private const val NO_SPEECH_RULE =
            "CRITICAL: If the audio contains only silence, breathing, static, or unintelligible background noise with no clear spoken words, output EXACTLY [NO_SPEECH] and nothing else. Never invent or guess random text."

        const val DEFAULT_STANDARD_PROMPT =
            "Transcribe this audio accurately. Support Persian (Farsi) and English seamlessly, including mixed Persian-English technical terms. " +
            "Remove filler words and stutters, fix Persian half-spaces (ZWNJ) and punctuation naturally. " +
            "Output ONLY the final transcribed text with no explanations, quotes, or extra commentary."

        const val DEFAULT_TYPING_ASSISTANT_PROMPT =
            "The user is talking to you as their personal typing assistant and casually explaining what message they want to send and to whom " +
            "(for example: apologizing to their partner/girlfriend, texting a friend, messaging a boss or professor, declining an invitation politely, etc.). " +
            "Do NOT transcribe their instructions and do NOT reply to the user. " +
            "Instead, compose ONLY the ready-to-send message itself in natural, authentic, emotionally appropriate Persian (or English if they spoke in English), " +
            "matching the exact relationship, tone, and intent they described, with proper Persian half-spaces and punctuation. " +
            "Output ONLY the final message ready to be sent."

        const val DEFAULT_PROMPT_ENGINEER =
            "The user is describing a task or request they want to ask an AI assistant. " +
            "Do NOT answer the request yourself and do NOT transcribe it verbatim. " +
            "Instead, transform their spoken idea into a clear, well-structured, high-impact engineered AI prompt (with role, objective, constraints, and expected output format) in the same language they spoke (Persian or English). " +
            "Output ONLY the ready-to-paste prompt text with no meta-commentary."

        const val DEFAULT_FORMAL_PROMPT =
            "Listen to the user's casual/colloquial spoken message and rewrite it into a polite, formal, well-structured administrative/official letter or message in standard formal Persian (نگارش رسمی و اداری با رعایت نیم‌فاصله و ساختار محترمانه). " +
            "Preserve all facts, names, dates, and intent accurately. Output ONLY the final formal text."

        const val DEFAULT_FUN_PROMPT =
            "Transcribe the user's spoken message and enhance it into a warm, cheerful, friendly chat message by adding well-matched emojis and expressive punctuation based on the emotional tone and meaning of the sentence. " +
            "Keep the user's original language (Persian/English) and meaning intact without overdoing it. Output ONLY the enhanced message."

        const val DEFAULT_TRANSLATE_EN_PROMPT =
            "Listen carefully to this audio. First mentally reconstruct and fix any incomplete sentences, speech slips, or colloquial phrasing so that no word is left half-translated or mistranslated. " +
            "Then translate the complete meaning into natural, clear English. " +
            "IMPORTANT: Do NOT translate proper nouns, personal names, brand names, place names, or technical terms that should remain as names (transliterate them naturally into English spelling instead of translating their literal meaning). " +
            "Output ONLY the final English text with no explanations or quotes."

        const val DEFAULT_BULLETS_PROMPT =
            "Listen to the user's spoken thoughts and organize them into concise, clean bullet points in the same language they spoke (Persian/English), preserving all key points. " +
            "Output ONLY the formatted bullet list."

        const val DEFAULT_OCR_PROMPT =
            "Extract ALL visible text from this image accurately, preserving both Persian (Farsi) and English text, numbers, line breaks, and natural reading order. " +
            "Fix obvious Persian character/half-space continuity where appropriate. " +
            "Output ONLY the extracted text with no commentary or markdown fences."
    }
}
