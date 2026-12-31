package com.deutschpath.core.model

import java.text.Normalizer
import java.util.Locale

/** Spelling rules shared by answer checking and dictionary search. */
object GermanText {
    private val punctuation = Regex("[.,!?;:\"'„“”‘’…]")
    private val whitespace = Regex("\\s+")
    private val accents = Regex("\\p{Mn}+")

    /** Folds spellings that are equally correct: "Küche" and "kueche", "Straße" and "Strasse". Ignores case and punctuation. */
    fun fold(value: String): String = clean(value)
        .replace("ä", "ae")
        .replace("ö", "oe")
        .replace("ü", "ue")
        .replace("ß", "ss")

    /** "Küche" becomes "kuche", which is what people type on a keyboard without umlauts. It is not correct German. */
    fun withoutAccents(value: String): String =
        Normalizer.normalize(clean(value).replace("ß", "ss"), Normalizer.Form.NFD).replace(accents, "")

    private fun clean(value: String): String =
        Normalizer.normalize(value, Normalizer.Form.NFC)
            .lowercase(Locale.ROOT)
            .replace(punctuation, "")
            .replace(whitespace, " ")
            .trim()
}
