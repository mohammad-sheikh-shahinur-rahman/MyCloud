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

private val Brand = Color(0xFF1A73E8)
private val BrandContainer = Color(0xFFE8F0FE)
private val Violet = Color(0xFF7B61FF)
private val LightBackground = Color(0xFFF7F9FC)
private val DarkSurface = Color(0xFF0A0D12)
private val DarkSurfaceVariant = Color(0xFF171B22)

val Accent = Color(0xFF4F9CF9)

private val LightColors: ColorScheme = lightColorScheme(
    primary = Brand,
    onPrimary = Color.White,
    primaryContainer = BrandContainer,
    onPrimaryContainer = Color(0xFF063E2B),
    secondary = Violet,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE8E4FF),
    background = LightBackground,
    onBackground = Color(0xFF191C20),
    surface = Color.White,
    onSurface = Color(0xFF191C20),
    surfaceVariant = Color(0xFFE2E6EE),
    onSurfaceVariant = Color(0xFF44474E),
    outline = Color(0xFFB4B8C0),
    error = Color(0xFFBA1A1A)
)

private val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFFA8C7FF),
    onPrimary = Color(0xFF003060),
    primaryContainer = Color(0xFF174A87),
    onPrimaryContainer = Color(0xFFD8E2FF),
    secondary = Color(0xFFC6BEFF),
    onSecondary = Color(0xFF2E1F78),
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
    dynamicColor: Boolean = false,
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
