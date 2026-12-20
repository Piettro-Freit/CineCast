package com.cinecast.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val Fallback = darkColorScheme(
    primary = Color(0xFFFFB74D), background = Color(0xFF0E0E10), surface = Color(0xFF16161A),
    surfaceVariant = Color(0xFF232329), onSurface = Color(0xFFEDEDED),
)

@Composable
fun CineCastTheme(content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    // Tema escuro por padrão; Dynamic Color (Android 12+) opcional.
    val scheme = if (Build.VERSION.SDK_INT >= 31) dynamicDarkColorScheme(ctx) else Fallback
    MaterialTheme(colorScheme = scheme, content = content)
}
