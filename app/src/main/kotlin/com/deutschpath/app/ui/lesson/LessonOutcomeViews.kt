package com.deutschpath.app.ui.lesson

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.deutschpath.app.ui.common.CelebrationTrophy
import com.deutschpath.app.ui.common.ErrorBar
import com.deutschpath.app.ui.common.STORAGE_HINT
import com.deutschpath.app.ui.common.easedReveal
import com.deutschpath.app.ui.common.rememberCelebration
import com.deutschpath.core.domain.lesson.StepOutcome
import com.deutschpath.core.model.AnswerExplanation
import com.deutschpath.core.ui.components.TactileButton
import com.deutschpath.core.ui.theme.LocalDeutschPathColors
import com.deutschpath.core.ui.theme.LocalReduceMotion
import kotlin.math.roundToInt

private data class VerdictStyle(
    val container: Color,
    val content: Color,
    val action: Color,
    val onAction: Color,
    val icon: ImageVector,
)

@Composable
private fun verdictStyle(outcome: StepOutcome): VerdictStyle {
    val scheme = MaterialTheme.colorScheme
    val semantic = LocalDeutschPathColors.current
    return when (outcome) {
        StepOutcome.CORRECT -> VerdictStyle(
            semantic.successContainer, semantic.onSuccessContainer, semantic.success, semantic.onSuccess, Icons.Rounded.CheckCircle,
        )
        StepOutcome.INCORRECT -> VerdictStyle(
            scheme.errorContainer, scheme.onErrorContainer, scheme.error, scheme.onError, Icons.Rounded.Info,
        )
        StepOutcome.SKIPPED -> VerdictStyle(
            scheme.surfaceContainerHigh, scheme.onSurface, scheme.primary, scheme.onPrimary, Icons.Rounded.Info,
        )
    }
}

/**
 * @param hint the exercise's own hint. It leaves the note when the explanation takes it over
 * @param maxHeight caps the sheet and scrolls its text; null when the screen around it already scrolls
 */
@Composable
internal fun FeedbackSheet(
    feedback: LessonFeedback,
    hint: String,
    step: Int,
    isLast: Boolean,
    explanation: AnswerExplanation?,
    isExplaining: Boolean,
    onListen: (() -> Unit)?,
    onExplain: (() -> Unit)?,
    onContinue: () -> Unit,
    maxHeight: Dp?,
) {
    val style = verdictStyle(feedback.outcome)
    val reduceMotion = LocalReduceMotion.current
    val visible = remember(step) { MutableTransitionState(reduceMotion).apply { targetState = true } }
    AnimatedVisibility(
        visibleState = visible,
        enter = if (reduceMotion) EnterTransition.None else slideInVertically(tween(SHEET_MILLIS, easing = FastOutSlowInEasing)) { it },
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxHeight ?: Dp.Unspecified)
                .semantics {
                    // A pane is read out when it appears. A live region would only announce later changes.
                    paneTitle = listOfNotNull(feedback.title, feedback.solution?.let { "${feedback.solutionLabel} $it" })
                        .joinToString(". ")
                },
            shape = MaterialTheme.shapes.large.copy(
                bottomStart = CornerSize(0.dp),
                bottomEnd = CornerSize(0.dp),
            ),
            color = style.container,
            contentColor = style.content,
        ) {
            Column(
                modifier = Modifier
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier
                        // Without a height limit there is nothing to share, and a weight leaves the text no height at all.
                        .then(if (maxHeight != null) Modifier.weight(1f, fill = false) else Modifier)
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .then(if (maxHeight != null) Modifier.verticalScroll(rememberScrollState()) else Modifier),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    VerdictHeader(feedback, style.icon, onListen)
                    val isHintExplained = explanation != null && hint in explanation.whyRuleApplies
                    val note = if (isHintExplained) feedback.note.replace(hint, "").trim() else feedback.note
                    if (note.isNotBlank()) {
                        Text(text = note, style = MaterialTheme.typography.bodyLarge)
                    }
                    when {
                        explanation != null -> ExplanationCard(explanation, feedback.solution)
                        onExplain != null -> OutlinedButton(
                            onClick = onExplain,
                            enabled = !isExplaining,
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = style.content,
                                disabledContentColor = style.content,
                            ),
                        ) {
                            Icon(Icons.Rounded.Lightbulb, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(8.dp))
                            Text(if (isExplaining) "Analyzing grammar..." else "Explain My Answer")
                        }
                    }
                }
                TactileButton(
                    onClick = onContinue,
                    containerColor = style.action,
                    contentColor = style.onAction,
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth(),
                ) { Text(if (isLast) "Finish lesson" else "Continue") }
            }
        }
    }
}

@Composable
private fun VerdictHeader(feedback: LessonFeedback, icon: ImageVector, onListen: (() -> Unit)?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .semantics(mergeDescendants = true) {},
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(28.dp))
                Text(
                    text = feedback.title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
            }
            feedback.comboMilestone?.let { combo ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null, modifier = Modifier.size(20.dp))
                    Text("$combo in a row!", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }
            }
            feedback.solution?.let { solution ->
                Text(feedback.solutionLabel, style = MaterialTheme.typography.labelLarge)
                Text(solution, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
        if (onListen != null) {
            IconButton(onClick = onListen, modifier = Modifier.size(48.dp)) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Listen to answer")
            }
        }
    }
}

