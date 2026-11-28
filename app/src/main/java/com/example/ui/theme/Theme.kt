package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = IceBlue,
    onPrimary = InkNavyDark,
    primaryContainer = IceBlueContainer,
    onPrimaryContainer = OnIceBlueContainer,
    secondary = WarmSlateContainer,
    onSecondary = DarkSlateBg,
    secondaryContainer = DarkSurfaceElevated,
    onSecondaryContainer = OffWhiteInk,
    tertiary = PhotoCoral,
    onTertiary = Color.White,
    background = DarkSlateBg,
    onBackground = OffWhiteInk,
    surface = DarkSurface,
    onSurface = OffWhiteInk,
    surfaceVariant = DarkSurfaceElevated,
    onSurfaceVariant = MutedLightInk,
    surfaceContainerLow = DarkSurface,
    surfaceContainer = DarkSurfaceElevated,
    surfaceContainerHigh = DarkSurfaceHighest,
    outline = DarkOutline,
    outlineVariant = Color(0xFF28303A),
    error = Color(0xFFF27864),
    onError = Color(0xFF470D04),
    errorContainer = Color(0xFF4B1A12),
    onErrorContainer = Color(0xFFFFDAD2)
)

private val LightColorScheme = lightColorScheme(
    primary = InkNavy,
    onPrimary = Color.White,
    primaryContainer = InkNavyContainer,
    onPrimaryContainer = OnInkNavyContainer,
    secondary = WarmSlate,
    onSecondary = Color.White,
    secondaryContainer = WarmSand,
    onSecondaryContainer = CharcoalInk,
    tertiary = TerracottaCoral,
    onTertiary = Color.White,
    tertiaryContainer = TerracottaContainer,
    onTertiaryContainer = OnTerracottaContainer,
    background = PaperCream,
    onBackground = CharcoalInk,
    surface = CardWhite,
    onSurface = CharcoalInk,
    surfaceVariant = WarmSand,
    onSurfaceVariant = MutedInk,
    surfaceContainerLow = PaperCream,
    surfaceContainer = WarmSand,
    surfaceContainerHigh = WarmSandHigh,
    outline = HairlineOutline,
    outlineVariant = Color(0xFFE5E0D5),
    error = TerracottaCoral,
    onError = Color.White,
    errorContainer = TerracottaContainer,
    onErrorContainer = OnTerracottaContainer
)

val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun EasyFileOrganizerTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = AppShapes,
        content = content
    )
}
