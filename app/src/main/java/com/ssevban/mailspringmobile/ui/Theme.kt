package com.ssevban.mailspringmobile.ui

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

private val Light = lightColorScheme(
    primary = Color(0xFF00658E), onPrimary = Color.White,
    primaryContainer = Color(0xFFC7E7FF), onPrimaryContainer = Color(0xFF001E2E),
    secondaryContainer = Color(0xFFD2E5F5), onSecondaryContainer = Color(0xFF0B1D29),
    surface = Color(0xFFF6FAFE), onSurface = Color(0xFF171C1F), onSurfaceVariant = Color(0xFF41484D),
    outline = Color(0xFF71787E), outlineVariant = Color(0xFFC1C7CE),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF84CFFF), onPrimary = Color(0xFF00344C),
    primaryContainer = Color(0xFF004C6C), onPrimaryContainer = Color(0xFFC7E7FF),
    secondaryContainer = Color(0xFF354A58), onSecondaryContainer = Color(0xFFD2E5F5),
    surface = Color(0xFF0F1417), onSurface = Color(0xFFDEE3E7), onSurfaceVariant = Color(0xFFC1C7CE),
    outline = Color(0xFF8B9198), outlineVariant = Color(0xFF41484D),
)

/** Wallpaper colors on Android 12+, a fixed blue scheme before that. */
@Composable
fun AppTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> Dark
        else -> Light
    }
    MaterialTheme(colorScheme = colors, content = content)
}