@Composable
private fun ExplanationCard(explanation: AnswerExplanation, solution: String?) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { paneTitle = "Explanation: ${explanation.ruleName}" },
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(explanation.ruleName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(explanation.whyRuleApplies, style = MaterialTheme.typography.bodyMedium)
            if (listOfNotNull(solution, explanation.whyRuleApplies).none { explanation.targetExample in it }) {
                Text(
                    text = "Example: ${explanation.targetExample}",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Text(
                text = "Tip: ${explanation.memoryTip}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** A scrolling message with its actions pinned below, so large text never pushes a button off the screen. */
@Composable
private fun PinnedActionScreen(
    actions: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) { content() }
        Column(
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth()
                .padding(top = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) { actions() }
    }
}

@Composable
private fun ScreenTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.headlineMedium,
        textAlign = TextAlign.Center,
        modifier = Modifier.semantics { heading() },
    )
}

@Composable
private fun ScreenBody(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        textAlign = TextAlign.Center,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun LessonMessage(
    title: String,
    onExit: () -> Unit,
    body: String? = null,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    PinnedActionScreen(
        actions = {
            if (actionLabel != null) {
                TactileButton(onClick = onAction, modifier = Modifier.fillMaxWidth()) { Text(actionLabel) }
                TextButton(onClick = onExit) { Text("Back to path") }
            } else {
                TactileButton(onClick = onExit, modifier = Modifier.fillMaxWidth()) { Text("Back to path") }
            }
        },
    ) {
        ScreenTitle(title)
        body?.let { ScreenBody(it) }
    }
}

@Composable
internal fun OutOfHeartsRecovery(
    saveFailed: Boolean,
    onRefill: () -> Unit,
    onDisableHearts: () -> Unit,
    onExit: () -> Unit,
) {
    PinnedActionScreen(
        actions = {
            TactileButton(onClick = onRefill, modifier = Modifier.fillMaxWidth()) { Text("Refill Hearts (5)") }
            OutlinedButton(onClick = onDisableHearts, modifier = Modifier.fillMaxWidth()) { Text("Continue without Hearts") }
            TextButton(onClick = onExit) { Text("Back to path") }
        },
    ) {
        Icon(
            imageVector = Icons.Rounded.Favorite,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(64.dp),
        )
        ScreenTitle("Out of Hearts")
        ScreenBody("Refill your hearts to continue right away, or turn hearts off for unlimited practice. Both are free.")
        ErrorBar(if (saveFailed) "That was not saved. $STORAGE_HINT" else null)
    }
}

@Composable
internal fun LessonCompleteView(
    lessonTitle: String,
    summary: LessonSummary,
    hapticsEnabled: Boolean,
    onDone: () -> Unit,
) {
    val reveal = rememberCelebration(hapticsEnabled)
    PinnedActionScreen(
        actions = { TactileButton(onClick = onDone, modifier = Modifier.fillMaxWidth()) { Text("Back to path") } },
    ) {
        CelebrationTrophy(reveal)
        ScreenTitle(if (summary.accuracyPercent == 100) "Perfekt!" else "Lektion geschafft!")
        ScreenBody(if (summary.accuracyPercent == 100) "$lessonTitle, without a single mistake" else lessonTitle)
        if (summary.streakExtended) StreakBanner(summary.streakDays)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            maxItemsInEachRow = 2,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val stat = Modifier.weight(1f)
            SummaryStat("XP earned", "+${(summary.xpEarned * easedReveal(reveal())).roundToInt()}", modifier = stat, spokenValue = "+${summary.xpEarned}")
            SummaryStat("Accuracy", "${summary.accuracyPercent}%", modifier = stat)
            SummaryStat("Time", formatDuration(summary.activeSeconds), modifier = stat)
            SummaryStat("Best run", "${summary.bestCombo} in a row", modifier = stat)
        }
        if (summary.wordsToReview > 0) {
            val words = if (summary.wordsToReview == 1) "1 tricky word is" else "${summary.wordsToReview} tricky words are"
            ScreenBody("$words ready in today's review.")
        }
        summary.newlyUnlocked.forEach { achievement ->
            Text(
                text = "Unlocked: ${achievement.title}",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
private fun StreakBanner(days: Int) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = LocalDeutschPathColors.current.warningContainer,
        contentColor = LocalDeutschPathColors.current.onWarningContainer,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Rounded.LocalFireDepartment, contentDescription = null)
            Text(
                text = if (days == 1) "Your streak starts today!" else "$days-day streak!",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun SummaryStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    spokenValue: String = value,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = 12.dp, vertical = 14.dp)
                .clearAndSetSemantics { contentDescription = "$label: $spokenValue" },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun formatDuration(seconds: Long): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"

private const val SHEET_MILLIS = 220
