package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

private val DarkColorScheme = darkColorScheme(
    primary = CobaltDarkPrimary,
    onPrimary = CobaltDarkOnPrimary,
    primaryContainer = CobaltDarkPrimaryContainer,
    onPrimaryContainer = CobaltDarkOnPrimaryContainer,
    background = SlateDarkBackground,
    onBackground = SlateDarkOnSurface,
    surface = SlateDarkSurface,
    onSurface = SlateDarkOnSurface,
    surfaceVariant = SlateDarkSurfaceVariant,
    onSurfaceVariant = SlateDarkOnSurfaceVariant,
    surfaceContainerLowest = SlateDarkBackground,
    surfaceContainerLow = SlateDarkSurfaceContainerLow,
    surfaceContainer = SlateDarkSurfaceContainer,
    surfaceContainerHigh = SlateDarkSurfaceContainerHigh,
    outline = SlateDarkOutline,
    outlineVariant = SlateDarkOutlineVariant,
    error = ErrorCrimsonDark,
)

private val LightColorScheme = lightColorScheme(
    primary = CobaltLightPrimary,
    onPrimary = CobaltLightOnPrimary,
    primaryContainer = CobaltLightPrimaryContainer,
    onPrimaryContainer = CobaltLightOnPrimaryContainer,
    background = SlateLightBackground,
    onBackground = SlateLightOnSurface,
    surface = SlateLightSurface,
    onSurface = SlateLightOnSurface,
    surfaceVariant = SlateLightSurfaceVariant,
    onSurfaceVariant = SlateLightOnSurfaceVariant,
    surfaceContainerLowest = SlateLightSurface,
    surfaceContainerLow = SlateLightSurfaceContainerLow,
    surfaceContainer = SlateLightSurfaceContainer,
    surfaceContainerHigh = SlateLightSurfaceContainerHigh,
    outline = SlateLightOutline,
    outlineVariant = SlateLightOutlineVariant,
    error = ErrorCrimsonLight,
)

private val OpenBrowserShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(10.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Immutable
data class BrowserStatusColors(
    val secure: Color,
    val warning: Color,
    val error: Color,
)

val LocalBrowserStatusColors = staticCompositionLocalOf {
    BrowserStatusColors(
        secure = SecureGreenLight,
        warning = WarningAmberLight,
        error = ErrorCrimsonLight,
    )
}

@Composable
fun OpenBrowserTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val statusColors = if (darkTheme) {
        BrowserStatusColors(
            secure = SecureGreenDark,
            warning = WarningAmberDark,
            error = ErrorCrimsonDark,
        )
    } else {
        BrowserStatusColors(
            secure = SecureGreenLight,
            warning = WarningAmberLight,
            error = ErrorCrimsonLight,
        )
    }

    androidx.compose.runtime.CompositionLocalProvider(
        LocalBrowserStatusColors provides statusColors,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = OpenBrowserTypography,
            shapes = OpenBrowserShapes,
            content = content,
        )
    }
}
