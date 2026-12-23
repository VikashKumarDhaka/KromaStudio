package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val KromaDarkColorScheme = darkColorScheme(
    primary = StudioAmber,
    onPrimary = StudioInkOnAmber,
    primaryContainer = StudioAmberDim,
    onPrimaryContainer = StudioAmber,
    secondary = TrackVideoBlue,
    onSecondary = ObsidianCanvas,
    secondaryContainer = Color(0xFF1A2940),
    onSecondaryContainer = TrackVideoBlue,
    tertiary = TrackAudioEmerald,
    onTertiary = ObsidianCanvas,
    tertiaryContainer = Color(0xFF122C22),
    onTertiaryContainer = TrackAudioEmerald,
    background = CharcoalBase,
    onBackground = DarkInk,
    surface = CharcoalPanel,
    onSurface = DarkInk,
    surfaceVariant = CharcoalSurface,
    onSurfaceVariant = DarkInkMuted,
    surfaceContainerLowest = ObsidianCanvas,
    surfaceContainerLow = CharcoalBase,
    surfaceContainer = CharcoalPanel,
    surfaceContainerHigh = CharcoalSurface,
    surfaceContainerHighest = CharcoalElevated,
    outline = CharcoalOutline,
    outlineVariant = CharcoalOutlineSubtle,
    error = TrackWarningCoral,
    onError = ObsidianCanvas,
    errorContainer = Color(0xFF3E1E1B),
    onErrorContainer = TrackWarningCoral
)

private val KromaLightColorScheme = lightColorScheme(
    primary = StudioAmberDark,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFBE9C6),
    onPrimaryContainer = Color(0xFF563500),
    secondary = Color(0xFF2868C7),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE8FC),
    onSecondaryContainer = Color(0xFF12366E),
    tertiary = Color(0xFF158A5C),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD2F3E5),
    onTertiaryContainer = Color(0xFF0A472F),
    background = LightroomBase,
    onBackground = LightroomInk,
    surface = LightroomPanel,
    onSurface = LightroomInk,
    surfaceVariant = LightroomSurface,
    onSurfaceVariant = LightroomMuted,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = LightroomBase,
    surfaceContainer = LightroomPanel,
    surfaceContainerHigh = LightroomSurface,
    surfaceContainerHighest = LightroomElevated,
    outline = LightroomOutline,
    outlineVariant = Color(0xFFE0E0E8),
    error = Color(0xFFC53C31),
    onError = Color.White,
    errorContainer = Color(0xFFFBDCD9),
    onErrorContainer = Color(0xFF691812)
)

val StudioShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun KromaStudioTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) KromaDarkColorScheme else KromaLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = StudioTypography,
        shapes = StudioShapes,
        content = content
    )
}
