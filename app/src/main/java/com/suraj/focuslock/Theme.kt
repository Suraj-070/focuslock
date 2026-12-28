package com.suraj.focuslock

import android.graphics.Color.TRANSPARENT
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Surface
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp

val Ink = Color(0xFF0E0F13)
val Lime = Color(0xFFC8F54A)
val Cobalt = Color(0xFF3D4FE0)
val Coral = Color(0xFFFF7A66)
val Lilac = Color(0xFFB9A7FF)

val Display = FontFamily(Font(R.font.display))

private val LocalAccent = staticCompositionLocalOf { Lime }

/** The colour theme the user picked. */
val Accented: Color
    @Composable get() = LocalAccent.current

private val light = lightColorScheme(
    primary = Ink,
    onPrimary = Color.White,
    secondaryContainer = Lime,
    onSecondaryContainer = Ink,
    background = Color(0xFFF1F2F6),
    surface = Color(0xFFF1F2F6),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    onBackground = Ink,
    onSurface = Ink,
    onSurfaceVariant = Color(0xFF5C5F6B),
)

private val dark = darkColorScheme(
    primary = Lime,
    onPrimary = Ink,
    secondaryContainer = Color(0xFF3A4A12),
    onSecondaryContainer = Lime,
    background = Ink,
    surface = Ink,
    surfaceContainer = Color(0xFF1A1C23),
    surfaceContainerHigh = Color(0xFF23252D),
    surfaceContainerHighest = Color(0xFF1A1C23),
)

private val base = Typography()
private val type = base.copy(
    displayLarge = base.displayLarge.copy(fontFamily = Display),
    displayMedium = base.displayMedium.copy(fontFamily = Display),
    displaySmall = base.displaySmall.copy(fontFamily = Display),
    headlineLarge = base.headlineLarge.copy(fontFamily = Display),
    headlineMedium = base.headlineMedium.copy(fontFamily = Display),
    headlineSmall = base.headlineSmall.copy(fontFamily = Display),
    titleLarge = base.titleLarge.copy(fontFamily = Display),
)

private val shapes = Shapes(medium = RoundedCornerShape(24.dp), large = RoundedCornerShape(28.dp))

@Composable
fun FocusTheme(choice: String, accent: String, content: @Composable () -> Unit) {
    val tint = Color(accentOf(accent).argb)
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
    val colors = if (isDark) dark.copy(primary = tint, onSecondaryContainer = tint)
    else light.copy(secondaryContainer = tint)
    CompositionLocalProvider(LocalAccent provides tint) {
        MaterialTheme(colorScheme = colors, typography = type, shapes = shapes) {
            Surface(content = content)
        }
    }
}
