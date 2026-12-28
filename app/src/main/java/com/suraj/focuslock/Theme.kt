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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

val Ink = Color(0xFF0E0F13)
val Lime = Color(0xFFC8F54A)
val Cobalt = Color(0xFF3D4FE0)
val Coral = Color(0xFFFF7A66)
val Lilac = Color(0xFFB9A7FF)

private val Inter = FontFamily(
    Font(R.font.inter_light, FontWeight.Light),
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_semibold, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_heavy, FontWeight.ExtraBold),
)

private val Blue = Color(0xFF0A72E8)
private val LocalAccent = staticCompositionLocalOf { Blue }

/** The colour theme the user picked. */
val Accented: Color
    @Composable get() = LocalAccent.current

val Muted: Color
    @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

val Good: Color
    @Composable get() = if (MaterialTheme.colorScheme.background == Color.Black) Color(0xFF30D158) else Color(0xFF157F34)

private val light = lightColorScheme(
    onPrimary = Color.White,
    background = Color(0xFFF2F2F7),
    surface = Color(0xFFF2F2F7),
    surfaceContainer = Color.White,
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color.White,
    onBackground = Color.Black,
    onSurface = Color.Black,
    onSurfaceVariant = Color(0xFF66666C),
    outlineVariant = Color(0xFFD1D1D6),
)

private val dark = darkColorScheme(
    onPrimary = Color.White,
    background = Color.Black,
    surface = Color.Black,
    surfaceContainer = Color(0xFF1C1C1E),
    surfaceContainerHigh = Color(0xFF2C2C2E),
    surfaceContainerHighest = Color(0xFF1C1C1E),
    onBackground = Color.White,
    onSurface = Color.White,
    onSurfaceVariant = Color(0xFF9E9EA5),
    outlineVariant = Color(0xFF38383A),
)

private fun TextStyle.inter(weight: FontWeight? = null) =
    copy(fontFamily = Inter, fontWeight = weight ?: fontWeight)

private val base = Typography()
private val type = Typography(
    displayLarge = base.displayLarge.inter(FontWeight.Light),
    displayMedium = base.displayMedium.inter(FontWeight.Bold),
    displaySmall = base.displaySmall.inter(FontWeight.Bold),
    headlineLarge = base.headlineLarge.inter(FontWeight.ExtraBold),
    headlineMedium = base.headlineMedium.inter(FontWeight.Bold),
    headlineSmall = base.headlineSmall.inter(FontWeight.Bold),
    titleLarge = base.titleLarge.inter(FontWeight.Bold),
    titleMedium = base.titleMedium.inter(FontWeight.Bold),
    titleSmall = base.titleSmall.inter(),
    bodyLarge = base.bodyLarge.inter(),
    bodyMedium = base.bodyMedium.inter(),
    bodySmall = base.bodySmall.inter(),
    labelLarge = base.labelLarge.inter(FontWeight.SemiBold),
    labelMedium = base.labelMedium.inter(),
    labelSmall = base.labelSmall.inter(),
)

private val shapes = Shapes(medium = RoundedCornerShape(18.dp), large = RoundedCornerShape(24.dp))

/** [darkBars] is for a dark screen shown while the app theme is light. */
@Composable
fun FocusTheme(choice: String, accent: String, darkBars: Boolean = false, content: @Composable () -> Unit) {
    val tint = Color(accentOf(accent).argb)
    val isDark = when (choice) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }
    val activity = LocalContext.current as? ComponentActivity
    LaunchedEffect(isDark, darkBars) {
        // Keeps the status bar icons readable when the app theme differs from the phone's.
        val style = SystemBarStyle.auto(TRANSPARENT, TRANSPARENT) { isDark || darkBars }
        activity?.enableEdgeToEdge(style, style)
    }
    val scheme = if (isDark) dark else light
    val colors = scheme.copy(
        primary = tint,
        secondaryContainer = tint.copy(alpha = 0.14f),
        onSecondaryContainer = tint,
    )
    CompositionLocalProvider(LocalAccent provides tint) {
        MaterialTheme(colorScheme = colors, typography = type, shapes = shapes) {
            Surface(content = content)
        }
    }
}
