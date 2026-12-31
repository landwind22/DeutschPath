package com.deutschpath.core.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

val AlpineForest = Color(0xFF1B5E4B)
val AlpineForestContainer = Color(0xFFCDE9DD)
val OnAlpineForestContainer = Color(0xFF0A3227)

val OchreAmber = Color(0xFF8A5207)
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
data class SectionPalette(
    val accent: Color,
    val onAccent: Color,
    val container: Color,
    val onContainer: Color,
    val pathLine: Color,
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
    val sectionPalettes: Map<String, SectionPalette>,
) {
    fun paletteFor(sectionId: String): SectionPalette =
        sectionPalettes[sectionId] ?: sectionPalettes.getValue("sec_1")
}

private val LightSectionPalettes = mapOf(
    "sec_1" to SectionPalette(
        accent = Color(0xFF1B5E4B),
        onAccent = Color.White,
        container = Color(0xFFCDE9DD),
        onContainer = Color(0xFF0A3227),
        pathLine = Color(0xFF8ABFA9),
    ),
    "sec_2" to SectionPalette(
        accent = Color(0xFF9A5B08),
        onAccent = Color.White,
        container = Color(0xFFFDE4BD),
        onContainer = Color(0xFF3E2400),
        pathLine = Color(0xFFD9B277),
    ),
    "sec_3" to SectionPalette(
        accent = Color(0xFF0E6270),
        onAccent = Color.White,
        container = Color(0xFFCBEBF1),
        onContainer = Color(0xFF05333B),
        pathLine = Color(0xFF7CBBC7),
    ),
    "sec_4" to SectionPalette(
        accent = Color(0xFF2B4D9B),
        onAccent = Color.White,
        container = Color(0xFFD7E2FF),
        onContainer = Color(0xFF0E2559),
        pathLine = Color(0xFF8FA7DF),
    ),
    "sec_5" to SectionPalette(
        accent = Color(0xFF6E327A),
        onAccent = Color.White,
        container = Color(0xFFF2D8F7),
        onContainer = Color(0xFF391042),
        pathLine = Color(0xFFC192CA),
    ),
    "sec_6" to SectionPalette(
        accent = Color(0xFF1D4ED8),
        onAccent = Color.White,
        container = Color(0xFFDBEAFE),
        onContainer = Color(0xFF1E3A8A),
        pathLine = Color(0xFF93C5FD),
    ),
    "sec_7" to SectionPalette(
        accent = Color(0xFF9F1239),
        onAccent = Color.White,
        container = Color(0xFFFFE4E6),
        onContainer = Color(0xFF4C0519),
        pathLine = Color(0xFFFDA4AF),
    ),
)

private val DarkSectionPalettes = mapOf(
    "sec_1" to SectionPalette(
        accent = Color(0xFF7DD8B8),
        onAccent = Color(0xFF003828),
        container = Color(0xFF124D3C),
        onContainer = Color(0xFFC6F3E2),
        pathLine = Color(0xFF397D67),
    ),
    "sec_2" to SectionPalette(
        accent = Color(0xFFF2BE63),
        onAccent = Color(0xFF3A2400),
        container = Color(0xFF5D3F00),
        onContainer = Color(0xFFFFE0A6),
        pathLine = Color(0xFF8F6C2B),
    ),
    "sec_3" to SectionPalette(
        accent = Color(0xFF72D3E3),
        onAccent = Color(0xFF00323B),
        container = Color(0xFF104954),
        onContainer = Color(0xFFC4F1F8),
        pathLine = Color(0xFF3A7B87),
    ),
    "sec_4" to SectionPalette(
        accent = Color(0xFF9AB8FF),
        onAccent = Color(0xFF0B2259),
        container = Color(0xFF1E366D),
        onContainer = Color(0xFFD9E4FF),
        pathLine = Color(0xFF4F6AA8),
    ),
    "sec_5" to SectionPalette(
        accent = Color(0xFFE2A8EE),
        onAccent = Color(0xFF3A0F44),
        container = Color(0xFF52255B),
        onContainer = Color(0xFFF6DDFB),
        pathLine = Color(0xFF875592),
    ),
    "sec_6" to SectionPalette(
        accent = Color(0xFF93C5FD),
        onAccent = Color(0xFF0A2463),
        container = Color(0xFF1E3A8A),
        onContainer = Color(0xFFDBEAFE),
        pathLine = Color(0xFF3B82F6),
    ),
    "sec_7" to SectionPalette(
        accent = Color(0xFFFDA4AF),
        onAccent = Color(0xFF4C0519),
        container = Color(0xFF6B142C),
        onContainer = Color(0xFFFFE4E6),
        pathLine = Color(0xFFBE123C),
    ),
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
    sectionPalettes = LightSectionPalettes,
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
    sectionPalettes = DarkSectionPalettes,
)

val LocalDeutschPathColors = staticCompositionLocalOf { LightSemanticColors }
