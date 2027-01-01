package com.deutschpath.app.ui.lesson

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.deutschpath.app.ui.common.germanKeyboardOptions
import com.deutschpath.app.ui.common.insertAtCursor
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.PronunciationResult
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.ui.components.AnswerOptionCard
import com.deutschpath.core.ui.components.AnswerOptionState
import com.deutschpath.core.ui.components.AudioControlsRow
import com.deutschpath.core.ui.components.GermanUmlautToolbar
import com.deutschpath.core.ui.components.LiveWaveformMeter
import com.deutschpath.core.ui.components.PronunciationFeedbackCard
import com.deutschpath.core.ui.components.TactileTile
import com.deutschpath.core.ui.components.answerOptionState
import kotlin.random.Random

internal const val GAP = "___"

/** The learner's unsubmitted answer for one step. It survives rotation and process death. */
@Stable
internal class ExerciseDraft(
    selectedOption: Int = -1,
    text: TextFieldValue = TextFieldValue(),
    placedTokens: List<Int> = emptyList(),
    matchedPairs: List<Int> = emptyList(),
    mistakes: Int = 0,
) {
    var selectedOption by mutableIntStateOf(selectedOption)
    var text by mutableStateOf(text)
    val placedTokens = mutableStateListOf<Int>().apply { addAll(placedTokens) }
    val matchedPairs = mutableStateListOf<Int>().apply { addAll(matchedPairs) }
    var mistakes by mutableIntStateOf(mistakes)

    /** The answer to check, or null while the exercise is still incomplete. */
    fun answerFor(exercise: Exercise, step: Int): LessonAnswer? = when (exercise) {
        is Exercise.MultipleChoice, is Exercise.ListeningComprehension ->
            LessonAnswer.Option(selectedOption).takeIf { selectedOption >= 0 }
        is Exercise.FillInTheBlank -> LessonAnswer.Text(text.text).takeIf { text.text.isNotBlank() }
        is Exercise.SentenceBuild -> {
            val bank = exercise.wordBank(step)
            LessonAnswer.Tokens(placedTokens.map { bank[it] }).takeIf { placedTokens.isNotEmpty() }
        }
        is Exercise.WordMatch -> LessonAnswer.Pairs(mistakes).takeIf { matchedPairs.size == exercise.pairs.size }
        is Exercise.SpeakingDrill -> null
    }

    companion object {
        val Saver = listSaver<ExerciseDraft, Any>(
            save = {
                listOf(
                    it.selectedOption,
                    it.text.text,
                    it.text.selection.start,
                    it.placedTokens.toIntArray(),
                    it.matchedPairs.toIntArray(),
                    it.mistakes,
                )
            },
            restore = {
                val text = it[1] as String
                ExerciseDraft(
                    selectedOption = it[0] as Int,
                    text = TextFieldValue(text, TextRange((it[2] as Int).coerceAtMost(text.length))),
                    placedTokens = (it[3] as IntArray).toList(),
                    matchedPairs = (it[4] as IntArray).toList(),
                    mistakes = it[5] as Int,
                )
            },
        )
    }
}

/** Most of these clips read the correct option aloud. They play from the feedback sheet instead. */
private val Exercise.MultipleChoice.audioGivesAnswerAway: Boolean
    get() = germanAudioText.orEmpty().contains(options[correctIndex].trim('.', '!', '?', ' '), ignoreCase = true)

/** Each step gets its own order, so a repeated exercise cannot be answered by position. */
private fun Exercise.orderSeed(step: Int, salt: String = ""): Random = Random("$id$salt".hashCode() + step)

internal fun Exercise.SentenceBuild.wordBank(step: Int): List<String> =
    (targetGermanTokens + distractorTokens).shuffled(orderSeed(step))

@Composable
internal fun ExerciseView(
    exercise: Exercise,
    step: Int,
    draft: ExerciseDraft,
    revealed: Boolean,
    isSpeaking: Boolean,
    sttState: SttState,
    isScoring: Boolean,
    pronunciation: PronunciationResult?,
    speakingTriesLeft: Int,
    defaultSpeed: TtsSpeed,
    onSpeak: (String, TtsSpeed) -> Unit,
    onSubmit: (LessonAnswer) -> Unit,
    onPairChecked: (Boolean) -> Unit,
) {
    when (exercise) {
        is Exercise.MultipleChoice -> {
            exercise.germanAudioText?.takeUnless { exercise.audioGivesAnswerAway }?.let { audio ->
                AudioControlsRow(
                    onPlayNormal = { onSpeak(audio, defaultSpeed) },
                    onPlaySlow = { onSpeak(audio, TtsSpeed.SLOW) },
                    isPlaying = isSpeaking,
                )
            }
            OptionList(exercise.options, exercise.correctIndex, exercise, step, draft, revealed)
        }
        is Exercise.ListeningComprehension -> {
            LaunchedEffect(step) {
                if (!revealed) onSpeak(exercise.audioGerman, defaultSpeed)
            }
            PromptCard {
                AudioControlsRow(
                    onPlayNormal = { onSpeak(exercise.audioGerman, defaultSpeed) },
                    onPlaySlow = { onSpeak(exercise.audioGerman, TtsSpeed.SLOW) },
                    isPlaying = isSpeaking,
                )
                Text(text = exercise.englishQuestion, style = MaterialTheme.typography.titleMedium)
            }
            OptionList(exercise.options, exercise.correctIndex, exercise, step, draft, revealed)
        }
        is Exercise.FillInTheBlank -> FillInBlankView(exercise, step, draft, revealed, onSubmit)
        is Exercise.SentenceBuild -> SentenceBuildView(exercise, step, draft, revealed)
        is Exercise.WordMatch -> WordMatchView(exercise, step, draft, revealed, onSubmit, onPairChecked)
        is Exercise.SpeakingDrill -> SpeakingView(
            exercise = exercise,
            isSpeaking = isSpeaking,
            sttState = sttState,
            isScoring = isScoring,
            pronunciation = pronunciation,
            triesLeft = speakingTriesLeft,
            revealed = revealed,
            defaultSpeed = defaultSpeed,
            onSpeak = onSpeak,
        )
    }
}

