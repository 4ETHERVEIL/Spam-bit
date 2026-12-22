package com.tgsender.app.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = Color(0xFF168ACD),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBFF),
    onPrimaryContainer = Color(0xFF00344F),
    inversePrimary = Color(0xFF8BD0F5),
    secondary = Color(0xFF4A6172),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD3E8F7),
    onSecondaryContainer = Color(0xFF041E2C),
    tertiary = Color(0xFF9A5B00),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFDCBE),
    onTertiaryContainer = Color(0xFF311400),
    background = Color(0xFFF4F7FA),
    onBackground = Color(0xFF101C24),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF101C24),
    surfaceVariant = Color(0xFFE4EDF3),
    onSurfaceVariant = Color(0xFF43545F),
    surfaceTint = Color(0xFF168ACD),
    inverseSurface = Color(0xFF2B3843),
    inverseOnSurface = Color(0xFFEEF3F7),
    outline = Color(0xFF72848F),
    outlineVariant = Color(0xFFC3D0D9),
    error = Color(0xFFBA1A1A),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    surfaceBright = Color(0xFFFFFFFF),
    surfaceDim = Color(0xFFD7E1E8),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7FAFC),
    surfaceContainer = Color(0xFFEEF3F7),
    surfaceContainerHigh = Color(0xFFE7EEF4),
    surfaceContainerHighest = Color(0xFFDFE8EF),
    scrim = Color(0xFF000000)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF5CC2F2),
    onPrimary = Color(0xFF00344F),
    primaryContainer = Color(0xFF0B4A6B),
    onPrimaryContainer = Color(0xFFCDEBFF),
    inversePrimary = Color(0xFF168ACD),
    secondary = Color(0xFFB1CBDD),
    onSecondary = Color(0xFF1C3444),
    secondaryContainer = Color(0xFF334B5B),
    onSecondaryContainer = Color(0xFFCDE5F8),
    tertiary = Color(0xFFFFB86B),
    onTertiary = Color(0xFF512900),
    tertiaryContainer = Color(0xFF733E00),
    onTertiaryContainer = Color(0xFFFFDCBE),
    background = Color(0xFF0E1621),
    onBackground = Color(0xFFE1E9EF),
    surface = Color(0xFF141F2A),
    onSurface = Color(0xFFE1E9EF),
    surfaceVariant = Color(0xFF26343F),
    onSurfaceVariant = Color(0xFFB6C6D1),
    surfaceTint = Color(0xFF5CC2F2),
    inverseSurface = Color(0xFFE1E9EF),
    inverseOnSurface = Color(0xFF2B3843),
    outline = Color(0xFF81929D),
    outlineVariant = Color(0xFF3E4E5A),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    surfaceBright = Color(0xFF34414D),
    surfaceDim = Color(0xFF0E1621),
    surfaceContainerLowest = Color(0xFF091118),
    surfaceContainerLow = Color(0xFF121C27),
    surfaceContainer = Color(0xFF17232F),
    surfaceContainerHigh = Color(0xFF1F2C38),
    surfaceContainerHighest = Color(0xFF293744),
    scrim = Color(0xFF000000)
)

@Composable
fun TGSenderTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
