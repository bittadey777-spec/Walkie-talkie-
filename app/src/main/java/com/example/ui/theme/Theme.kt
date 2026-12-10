package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val VoxComDarkColorScheme = darkColorScheme(
    primary = SignalOrange,
    onPrimary = TitaniumWhite,
    primaryContainer = SignalOrangeContainer,
    onPrimaryContainer = SignalOrangeBright,
    secondary = PhosphorGreen,
    onSecondary = OledBlack,
    secondaryContainer = PhosphorGreenContainer,
    onSecondaryContainer = PhosphorGreen,
    tertiary = TelemetryAmber,
    onTertiary = OledBlack,
    background = ObsidianChassis,
    onBackground = TitaniumWhite,
    surface = GunmetalSurface,
    onSurface = TitaniumWhite,
    surfaceVariant = GunmetalElevated,
    onSurfaceVariant = SlateMuted,
    surfaceContainerLowest = OledBlack,
    surfaceContainerLow = ObsidianChassis,
    surfaceContainer = GunmetalSurface,
    surfaceContainerHigh = GunmetalElevated,
    surfaceContainerHighest = GunmetalHigher,
    outline = HairlineBorder,
    outlineVariant = HairlineBorder,
    error = SignalRed,
    onError = TitaniumWhite,
    errorContainer = SignalRedContainer,
    onErrorContainer = TitaniumWhite
)

private val VoxComShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun VoxComTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = VoxComDarkColorScheme,
        typography = Typography,
        shapes = VoxComShapes,
        content = content
    )
}
