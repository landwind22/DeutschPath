package com.deutschpath.app.ui.lesson

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deutschpath.app.ui.common.STORAGE_HINT
import com.deutschpath.app.ui.common.openAppPermissionSettings
import com.deutschpath.core.domain.lesson.StepOutcome
import com.deutschpath.core.model.Exercise
import com.deutschpath.core.model.SttState
import com.deutschpath.core.model.TtsSpeed
import com.deutschpath.core.ui.components.ExpressiveLoadingSpinner
import com.deutschpath.core.ui.components.ExpressiveProgressBar
import com.deutschpath.core.ui.components.TactileButton
import com.deutschpath.core.ui.theme.LocalReduceMotion

private val ContentMaxWidth = 640.dp

/** Below this height a pinned bar leaves no room for the exercise, so the whole screen scrolls instead. */
private val ShortScreenHeight = 400.dp

/** The Check button alone is low, so it stays pinned on a phone held sideways. With the keyboard open it scrolls. */
private val PinnedCheckHeight = 280.dp

@Composable
fun LessonPlayerRoute(
    unitId: String,
    lessonId: String,
    onExit: () -> Unit,
    viewModel: LessonPlayerViewModel = hiltViewModel(),
) {
    LaunchedEffect(unitId, lessonId) {
        viewModel.load(unitId, lessonId)
    }
    LifecycleResumeEffect(viewModel) {
        viewModel.onResume()
        onPauseOrDispose { viewModel.onPause() }
    }

    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LessonPlayerScreen(
        state = state,
        onSpeak = viewModel::speak,
        onStartListening = viewModel::startListening,
        onFinishListening = viewModel::finishListening,
        onSubmit = viewModel::submit,
        onSkip = viewModel::skipExercise,
        onRefillHearts = viewModel::refillHearts,
        onDisableHearts = viewModel::disableHeartsAndContinue,
        onExplainAnswer = viewModel::explainCurrentAnswer,
        onPairChecked = viewModel::onPairChecked,
        onContinue = viewModel::nextOrFinish,
        onRetry = viewModel::retry,
        onExit = onExit,
    )
}

