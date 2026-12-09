package com.galaxyswitchos.com.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.material3.LocalContentColor

private val DarkColorScheme = darkColorScheme(
    primary = Color(0xFF75B6FF),
    secondary = PurpleGrey80,
    tertiary = Pink80,
    background = Color(0xFF0E0F14),
    surface = Color(0xFF181B26)
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFF1668D9),
    secondary = PurpleGrey40,
    tertiary = Pink40,
    background = Color(0xFFEDEEF0),
    surface = Color(0xFFFFFFFF)
)

@Composable
fun GalaxySwitchOSTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) {
                dynamicDarkColorScheme(context)
            } else {
                dynamicLightColorScheme(context)
            }
        }

        darkTheme -> DarkColorScheme

        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = GalaxySwitchTypography,
    ) {
        CompositionLocalProvider(
            androidx.compose.ui.platform.LocalDensity provides androidx.compose.ui.unit.Density(
                android.util.DisplayMetrics.DENSITY_DEVICE_STABLE / 160f, fontScale = 1f),
            LocalContentColor provides colorScheme.onSurface
        ) {
            com.galaxyswitchos.com.LauncherOutlineClock()
            content()
        }
    }
}
