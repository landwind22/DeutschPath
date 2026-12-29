package com.deutschpath.core.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val AlpineForest = Color(0xFF1B5E4B)
val AlpineForestContainer = Color(0xFFCDE9DD)
val OnAlpineForestContainer = Color(0xFF0A3227)

val OchreAmber = Color(0xFFC67D19)
val OchreAmberContainer = Color(0xFFFDE4BD)
val OnOchreAmberContainer = Color(0xFF3E2400)

val TerracottaCoral = Color(0xFFC94A38)
val TerracottaContainer = Color(0xFFFFDBD5)
val OnTerracottaContainer = Color(0xFF410E08)

val PaperBackground = Color(0xFFFAF8F3)
val PaperSurface = Color(0xFFFAF8F3)
val PaperSurfaceLow = Color(0xFFF4F1EA)
val PaperSurfaceMid = Color(0xFFEEEAE1)
val PaperSurfaceHigh = Color(0xFFE7E2D7)
val PaperSurfaceHighest = Color(0xFFDFD9CC)
val InkOnPaper = Color(0xFF191D1A)
val InkMuted = Color(0xFF4B544F)
val PaperOutline = Color(0xFF727C75)
val PaperOutlineVariant = Color(0xFFC8CEC9)

val NightBackground = Color(0xFF111513)
val NightSurface = Color(0xFF111513)
val NightSurfaceLow = Color(0xFF181D1A)
val NightSurfaceMid = Color(0xFF1E2421)
val NightSurfaceHigh = Color(0xFF28302C)
val NightSurfaceHighest = Color(0xFF333C37)
val MintPrimary = Color(0xFF7DD8B8)
val OnMintPrimary = Color(0xFF003828)
val MintContainer = Color(0xFF124D3C)
val OnMintContainer = Color(0xFFC6F3E2)
val GoldSecondary = Color(0xFFF2BE63)
val OnGoldSecondary = Color(0xFF422C00)
val GoldContainer = Color(0xFF5D3F00)
val OnGoldContainer = Color(0xFFFFE0A6)
val CoralTertiary = Color(0xFFF59586)
val OnCoralTertiary = Color(0xFF56180F)
val CoralContainer = Color(0xFF77271C)
val OnCoralContainer = Color(0xFFFFDAD4)
val NightInk = Color(0xFFE3E8E4)
val NightInkMuted = Color(0xFFB5BEB8)
val NightOutline = Color(0xFF849088)
val NightOutlineVariant = Color(0xFF3D4741)

val LightColorScheme = lightColorScheme(
    primary = AlpineForest,
    onPrimary = Color.White,
    primaryContainer = AlpineForestContainer,
    onPrimaryContainer = OnAlpineForestContainer,
    secondary = OchreAmber,
    onSecondary = Color.White,
    secondaryContainer = OchreAmberContainer,
    onSecondaryContainer = OnOchreAmberContainer,
    tertiary = TerracottaCoral,
    onTertiary = Color.White,
    tertiaryContainer = TerracottaContainer,
    onTertiaryContainer = OnTerracottaContainer,
    background = PaperBackground,
    onBackground = InkOnPaper,
    surface = PaperSurface,
    onSurface = InkOnPaper,
    surfaceVariant = PaperSurfaceMid,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = PaperSurfaceLow,
    surfaceContainer = PaperSurfaceMid,
    surfaceContainerHigh = PaperSurfaceHigh,
    surfaceContainerHighest = PaperSurfaceHighest,
    outline = PaperOutline,
    outlineVariant = PaperOutlineVariant,
    error = Color(0xFFB3261E),
    onError = Color.White,
    errorContainer = Color(0xFFF9DEDC),
    onErrorContainer = Color(0xFF410E0B),
)

val DarkColorScheme = darkColorScheme(
    primary = MintPrimary,
    onPrimary = OnMintPrimary,
    primaryContainer = MintContainer,
    onPrimaryContainer = OnMintContainer,
    secondary = GoldSecondary,
    onSecondary = OnGoldSecondary,
    secondaryContainer = GoldContainer,
    onSecondaryContainer = OnGoldContainer,
    tertiary = CoralTertiary,
    onTertiary = OnCoralTertiary,
    tertiaryContainer = CoralContainer,
    onTertiaryContainer = OnCoralContainer,
    background = NightBackground,
    onBackground = NightInk,
    surface = NightSurface,
    onSurface = NightInk,
    surfaceVariant = NightSurfaceMid,
    onSurfaceVariant = NightInkMuted,
    surfaceContainerLowest = Color(0xFF0C100E),
    surfaceContainerLow = NightSurfaceLow,
    surfaceContainer = NightSurfaceMid,
    surfaceContainerHigh = NightSurfaceHigh,
    surfaceContainerHighest = NightSurfaceHighest,
    outline = NightOutline,
    outlineVariant = NightOutlineVariant,
    error = Color(0xFFF2B8B5),
    onError = Color(0xFF601410),
    errorContainer = Color(0xFF8C1D18),
    onErrorContainer = Color(0xFFF9DEDC),
)

@Immutable
data class DeutschPathSemanticColors(
    val derContainer: Color,
    val onDerContainer: Color,
    val dieContainer: Color,
    val onDieContainer: Color,
    val dasContainer: Color,
    val onDasContainer: Color,
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val streakTint: Color,
)

val LightSemanticColors = DeutschPathSemanticColors(
    derContainer = Color(0xFFD8E6FB),
    onDerContainer = Color(0xFF10366B),
    dieContainer = Color(0xFFF8D8E3),
    onDieContainer = Color(0xFF681636),
    dasContainer = Color(0xFFD1EDE4),
    onDasContainer = Color(0xFF0B4635),
    success = Color(0xFF1D6F4B),
    onSuccess = Color.White,
    successContainer = Color(0xFFCDEEDB),
    onSuccessContainer = Color(0xFF083822),
    warningContainer = Color(0xFFFEF0C7),
    onWarningContainer = Color(0xFF563A00),
    streakTint = Color(0xFFC66B0E),
)

val DarkSemanticColors = DeutschPathSemanticColors(
    derContainer = Color(0xFF1B3A66),
    onDerContainer = Color(0xFFD4E5FF),
    dieContainer = Color(0xFF5E2038),
    onDieContainer = Color(0xFFFFD8E6),
    dasContainer = Color(0xFF124638),
    onDasContainer = Color(0xFFC2F2E2),
    success = Color(0xFF7ADBA9),
    onSuccess = Color(0xFF003820),
    successContainer = Color(0xFF0D4E32),
    onSuccessContainer = Color(0xFFC7F6DB),
    warningContainer = Color(0xFF533A05),
    onWarningContainer = Color(0xFFFFE6AA),
    streakTint = Color(0xFFF6B95F),
)

val LocalDeutschPathColors = staticCompositionLocalOf { LightSemanticColors }
