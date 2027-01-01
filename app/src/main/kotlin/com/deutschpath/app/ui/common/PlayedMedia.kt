package com.deutschpath.app.ui.common

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.deutschpath.core.ui.theme.LocalReduceMotion

/**
 * The whole seconds of a clip that ran while it was playing, from 0. The stretch from [runStartMs] to [runEndMs] was
 * played without a jump: only the seconds that lie completely in such a stretch count.
 */
internal data class WatchedSeconds(
    val seen: Set<Int> = emptySet(),
    private val runStartMs: Long = 0L,
    private val runEndMs: Long = 0L,
) {
    /** The clip ran on to [positionMs]. However long ago the last call was, nothing in between is lost. */
    fun playedTo(positionMs: Long): WatchedSeconds {
        if (positionMs <= runEndMs) return this
        val firstWhole = ((runStartMs + 999) / 1000).toInt()
        return copy(seen = seen + (firstWhole until (positionMs / 1000).toInt()), runEndMs = positionMs)
    }

    fun jumpedTo(positionMs: Long): WatchedSeconds = copy(runStartMs = positionMs, runEndMs = positionMs)

    /** What is left to play until nine tenths of the clip's seconds were seen. */
    fun secondsLeft(durationMs: Long): Int {
        val needed = (durationMs / 1000 * 9 + 9) / 10
        return (needed.toInt() - seen.size).coerceAtLeast(0)
    }

    fun firstMissing(): Int = generateSequence(0) { it + 1 }.first { it !in seen }

    /** Whether the clip came from before [second] without a jump and is in the middle of it. */
    fun isRunningThrough(second: Int): Boolean = runStartMs <= second * 1000L && runEndMs / 1000 == second.toLong()

    companion object {
        val Saver: Saver<WatchedSeconds, Any> = listSaver(
            save = { listOf(it.runStartMs, it.runEndMs) + it.seen.map(Int::toLong) },
            restore = { saved -> WatchedSeconds(saved.drop(2).map(Long::toInt).toSet(), saved[0], saved[1]) },
        )
    }
}

/** What is left to play for the reward, and a check when nothing is. */
@Composable
internal fun GoalLine(text: String, isReached: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (isReached) Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(20.dp))
        Text(text, style = MaterialTheme.typography.titleSmall)
    }
}

/** At the end of the list, where a learner looks for the way to finish. It always leads to what is still missing. */
@Composable
internal fun KeepPlayingButton(label: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 52.dp),
    ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
        Spacer(Modifier.width(6.dp))
        Text(label)
    }
}

/**
 * Pinned below the list. With [hasAction] it takes at most half of the window and scrolls inside: with large text on a
 * phone held sideways the lines could not be read otherwise.
 */
@Composable
internal fun PinnedBar(hasAction: Boolean, content: @Composable () -> Unit) {
    val maxHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() / 2 }
    Surface(
        color = if (hasAction) MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = if (hasAction) Modifier.heightIn(max = maxHeight) else Modifier,
    ) {
        Column(
            modifier = (if (hasAction) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .navigationBarsPadding(),
        ) { content() }
    }
}

/**
 * The button that pays the reward. It comes when everything was played, and the phone says so once for this visit:
 * to the hand, and with [announcement] to a screen reader.
 */
@Composable
internal fun FinishBar(
    isReady: Boolean,
    announcement: String,
    xp: Int,
    saveError: String?,
    hapticsEnabled: Boolean,
    onFinish: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    var wasFelt by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(isReady) {
        if (isReady && !wasFelt) {
            wasFelt = true
            if (hapticsEnabled) haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        }
    }
    // There before it has anything to say, for the reason in [QuizOptions].
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .semantics {
                liveRegion = LiveRegionMode.Polite
                if (isReady) contentDescription = announcement
            },
    )
    AnimatedVisibility(
        visible = isReady,
        enter = if (LocalReduceMotion.current) {
            EnterTransition.None
        } else {
            slideInVertically(tween(SLIDE_MILLIS, easing = FastOutSlowInEasing)) { it }
        },
    ) {
        Box(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            CompleteButton(label = "Finish (+$xp XP)", saveError = saveError, onClick = onFinish)
        }
    }
}

/** The other way to the reward, for a phone that cannot play the clip or read the show. */
@Composable
internal fun WayThrough(
    text: String,
    label: String,
    saveError: String?,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.padding(vertical = 8.dp)) {
        Text(text, style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onFinish,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Text(label)
        }
        ErrorMessage(saveError, Modifier.scrollIntoViewOn(saveError))
    }
}

private const val SLIDE_MILLIS = 220
