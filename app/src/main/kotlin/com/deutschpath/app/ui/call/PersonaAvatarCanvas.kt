package com.deutschpath.app.ui.call

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.deutschpath.core.model.AvatarMood
import com.deutschpath.core.model.CallPersona
import com.deutschpath.core.ui.theme.LocalReduceMotion
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun PersonaAvatarCanvas(
    persona: CallPersona,
    mood: AvatarMood,
    isSpeaking: Boolean,
    rmsLevel: Float,
    modifier: Modifier = Modifier,
    size: Dp = 188.dp,
) {
    val activeHalo = isSpeaking || mood == AvatarMood.LISTENING
    val reduceMotion = LocalReduceMotion.current
    val infinite = rememberInfiniteTransition(label = "persona_idle")
    val swayPhase = infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "sway",
    )
    val blinkCycle = infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "blink",
    )
    val activeWave: Pair<State<Float>, State<Float>>? = if (activeHalo) {
        val activeTransition = rememberInfiniteTransition(label = "persona_active")
        val speakWave = activeTransition.animateFloat(
            initialValue = 0.15f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "speak_wave",
        )
        val pulseRing = activeTransition.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.06f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "pulse_ring",
        )
        speakWave to pulseRing
    } else {
        null
    }

    val restingMouthTarget = when {
        mood == AvatarMood.LISTENING -> (rmsLevel * 0.65f).coerceIn(0f, 0.55f)
        mood == AvatarMood.AMUSED -> 0.25f
        mood == AvatarMood.ENCOURAGING -> 0.35f
        else -> 0.08f
    }
    val restingMouth = animateFloatAsState(
        targetValue = restingMouthTarget,
        animationSpec = tween(durationMillis = 90),
        label = "mouth_open",
    )

    val moodLabel = when (mood) {
        AvatarMood.IDLE -> "calm"
        AvatarMood.LISTENING -> "listening to you"
        AvatarMood.THINKING -> "thinking"
        AvatarMood.SPEAKING -> "speaking"
        AvatarMood.AMUSED -> "amused"
        AvatarMood.ENCOURAGING -> "encouraging"
    }

    Canvas(
        modifier = modifier
            .size(size)
            .semantics {
                contentDescription = "${persona.displayName}, $moodLabel"
            },
    ) {
        val mouthOpen = if (isSpeaking && activeWave != null) activeWave.first.value else restingMouth.value
        // With animations off the transition rests on its end value, which would hold the eyes shut.
        val isBlinking = !reduceMotion && blinkCycle.value > 0.94f && mood != AvatarMood.SPEAKING
        val headShiftY = sin(swayPhase.value) * 3.5f

        val w = this.size.width
        val h = this.size.height
        val cx = w / 2f
        val cy = h / 2f + headShiftY
        val radius = minOf(w, h) * 0.42f

        val (haloColor, bgTop, bgBottom) = if (persona == CallPersona.KLARA) {
            Triple(Color(0xFF9E77ED), Color(0xFF2B1D4A), Color(0xFF181129))
        } else {
            Triple(Color(0xFF22A06B), Color(0xFF1E3A2F), Color(0xFF11231C))
        }

        if (activeWave != null) {
            val haloScale = activeWave.second.value + (rmsLevel * 0.14f)
            drawCircle(
                color = haloColor.copy(alpha = 0.22f),
                radius = radius * 1.15f * haloScale,
                center = Offset(cx, cy),
            )
            drawCircle(
                color = haloColor.copy(alpha = 0.45f),
                radius = radius * 1.04f * haloScale,
                center = Offset(cx, cy),
                style = Stroke(width = 4f),
            )
        }

        drawCircle(
            brush = Brush.verticalGradient(listOf(bgTop, bgBottom)),
            radius = radius,
            center = Offset(cx, cy),
        )
        drawCircle(
            color = haloColor.copy(alpha = 0.65f),
            radius = radius,
            center = Offset(cx, cy),
            style = Stroke(width = 3.5f),
        )

        if (persona == CallPersona.KLARA) {
            drawKlaraFace(cx, cy, radius, mood, mouthOpen, isBlinking)
        } else {
            drawBrunoFace(cx, cy, radius, mood, mouthOpen, isBlinking)
        }
    }
}

