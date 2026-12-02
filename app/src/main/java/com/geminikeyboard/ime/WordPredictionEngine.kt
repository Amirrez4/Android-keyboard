package com.geminikeyboard.ime

/**
 * Offline Next-Word & Prefix Prediction Engine supporting Persian and English
 * with personal bigram + vocabulary learning.
 */
object WordPredictionEngine {

    private val persianBigrams: Map<String, List<String>> = mapOf(
        "سلام" to listOf("خوبی؟", "عزیزم", "وقت بخیر"),
        "خوبی" to listOf("چطوری؟", "چه خبر؟", "قربونت"),
        "خوبی؟" to listOf("چطوری؟", "چه خبر؟", "شکر"),
        "چطوری" to listOf("چه خبر؟", "خوبی؟", "عزیزم"),
        "ممنون" to listOf("از", "عزیزم", "خیلی"),
        "مرسی" to listOf("عزیزم", "خیلی", "فدات"),
        "خیلی" to listOf("ممنون", "خوب", "عالی"),
        "دستت" to listOf("درد نکنه", "طلا", "مرسی"),
        "خسته" to listOf("نباشی", "شدم", "نباشید"),
        "وقت" to listOf("بخیر", "داری؟", "شما"),
        "صبح" to listOf("بخیر", "زود", "فردا"),
        "شب" to listOf("بخیر", "خوش", "امشب"),
        "انشالله" to listOf("که", "خیره", "موفق"),
        "ببخشید" to listOf("که", "دیر", "مزاحم"),
        "معذرت" to listOf("می‌خوام", "میخوام", "بابت"),
        "میخوام" to listOf("بگم", "برم", "بدونم"),
        "می‌خوام" to listOf("بگم", "برم", "بدونم"),
        "میتونی" to listOf("بیای", "بفرستی", "کمک"),
        "می‌تونی" to listOf("بیای", "بفرستی", "کمک"),
        "میتونم" to listOf("بیام", "بفرستم", "انجام"),
        "امروز" to listOf("میام", "قرار", "وقت"),
        "فردا" to listOf("صبح", "عصر", "میام"),
        "الان" to listOf("میام", "برات", "درگیرم"),
        "برات" to listOf("می‌فرستم", "ارسال", "توضیح"),
        "لطفا" to listOf("بفرست", "بررسی", "اطلاع"),
        "لطفاً" to listOf("بفرستید", "بررسی", "اطلاع"),
        "با" to listOf("احترام", "تشکر", "هم"),
        "از" to listOf("شما", "اینکه", "همکاری"),
        "به" to listOf("نظرم", "زودی", "اطلاع"),
        "در" to listOf("مورد", "حال", "ارتباط"),
        "برای" to listOf("همین", "فردا", "شما"),
        "چون" to listOf("که", "الان", "دیگه"),
        "اگر" to listOf("میشه", "وقتش", "امکانش"),
        "اگه" to listOf("میشه", "بتونی", "خواستی"),
        "چه" to listOf("خبر؟", "ساعتی؟", "خوب"),
        "کجا" to listOf("هستی؟", "بریم؟", "بذارم"),
        "کی" to listOf("میای؟", "وقتش", "آماده"),
        "چند" to listOf("دقیقه", "ساعت", "روز"),
        "باشه" to listOf("حتماً", "عزیزم", "ممنون"),
        "حتما" to listOf("عزیزم", "برات", "انجام"),
        "قربونت" to listOf("برم", "عزیزم", "مرسی"),
        "فدات" to listOf("شم", "بشم", "عزیزم"),
        "دوستت" to listOf("دارم", "دارم ❤️", "خیلی"),
        "من" to listOf("الان", "هم", "فکر"),
        "تو" to listOf("هم", "چطوری؟", "خوبی؟"),
        "شما" to listOf("خوبید؟", "ممنون", "بفرمایید")
    )

    private val englishBigrams: Map<String, List<String>> = mapOf(
        "hello" to listOf("how", "there", "everyone"),
        "hi" to listOf("there", "how", "everyone"),
        "hey" to listOf("how", "there", "man"),
        "how" to listOf("are", "is", "about"),
        "are" to listOf("you", "we", "they"),
        "thank" to listOf("you", "you!", "god"),
        "thanks" to listOf("a lot", "so much", "for"),
        "please" to listOf("let", "check", "send"),
        "sorry" to listOf("for", "about", "I"),
        "i" to listOf("am", "will", "think"),
        "i'm" to listOf("going", "sorry", "on"),
        "can" to listOf("you", "we", "I"),
        "could" to listOf("you", "we", "please"),
        "would" to listOf("you", "like", "be"),
        "let" to listOf("me", "us", "you"),
        "let's" to listOf("do", "go", "meet"),
        "see" to listOf("you", "what", "if"),
        "good" to listOf("morning", "night", "luck"),
        "have" to listOf("a", "to", "you"),
        "going" to listOf("to", "be", "home"),
        "want" to listOf("to", "some", "it"),
        "need" to listOf("to", "some", "help"),
        "what" to listOf("is", "are", "do"),
        "where" to listOf("are", "is", "do"),
        "when" to listOf("are", "is", "will"),
        "on" to listOf("my", "the", "it"),
        "in" to listOf("the", "a", "my"),
        "for" to listOf("the", "you", "your"),
        "with" to listOf("you", "the", "me"),
        "about" to listOf("the", "this", "it")
    )

