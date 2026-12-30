package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.data.ThemeMode

private val LightColorScheme = lightColorScheme(
    primary = PetrolPrimary,
    onPrimary = PetrolOnPrimary,
    primaryContainer = PetrolContainer,
    onPrimaryContainer = PetrolOnContainer,
    secondary = SignalCrimson,
    onSecondary = SignalCrimsonOn,
    secondaryContainer = SignalCrimsonContainer,
    onSecondaryContainer = SignalCrimsonOnContainer,
    tertiary = WarmAmber,
    onTertiary = WarmAmberOn,
    tertiaryContainer = WarmAmberContainer,
    onTertiaryContainer = WarmAmberOnContainer,
    background = LightBackground,
    onBackground = LightInk,
    surface = LightSurface,
    onSurface = LightInk,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightSlate,
    surfaceContainerLowest = LightSurface,
    surfaceContainerLow = LightSurfaceElevated,
    surfaceContainer = LightSurfaceVariant,
    surfaceContainerHigh = Color(0xFFE5E9E0),
    surfaceContainerHighest = Color(0xFFDDE2D8),
    outline = LightOutline,
    outlineVariant = LightOutlineVariant,
    error = SignalCrimson,
    onError = Color.White,
    errorContainer = SignalCrimsonContainer,
    onErrorContainer = SignalCrimsonOnContainer,
)

private val DarkColorScheme = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSignalCrimson,
    onSecondary = Color(0xFF410006),
    secondaryContainer = DarkSignalCrimsonContainer,
    onSecondaryContainer = DarkSignalCrimsonOnContainer,
    tertiary = DarkWarmAmber,
    onTertiary = Color(0xFF3A1E00),
    tertiaryContainer = DarkWarmAmberContainer,
    onTertiaryContainer = DarkWarmAmberOnContainer,
    background = DarkBackground,
    onBackground = DarkInk,
    surface = DarkSurface,
    onSurface = DarkInk,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkSlate,
    surfaceContainerLowest = Color(0xFF0A0F0E),
    surfaceContainerLow = DarkSurfaceElevated,
    surfaceContainer = DarkSurfaceVariant,
    surfaceContainerHigh = Color(0xFF26312F),
    surfaceContainerHighest = Color(0xFF2E3B38),
    outline = DarkOutline,
    outlineVariant = DarkOutlineVariant,
    error = DarkSignalCrimson,
    onError = Color(0xFF410006),
    errorContainer = DarkSignalCrimsonContainer,
    onErrorContainer = DarkSignalCrimsonOnContainer,
)

val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Immutable
data class SemanticColors(
    val verified: Color,
    val verifiedContainer: Color,
    val onVerifiedContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val recording: Color,
    val recordingContainer: Color,
    val onRecordingContainer: Color,
)

val LocalSemanticColors = staticCompositionLocalOf {
    SemanticColors(
        verified = VerifiedEmerald,
        verifiedContainer = VerifiedEmeraldContainer,
        onVerifiedContainer = VerifiedEmeraldOnContainer,
        warning = WarmAmber,
        warningContainer = WarmAmberContainer,
        onWarningContainer = WarmAmberOnContainer,
        recording = SignalCrimson,
        recordingContainer = SignalCrimsonContainer,
        onRecordingContainer = SignalCrimsonOnContainer,
    )
}

@Composable
fun SmartCallRecorderTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    content: @Composable () -> Unit,
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) {
        SemanticColors(
            verified = DarkVerifiedEmerald,
            verifiedContainer = DarkVerifiedEmeraldContainer,
            onVerifiedContainer = DarkVerifiedEmeraldOnContainer,
            warning = DarkWarmAmber,
            warningContainer = DarkWarmAmberContainer,
            onWarningContainer = DarkWarmAmberOnContainer,
            recording = DarkSignalCrimson,
            recordingContainer = DarkSignalCrimsonContainer,
            onRecordingContainer = DarkSignalCrimsonOnContainer,
        )
    } else {
        SemanticColors(
            verified = VerifiedEmerald,
            verifiedContainer = VerifiedEmeraldContainer,
            onVerifiedContainer = VerifiedEmeraldOnContainer,
            warning = WarmAmber,
            warningContainer = WarmAmberContainer,
            onWarningContainer = WarmAmberOnContainer,
            recording = SignalCrimson,
            recordingContainer = SignalCrimsonContainer,
            onRecordingContainer = SignalCrimsonOnContainer,
        )
    }

    CompositionLocalProvider(LocalSemanticColors provides semanticColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = AppTypography,
            shapes = AppShapes,
            content = content,
        )
    }
}
