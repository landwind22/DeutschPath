package com.deutschpath.core.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.SlowMotionVideo
import androidx.compose.material.icons.rounded.TipsAndUpdates
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.deutschpath.core.model.CefrEstimate
import com.deutschpath.core.model.GrammarTable
import com.deutschpath.core.model.GrammaticalGender
import com.deutschpath.core.model.PronunciationResult
import com.deutschpath.core.model.WordMatchStatus
import com.deutschpath.core.ui.theme.LocalDeutschPathColors
import com.deutschpath.core.ui.theme.LocalReduceMotion
import java.util.Locale
import kotlin.math.sin

private fun count(number: Int, noun: String): String = if (number == 1) "1 $noun" else "$number ${noun}s"

@Composable
fun GenderPill(
    gender: GrammaticalGender,
    modifier: Modifier = Modifier,
) {
    if (gender == GrammaticalGender.NONE) return
    val semantic = LocalDeutschPathColors.current
    val (bg, fg) = when (gender) {
        GrammaticalGender.DER -> semantic.derContainer to semantic.onDerContainer
        GrammaticalGender.DIE -> semantic.dieContainer to semantic.onDieContainer
        GrammaticalGender.DAS -> semantic.dasContainer to semantic.onDasContainer
        GrammaticalGender.NONE -> return
    }
    Surface(
        modifier = modifier.semantics {
            contentDescription = "${gender.label} article ${gender.article}"
        },
        color = bg,
        contentColor = fg,
        shape = RoundedCornerShape(999.dp),
    ) {
        Text(
            text = gender.article,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
fun AudioControlsRow(
    onPlayNormal: () -> Unit,
    onPlaySlow: () -> Unit,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    normalLabel: String = "Listen",
    slowLabel: String = "Slow 0.7x",
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledTonalButton(
            onClick = onPlayNormal,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(if (isPlaying) "Playing..." else normalLabel)
        }
        OutlinedButton(
            onClick = onPlaySlow,
            modifier = Modifier.defaultMinSize(minHeight = 48.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.SlowMotionVideo,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text(slowLabel)
        }
    }
}

@Composable
fun GermanUmlautToolbar(
    onInsertChar: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val chars = listOf("ä", "ö", "ü", "ß", "Ä", "Ö", "Ü")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        chars.forEach { ch ->
            Surface(
                onClick = { onInsertChar(ch) },
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .semantics { contentDescription = "Insert German character $ch" },
                shape = MaterialTheme.shapes.small,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text(
                        text = ch,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
fun GrammarParadigmTable(
    table: GrammarTable,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = table.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = table.caption,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
            ) {
                val colWidth = if (table.headers.size <= 3) 128.dp else 104.dp
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer)
                        .padding(vertical = 10.dp, horizontal = 8.dp),
                ) {
                    table.headers.forEach { header ->
                        Text(
                            text = header,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .width(colWidth)
                                .padding(horizontal = 6.dp),
                        )
                    }
                }
                table.rows.forEachIndexed { idx, row ->
                    val bg = if (idx % 2 == 0) {
                        MaterialTheme.colorScheme.surfaceContainerLowest
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    }
                    Row(
                        modifier = Modifier
                            .background(bg)
                            .padding(vertical = 10.dp, horizontal = 8.dp),
                    ) {
                        row.forEachIndexed { cellIdx, cell ->
                            Text(
                                text = cell,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (cellIdx == 0) FontWeight.SemiBold else FontWeight.Normal,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .width(colWidth)
                                    .padding(horizontal = 6.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PronunciationFeedbackCard(
    result: PronunciationResult,
    modifier: Modifier = Modifier,
) {
    val semantic = LocalDeutschPathColors.current
    val scoreColor = when {
        result.score >= 85 -> semantic.success
        result.score >= 60 -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.error
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.size(64.dp)) {
                    CircularProgressIndicator(
                        progress = { result.score / 100f },
                        modifier = Modifier.size(64.dp),
                        color = scoreColor,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        strokeWidth = 6.dp,
                    )
                    Text(
                        text = "${result.score}%",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            result.score >= 90 -> "Ausgezeichnet!"
                            result.score >= 75 -> "Sehr gut — keep going"
                            result.score >= 50 -> "Good attempt — refine sounds"
                            else -> "Try once more slowly"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.semantics { heading() },
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (result.transcript.isBlank()) {
                            "Heard: (nothing detected)"
                        } else {
                            "Heard: \"${result.transcript}\""
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            if (result.wordFeedback.isNotEmpty()) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    result.wordFeedback.forEach { wf ->
                        val (bg, fg, icon) = when (wf.status) {
                            WordMatchStatus.MATCH -> Triple(
                                semantic.successContainer,
                                semantic.onSuccessContainer,
                                Icons.Rounded.CheckCircle,
                            )
                            WordMatchStatus.CLOSE_PHONETIC -> Triple(
                                semantic.warningContainer,
                                semantic.onWarningContainer,
                                Icons.Rounded.TipsAndUpdates,
                            )
                            WordMatchStatus.MISSED, WordMatchStatus.EXTRA -> Triple(
                                MaterialTheme.colorScheme.errorContainer,
                                MaterialTheme.colorScheme.onErrorContainer,
                                Icons.Rounded.ErrorOutline,
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = bg,
                            contentColor = fg,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(14.dp))
                                Text(
                                    text = if (wf.status == WordMatchStatus.EXTRA) "+${wf.spoken}" else wf.expected,
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        }
                    }
                }
            }

            if (result.wordTimestamps.isNotEmpty()) {
                val startSec = result.wordTimestamps.minOf { it.startSeconds }
                val endSec = result.wordTimestamps.maxOf { it.endSeconds }
                val durationSec = (endSec - startSec).coerceAtLeast(0.0)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${count(result.wordTimestamps.size, "timed word")} · ${String.format(Locale.ROOT, "%.1f", durationSec)}s",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        result.wordTimestamps.forEach { wt ->
                            val wordDuration = (wt.endSeconds - wt.startSeconds).coerceAtLeast(0.0)
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                                contentColor = MaterialTheme.colorScheme.onSurface,
                            ) {
                                Text(
                                    text = "${wt.word} ${String.format(Locale.ROOT, "%.2fs", wordDuration)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                        }
                    }
                }
            }

            result.tips.forEach { tip ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TipsAndUpdates,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier
                            .padding(top = 2.dp)
                            .size(16.dp),
                    )
                    Text(
                        text = tip,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
fun LiveWaveformMeter(
    rmsLevel: Float,
    isRecording: Boolean,
    modifier: Modifier = Modifier,
) {
    val clamped = rmsLevel.coerceIn(0f, 1f)
    val reduceMotion = LocalReduceMotion.current
    val animatedLevel = animateFloatAsState(
        targetValue = if (isRecording) clamped else 0f,
        animationSpec = if (reduceMotion) snap() else spring(stiffness = Spring.StiffnessMedium),
        label = "waveLevel",
    )
    val barColor = if (isRecording) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics {
                contentDescription = if (isRecording) "Recording audio level meter active" else "Audio meter idle"
            },
    ) {
        val level = animatedLevel.value
        val barWidth = 6.dp.toPx()
        val step = 12.dp.toPx()
        val startX = (size.width - (WAVE_BARS * step - (step - barWidth))) / 2
        repeat(WAVE_BARS) { i ->
            val wave = ((sin(i * 0.9 + level * 6.0) + 1.0) * 0.5).toFloat()
            val fraction = when {
                !isRecording -> 0.18f
                reduceMotion -> 0.28f + level * 0.62f
                else -> (0.2f + level * 0.65f * wave + 0.15f * wave).coerceIn(0.18f, 1f)
            }
            val barHeight = 40.dp.toPx() * fraction
            drawRoundRect(
                color = barColor,
                topLeft = Offset(startX + i * step, (size.height - barHeight) / 2),
                size = Size(barWidth, barHeight),
                cornerRadius = CornerRadius(barWidth / 2),
            )
        }
    }
}

private const val WAVE_BARS = 14

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
    trackColor: Color = MaterialTheme.colorScheme.surfaceContainerHighest,
) {
    val clamped = progress.coerceIn(0f, 1f)
    val animated = animateFloatAsState(
        targetValue = clamped,
        animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
        label = "progress",
    )
    if (LocalReduceMotion.current) {
        LinearProgressIndicator(
            progress = { clamped },
            modifier = modifier
                .height(8.dp)
                .clip(CircleShape),
            color = color,
            trackColor = trackColor,
        )
    } else {
        LinearWavyProgressIndicator(
            progress = { animated.value.coerceIn(0f, 1f) },
            modifier = modifier.height(10.dp),
            color = color,
            trackColor = trackColor,
            // A travelling wave redraws the screen for as long as it is open.
            waveSpeed = 0.dp,
        )
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ExpressiveLoadingSpinner(
    modifier: Modifier = Modifier,
) {
    if (LocalReduceMotion.current) {
        CircularProgressIndicator(modifier = modifier)
    } else {
        LoadingIndicator(modifier = modifier)
    }
}

@Composable
fun CefrReadinessCard(
    estimate: CefrEstimate,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
    ) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = estimate.subLevelCode,
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = estimate.currentLabel,
                        style = MaterialTheme.typography.titleSmall,
                    )
                }
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "${(estimate.readinessFraction * 100).toInt()}%",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) {
                        Text(
                            text = "Score ${estimate.duolingoStyleScore}",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                }
            }
            LinearProgressIndicator(
                progress = { estimate.readinessFraction },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f),
            )
            Text(
                text = "${estimate.completedUnits}/${count(estimate.totalUnits, "unit")} · " +
                    count(estimate.masteredWords, "mastered word"),
                style = MaterialTheme.typography.labelMedium,
            )
            Text(
                text = estimate.nextMilestone,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}