private fun DrawScope.drawKlaraFace(
    cx: Float,
    cy: Float,
    r: Float,
    mood: AvatarMood,
    mouthOpen: Float,
    isBlinking: Boolean,
) {
    val hairColor = Color(0xFF5D3A8C)
    val hairShadow = Color(0xFF3E2460)
    val skin = Color(0xFFF3DEC9)
    val ink = Color(0xFF201828)
    val jacket = Color(0xFF1E1B24)

    drawRoundRect(
        color = jacket,
        topLeft = Offset(cx - r * 0.56f, cy + r * 0.42f),
        size = Size(r * 1.12f, r * 0.55f),
        cornerRadius = CornerRadius(r * 0.35f, r * 0.35f),
    )

    val backHair = Path().apply {
        moveTo(cx - r * 0.56f, cy - r * 0.08f)
        cubicTo(cx - r * 0.62f, cy - r * 0.78f, cx + r * 0.62f, cy - r * 0.78f, cx + r * 0.56f, cy - r * 0.08f)
        lineTo(cx + r * 0.52f, cy + r * 0.42f)
        lineTo(cx - r * 0.52f, cy + r * 0.42f)
        close()
    }
    drawPath(backHair, hairShadow)

    drawRoundRect(
        color = skin,
        topLeft = Offset(cx - r * 0.38f, cy - r * 0.40f),
        size = Size(r * 0.76f, r * 0.80f),
        cornerRadius = CornerRadius(r * 0.38f, r * 0.40f),
    )

    val bangs = Path().apply {
        moveTo(cx - r * 0.45f, cy - r * 0.05f)
        cubicTo(cx - r * 0.50f, cy - r * 0.65f, cx + r * 0.50f, cy - r * 0.65f, cx + r * 0.45f, cy - r * 0.05f)
        lineTo(cx + r * 0.25f, cy - r * 0.24f)
        lineTo(cx - r * 0.05f, cy - r * 0.14f)
        lineTo(cx - r * 0.32f, cy - r * 0.26f)
        close()
    }
    drawPath(bangs, hairColor)

    val eyeY = cy - r * 0.02f
    val eyeDx = r * 0.16f
    if (isBlinking) {
        drawLine(ink, Offset(cx - eyeDx - r * 0.06f, eyeY), Offset(cx - eyeDx + r * 0.06f, eyeY), strokeWidth = 5f, cap = StrokeCap.Round)
        drawLine(ink, Offset(cx + eyeDx - r * 0.06f, eyeY), Offset(cx + eyeDx + r * 0.06f, eyeY), strokeWidth = 5f, cap = StrokeCap.Round)
    } else {
        drawCircle(ink, radius = r * 0.055f, center = Offset(cx - eyeDx, eyeY))
        drawCircle(ink, radius = r * 0.055f, center = Offset(cx + eyeDx, eyeY))
        drawCircle(Color.White, radius = r * 0.018f, center = Offset(cx - eyeDx - r * 0.016f, eyeY - r * 0.018f))
        drawCircle(Color.White, radius = r * 0.018f, center = Offset(cx + eyeDx - r * 0.016f, eyeY - r * 0.018f))
    }

    val leftBrowTilt = if (mood == AvatarMood.AMUSED || mood == AvatarMood.THINKING) -r * 0.04f else 0f
    val rightBrowTilt = if (mood == AvatarMood.AMUSED) r * 0.03f else 0f
    drawLine(
        ink,
        Offset(cx - eyeDx - r * 0.09f, eyeY - r * 0.13f - leftBrowTilt),
        Offset(cx - eyeDx + r * 0.08f, eyeY - r * 0.13f + leftBrowTilt),
        strokeWidth = 5f,
        cap = StrokeCap.Round,
    )
    drawLine(
        ink,
        Offset(cx + eyeDx - r * 0.08f, eyeY - r * 0.13f + rightBrowTilt),
        Offset(cx + eyeDx + r * 0.09f, eyeY - r * 0.13f - rightBrowTilt),
        strokeWidth = 5f,
        cap = StrokeCap.Round,
    )

    val mouthY = cy + r * 0.21f
    if (mouthOpen > 0.22f) {
        drawOval(
            color = Color(0xFF4F1D3A),
            topLeft = Offset(cx - r * 0.10f, mouthY - r * (0.04f + mouthOpen * 0.07f)),
            size = Size(r * 0.20f, r * (0.08f + mouthOpen * 0.12f)),
        )
    } else {
        val smirkOffset = if (mood == AvatarMood.AMUSED || mood == AvatarMood.IDLE) -r * 0.045f else 0f
        val mouthPath = Path().apply {
            moveTo(cx - r * 0.11f, mouthY)
            quadraticTo(cx, mouthY + r * 0.045f, cx + r * 0.11f, mouthY + smirkOffset)
        }
        drawPath(mouthPath, ink, style = Stroke(width = 5f, cap = StrokeCap.Round))
    }

    drawCircle(Color(0xFFD6B4FC), radius = r * 0.035f, center = Offset(cx - r * 0.39f, cy + r * 0.16f))
    drawCircle(Color(0xFFD6B4FC), radius = r * 0.035f, center = Offset(cx + r * 0.39f, cy + r * 0.16f))
}