@Composable
fun LessonPlayerScreen(
    state: LessonPlayerUiState,
    onSpeak: (String, TtsSpeed) -> Unit,
    onStartListening: () -> Unit,
    onFinishListening: () -> Unit,
    onSubmit: (LessonAnswer) -> Unit,
    onSkip: () -> Unit,
    onContinue: () -> Unit,
    onExit: () -> Unit,
    onRetry: () -> Unit = {},
    onRefillHearts: () -> Unit = {},
    onDisableHearts: () -> Unit = {},
    onExplainAnswer: () -> Unit = {},
    onPairChecked: (Boolean) -> Unit = {},
) {
    var confirmingExit by rememberSaveable { mutableStateOf(false) }
    val hasProgress = state.summary == null && !state.session.isFinished &&
        (state.session.step > 0 || state.feedback != null)
    val requestExit = { if (hasProgress) confirmingExit = true else onExit() }

    BackHandler(enabled = hasProgress) { confirmingExit = true }
    if (confirmingExit && hasProgress) {
        LeaveLessonDialog(
            onStay = { confirmingExit = false },
            onLeave = {
                confirmingExit = false
                onExit()
            },
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .imePadding(),
        color = MaterialTheme.colorScheme.background,
    ) {
        val lesson = state.lesson
        val exercise = state.currentExercise
        when {
            state.problem == LessonProblem.SAVE_FAILED -> LessonMessage(
                title = "Your lesson is done, but it was not saved",
                body = STORAGE_HINT,
                actionLabel = "Try again",
                onAction = onRetry,
                onExit = onExit,
            )
            state.problem == LessonProblem.LOAD_FAILED -> LessonMessage(
                title = "This lesson did not load",
                body = "Your progress is safe.",
                actionLabel = "Try again",
                onAction = onRetry,
                onExit = onExit,
            )
            state.isLoading -> CenteredSpinner()
            lesson == null -> LessonMessage(title = "Lesson not found.", onExit = onExit)
            state.summary != null -> LessonCompleteView(lesson.title, state.summary, state.hapticsEnabled, onExit)
            lesson.exercises.isEmpty() -> LessonMessage(title = "No exercises available for this lesson.", onExit = onExit)
            exercise == null -> CenteredSpinner()
            state.heartsEnabled && state.heartsRemaining == 0 && state.feedback == null -> OutOfHeartsRecovery(
                saveFailed = state.heartsSaveFailed,
                onRefill = onRefillHearts,
                onDisableHearts = onDisableHearts,
                onExit = requestExit,
            )
            else -> ExercisePlayer(
                state = state,
                lessonTitle = lesson.title,
                exercise = exercise,
                onSpeak = onSpeak,
                onStartListening = onStartListening,
                onFinishListening = onFinishListening,
                onSubmit = onSubmit,
                onSkip = onSkip,
                onContinue = onContinue,
                onExplainAnswer = onExplainAnswer,
                onPairChecked = onPairChecked,
                onExit = requestExit,
            )
        }
    }
}

/** Everything one step shows. The outgoing step keeps its last frame while it animates away. */
private data class ExerciseFrame(
    val step: Int,
    val exercise: Exercise,
    val draft: ExerciseDraft,
    val label: String,
    val isRetry: Boolean,
    val revealed: Boolean,
)

@Composable
private fun ExercisePlayer(
    state: LessonPlayerUiState,
    lessonTitle: String,
    exercise: Exercise,
    onSpeak: (String, TtsSpeed) -> Unit,
    onStartListening: () -> Unit,
    onFinishListening: () -> Unit,
    onSubmit: (LessonAnswer) -> Unit,
    onSkip: () -> Unit,
    onContinue: () -> Unit,
    onExplainAnswer: () -> Unit,
    onPairChecked: (Boolean) -> Unit,
    onExit: () -> Unit,
) {
    val session = state.session
    val draft = key(session.step) { rememberSaveable(saver = ExerciseDraft.Saver) { ExerciseDraft() } }
    val mic = rememberMicrophone(onStartListening)
    val reduceMotion = LocalReduceMotion.current
    AnswerHaptics(state)

    val frame = ExerciseFrame(
        step = session.step,
        exercise = exercise,
        draft = draft,
        label = if (session.isRetry) lessonTitle else "${session.step + 1} of ${session.exerciseCount} · $lessonTitle",
        isRetry = session.isRetry,
        revealed = state.feedback != null,
    )

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val shortScreen = maxHeight < ShortScreenHeight
        val pinsActions = !shortScreen ||
            (!frame.revealed && maxHeight >= PinnedCheckHeight * LocalDensity.current.fontScale)
        val sheetMaxHeight = maxHeight * 0.6f
        val screenScroll = rememberScrollState()
        LaunchedEffect(session.step, frame.revealed, shortScreen) {
            if (!shortScreen) return@LaunchedEffect
            if (frame.revealed) {
                withFrameNanos { }
                screenScroll.animateScrollTo(screenScroll.maxValue)
            } else {
                screenScroll.scrollTo(0)
            }
        }

        val actions: @Composable () -> Unit = {
            LessonActions(
                state = state,
                exercise = exercise,
                draft = draft,
                mic = mic,
                sheetMaxHeight = sheetMaxHeight.takeUnless { shortScreen },
                onSpeak = onSpeak,
                onFinishListening = onFinishListening,
                onSubmit = onSubmit,
                onSkip = onSkip,
                onContinue = onContinue,
                onExplainAnswer = onExplainAnswer,
            )
        }

        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            LessonTopBar(state = state, onExit = onExit)
            AnimatedContent(
                targetState = frame,
                contentKey = { it.step },
                transitionSpec = {
                    if (reduceMotion) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        (slideInHorizontally(tween(STEP_IN_MILLIS)) { it / 6 } + fadeIn(tween(STEP_IN_MILLIS)))
                            .togetherWith(fadeOut(tween(STEP_OUT_MILLIS)))
                    }
                },
                contentAlignment = Alignment.TopCenter,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                label = "exerciseStep",
            ) { shown ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(if (shortScreen) screenScroll else rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ExerciseContent(shown, state, mic, onSpeak, onSubmit, onPairChecked)
                    if (!pinsActions && shown.step == session.step) actions()
                }
            }
            if (pinsActions) actions()
        }
    }
}

