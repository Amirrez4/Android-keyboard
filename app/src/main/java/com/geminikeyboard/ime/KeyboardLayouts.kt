package com.geminikeyboard.ime

enum class KeyboardMode {
    PERSIAN,
    PERSIAN_SHIFT,
    ENGLISH,
    ENGLISH_SHIFT,
    SYMBOLS_1,
    SYMBOLS_2,
    UNICODE_SYMBOLS
}

data class KeySpec(
    val label: String,
    val output: String = label,
    val weight: Float = 1f,
    val type: KeyType = KeyType.CHAR
)

enum class KeyType {
    CHAR,
    SHIFT,
    BACKSPACE,
    SYMBOLS,
    LANG,
    SPACE,
    ENTER,
    ZWNJ,
    UNICODE_PAGE
}

object KeyboardLayouts {

    private val persianLongPress: Map<String, List<String>> = mapOf(
        "ا" to listOf("آ", "أ", "إ", "ء", "ئ"),
        "ه" to listOf("ة", "ۀ", "ـ"),
        "و" to listOf("ؤ", "ء", "؟"),
        "ی" to listOf("ي", "ئ", "ى"),
        "ک" to listOf("ك", "گ"),
        "ت" to listOf("ط", "ة"),
        "ز" to listOf("ژ", "ذ", "ض", "ظ"),
        "س" to listOf("ص", "ث"),
        "ح" to listOf("خ", "ه"),
        "پ" to listOf("ب"),
        "چ" to listOf("ج"),
        "ق" to listOf("غ"),
        "ف" to listOf("ق"),
        "د" to listOf("ذ"),
        "ر" to listOf("ز", "ژ"),
        "،" to listOf("؟", "؛", "!", "«", "»"),
        "." to listOf("؟", "…", "!", ":", "؛", "-"),
        "ض" to listOf("۱"), "ص" to listOf("۲"), "ث" to listOf("۳"), "ق" to listOf("۴", "غ"),
        "ف" to listOf("۵"), "غ" to listOf("۶"), "ع" to listOf("۷"), "ه" to listOf("۸", "ة", "ۀ"),
        "خ" to listOf("۹"), "ح" to listOf("۰", "خ")
    )

    private val englishLongPress: Map<String, List<String>> = mapOf(
        "q" to listOf("1"), "w" to listOf("2"), "e" to listOf("3", "é", "è", "ê"),
        "r" to listOf("4"), "t" to listOf("5"), "y" to listOf("6"),
        "u" to listOf("7", "ü", "û", "ù"), "i" to listOf("8", "í", "î"),
        "o" to listOf("9", "ó", "ô", "ö"), "p" to listOf("0"),
        "a" to listOf("@", "á", "à", "â", "ä"),
        "s" to listOf("$", "ß"),
        "c" to listOf("ç", "©"),
        "n" to listOf("ñ"),
        "." to listOf("?", "!", "…", ",", ":", ";", "-"),
        "," to listOf("'", "\"", ";", ":")
    )

    fun longPressAlternates(keyOutput: String, isPersian: Boolean): List<String> {
        val map = if (isPersian) persianLongPress else englishLongPress
        return map[keyOutput.lowercase()] ?: emptyList()
    }

