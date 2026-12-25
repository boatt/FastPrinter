package com.zoro.mobileprinter.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

private val LightColors = lightColorScheme(
    primary = Color(0xFF006B75),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF9CF0F7),
    onPrimaryContainer = Color(0xFF002024),
    secondary = Color(0xFF4A6366),
    secondaryContainer = Color(0xFFCDE8EA),
    surface = Color(0xFFF7FAFA),
    surfaceVariant = Color(0xFFDCE5E5),
    error = Color(0xFFBA1A1A),
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFF5AD6E0),
    onPrimary = Color(0xFF00373D),
    primaryContainer = Color(0xFF005057),
    onPrimaryContainer = Color(0xFF9CF0F7),
    secondary = Color(0xFFB1CCCE),
    secondaryContainer = Color(0xFF334B4E),
    surface = Color(0xFF111C1D),
    surfaceVariant = Color(0xFF3A4A4C),
    error = Color(0xFFFFB4AB),
)

@Composable
fun MobilePrinterTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colors = if (darkTheme) DarkColors else LightColors
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.let { activity ->
                WindowCompat.getInsetsController(activity.window, view)
                    .isAppearanceLightStatusBars = !darkTheme
            }
        }
    }
    MaterialTheme(
        colorScheme = colors,
        typography = Typography(),
        content = content,
    )
}
