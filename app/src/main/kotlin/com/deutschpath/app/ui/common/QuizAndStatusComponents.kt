package com.deutschpath.app.ui.common

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.deutschpath.core.model.LearnerMemoryFact
import com.deutschpath.core.ui.components.AnswerOptionCard
import com.deutschpath.core.ui.components.ExpressiveLoadingSpinner
import com.deutschpath.core.ui.components.answerOptionState

internal const val STORAGE_HINT = "Check that the phone has free storage, then try again."

/** Saved state of a finished story, episode or video, so that its result page comes back after process death. */
internal const val KEY_EARNED_XP = "earned_xp"

internal fun count(number: Int, noun: String): String = if (number == 1) "1 $noun" else "$number ${noun}s"

/** The key of a remembered fact in words: "Home town" for `home_town`. */
internal val LearnerMemoryFact.label: String
    get() = factKey.replace('_', ' ').replaceFirstChar { it.uppercaseChar() }

internal val LearnerMemoryFact.sentence: String get() = "$label: $factValue"

/**
 * The options of one story, radio or video question. The first pick is final and reveals the right option.
 * [onAnswer] plays its sound.
 */
@Composable
internal fun QuizOptions(
    options: List<String>,
    correctIndex: Int,
    explanation: String,
    pickedIndex: Int?,
    hapticsEnabled: Boolean,
    onPick: (Int) -> Unit,
    onAnswer: (isCorrect: Boolean) -> Unit,
    order: List<Int> = options.indices.toList(),
) {
    val haptics = LocalHapticFeedback.current
    Column(
        modifier = Modifier.selectableGroup(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        order.forEach { index ->
            AnswerOptionCard(
                text = options[index],
                state = answerOptionState(
                    index = index,
                    selectedIndex = pickedIndex ?: -1,
                    correctIndex = correctIndex,
                    revealed = pickedIndex != null,
                ),
                onClick = {
                    val isCorrect = index == correctIndex
                    if (hapticsEnabled) {
                        haptics.performHapticFeedback(if (isCorrect) HapticFeedbackType.Confirm else HapticFeedbackType.Reject)
                    }
                    onAnswer(isCorrect)
                    onPick(index)
                },
            )
        }
    }
    // Present and not empty before the pick: a screen reader announces only changes in a region it already knows,
    // and Compose leaves nodes without a size out of the accessibility tree.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 1.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (pickedIndex != null) {
            Text(
                if (pickedIndex == correctIndex) "Correct!" else "Not quite. Correct answer: ${options[correctIndex]}",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(explanation, style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Something failed. Pinned below the content, so it shows wherever the learner has scrolled to. */
@Composable
internal fun ErrorBar(message: String?) {
    ErrorMessage(message, Modifier.navigationBarsPadding(), PaddingValues(horizontal = 16.dp, vertical = 8.dp))
}

/** An error beside the thing that failed. Keep it on the page without a message too, for the reason in [QuizOptions]. */
@Composable
internal fun ErrorMessage(
    message: String?,
    modifier: Modifier = Modifier,
    margin: PaddingValues = PaddingValues(top = 8.dp),
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 1.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
    ) {
        if (message != null) {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.errorContainer,
                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier
                    .padding(margin)
                    .fillMaxWidth(),
            ) {
                Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(12.dp))
            }
        }
    }
}

/**
 * Scrolls to this element when it appears and each time [key] changes. Without a key it stays where it is.
 * Where this element and [butKeep] do not both fit, [butKeep] is the one that is whole.
 */
@Composable
internal fun Modifier.scrollIntoViewOn(key: Any?, butKeep: BringIntoViewRequester? = null): Modifier {
    val place = remember { BringIntoViewRequester() }
    LaunchedEffect(key) {
        if (key != null) {
            withFrameNanos {} // The new content has its size from the next frame on.
            place.bringIntoView()
            butKeep?.bringIntoView()
        }
    }
    return bringIntoViewRequester(place)
}

/** The last button of a story, episode or video. A failed save shows under it and scrolls into view. */
@Composable
internal fun CompleteButton(
    label: String,
    saveError: String?,
    onClick: () -> Unit,
    enabled: Boolean = true,
) {
    Column {
        Button(
            onClick = onClick,
            enabled = enabled,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp),
        ) {
            Icon(Icons.Rounded.CheckCircle, contentDescription = null)
            Spacer(Modifier.width(6.dp))
            Text(label)
        }
        ErrorMessage(saveError, Modifier.scrollIntoViewOn(saveError))
    }
}

/** What a finished story, episode or video earned. */
@Composable
internal fun CompletedView(xpEarned: Int, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val praise = "Gut gemacht! +$xpEarned XP"
    Column(
        modifier = modifier
            .fillMaxSize()
            .semantics { paneTitle = praise }
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Icon(
            Icons.Rounded.EmojiEvents,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(64.dp),
        )
        Text(
            praise,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.semantics { heading() },
        )
        Button(
            onClick = onDone,
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 52.dp),
        ) {
            Text("Finish")
        }
    }
}

@Composable
internal fun CenteredSpinner() {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ExpressiveLoadingSpinner() }
}

@Composable
internal fun ContentNotFound(title: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
            Text(
                "It may belong to a content pack that is not installed.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick = onBack,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp),
            ) {
                Text("Go back")
            }
        }
    }
}

/** Asks before something is deleted or replaced. */
@Composable
internal fun ConfirmDialog(
    title: String,
    text: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text, modifier = Modifier.verticalScroll(rememberScrollState())) },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
    )
}
