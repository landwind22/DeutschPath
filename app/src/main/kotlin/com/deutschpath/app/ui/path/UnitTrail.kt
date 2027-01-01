package com.deutschpath.app.ui.path

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Radio
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.deutschpath.core.model.LearningUnit
import com.deutschpath.core.model.LessonType
import com.deutschpath.core.ui.theme.LocalReduceMotion
import com.deutschpath.core.ui.theme.SectionPalette

private val NodeSize = 56.dp
private val LabelGap = 2.dp
private val RowGap = 10.dp
private val BubblePadding = 6.dp
private val BubblePointer = 6.dp
private val BobTravel = 4.dp
private const val BOB_MILLIS = 900

/** After these the bubble rests, so that an idle screen stops drawing frames. */
private const val BOB_COUNT = 3

/** Where the learner stands with one lesson, story, episode, video or roleplay. */
internal enum class StepState(val label: String) {
    COMPLETED("Completed"),
    CURRENT("Current"),
    AVAILABLE("Not started"),
    /** For a roleplay without a finish on record. Older versions did not store one, so "Not started" could be wrong. */
    OPEN("Open"),
    LOCKED("Locked"),
}

internal fun LearningUnit.roleplayState(isCompleted: Boolean): StepState = when {
    isCompleted -> StepState.COMPLETED
    !isUnlocked -> StepState.LOCKED
    else -> StepState.OPEN
}

/** The one lock rule for a unit's content. Guidebooks do not use it: they are reference material, open to everyone. */
internal fun LearningUnit.stepState(isCompleted: Boolean, isCurrent: Boolean = false): StepState = when {
    isCompleted -> StepState.COMPLETED
    !isUnlocked -> StepState.LOCKED
    isCurrent -> StepState.CURRENT
    else -> StepState.AVAILABLE
}

private data class SteppingStone(
    val label: String,
    val contentDesc: String,
    val icon: ImageVector,
    val state: StepState,
    val onClick: () -> Unit,
)

