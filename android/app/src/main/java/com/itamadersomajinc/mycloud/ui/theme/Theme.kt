package com.itamadersomajinc.mycloud.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val Blue = Color(0xFF2F6FED)
private val BlueContainer = Color(0xFFD8E2FF)
private val Teal = Color(0xFF00696E)
private val DarkSurface = Color(0xFF101317)
private val DarkSurfaceVariant = Color(0xFF1B1F24)

val Accent = Color(0xFF4F9CF9)

private val LightColors: ColorScheme = lightColorScheme(
    primary = Blue,
    onPrimary = Color.White,
    primaryContainer = BlueContainer,
    onPrimaryContainer = Color(0xFF001945),
    secondary = Teal,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF9CF1F6),
    background = Color(0xFFF8F9FC),
    onBackground = Color(0xFF191C20),
    surface = Color.White,
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE2E6EE),
    onSurfaceVariant = Color(0xFF44474E),
    outline = Color(0xFFB4B8C0),
    error = Color(0xFFBA1A1A)
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFFA8C8FF),
    onPrimary = Color(0xFF00305F),
    primaryContainer = Color(0xFF12478C),
    onPrimaryContainer = Color(0xFFD8E2FF),
    secondary = Color(0xFF80D4DA),
    onSecondary = Color(0xFF00363A),
    background = DarkSurface,
    onBackground = Color(0xFFE2E2E6),
    surface = Color(0xFF15181D),
    onSurface = Color(0xFFE2E2E6),
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = Color(0xFFC4C7CE),
    outline = Color(0xFF8E9199),
    error = Color(0xFFFFB4AB)
)

@Composable
fun TeleVaultTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colors = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> DarkColors
        else -> LightColors
    }
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? android.app.Activity)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !darkTheme
        }
    }
    MaterialTheme(colorScheme = colors, typography = TvTypography, content = content)
}
