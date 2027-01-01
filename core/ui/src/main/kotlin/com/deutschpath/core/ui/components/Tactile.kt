package com.deutschpath.core.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.deutschpath.core.ui.theme.LocalDeutschPathColors
import com.deutschpath.core.ui.theme.LocalReduceMotion
import kotlin.math.roundToInt

private val LipHeight = 4.dp
private const val PRESS_MILLIS = 70

/** A face that rests on a darker lip and sinks onto it while pressed. The press is read in the layout phase only. */
@Composable
private fun TactileFace(
    interactionSource: MutableInteractionSource,
    face: Color,
    lip: Color,
    outline: Color?,
    corner: Dp,
    modifier: Modifier = Modifier,
    contentAlignment: Alignment = Alignment.Center,
    content: @Composable () -> Unit,
) {
    val pressed by interactionSource.collectIsPressedAsState()
    val focused by interactionSource.collectIsFocusedAsState()
    val press = animateFloatAsState(
        targetValue = if (pressed) 1f else 0f,
        animationSpec = if (LocalReduceMotion.current) snap() else tween(PRESS_MILLIS),
        label = "tactilePress",
    )
    val shape = RoundedCornerShape(corner)
    val focusColor = MaterialTheme.colorScheme.onSurface
    Box(
        modifier = modifier.drawBehind {
            val lipPx = LipHeight.toPx()
            drawRoundRect(
                color = lip,
                topLeft = Offset(0f, lipPx),
                size = Size(size.width, size.height - lipPx),
                cornerRadius = CornerRadius(corner.toPx()),
            )
        },
        propagateMinConstraints = true,
    ) {
        Box(
            modifier = Modifier
                .offset { IntOffset(0, (press.value * LipHeight.toPx()).roundToInt()) }
                .padding(bottom = LipHeight)
                .clip(shape)
                .background(face)
                .then(
                    when {
                        focused -> Modifier.border(3.dp, focusColor, shape)
                        outline != null -> Modifier.border(2.dp, outline, shape)
                        else -> Modifier
                    },
                ),
            contentAlignment = contentAlignment,
        ) {
            content()
        }
    }
}

@Composable
fun TactileButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    content: @Composable RowScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val face = if (enabled) containerColor else MaterialTheme.colorScheme.surfaceContainerHighest
    TactileFace(
        interactionSource = interactionSource,
        face = face,
        lip = if (enabled) lerp(face, Color.Black, 0.3f) else face,
        outline = null,
        corner = 16.dp,
        modifier = modifier
            .defaultMinSize(minHeight = 54.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
    ) {
        val foreground = if (enabled) contentColor else MaterialTheme.colorScheme.onSurfaceVariant
        CompositionLocalProvider(LocalContentColor provides foreground) {
            ProvideTextStyle(MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                    content = content,
                )
            }
        }
    }
}

/** [CORRECT_PICK] is the right answer when the learner chose it, [CORRECT] when they did not. */
enum class AnswerOptionState { IDLE, SELECTED, CORRECT, CORRECT_PICK, INCORRECT, DIMMED }

/** Which look an option takes, before and after the answer is checked. */
fun answerOptionState(index: Int, selectedIndex: Int, correctIndex: Int, revealed: Boolean): AnswerOptionState = when {
    !revealed -> if (index == selectedIndex) AnswerOptionState.SELECTED else AnswerOptionState.IDLE
    index == correctIndex -> if (index == selectedIndex) AnswerOptionState.CORRECT_PICK else AnswerOptionState.CORRECT
    index == selectedIndex -> AnswerOptionState.INCORRECT
    else -> AnswerOptionState.DIMMED
}

/** Face, text and outline. */
@Composable
private fun AnswerOptionState.colors(): Triple<Color, Color, Color> {
    val scheme = MaterialTheme.colorScheme
    val semantic = LocalDeutschPathColors.current
    return when (this) {
        AnswerOptionState.IDLE -> Triple(scheme.surfaceContainerLowest, scheme.onSurface, scheme.outlineVariant)
        AnswerOptionState.SELECTED -> Triple(scheme.primaryContainer, scheme.onPrimaryContainer, scheme.primary)
        AnswerOptionState.CORRECT, AnswerOptionState.CORRECT_PICK ->
            Triple(semantic.successContainer, semantic.onSuccessContainer, semantic.success)
        AnswerOptionState.INCORRECT -> Triple(scheme.errorContainer, scheme.onErrorContainer, scheme.error)
        AnswerOptionState.DIMMED -> Triple(scheme.surfaceContainerLow, scheme.onSurfaceVariant, scheme.outlineVariant)
    }
}

/** A word to tap: a chip in a word bank, or half of a pair to match. */
@Composable
fun TactileTile(
    text: String,
    state: AnswerOptionState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    stateLabel: String? = null,
    role: Role = Role.Button,
) {
    val (face, foreground, outline) = state.colors()
    val interactionSource = remember { MutableInteractionSource() }
    TactileFace(
        interactionSource = interactionSource,
        face = face,
        lip = outline,
        outline = outline,
        corner = 14.dp,
        modifier = modifier
            .defaultMinSize(minWidth = 48.dp, minHeight = 52.dp)
            .selectable(
                selected = state == AnswerOptionState.SELECTED,
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = role,
                onClick = onClick,
            )
            .semantics { stateLabel?.let { stateDescription = it } },
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = foreground,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
        )
    }
}

@Composable
fun AnswerOptionCard(
    text: String,
    state: AnswerOptionState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val semantic = LocalDeutschPathColors.current
    val (face, foreground, outline) = state.colors()
    val answerable = state == AnswerOptionState.IDLE || state == AnswerOptionState.SELECTED
    val picked = state == AnswerOptionState.SELECTED || state == AnswerOptionState.CORRECT_PICK || state == AnswerOptionState.INCORRECT
    val verdict = when (state) {
        AnswerOptionState.CORRECT -> "Correct answer"
        AnswerOptionState.CORRECT_PICK -> "Your answer, correct"
        AnswerOptionState.INCORRECT -> "Your answer, incorrect"
        else -> null
    }
    val interactionSource = remember { MutableInteractionSource() }
    TactileFace(
        interactionSource = interactionSource,
        face = face,
        lip = outline,
        outline = outline,
        corner = 16.dp,
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 60.dp)
            .selectable(
                selected = picked,
                interactionSource = interactionSource,
                indication = null,
                enabled = answerable,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .semantics { verdict?.let { stateDescription = it } },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = foreground,
                modifier = Modifier.weight(1f),
            )
            // The mark has its place before the check too. Otherwise a long answer wraps when it appears and moves the rest.
            Box(Modifier.size(24.dp)) {
                when (state) {
                    AnswerOptionState.CORRECT, AnswerOptionState.CORRECT_PICK ->
                        Icon(Icons.Rounded.CheckCircle, null, tint = semantic.success)
                    AnswerOptionState.INCORRECT -> Icon(Icons.Rounded.Cancel, null, tint = scheme.error)
                    else -> Unit
                }
            }
        }
    }
}