@Composable
private fun PromptCard(content: @Composable () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            content()
        }
    }
}

@Composable
private fun OptionList(
    options: List<String>,
    correctIndex: Int,
    exercise: Exercise,
    step: Int,
    draft: ExerciseDraft,
    revealed: Boolean,
) {
    val order = remember(exercise.id, step) { options.indices.shuffled(exercise.orderSeed(step)) }
    Column(modifier = Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        order.forEach { index ->
            AnswerOptionCard(
                text = options[index],
                state = answerOptionState(index, draft.selectedOption, correctIndex, revealed),
                onClick = { draft.selectedOption = index },
            )
        }
    }
}

@Composable
private fun FillInBlankView(
    exercise: Exercise.FillInTheBlank,
    step: Int,
    draft: ExerciseDraft,
    revealed: Boolean,
    onSubmit: (LessonAnswer) -> Unit,
) {
    PromptCard {
        Text(
            text = buildAnnotatedString {
                val typed = draft.text.text.trim()
                append(exercise.sentenceTemplate.substringBefore(GAP))
                if (typed.isEmpty()) {
                    append(GAP)
                } else {
                    withStyle(
                        SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline),
                    ) { append(typed) }
                }
                append(exercise.sentenceTemplate.substringAfter(GAP, ""))
            },
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text = exercise.translation,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (exercise.hintsAreChoices) {
        val choices = remember(exercise.id, step) { exercise.wordHints.shuffled(exercise.orderSeed(step)) }
        FlowRow(
            modifier = Modifier.selectableGroup(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            choices.forEach { choice ->
                WordChip(
                    text = choice,
                    selected = draft.text.text == choice,
                    enabled = !revealed,
                    role = Role.RadioButton,
                    onClick = { draft.text = TextFieldValue(choice, TextRange(choice.length)) },
                )
            }
        }
        return
    }
    if (exercise.wordHints.isNotEmpty()) {
        Text(
            text = "Hint: ${exercise.wordHints.joinToString(" · ")}",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    OutlinedTextField(
        value = draft.text,
        onValueChange = { draft.text = it },
        label = { Text("German word") },
        singleLine = true,
        readOnly = revealed,
        keyboardOptions = germanKeyboardOptions(ImeAction.Done),
        keyboardActions = KeyboardActions(
            onDone = { draft.answerFor(exercise, step)?.let(onSubmit) },
        ),
        modifier = Modifier.fillMaxWidth(),
    )
    if (!revealed) {
        GermanUmlautToolbar(onInsertChar = { draft.text = draft.text.insertAtCursor(it) })
    }
}

@Composable
private fun WordChip(text: String, selected: Boolean, enabled: Boolean, role: Role = Role.Button, onClick: () -> Unit) {
    TactileTile(
        text = text,
        state = when {
            selected -> AnswerOptionState.SELECTED
            enabled -> AnswerOptionState.IDLE
            else -> AnswerOptionState.DIMMED
        },
        enabled = enabled,
        role = role,
        onClick = onClick,
    )
}

@Composable
private fun SentenceBuildView(
    exercise: Exercise.SentenceBuild,
    step: Int,
    draft: ExerciseDraft,
    revealed: Boolean,
) {
    val bank = remember(exercise.id, step) { exercise.wordBank(step) }
    if (!exercise.prompt.contains(exercise.englishPrompt.trimEnd('.', '!', '?'), ignoreCase = true)) {
        Text(
            text = "\"${exercise.englishPrompt}\"",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 84.dp),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        FlowRow(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (draft.placedTokens.isEmpty()) {
                Text(
                    text = "Tap words below to build the German sentence",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(8.dp),
                )
            }
            draft.placedTokens.forEach { index ->
                WordChip(
                    text = bank[index],
                    selected = true,
                    enabled = !revealed,
                    onClick = { draft.placedTokens.remove(index) },
                )
            }
        }
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        bank.forEachIndexed { index, token ->
            WordChip(
                text = token,
                selected = false,
                enabled = !revealed && index !in draft.placedTokens,
                onClick = { if (index !in draft.placedTokens) draft.placedTokens += index },
            )
        }
    }
}

@Composable
private fun WordMatchView(
    exercise: Exercise.WordMatch,
    step: Int,
    draft: ExerciseDraft,
    revealed: Boolean,
    onSubmit: (LessonAnswer) -> Unit,
    onPairChecked: (Boolean) -> Unit,
) {
    val pairs = exercise.pairs
    val germanOrder = remember(exercise.id, step) { pairs.indices.shuffled(exercise.orderSeed(step, "_de")) }
    val englishOrder = remember(exercise.id, step) { pairs.indices.shuffled(exercise.orderSeed(step, "_en")) }
    var pickedGerman by remember(step) { mutableIntStateOf(-1) }
    var pickedEnglish by remember(step) { mutableIntStateOf(-1) }
    var wrongPair by remember(step) { mutableStateOf<Pair<Int, Int>?>(null) }

    fun resolve() {
        val german = pickedGerman
        val english = pickedEnglish
        if (german < 0 || english < 0) return
        pickedGerman = -1
        pickedEnglish = -1
        if (german == english) {
            draft.matchedPairs += german
            val answer = draft.answerFor(exercise, step)
            if (answer != null) onSubmit(answer) else onPairChecked(true)
        } else {
            wrongPair = german to english
            draft.mistakes++
            onPairChecked(false)
        }
    }

    Text(
        text = if (wrongPair != null) "Not a match — try another pair." else "Tap a word, then its meaning.",
        style = MaterialTheme.typography.labelLarge,
        color = if (wrongPair != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            germanOrder.forEach { index ->
                MatchTile(
                    text = pairs[index].german,
                    matched = index in draft.matchedPairs,
                    selected = pickedGerman == index,
                    wrong = wrongPair?.first == index,
                    enabled = !revealed,
                    onClick = {
                        wrongPair = null
                        pickedGerman = index
                        resolve()
                    },
                )
            }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            englishOrder.forEach { index ->
                MatchTile(
                    text = pairs[index].english,
                    matched = index in draft.matchedPairs,
                    selected = pickedEnglish == index,
                    wrong = wrongPair?.second == index,
                    enabled = !revealed,
                    onClick = {
                        wrongPair = null
                        pickedEnglish = index
                        resolve()
                    },
                )
            }
        }
    }
}

@Composable
private fun MatchTile(
    text: String,
    matched: Boolean,
    selected: Boolean,
    wrong: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    TactileTile(
        text = text,
        state = when {
            wrong -> AnswerOptionState.INCORRECT
            matched -> AnswerOptionState.CORRECT
            selected -> AnswerOptionState.SELECTED
            else -> AnswerOptionState.IDLE
        },
        enabled = enabled && !matched,
        stateLabel = if (matched) "Matched" else "Not a match".takeIf { wrong },
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp),
    )
}

@Composable
private fun SpeakingView(
    exercise: Exercise.SpeakingDrill,
    isSpeaking: Boolean,
    sttState: SttState,
    isScoring: Boolean,
    pronunciation: PronunciationResult?,
    triesLeft: Int,
    revealed: Boolean,
    defaultSpeed: TtsSpeed,
    onSpeak: (String, TtsSpeed) -> Unit,
) {
    val listening = sttState as? SttState.Listening
    PromptCard {
        Text(exercise.targetGerman, style = MaterialTheme.typography.headlineSmall)
        Text(
            text = exercise.ipaHint,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = exercise.englishMeaning,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = exercise.phoneticFocus,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.secondary,
        )
        AudioControlsRow(
            onPlayNormal = { onSpeak(exercise.targetGerman, defaultSpeed) },
            onPlaySlow = { onSpeak(exercise.targetGerman, TtsSpeed.SLOW) },
            isPlaying = isSpeaking,
        )
    }
    if (listening != null || pronunciation == null) {
        LiveWaveformMeter(
            rmsLevel = ((listening?.rmsDb ?: 0f) / 10f).coerceIn(0f, 1f),
            isRecording = listening != null && !isScoring,
        )
    }
    val status = when {
        isScoring -> "Checking what you said…"
        listening != null && listening.partialText.isNotBlank() -> "Hearing: \"${listening.partialText}\""
        listening != null -> "Listening… say the phrase aloud."
        pronunciation != null && !revealed ->
            "Give it another go. " + if (triesLeft == 1) "Last try." else "$triesLeft tries left."
        else -> null
    }
    Text(
        text = status.orEmpty(),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
    if (listening == null && pronunciation != null) {
        PronunciationFeedbackCard(result = pronunciation)
    }
}

/** The full German sentence behind an exercise, for the Listen button on the feedback sheet. */
internal fun Exercise.audioAnswerText(): String? = when (this) {
    is Exercise.MultipleChoice -> germanAudioText
    is Exercise.ListeningComprehension -> audioGerman
    is Exercise.FillInTheBlank -> sentenceTemplate.replace(GAP, blankAnswer)
    is Exercise.SentenceBuild -> targetGermanTokens.joinToString(" ")
    is Exercise.SpeakingDrill -> targetGerman
    is Exercise.WordMatch -> null
}
