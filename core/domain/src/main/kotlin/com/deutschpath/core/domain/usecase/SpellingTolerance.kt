package com.deutschpath.core.domain.usecase

import com.deutschpath.core.model.GermanText

/**
 * Tells a slip of the keyboard ("Kofer") from a different word or a wrong ending ("kauften" for "kaufen").
 * German puts grammar into vowels, umlauts and the last letters, so a slip there always counts as a mistake.
 */
internal object SpellingTolerance {
    private const val MIN_LETTERS = 5
    private const val ENDING_LETTERS = 3
    private const val CONSONANTS = "bcdfghjklmnpqrstvwxz"

    /** Real words that are one consonant away from another common word. */
    private val realWords = setOf(
        "beten", "betten", "boten", "eignen", "fester", "fenster", "fisch", "gurtes", "haften", "hakten", "halten", "harten",
        "hasen", "hassen", "hasten",
        "hatten", "kalten", "kanten", "karten", "kasten", "kirche", "kirchen", "kirsche", "kirschen", "kleine", "kleinen",
        "kleiner", "knochen", "kochen", "kroche", "kunden", "kurden", "lasen", "lassen", "lehnen", "lehnst", "lernen", "lernst",
        "muster", "mutter", "ofen", "offen", "prasst", "rauchen", "rauschen", "reisen", "reißen", "schaffen", "scheiben",
        "scheiden", "schießen", "schlafen", "schließen", "schneiden", "schreiben", "schürzen", "schützen", "sehen", "sehnen",
        "sohlen", "sohlten", "spende", "spenden", "spitzt", "stand", "stechen", "stehen", "stehlen", "stellen", "stollen",
        "strand", "strichst", "tauchen", "tauschen", "wachen", "wählend", "waschen", "wenden", "werden", "worden",
    ).map { GermanText.fold(it) }.toSet()

    fun isTypo(input: String, answer: String): Boolean {
        if (answer.count { it.isLetter() } < MIN_LETTERS) return false
        // "konnte" for "könnte" and "Mutter" for "Mütter" are other forms.
        if (GermanText.withoutAccents(input) == GermanText.withoutAccents(answer)) return false
        val given = GermanText.fold(input)
        val target = GermanText.fold(answer)
        if (given == target || given in realWords) return false

        val shorter = if (given.length < target.length) given else target
        val longer = if (given.length < target.length) target else given
        val prefix = given.commonPrefixWith(target).length
        val suffix = given.commonSuffixWith(target).length
        val isOneEdit = longer.length - shorter.length <= 1 && prefix + suffix >= longer.length - 1
        if (!isOneEdit || prefix == 0 || suffix < ENDING_LETTERS) return false

        val sameLength = given.length == target.length
        val changed = if (sameLength) {
            "${given[prefix]}${target[prefix]}"
        } else {
            longer[minOf(prefix, longer.length - suffix - 1)].toString()
        }
        // A "t" in front of the ending marks the past tense: "sagest" and "sagtest".
        if (changed == "t" && suffix == ENDING_LETTERS) return false
        return changed.all { it in CONSONANTS }
    }
}