private fun DrawScope.drawBrunoFace(
    cx: Float,
    cy: Float,
    r: Float,
    mood: AvatarMood,
    mouthOpen: Float,
    isBlinking: Boolean,
) {
    val fur = Color(0xFF8C5A34)
    val furDark = Color(0xFF6B4223)
    val muzzle = Color(0xFFE7C79E)
    val ink = Color(0xFF2B1A10)
    val sweater = Color(0xFF1F6F54)
    val glasses = Color(0xFFF5B700)

    drawCircle(furDark, radius = r * 0.21f, center = Offset(cx - r * 0.37f, cy - r * 0.37f))
    drawCircle(muzzle, radius = r * 0.11f, center = Offset(cx - r * 0.37f, cy - r * 0.37f))
    drawCircle(furDark, radius = r * 0.21f, center = Offset(cx + r * 0.37f, cy - r * 0.37f))
    drawCircle(muzzle, radius = r * 0.11f, center = Offset(cx + r * 0.37f, cy - r * 0.37f))

    drawRoundRect(
        color = sweater,
        topLeft = Offset(cx - r * 0.60f, cy + r * 0.42f),
        size = Size(r * 1.20f, r * 0.55f),
        cornerRadius = CornerRadius(r * 0.36f, r * 0.36f),
    )

    drawCircle(fur, radius = r * 0.46f, center = Offset(cx, cy - r * 0.02f))

    drawOval(
        color = muzzle,
        topLeft = Offset(cx - r * 0.25f, cy + r * 0.04f),
        size = Size(r * 0.50f, r * 0.33f),
    )

    val eyeY = cy - r * 0.07f
    val eyeDx = r * 0.18f
    drawCircle(glasses, radius = r * 0.125f, center = Offset(cx - eyeDx, eyeY), style = Stroke(width = 4.5f))
    drawCircle(glasses, radius = r * 0.125f, center = Offset(cx + eyeDx, eyeY), style = Stroke(width = 4.5f))
    drawLine(glasses, Offset(cx - r * 0.055f, eyeY), Offset(cx + r * 0.055f, eyeY), strokeWidth = 4f)

    if (isBlinking) {
        drawLine(ink, Offset(cx - eyeDx - r * 0.05f, eyeY), Offset(cx - eyeDx + r * 0.05f, eyeY), strokeWidth = 5f, cap = StrokeCap.Round)
        drawLine(ink, Offset(cx + eyeDx - r * 0.05f, eyeY), Offset(cx + eyeDx + r * 0.05f, eyeY), strokeWidth = 5f, cap = StrokeCap.Round)
    } else {
        drawCircle(ink, radius = r * 0.05f, center = Offset(cx - eyeDx, eyeY))
        drawCircle(ink, radius = r * 0.05f, center = Offset(cx + eyeDx, eyeY))
        drawCircle(Color.White, radius = r * 0.017f, center = Offset(cx - eyeDx - r * 0.015f, eyeY - r * 0.017f))
        drawCircle(Color.White, radius = r * 0.017f, center = Offset(cx + eyeDx - r * 0.015f, eyeY - r * 0.017f))
    }

    drawOval(
        color = ink,
        topLeft = Offset(cx - r * 0.09f, cy + r * 0.06f),
        size = Size(r * 0.18f, r * 0.11f),
    )

    val mouthY = cy + r * 0.24f
    val smileLift = if (mood == AvatarMood.ENCOURAGING) 0.07f else 0.045f
    if (mouthOpen > 0.24f) {
        drawOval(
            color = Color(0xFF4A2511),
            topLeft = Offset(cx - r * 0.10f, mouthY - r * 0.04f),
            size = Size(r * 0.20f, r * (0.06f + mouthOpen * 0.11f)),
        )
    } else {
        val smilePath = Path().apply {
            moveTo(cx - r * 0.12f, mouthY - r * 0.015f)
            quadraticTo(cx, mouthY + r * smileLift, cx + r * 0.12f, mouthY - r * 0.015f)
        }
        drawPath(smilePath, ink, style = Stroke(width = 5f, cap = StrokeCap.Round))
    }
}
