package com.android.gemini.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val DarkColorScheme = darkColorScheme(
    primary = GeminiBlueLight,
    onPrimary = Color(0xFF062E6F),
    background = GeminiSurfaceDark,
    onBackground = GeminiOnDark,
    surface = GeminiSurfaceDark,
    onSurface = GeminiOnDark,
    surfaceVariant = GeminiSurfaceContainerDark,
    onSurfaceVariant = Color(0xFFC4C7C5),
)

private val LightColorScheme = lightColorScheme(
    primary = GeminiBlue,
    onPrimary = Color.White,
    background = GeminiSurfaceLight,
    onBackground = GeminiOnLight,
    surface = GeminiSurfaceLight,
    onSurface = GeminiOnLight,
    surfaceVariant = GeminiSurfaceContainerLight,
    onSurfaceVariant = Color(0xFF444746),
)

@Composable
fun GeminiTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }

        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography,
        content = content
    )
}