    private val persianRows: List<List<KeySpec>> = listOf(
        listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "چ").map { KeySpec(it) },
        listOf("ش", "س", "ی", "ب", "ل", "ا", "ت", "ن", "م", "ک", "گ").map { KeySpec(it) },
        buildList {
            add(KeySpec("⇧", type = KeyType.SHIFT, weight = 1.4f))
            listOf("ظ", "ط", "ز", "ر", "ذ", "د", "پ", "و").forEach { add(KeySpec(it)) }
            add(KeySpec("⌫", type = KeyType.BACKSPACE, weight = 1.4f))
        },
        listOf(
            KeySpec("۱۲۳", type = KeyType.SYMBOLS, weight = 1.4f),
            KeySpec("🌐", type = KeyType.LANG, weight = 1.1f),
            KeySpec("نیم‌ف", output = "\u200C", type = KeyType.ZWNJ, weight = 1.0f),
            KeySpec("فاصله", output = " ", type = KeyType.SPACE, weight = 3.8f),
            KeySpec("،", output = "،", weight = 1.0f),
            KeySpec(".", output = ".", weight = 1.0f),
            KeySpec("↵", type = KeyType.ENTER, weight = 1.5f)
        )
    )

    private val persianShiftRows: List<List<KeySpec>> = listOf(
        listOf("آ", "أ", "إ", "ؤ", "ئ", "ء", "ة", "ي", "ك", "ژ", "«", "»").map { KeySpec(it) },
        listOf("َ", "ُ", "ِ", "ّ", "ً", "ٌ", "ٍ", "ْ", "ـ", "؛", "؟").map { KeySpec(it) },
        buildList {
            add(KeySpec("⇧", type = KeyType.SHIFT, weight = 1.4f))
            listOf("!", "@", "#", "(", ")", "-", "_", "/").forEach { add(KeySpec(it)) }
            add(KeySpec("⌫", type = KeyType.BACKSPACE, weight = 1.4f))
        },
        persianRows.last()
    )

    private val englishRows: List<List<KeySpec>> = listOf(
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p").map { KeySpec(it) },
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l").map { KeySpec(it) },
        buildList {
            add(KeySpec("⇧", type = KeyType.SHIFT, weight = 1.5f))
            listOf("z", "x", "c", "v", "b", "n", "m").forEach { add(KeySpec(it)) }
            add(KeySpec("⌫", type = KeyType.BACKSPACE, weight = 1.5f))
        },
        listOf(
            KeySpec("?123", type = KeyType.SYMBOLS, weight = 1.5f),
            KeySpec("🌐", type = KeyType.LANG, weight = 1.1f),
            KeySpec(",", output = ",", weight = 1.0f),
            KeySpec("Space", output = " ", type = KeyType.SPACE, weight = 4.2f),
            KeySpec(".", output = ".", weight = 1.0f),
            KeySpec("↵", type = KeyType.ENTER, weight = 1.5f)
        )
    )

    private val englishShiftRows: List<List<KeySpec>> = listOf(
        listOf("Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P").map { KeySpec(it) },
        listOf("A", "S", "D", "F", "G", "H", "J", "K", "L").map { KeySpec(it) },
        buildList {
            add(KeySpec("⇪", type = KeyType.SHIFT, weight = 1.5f))
            listOf("Z", "X", "C", "V", "B", "N", "M").forEach { add(KeySpec(it)) }
            add(KeySpec("⌫", type = KeyType.BACKSPACE, weight = 1.5f))
        },
        englishRows.last()
    )

    private fun buildSymbols1Rows(isPersian: Boolean): List<List<KeySpec>> {
        val qMark = if (isPersian) "؟" else "?"
        val comma = if (isPersian) "،" else ","
        val semi = if (isPersian) "؛" else ";"
        val digits = if (isPersian) listOf("۱", "۲", "۳", "۴", "۵", "۶", "۷", "۸", "۹", "۰")
                     else listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
        return listOf(
            digits.map { KeySpec(it) },
            listOf("@", "#", "\$", "_", "&", "-", "+", "(", ")", "/").map { KeySpec(it) },
            buildList {
                add(KeySpec("=\\<", type = KeyType.SHIFT, weight = 1.4f))
                listOf("*", "\"", "'", ":", semi, "!", qMark).forEach { add(KeySpec(it)) }
                add(KeySpec("♥★", type = KeyType.UNICODE_PAGE, weight = 1.2f))
                add(KeySpec("⌫", type = KeyType.BACKSPACE, weight = 1.4f))
            },
            listOf(
                KeySpec(if (isPersian) "ابپ" else "ABC", type = KeyType.SYMBOLS, weight = 1.5f),
                KeySpec("🌐", type = KeyType.LANG, weight = 1.1f),
                KeySpec(comma, output = comma, weight = 1.0f),
                KeySpec(if (isPersian) "فاصله" else "Space", output = " ", type = KeyType.SPACE, weight = 4.2f),
                KeySpec(".", output = ".", weight = 1.0f),
                KeySpec("↵", type = KeyType.ENTER, weight = 1.5f)
            )
        )
    }

    private fun buildSymbols2Rows(isPersian: Boolean): List<List<KeySpec>> {
        val altDigits = if (isPersian) listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
                        else listOf("۱", "۲", "۳", "۴", "۵", "۶", "۷", "۸", "۹", "۰")
        return listOf(
            altDigits.map { KeySpec(it) },
            listOf("~", "`", "|", "•", "√", "π", "÷", "×", "{", "}").map { KeySpec(it) },
            buildList {
                add(KeySpec(if (isPersian) "۱۲۳" else "123", type = KeyType.SHIFT, weight = 1.4f))
                listOf("=", "\\", "[", "]", "<", ">", "%").forEach { add(KeySpec(it)) }
                add(KeySpec("♥★", type = KeyType.UNICODE_PAGE, weight = 1.2f))
                add(KeySpec("⌫", type = KeyType.BACKSPACE, weight = 1.4f))
            },
            buildSymbols1Rows(isPersian).last()
        )
    }

    private val unicodeSymbolsRows: List<List<KeySpec>> = listOf(
        listOf("♥", "♡", "❤", "❥", "★", "☆", "✦", "✧", "✿", "❀").map { KeySpec(it) },
        listOf("→", "←", "↑", "↓", "↔", "➔", "➤", "✓", "✔", "✘").map { KeySpec(it) },
        buildList {
            add(KeySpec("123", type = KeyType.SHIFT, weight = 1.4f))
            listOf("«", "»", "—", "…", "°", "±", "≈", "∞").forEach { add(KeySpec(it)) }
            add(KeySpec("⌫", type = KeyType.BACKSPACE, weight = 1.4f))
        },
        listOf(
            KeySpec("ABC", type = KeyType.SYMBOLS, weight = 1.4f),
            KeySpec("©", output = "©", weight = 0.9f),
            KeySpec("™", output = "™", weight = 0.9f),
            KeySpec("Space", output = " ", type = KeyType.SPACE, weight = 3.2f),
            KeySpec("€", output = "€", weight = 0.9f),
            KeySpec("﷼", output = "﷼", weight = 0.9f),
            KeySpec("↵", type = KeyType.ENTER, weight = 1.4f)
        )
    )

    fun rowsFor(mode: KeyboardMode, isPersian: Boolean = true): List<List<KeySpec>> = when (mode) {
        KeyboardMode.PERSIAN -> persianRows
        KeyboardMode.PERSIAN_SHIFT -> persianShiftRows
        KeyboardMode.ENGLISH -> englishRows
        KeyboardMode.ENGLISH_SHIFT -> englishShiftRows
        KeyboardMode.SYMBOLS_1 -> buildSymbols1Rows(isPersian)
        KeyboardMode.SYMBOLS_2 -> buildSymbols2Rows(isPersian)
        KeyboardMode.UNICODE_SYMBOLS -> unicodeSymbolsRows
    }
}
