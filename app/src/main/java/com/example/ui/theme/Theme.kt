package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val JarvisColorScheme = darkColorScheme(
    primary = ElectricCyan,
    onPrimary = VoidBlack,
    primaryContainer = CyanContainer,
    onPrimaryContainer = BrightAqua,
    secondary = ElectricIndigo,
    onSecondary = VoidBlack,
    secondaryContainer = IndigoContainer,
    onSecondaryContainer = IceWhite,
    tertiary = StatusSpeakingTeal,
    onTertiary = VoidBlack,
    background = VoidBlack,
    onBackground = IceWhite,
    surface = DeepNavy,
    onSurface = IceWhite,
    surfaceVariant = SurfaceNavy,
    onSurfaceVariant = MistCyan,
    surfaceContainerLowest = VoidBlack,
    surfaceContainerLow = DeepNavy,
    surfaceContainer = SurfaceNavy,
    surfaceContainerHigh = SurfaceElevated,
    surfaceContainerHighest = SurfaceElevated,
    outline = SurfaceOutline,
    outlineVariant = CyanBorderSubtle,
    error = StatusErrorCoral,
    onError = VoidBlack,
    errorContainer = ErrorContainerDark,
    onErrorContainer = StatusErrorCoral
)

private val JarvisShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JarvisColorScheme,
        typography = JarvisTypography,
        shapes = JarvisShapes,
        content = content
    )
}
