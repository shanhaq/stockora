package com.zyvo.stockora.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColors = lightColorScheme(
    primary = Emerald,
    onPrimary = androidx.compose.ui.graphics.Color.White,
    primaryContainer = EmeraldContainer,
    onPrimaryContainer = OnEmeraldContainer,
    secondary = Emerald,
    onSecondary = androidx.compose.ui.graphics.Color.White,
    secondaryContainer = Mint,
    onSecondaryContainer = OnEmeraldContainer,
    background = BgLight,
    onBackground = InkLight,
    surface = SurfaceLight,
    onSurface = InkLight,
    surfaceVariant = SurfaceVariantLight,
    onSurfaceVariant = InkSoftLight,
    outline = OutlineLight,
    outlineVariant = OutlineLight,
    error = DangerRed,
    onError = androidx.compose.ui.graphics.Color.White,
    errorContainer = DangerSoft,
    onErrorContainer = DangerRed
)

private val DarkColors = darkColorScheme(
    primary = EmeraldLight,
    onPrimary = androidx.compose.ui.graphics.Color(0xFF00201A),
    primaryContainer = EmeraldDark,
    onPrimaryContainer = EmeraldContainer,
    secondary = EmeraldLight,
    onSecondary = androidx.compose.ui.graphics.Color(0xFF00201A),
    secondaryContainer = androidx.compose.ui.graphics.Color(0xFF17332D),
    onSecondaryContainer = EmeraldContainer,
    background = BgDark,
    onBackground = InkDark,
    surface = SurfaceDark,
    onSurface = InkDark,
    surfaceVariant = SurfaceVariantDark,
    onSurfaceVariant = InkSoftDark,
    outline = OutlineDark,
    outlineVariant = OutlineDark,
    error = androidx.compose.ui.graphics.Color(0xFFF2938B),
    onError = androidx.compose.ui.graphics.Color(0xFF3A0B07),
    errorContainer = androidx.compose.ui.graphics.Color(0xFF4A1713),
    onErrorContainer = androidx.compose.ui.graphics.Color(0xFFF2938B)
)

@Composable
fun StockoraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            window.statusBarColor = android.graphics.Color.TRANSPARENT
            window.navigationBarColor = android.graphics.Color.TRANSPARENT
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }
    MaterialTheme(
        colorScheme = colors,
        typography = StockoraTypography,
        content = content
    )
}