@Composable
internal fun UnitSteppingStoneTrail(
    unit: LearningUnit,
    palette: SectionPalette,
    currentLessonId: String?,
    storyDone: Boolean,
    radioDone: Boolean,
    videoDone: Boolean,
    roleplayDone: Boolean,
    onStartLesson: (lessonId: String) -> Unit,
    onOpenStory: (storyId: String) -> Unit,
    onOpenRoleplay: ((scenarioId: String) -> Unit)?,
    onOpenRadio: ((episodeId: String) -> Unit)?,
    onOpenVideo: ((videoId: String) -> Unit)?,
    onLockedTap: () -> Unit,
    onShowMessage: (String) -> Unit,
) {
    val allLessonsDone = unit.lessons.isNotEmpty() && unit.lessons.all { it.isCompleted }

    fun stone(label: String, contentDesc: String, icon: ImageVector, state: StepState, onOpen: () -> Unit) = SteppingStone(
        label = label,
        contentDesc = contentDesc,
        icon = when (state) {
            StepState.COMPLETED -> Icons.Rounded.CheckCircle
            StepState.LOCKED -> Icons.Rounded.Lock
            StepState.CURRENT, StepState.AVAILABLE, StepState.OPEN -> icon
        },
        state = state,
        onClick = if (state == StepState.LOCKED) onLockedTap else onOpen,
    )

    val stones = buildList {
        unit.lessons.forEach { lesson ->
            add(
                stone(
                    label = when (lesson.type) {
                        LessonType.VOCABULARY -> "Vocab"
                        LessonType.GRAMMAR -> "Grammar"
                        LessonType.LISTENING_SPEAKING -> "Listen"
                        LessonType.REVIEW -> "Review"
                    },
                    contentDesc = lesson.title,
                    icon = when (lesson.type) {
                        LessonType.VOCABULARY -> Icons.Rounded.Star
                        LessonType.GRAMMAR -> Icons.AutoMirrored.Rounded.MenuBook
                        LessonType.LISTENING_SPEAKING -> Icons.Rounded.Headphones
                        LessonType.REVIEW -> Icons.Rounded.Refresh
                    },
                    state = unit.stepState(lesson.isCompleted, isCurrent = lesson.id == currentLessonId),
                    onOpen = { onStartLesson(lesson.id) },
                ),
            )
        }
        unit.storyId?.let { storyId ->
            add(
                stone(
                    label = "Story",
                    contentDesc = "Unit ${unit.orderIndex} reading story",
                    icon = Icons.Rounded.AutoStories,
                    state = unit.stepState(storyDone),
                    onOpen = { onOpenStory(storyId) },
                ),
            )
        }
        val radioId = unit.radioId
        if (radioId != null && onOpenRadio != null) {
            add(
                stone(
                    label = "Radio",
                    contentDesc = "Unit ${unit.orderIndex} DeutschRadio episode",
                    icon = Icons.Rounded.Radio,
                    state = unit.stepState(radioDone),
                    onOpen = { onOpenRadio(radioId) },
                ),
            )
        }
        val videoId = unit.videoId
        if (videoId != null && onOpenVideo != null) {
            add(
                stone(
                    label = "Video",
                    contentDesc = "Unit ${unit.orderIndex} video lesson",
                    icon = Icons.Rounded.Videocam,
                    state = unit.stepState(videoDone),
                    onOpen = { onOpenVideo(videoId) },
                ),
            )
        }
        val roleplayId = unit.roleplayId
        if (roleplayId != null && onOpenRoleplay != null) {
            add(
                stone(
                    label = "Roleplay",
                    contentDesc = "Unit ${unit.orderIndex} roleplay adventure",
                    icon = Icons.Rounded.Forum,
                    state = unit.roleplayState(roleplayDone),
                    onOpen = { onOpenRoleplay(roleplayId) },
                ),
            )
        }
        add(
            SteppingStone(
                label = if (allLessonsDone) "Mastered" else "Unit ${unit.orderIndex}",
                contentDesc = "Unit ${unit.orderIndex} trophy",
                icon = Icons.Rounded.EmojiEvents,
                state = if (allLessonsDone) StepState.COMPLETED else StepState.LOCKED,
                onClick = {
                    onShowMessage(
                        if (allLessonsDone) "Unit ${unit.orderIndex} mastered" else "Finish Unit ${unit.orderIndex} first",
                    )
                },
            ),
        )
    }

    val biasPattern = listOf(0f, -0.5f, -0.78f, 0f, 0.78f, 0.5f)
    val currentIndex = stones.indexOfFirst { it.state == StepState.CURRENT }
    val bubbleSpace = lineHeightOf(MaterialTheme.typography.labelLarge) +
        BubblePadding * 2 + BubblePointer + BobTravel + LabelGap
    val rowHeight = NodeSize + LabelGap + lineHeightOf(MaterialTheme.typography.labelSmall) + RowGap
    val totalHeight = rowHeight * stones.size + if (currentIndex >= 0) bubbleSpace else 0.dp
    val density = LocalDensity.current

    fun nodeCenterY(index: Int): Dp =
        rowHeight * index + NodeSize / 2 + if (currentIndex in 0..index) bubbleSpace else 0.dp

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(totalHeight),
    ) {
        val maxShiftDp = (maxWidth * 0.24f).coerceAtMost(84.dp)
        val centerXPx = with(density) { (maxWidth / 2).toPx() }
        val maxShiftPx = with(density) { maxShiftDp.toPx() }
        val lineColor = if (unit.isUnlocked) palette.pathLine else MaterialTheme.colorScheme.outlineVariant

        Canvas(modifier = Modifier.fillMaxSize()) {
            val path = Path()
            stones.indices.forEach { i ->
                val x = centerXPx + biasPattern[i % biasPattern.size] * maxShiftPx
                val y = nodeCenterY(i).toPx()
                if (i == 0) {
                    path.moveTo(x, y)
                } else {
                    val prevX = centerXPx + biasPattern[(i - 1) % biasPattern.size] * maxShiftPx
                    val midY = (nodeCenterY(i - 1).toPx() + y) / 2f
                    path.cubicTo(prevX, midY, x, midY, x, y)
                }
            }
            drawPath(
                path = path,
                color = lineColor,
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            stones.forEachIndexed { idx, stone ->
                val isCurrent = idx == currentIndex
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (isCurrent) rowHeight + bubbleSpace else rowHeight),
                    contentAlignment = Alignment.TopCenter,
                ) {
                    Column(
                        modifier = Modifier
                            .offset(x = maxShiftDp * biasPattern[idx % biasPattern.size])
                            .width(112.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        if (isCurrent) {
                            Box(modifier = Modifier.height(bubbleSpace), contentAlignment = Alignment.BottomCenter) {
                                StartBubble(
                                    palette = palette,
                                    onClick = stone.onClick,
                                    modifier = Modifier.padding(bottom = LabelGap),
                                )
                            }
                        }
                        StoneNode(stone = stone, palette = palette)
                        Spacer(Modifier.height(LabelGap))
                        Text(
                            text = stone.label,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (stone.state == StepState.LOCKED) {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.clearAndSetSemantics {},
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StoneNode(stone: SteppingStone, palette: SectionPalette) {
    val scheme = MaterialTheme.colorScheme
    val (container, content, outline) = when (stone.state) {
        StepState.COMPLETED -> Triple(palette.accent, palette.onAccent, palette.accent)
        StepState.CURRENT -> Triple(palette.container, palette.onContainer, palette.accent)
        StepState.AVAILABLE, StepState.OPEN -> Triple(scheme.surfaceContainerLow, palette.accent, palette.accent.copy(alpha = 0.45f))
        StepState.LOCKED -> Triple(scheme.surfaceContainerHighest, scheme.onSurfaceVariant, scheme.outlineVariant)
    }
    val isCurrent = stone.state == StepState.CURRENT
    Surface(
        onClick = stone.onClick,
        shape = CircleShape,
        color = container,
        contentColor = content,
        border = BorderStroke(if (isCurrent) 4.dp else 2.dp, outline),
        shadowElevation = if (isCurrent) 4.dp else 1.dp,
        modifier = Modifier
            .size(NodeSize)
            .semantics {
                role = Role.Button
                contentDescription = stone.contentDesc
                stateDescription = stone.state.label
            },
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(imageVector = stone.icon, contentDescription = null, modifier = Modifier.size(24.dp))
        }
    }
}

/** Repeats the stone's own action for touch only, so it is hidden from screen readers and takes no keyboard focus. */
@Composable
private fun StartBubble(
    palette: SectionPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val bob = rememberBob()
    val currentOnClick by rememberUpdatedState(onClick)
    Column(
        modifier = modifier
            .graphicsLayer { translationY = -bob.value * BobTravel.toPx() }
            .pointerInput(Unit) { detectTapGestures { currentOnClick() } },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            shape = MaterialTheme.shapes.small,
            color = palette.accent,
            contentColor = palette.onAccent,
        ) {
            Text(
                text = "START",
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1,
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = BubblePadding)
                    .semantics { hideFromAccessibility() },
            )
        }
        BubblePointerShape(color = palette.accent)
    }
}

@Composable
private fun BubblePointerShape(color: Color) {
    Canvas(modifier = Modifier.size(width = 12.dp, height = BubblePointer)) {
        val pointer = Path().apply {
            moveTo(0f, 0f)
            lineTo(size.width, 0f)
            lineTo(size.width / 2f, size.height)
            close()
        }
        drawPath(path = pointer, color = color)
    }
}

/** Bobs [BOB_COUNT] times, then rests. Changes on every frame until then, so read the value in the draw phase only. */
@Composable
private fun rememberBob(): State<Float> {
    val bob = remember { Animatable(0f) }
    val reduceMotion = LocalReduceMotion.current
    LaunchedEffect(reduceMotion) {
        if (reduceMotion) {
            bob.snapTo(0f)
            return@LaunchedEffect
        }
        repeat(BOB_COUNT) {
            bob.animateTo(1f, tween(BOB_MILLIS, easing = FastOutSlowInEasing))
            bob.animateTo(0f, tween(BOB_MILLIS, easing = FastOutSlowInEasing))
        }
    }
    return bob.asState()
}

/** The height one line really takes at the user's font size. A fixed height clips the text at 2.0x. */
@Composable
private fun lineHeightOf(style: TextStyle): Dp {
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    return remember(measurer, style, density) {
        with(density) { measurer.measure(text = "Ag", style = style).size.height.toDp() }
    }
}
