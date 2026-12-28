package com.suraj.focuslock

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp

/** A short tap you can feel. */
@Composable
fun rememberTap(): () -> Unit {
    val view = LocalView.current
    return remember(view) { { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) } }
}

/** A rounded colour block. White (or dark grey) unless a colour is given. */
@Composable
fun Tile(
    modifier: Modifier = Modifier,
    color: Color? = null,
    ink: Color = Ink,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(32.dp),
        color = color ?: MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (color != null) ink else MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    }
}

@Composable
fun Heading(text: String) = Text(text, style = MaterialTheme.typography.headlineLarge)

@Composable
fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge)

@Composable
fun Big(text: String) = Text(text, style = MaterialTheme.typography.displaySmall)

/** A pill that takes its colours from whatever it sits on. */
@Composable
fun Pill(
    text: String,
    modifier: Modifier = Modifier,
    selected: Boolean = true,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    val ink = LocalContentColor.current
    val tap = rememberTap()
    val fill by animateColorAsState(if (selected) ink else ink.copy(alpha = 0.09f), label = "pill")
    val on = if (ink.luminance() > 0.5f) Ink else Color.White
    Box(
        modifier.clip(CircleShape).background(fill.copy(alpha = fill.alpha * if (enabled) 1f else 0.35f))
            .clickable(enabled = enabled) { tap(); onClick() }
            .padding(horizontal = 18.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (selected) on else ink, style = MaterialTheme.typography.labelLarge)
    }
}

/** A row of pills where one is selected. */
@Composable
fun <T> Choices(options: List<Pair<T, String>>, selected: T, pick: (T) -> Unit) {
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        options.forEach { (value, label) ->
            Pill(label, selected = value == selected) { pick(value) }
        }
    }
}

/** Bars that grow in. Tap or drag across them to read a value. */
@Composable
fun Chart(values: List<Int>, color: Color, label: (Int) -> String, modifier: Modifier = Modifier) {
    var picked by remember(values.size) { mutableStateOf<Int?>(null) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val grow by animateFloatAsState(if (shown) 1f else 0f, tween(700), label = "grow")
    val tap = rememberTap()

    fun select(x: Float, width: Int) {
        if (values.isEmpty() || width <= 0) return
        val index = (x / width * values.size).toInt().coerceIn(0, values.size - 1)
        if (index != picked) tap()
        picked = index
    }

    Column(modifier) {
        Text(
            picked?.takeIf { it < values.size }?.let { label(it) } ?: "Touch a bar for details",
            style = MaterialTheme.typography.labelLarge,
        )
        Canvas(
            Modifier.fillMaxWidth().height(110.dp).padding(top = 8.dp)
                .pointerInput(values.size) { detectTapGestures { select(it.x, size.width) } }
                .pointerInput(values.size) {
                    detectHorizontalDragGestures { change, _ -> select(change.position.x, size.width) }
                }
        ) {
            if (values.isEmpty()) return@Canvas
            val max = values.max().coerceAtLeast(1)
            val step = size.width / values.size
            val width = step * 0.7f
            values.forEachIndexed { i, v ->
                val h = (size.height * v / max * grow).coerceAtLeast(4.dp.toPx())
                drawRoundRect(
                    if (picked == null || picked == i) color else color.copy(alpha = 0.4f),
                    topLeft = Offset(i * step + (step - width) / 2, size.height - h),
                    size = Size(width, h),
                    cornerRadius = CornerRadius(width / 2),
                )
            }
        }
    }
}

/** A ring that fills as [progress] goes from 0 to 1. */
@Composable
fun Ring(progress: Float, color: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), tween(800), label = "ring")
    Box(modifier, contentAlignment = Alignment.Center) {
        val track = color.copy(alpha = 0.2f)
        Canvas(Modifier.matchParentSize()) {
            val stroke = Stroke(14.dp.toPx(), cap = StrokeCap.Round)
            val inset = stroke.width / 2
            val arc = Size(size.width - stroke.width, size.height - stroke.width)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = stroke)
            drawArc(color, -90f, 360f * shown, false, Offset(inset, inset), arc, style = stroke)
        }
        content()
    }
}

@Composable
fun AppIcon(app: AppInfo?, size: Int = 40) {
    if (app != null) {
        Image(app.icon.asImageBitmap(), null, Modifier.size(size.dp))
    } else {
        Box(Modifier.size(size.dp).clip(RoundedCornerShape(12.dp)).background(Lilac))
    }
}

fun clock(minute: Int) = "%02d:%02d".format(minute / 60 % 24, minute % 60)
