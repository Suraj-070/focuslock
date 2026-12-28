package com.suraj.focuslock

import android.graphics.Color.TRANSPARENT
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val light = lightColorScheme(
    primary = Color(0xFF4F46E5),
    secondaryContainer = Color(0xFFE0E7FF),
    background = Color(0xFFF8F8FC),
    surface = Color(0xFFF8F8FC),
)

private val dark = darkColorScheme(
    primary = Color(0xFFA5B4FC),
    onPrimary = Color(0xFF1E1B4B),
    secondaryContainer = Color(0xFF312E81),
    background = Color(0xFF0D0D18),
    surface = Color(0xFF0D0D18),
)

@Composable
fun FocusTheme(choice: String, content: @Composable () -> Unit) {
    val isDark = when (choice) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val activity = LocalContext.current as? ComponentActivity
    LaunchedEffect(isDark) {
        // Keeps the status bar icons readable when the app theme differs from the phone's.
        val style = SystemBarStyle.auto(TRANSPARENT, TRANSPARENT) { isDark }
        activity?.enableEdgeToEdge(style, style)
    }
    MaterialTheme(colorScheme = if (isDark) dark else light) {
        Surface(content = content)
    }
}
