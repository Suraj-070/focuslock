package com.suraj.focuslock

import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/** A round glass that fills with moving liquid as [fill] goes from 0 to 1. */
@Composable
fun LiquidOrb(fill: Float, color: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val level by animateFloatAsState(fill.coerceIn(0f, 1f), tween(1000, easing = LinearEasing), label = "level")
    val phase by rememberInfiniteTransition(label = "wave").animateFloat(
        0f, (2 * PI).toFloat(),
        infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart),
        label = "phase",
    )
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val circle = Path().apply { addOval(androidx.compose.ui.geometry.Rect(Offset.Zero, size)) }
            drawCircle(color.copy(alpha = 0.12f))
            clipPath(circle) {
                fun wave(shift: Float, alpha: Float) {
                    val top = size.height * (1f - (0.08f + 0.84f * level))
                    val path = Path()
                    path.moveTo(0f, size.height)
                    var x = 0f
                    while (x <= size.width + 8f) {
                        val y = top + sin(x / size.width * 2 * PI.toFloat() + phase + shift) * 8.dp.toPx()
                        path.lineTo(x, y)
                        x += 8f
                    }
                    path.lineTo(size.width, size.height)
                    path.close()
                    drawPath(path, color.copy(alpha = alpha))
                }
                wave(2.2f, 0.25f)
                wave(0f, 0.45f)
            }
        }
        content()
    }
}

/** Fills while held and fires once full, so a session never starts by accident. */
@Composable
fun HoldButton(text: String, enabled: Boolean, color: Color, onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val view = LocalView.current
    val done by rememberUpdatedState(onDone)

    Box(
        Modifier.fillMaxWidth().height(60.dp).clip(RoundedCornerShape(18.dp))
            .background(color.copy(alpha = if (enabled) 1f else 0.35f))
            // Screen readers get a normal button.
            .semantics { onClick { if (enabled) done(); enabled } }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(onPress = {
                    val filling = scope.launch {
                        progress.animateTo(1f, tween(900, easing = LinearEasing))
                        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                        done()
                    }
                    tryAwaitRelease()
                    filling.cancel()
                    scope.launch { progress.snapTo(0f) }
                })
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            drawRect(Color.Black.copy(alpha = 0.3f), size = Size(size.width * progress.value, size.height))
        }
        Text(text, color = Color.White, style = MaterialTheme.typography.titleMedium)
    }
}

private class Flake(val x: Float, val speed: Float, val spin: Float, val color: Color)

/** Confetti and a short summary after a finished session. */
@Composable
fun Celebration(minutes: Int, dismiss: () -> Unit) {
    val fall = remember { Animatable(0f) }
    val view = LocalView.current
    val flakes = remember {
        val colors = listOf(Lime, Coral, Lilac, Cobalt, Color.White)
        List(90) {
            Flake(Random.nextFloat(), 0.6f + Random.nextFloat() * 0.8f, Random.nextFloat() * 720f, colors.random())
        }
    }
    LaunchedEffect(Unit) {
        view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        fall.animateTo(1f, tween(3000, easing = LinearEasing))
    }
    Box(
        Modifier.fillMaxSize().background(Ink.copy(alpha = 0.94f))
            // Swallows touches so the screen behind cannot be used.
            .pointerInput(Unit) { detectTapGestures { } },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.matchParentSize()) {
            flakes.forEach { f ->
                val at = Offset(f.x * size.width, -40f + fall.value * f.speed * (size.height + 80f) * 1.4f)
                rotate(f.spin * fall.value, at) {
                    drawRect(f.color, at, Size(8.dp.toPx(), 14.dp.toPx()))
                }
            }
        }
        Column(
            Modifier.padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("🌻", style = MaterialTheme.typography.displayLarge)
            Text("Session done", color = Color.White, style = MaterialTheme.typography.displaySmall)
            Text(
                "${Analytics.duration(minutes)} of focus. A new plant is in your garden.",
                color = Color.White,
                textAlign = TextAlign.Center,
            )
            CompositionLocalProvider(LocalContentColor provides Color.White) { Pill("Nice") { dismiss() } }
        }
    }
}
