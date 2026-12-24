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

private val DarkColorScheme = darkColorScheme(
    primary = ChromeDarkPrimary,
    onPrimary = ChromeDarkOnPrimary,
    primaryContainer = ChromeDarkPrimaryContainer,
    onPrimaryContainer = ChromeDarkOnPrimaryContainer,
    secondary = ChromeDarkSecondary,
    onSecondary = ChromeDarkOnSecondary,
    secondaryContainer = ChromeDarkSecondaryContainer,
    onSecondaryContainer = ChromeDarkOnSecondaryContainer,
    background = ChromeDarkBackground,
    onBackground = ChromeDarkOnSurface,
    surface = ChromeDarkSurface,
    onSurface = ChromeDarkOnSurface,
    surfaceVariant = ChromeDarkSurfaceVariant,
    onSurfaceVariant = ChromeDarkOnSurfaceVariant,
    surfaceContainerLowest = ChromeDarkSurfaceContainerLowest,
    surfaceContainerLow = ChromeDarkSurfaceContainerLow,
    surfaceContainer = ChromeDarkSurfaceContainer,
    surfaceContainerHigh = ChromeDarkSurfaceContainerHigh,
    surfaceContainerHighest = ChromeDarkSurfaceContainerHighest,
    outline = ChromeDarkOutline,
    outlineVariant = ChromeDarkOutlineVariant,
    inverseSurface = ChromeDarkInverseSurface,
    inverseOnSurface = ChromeDarkInverseOnSurface,
    scrim = ChromeDarkScrim,
    error = ErrorCrimsonDark,
)

private val LightColorScheme = lightColorScheme(
    primary = ChromeLightPrimary,
    onPrimary = ChromeLightOnPrimary,
    primaryContainer = ChromeLightPrimaryContainer,
    onPrimaryContainer = ChromeLightOnPrimaryContainer,
    secondary = ChromeLightSecondary,
    onSecondary = ChromeLightOnSecondary,
    secondaryContainer = ChromeLightSecondaryContainer,
    onSecondaryContainer = ChromeLightOnSecondaryContainer,
    background = ChromeLightBackground,
    onBackground = ChromeLightOnSurface,
    surface = ChromeLightSurface,
    onSurface = ChromeLightOnSurface,
    surfaceVariant = ChromeLightSurfaceVariant,
    onSurfaceVariant = ChromeLightOnSurfaceVariant,
    surfaceContainerLowest = ChromeLightSurfaceContainerLowest,
    surfaceContainerLow = ChromeLightSurfaceContainerLow,
    surfaceContainer = ChromeLightSurfaceContainer,
    surfaceContainerHigh = ChromeLightSurfaceContainerHigh,
    surfaceContainerHighest = ChromeLightSurfaceContainerHighest,
    outline = ChromeLightOutline,
    outlineVariant = ChromeLightOutlineVariant,
    inverseSurface = ChromeLightInverseSurface,
    inverseOnSurface = ChromeLightInverseOnSurface,
    scrim = ChromeLightScrim,
    error = ErrorCrimsonLight,
)

private val IncognitoColorScheme = darkColorScheme(
    primary = IncognitoPrimary,
    onPrimary = IncognitoOnPrimary,
    primaryContainer = IncognitoPrimaryContainer,
    onPrimaryContainer = IncognitoOnPrimaryContainer,
    secondary = IncognitoSecondary,
    onSecondary = IncognitoOnSecondary,
    secondaryContainer = IncognitoSecondaryContainer,
    onSecondaryContainer = IncognitoOnSecondaryContainer,
    background = IncognitoBackground,
    onBackground = IncognitoOnSurface,
    surface = IncognitoSurface,
    onSurface = IncognitoOnSurface,
    surfaceVariant = IncognitoSurfaceVariant,
    onSurfaceVariant = IncognitoOnSurfaceVariant,
    surfaceContainerLowest = IncognitoSurfaceContainerLowest,
    surfaceContainerLow = IncognitoSurfaceContainerLow,
    surfaceContainer = IncognitoSurfaceContainer,
    surfaceContainerHigh = IncognitoSurfaceContainerHigh,
    surfaceContainerHighest = IncognitoSurfaceContainerHighest,
    outline = IncognitoOutline,
    outlineVariant = IncognitoOutlineVariant,
    inverseSurface = IncognitoOnSurface,
    inverseOnSurface = IncognitoSurface,
    scrim = ChromeDarkScrim,
    error = ErrorCrimsonDark,
)

// Chrome-inspired soft pill and rounded card shape hierarchy
private val OpenBrowserShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp),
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
    isIncognito: Boolean = false,
    content: @Composable () -> Unit,
) {
    val useDarkPalette = isIncognito || darkTheme
    val colorScheme = when {
        isIncognito -> IncognitoColorScheme
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }
    val statusColors = if (useDarkPalette) {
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

    CompositionLocalProvider(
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

@Composable
fun resolveDarkTheme(appThemeMode: com.example.core.model.AppThemeMode): Boolean {
    return when (appThemeMode) {
        com.example.core.model.AppThemeMode.SYSTEM -> isSystemInDarkTheme()
        com.example.core.model.AppThemeMode.LIGHT -> false
        com.example.core.model.AppThemeMode.DARK -> true
    }
}
