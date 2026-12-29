package com.deutschpath.core.domain.speech

object GermanTextNormalizer {
    private val numberWords = mapOf(
        "0" to "null",
        "1" to "eins",
        "2" to "zwei",
        "3" to "drei",
        "4" to "vier",
        "5" to "fünf",
        "6" to "sechs",
        "7" to "sieben",
        "8" to "acht",
        "9" to "neun",
        "10" to "zehn",
        "11" to "elf",
        "12" to "zwölf",
        "13" to "dreizehn",
        "14" to "vierzehn",
        "15" to "fünfzehn",
        "16" to "sechzehn",
        "17" to "siebzehn",
        "18" to "achtzehn",
        "19" to "neunzehn",
        "20" to "zwanzig",
    )

    private val punctuationRegex = Regex("[^\\p{L}\\p{N}\\s]")
    private val whitespaceRegex = Regex("\\s+")

    fun normalizeForComparison(raw: String): String {
        val lowered = raw
            .lowercase()
            .replace('’', ' ')
            .replace(punctuationRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()

        return lowered
            .split(" ")
            .filter { it.isNotBlank() }
            .joinToString(" ") { token ->
                val normalizedNum = numberWords[token] ?: token
                normalizedNum.replace("ß", "ss")
            }
    }

    fun tokenize(raw: String): List<String> =
        normalizeForComparison(raw)
            .split(" ")
            .filter { it.isNotBlank() }

    fun displayTokens(raw: String): List<String> =
        raw.replace(punctuationRegex, " ")
            .replace(whitespaceRegex, " ")
            .trim()
            .split(" ")
            .filter { it.isNotBlank() }

    fun toGermanPhoneticKey(word: String): String {
        var key = word.lowercase()
            .replace("ß", "ss")
            .replace("ä", "e")
            .replace("ö", "oe")
            .replace("ü", "ue")
            .replace("ae", "e")
            .replace("sch", "S")
            .replace("ch", "x")
            .replace("sp", "Sp")
            .replace("st", "St")
            .replace("ei", "ay")
            .replace("ie", "ee")
            .replace("eu", "oy")
            .replace("äu", "oy")
            .replace("w", "v")
            .replace("z", "ts")
            .replace("ph", "f")
            .replace("ck", "k")

        if (key.length > 2) {
            key = when (key.last()) {
                'd' -> key.dropLast(1) + 't'
                'b' -> key.dropLast(1) + 'p'
                'g' -> key.dropLast(1) + 'k'
                else -> key
            }
        }
        return key
    }
}
