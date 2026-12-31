package com.deutschpath.app.ui.common

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.intl.LocaleList

/** Types [inserted] at the cursor, replacing any selected text. */
fun TextFieldValue.insertAtCursor(inserted: String): TextFieldValue = TextFieldValue(
    text = text.replaceRange(selection.min, selection.max, inserted),
    selection = TextRange(selection.min + inserted.length),
)

/** Autocorrect stays off because it would answer for the learner or turn German into English. */
fun germanKeyboardOptions(imeAction: ImeAction): KeyboardOptions = KeyboardOptions(
    capitalization = KeyboardCapitalization.None,
    autoCorrectEnabled = false,
    imeAction = imeAction,
    hintLocales = LocaleList("de-DE"),
)