    private val persianCommonWords: List<String> = listOf(
        "سلام", "خوبی", "چطوری", "ممنون", "مرسی", "ببخشید", "لطفا", "لطفاً", "خواهش", "باشه",
        "حتما", "حتماً", "انشالله", "امروز", "فردا", "دیروز", "الان", "بعدا", "خیلی", "عالی",
        "خوب", "بد", "میخوام", "می‌خوام", "میتونم", "می‌تونم", "میتونی", "می‌تونی", "نمیشه", "نمی‌شه",
        "دارم", "داری", "داره", "ندارم", "برات", "برایت", "میفرستم", "می‌فرستم", "ارسال", "پیام",
        "دوست", "عزیزم", "قربونت", "فدات", "تشکر", "احترام", "همکاری", "بررسی", "توضیح", "سوال",
        "جواب", "شماره", "آدرس", "ساعت", "دقیقه", "هفته", "کلاس", "دانشگاه", "پروژه", "کار",
        "خونه", "خانه", "گوشی", "لپ‌تاپ", "اینترنت", "تلگرام", "کیبورد", "صوتی", "جمینای", "عکس"
    )

    private val englishCommonWords: List<String> = listOf(
        "hello", "thanks", "please", "sorry", "great", "good", "morning", "night", "today", "tomorrow",
        "because", "about", "would", "could", "should", "really", "actually", "probably", "maybe", "always",
        "message", "keyboard", "gemini", "google", "project", "update", "version", "check", "send", "help",
        "working", "getting", "looking", "coming", "going", "think", "know", "want", "need", "like",
        "meeting", "friend", "family", "awesome", "perfect", "thanks", "welcome", "question", "answer", "ready"
    )

    fun predictNextWords(
        previousWord: String,
        isPersian: Boolean,
        prefs: PrefsManager
    ): List<String> {
        val clean = previousWord.trim().lowercase()
        if (clean.isEmpty()) return emptyList()

        val result = LinkedHashSet<String>()
        // 1. User's personal learned bigrams come first
        result.addAll(prefs.getLearnedNextWords(clean))
        // 2. Built-in bigrams
        val map = if (isPersian) persianBigrams else englishBigrams
        map[clean]?.let { result.addAll(it) }
        return result.take(3)
    }

    fun predictPrefix(
        prefix: String,
        isPersian: Boolean,
        prefs: PrefsManager
    ): List<String> {
        val q = prefix.trim().lowercase()
        if (q.isEmpty()) return emptyList()

        val result = LinkedHashSet<String>()
        // 1. User learned words first
        for (w in prefs.getUserLearnedWords()) {
            if (w.lowercase().startsWith(q) && w.lowercase() != q) {
                result.add(w)
                if (result.size >= 3) return result.toList()
            }
        }
        // 2. Common vocabulary
        val vocab = if (isPersian) persianCommonWords else englishCommonWords
        for (w in vocab) {
            if (w.lowercase().startsWith(q) && w.lowercase() != q) {
                result.add(w)
                if (result.size >= 3) return result.toList()
            }
        }
        return result.take(3)
    }

    fun spellCorrect(
        word: String,
        isPersian: Boolean,
        prefs: PrefsManager
    ): List<String> {
        val q = word.trim().lowercase()
        if (q.length < 2) return emptyList()
        val vocab = (prefs.getUserLearnedWords() + if (isPersian) persianCommonWords else englishCommonWords).distinct()
        if (vocab.any { it.lowercase() == q }) return emptyList()

        val scored = ArrayList<Pair<String, Int>>()
        for (candidate in vocab) {
            val c = candidate.lowercase()
            if (kotlin.math.abs(c.length - q.length) > 2) continue
            val dist = levenshtein(q, c)
            val maxDist = if (q.length <= 3) 1 else 2
            if (dist in 1..maxDist) {
                scored.add(candidate to dist)
            }
        }
        return scored.sortedBy { it.second }.take(3).map { it.first }
    }

    private fun levenshtein(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]
            dp[0] = i
            for (j in 1..b.length) {
                val temp = dp[j]
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1, prev + cost)
                prev = temp
            }
        }
        return dp[b.length]
    }

}
