package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = MeridianCobaltLight,
    onPrimary = MeridianOnPrimaryLight,
    primaryContainer = MeridianPrimaryContainerLight,
    onPrimaryContainer = MeridianOnPrimaryContainerLight,
    secondary = MeridianAmberLight,
    onSecondary = MeridianOnSecondaryLight,
    secondaryContainer = MeridianSecondaryContainerLight,
    onSecondaryContainer = MeridianOnSecondaryContainerLight,
    tertiary = MeridianTealLight,
    onTertiary = MeridianOnPrimaryLight,
    tertiaryContainer = MeridianTertiaryContainerLight,
    onTertiaryContainer = MeridianOnTertiaryContainerLight,
    background = PaperBackground,
    onBackground = InkPrimary,
    surface = PaperSurface,
    onSurface = InkPrimary,
    surfaceVariant = PaperSurfaceVariant,
    onSurfaceVariant = InkSecondary,
    surfaceContainerLow = PaperSurfaceContainerLow,
    surfaceContainer = PaperSurfaceContainer,
    surfaceContainerHigh = PaperSurfaceContainerHigh,
    outline = HairlineLight,
    error = AlertCrimsonLight,
    onError = MeridianOnPrimaryLight,
    errorContainer = AlertCrimsonContainerLight,
    onErrorContainer = AlertOnCrimsonContainerLight
)

private val DarkColorScheme = darkColorScheme(
    primary = MeridianSkyDark,
    onPrimary = MeridianOnPrimaryDark,
    primaryContainer = MeridianPrimaryContainerDark,
    onPrimaryContainer = MeridianOnPrimaryContainerDark,
    secondary = MeridianGoldDark,
    onSecondary = MeridianOnSecondaryDark,
    secondaryContainer = MeridianSecondaryContainerDark,
    onSecondaryContainer = MeridianOnSecondaryContainerDark,
    tertiary = MeridianCyanDark,
    onTertiary = MeridianOnPrimaryDark,
    tertiaryContainer = MeridianTertiaryContainerDark,
    onTertiaryContainer = MeridianOnTertiaryContainerDark,
    background = ObsidianBackground,
    onBackground = IceTextPrimary,
    surface = ObsidianSurface,
    onSurface = IceTextPrimary,
    surfaceVariant = ObsidianSurfaceVariant,
    onSurfaceVariant = IceTextSecondary,
    surfaceContainerLow = ObsidianSurfaceContainerLow,
    surfaceContainer = ObsidianSurfaceContainer,
    surfaceContainerHigh = ObsidianSurfaceContainerHigh,
    outline = HairlineDark,
    error = AlertCrimsonDark,
    onError = AlertOnErrorDark,
    errorContainer = AlertCrimsonContainerDark,
    onErrorContainer = AlertOnCrimsonContainerDark
)

val MeridianShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun MeridianPulseTheme(
    themeMode: String = "SYSTEM",
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode.uppercase()) {
        "DARK" -> true
        "LIGHT" -> false
        else -> isSystemInDarkTheme()
    }

    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        shapes = MeridianShapes,
        content = content
    )
}
