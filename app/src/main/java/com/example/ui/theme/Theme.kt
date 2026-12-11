package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val UbuntuDarkAubergineScheme = darkColorScheme(
    primary = UbuntuOrange,
    onPrimary = WarmWhite,
    primaryContainer = UbuntuOrangeContainer,
    onPrimaryContainer = UbuntuOnOrangeContainer,
    secondary = TerminalAmber,
    onSecondary = AubergineDeep,
    secondaryContainer = AubergineSurfaceHigh,
    onSecondaryContainer = WarmWhite,
    tertiary = TerminalGreen,
    onTertiary = AubergineDeep,
    tertiaryContainer = AubergineSurfaceContainer,
    onTertiaryContainer = WarmWhite,
    background = AubergineDeep,
    onBackground = WarmWhite,
    surface = AubergineSurface,
    onSurface = WarmWhite,
    surfaceVariant = AubergineSurfaceContainer,
    onSurfaceVariant = WarmMuted,
    surfaceContainerLowest = AubergineDeep,
    surfaceContainerLow = AubergineSurfaceLow,
    surfaceContainer = AubergineSurfaceContainer,
    surfaceContainerHigh = AubergineSurfaceHigh,
    surfaceContainerHighest = AubergineSurfaceHighest,
    outline = AubergineOutline,
    outlineVariant = AubergineOutlineVariant,
    error = TerminalRed,
    onError = WarmWhite
)

val UbuntuShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
fun UbuntuDroidTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = UbuntuDarkAubergineScheme,
        typography = UbuntuTypography,
        shapes = UbuntuShapes,
        content = content
    )
}