@Composable
private fun ExerciseContent(
    frame: ExerciseFrame,
    state: LessonPlayerUiState,
    mic: Microphone,
    onSpeak: (String, TtsSpeed) -> Unit,
    onSubmit: (LessonAnswer) -> Unit,
    onPairChecked: (Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = Modifier
            .widthIn(max = ContentMaxWidth)
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (frame.isRetry) PreviousMistakeChip()
        Text(
            text = frame.label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = frame.exercise.prompt,
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        ExerciseView(
            exercise = frame.exercise,
            step = frame.step,
            draft = frame.draft,
            revealed = frame.revealed,
            isSpeaking = state.isSpeaking,
            sttState = state.sttState,
            isScoring = state.isScoring,
            pronunciation = state.lastPronunciation,
            speakingTriesLeft = state.speakingTriesLeft,
            defaultSpeed = state.defaultTtsSpeed,
            onSpeak = onSpeak,
            onSubmit = onSubmit,
            onPairChecked = { isRight ->
                onPairChecked(isRight)
                if (state.hapticsEnabled) {
                    haptics.performHapticFeedback(if (isRight) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
                }
            },
        )
        val speaking = frame.exercise is Exercise.SpeakingDrill
        ErrorMessages(
            listOfNotNull(
                state.audioError,
                (state.sttState as? SttState.Error)?.message.takeIf { speaking },
                "DeutschPath cannot hear you. Allow the microphone, or skip this one.".takeIf { speaking && mic.denied },
            ),
        )
        if (speaking && mic.denied) TextButton(onClick = mic.openSettings) { Text("Open settings") }
    }
}

/** Always present and never empty-sized, because a screen reader only announces changes in a region it already knows. */
@Composable
private fun ErrorMessages(messages: List<String>) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 1.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        messages.forEach {
            Text(text = it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
    }
}

@Composable
private fun PreviousMistakeChip() {
    Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(Icons.Rounded.Replay, contentDescription = null, modifier = Modifier.size(18.dp))
            Text("Previous mistake", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun LessonTopBar(state: LessonPlayerUiState, onExit: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        IconButton(onClick = onExit, modifier = Modifier.size(48.dp)) {
            Icon(Icons.Rounded.Close, contentDescription = "Exit lesson")
        }
        ExpressiveProgressBar(progress = state.session.progress, modifier = Modifier.weight(1f))
        if (state.heartsEnabled) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier
                    .padding(end = 8.dp)
                    .semantics(mergeDescendants = true) {},
            ) {
                Icon(
                    Icons.Rounded.Favorite,
                    contentDescription = "Hearts remaining",
                    tint = MaterialTheme.colorScheme.tertiary,
                    modifier = Modifier.size(20.dp),
                )
                Text(text = "${state.heartsRemaining}", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/** The bottom of the screen: one primary action while answering, then the verdict. */
@Composable
private fun LessonActions(
    state: LessonPlayerUiState,
    exercise: Exercise,
    draft: ExerciseDraft,
    mic: Microphone,
    sheetMaxHeight: Dp?,
    onSpeak: (String, TtsSpeed) -> Unit,
    onFinishListening: () -> Unit,
    onSubmit: (LessonAnswer) -> Unit,
    onSkip: () -> Unit,
    onContinue: () -> Unit,
    onExplainAnswer: () -> Unit,
) {
    val feedback = state.feedback
    if (feedback != null) {
        FeedbackSheet(
            feedback = feedback,
            hint = exercise.grammarHint,
            step = state.session.step,
            isLast = state.session.isLastStep,
            explanation = state.answerExplanation,
            isExplaining = state.isExplaining,
            onListen = exercise.audioAnswerText()?.let { audio -> { onSpeak(audio, state.defaultTtsSpeed) } },
            onExplain = onExplainAnswer.takeIf { feedback.outcome != StepOutcome.SKIPPED },
            onContinue = onContinue,
            maxHeight = sheetMaxHeight,
        )
        return
    }
    Column(
        modifier = Modifier
            .navigationBarsPadding()
            .widthIn(max = ContentMaxWidth)
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (exercise is Exercise.SpeakingDrill) {
            val listening = state.sttState is SttState.Listening
            TactileButton(
                onClick = { if (listening) onFinishListening() else mic.start() },
                enabled = !state.isScoring,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (!state.isScoring) Icon(if (listening) Icons.Rounded.Stop else Icons.Rounded.Mic, contentDescription = null)
                Text(
                    when {
                        state.isScoring -> "Scoring…"
                        listening -> "Stop & score"
                        state.lastPronunciation != null -> "Try again"
                        else -> "Tap mic to speak"
                    },
                )
            }
        } else if (exercise !is Exercise.WordMatch) {
            val answer = draft.answerFor(exercise, state.session.step)
            TactileButton(
                onClick = { answer?.let(onSubmit) },
                enabled = answer != null,
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Check") }
        }
        val skipLabel = when (exercise) {
            is Exercise.SpeakingDrill -> "Can't speak now — skip"
            is Exercise.ListeningComprehension -> "Can't listen now — skip"
            else -> null
        }
        if (skipLabel != null) TextButton(onClick = onSkip) { Text(skipLabel) }
    }
}

private class Microphone(val denied: Boolean, val start: () -> Unit, val openSettings: () -> Unit)

@Composable
private fun rememberMicrophone(onStartListening: () -> Unit): Microphone {
    val context = LocalContext.current
    var denied by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) onStartListening()
    }
    return Microphone(
        denied = denied,
        start = {
            val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
            if (granted) {
                denied = false
                onStartListening()
            } else {
                launcher.launch(Manifest.permission.RECORD_AUDIO)
            }
        },
        openSettings = { context.openAppPermissionSettings() },
    )
}

@Composable
private fun AnswerHaptics(state: LessonPlayerUiState) {
    val haptics = LocalHapticFeedback.current
    var lastFeltStep by rememberSaveable { mutableIntStateOf(-1) }
    val outcome = state.feedback?.outcome
    LaunchedEffect(state.session.step, outcome) {
        if (outcome == null || lastFeltStep == state.session.step) return@LaunchedEffect
        lastFeltStep = state.session.step
        if (!state.hapticsEnabled) return@LaunchedEffect
        when (outcome) {
            StepOutcome.CORRECT -> haptics.performHapticFeedback(HapticFeedbackType.Confirm)
            StepOutcome.INCORRECT -> haptics.performHapticFeedback(HapticFeedbackType.Reject)
            StepOutcome.SKIPPED -> Unit
        }
    }
}

@Composable
private fun LeaveLessonDialog(onStay: () -> Unit, onLeave: () -> Unit) {
    AlertDialog(
        onDismissRequest = onStay,
        title = { Text("Leave this lesson?") },
        text = { Text("You will start it again from the first exercise.") },
        confirmButton = { Button(onClick = onStay) { Text("Keep learning") } },
        dismissButton = { TextButton(onClick = onLeave) { Text("Leave lesson") } },
    )
}

@Composable
private fun CenteredSpinner() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ExpressiveLoadingSpinner() }
}

private const val STEP_IN_MILLIS = 220
private const val STEP_OUT_MILLIS = 90
