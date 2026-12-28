package com.suraj.focuslock

import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** A short tap you can feel. */
@Composable
fun rememberTap(): () -> Unit {
    val view = LocalView.current
    return remember(view) { { view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK) } }
}

/** A soft card. White (or dark grey) unless a colour is given. */
@Composable
fun Tile(
    modifier: Modifier = Modifier,
    color: Color? = null,
    ink: Color = Color.White,
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = color ?: MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (color != null) ink else MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

/** A large page title. */
@Composable
fun Heading(text: String) = Text(text, style = MaterialTheme.typography.headlineLarge)

@Composable
fun Label(text: String) = Text(text, style = MaterialTheme.typography.titleMedium)

@Composable
fun Big(text: String) = Text(text, style = MaterialTheme.typography.headlineMedium)

/** A rounded list, like the grouped lists on iPhone. */
@Composable
fun Group(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(content = content)
    }
}

@Composable
fun ListRow(
    title: String,
    subtitle: String = "",
    leading: @Composable (() -> Unit)? = null,
    last: Boolean = false,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = { if (onClick != null) Text("›", color = Muted, style = MaterialTheme.typography.titleLarge) },
) {
    Column(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            leading?.invoke()
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (subtitle.isNotEmpty()) Text(subtitle, color = Muted, style = MaterialTheme.typography.bodySmall)
            }
            trailing()
        }
        if (!last) HorizontalDivider(
            Modifier.padding(start = if (leading != null) 58.dp else 14.dp),
            thickness = 0.5.dp,
            color = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

/** A white icon on a coloured rounded square. */
@Composable
fun IconSquare(icon: Int, color: Color) {
    Box(Modifier.size(32.dp).clip(RoundedCornerShape(9.dp)).background(color), Alignment.Center) {
        Icon(painterResource(icon), null, Modifier.size(19.dp), tint = Color.White)
    }
}

/** An iPhone style switch. */
@Composable
fun Toggle(checked: Boolean, enabled: Boolean = true, description: String = "", change: (Boolean) -> Unit) {
    val tap = rememberTap()
    val track by animateColorAsState(
        if (checked) Color(0xFF34C759) else MaterialTheme.colorScheme.outlineVariant, label = "track",
    )
    val at by animateDpAsState(if (checked) 22.dp else 2.dp, label = "thumb")
    Box(
        Modifier.size(51.dp, 31.dp).alpha(if (enabled) 1f else 0.4f).clip(CircleShape).background(track)
            .semantics { contentDescription = description }
            .toggleable(value = checked, enabled = enabled, role = Role.Switch) { tap(); change(it) },
    ) {
        Box(Modifier.offset(x = at, y = 2.dp).size(27.dp).clip(CircleShape).background(Color.White))
    }
}

/** Equal parts in one track, one of them raised. */
@Composable
fun <T> Segmented(options: List<Pair<T, String>>, selected: T, pick: (T) -> Unit) {
    val tap = rememberTap()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)).padding(3.dp),
    ) {
        options.forEach { (value, label) ->
            val on = value == selected
            Box(
                Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(11.dp))
                    .background(if (on) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
                    .clickable { tap(); pick(value) },
                Alignment.Center,
            ) {
                Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
            }
        }
    }
}

@Composable
fun PrimaryButton(text: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.fillMaxWidth().height(56.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}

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
fun Chart(
    values: List<Int>,
    color: Color,
    label: (Int) -> String,
    modifier: Modifier = Modifier,
    average: Int? = null,
) {
    var picked by remember(values.size) { mutableStateOf<Int?>(null) }
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    val grow by animateFloatAsState(if (shown) 1f else 0f, tween(700), label = "grow")
    val tap = rememberTap()
    val rest = MaterialTheme.colorScheme.outlineVariant
    val line = Good

    fun select(x: Float, width: Int) {
        if (values.isEmpty() || width <= 0) return
        val index = (x / width * values.size).toInt().coerceIn(0, values.size - 1)
        if (index != picked) tap()
        picked = index
    }

    Column(modifier) {
        Text(
            picked?.takeIf { it < values.size }?.let { label(it) } ?: "Touch a bar for details",
            color = Muted,
            style = MaterialTheme.typography.bodySmall,
        )
        Canvas(
            Modifier.fillMaxWidth().height(130.dp).padding(top = 8.dp)
                .pointerInput(values.size) { detectTapGestures { select(it.x, size.width) } }
                .pointerInput(values.size) {
                    detectHorizontalDragGestures { change, _ -> select(change.position.x, size.width) }
                }
        ) {
            if (values.isEmpty()) return@Canvas
            val max = values.max().coerceAtLeast(1)
            val step = size.width / values.size
            val width = step * 0.74f
            values.forEachIndexed { i, v ->
                val h = (size.height * v / max * grow).coerceAtLeast(4.dp.toPx())
                // The chosen bar, or the newest one, is the coloured one.
                drawRoundRect(
                    if (i == (picked ?: (values.size - 1))) color else rest,
                    topLeft = Offset(i * step + (step - width) / 2, size.height - h),
                    size = Size(width, h),
                    cornerRadius = CornerRadius(minOf(width / 2, 8.dp.toPx())),
                )
            }
            if (average != null && average > 0) {
                val y = size.height - size.height * average.coerceAtMost(max) / max
                drawLine(
                    line, Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f)),
                )
            }
        }
    }
}

/** A smooth filled line. [mark] is the index where a dashed line is drawn. */
@Composable
fun LineChart(values: List<Int>, color: Color, mark: Int?, description: String) {
    val grey = Muted
    Canvas(Modifier.fillMaxWidth().height(130.dp).semantics { contentDescription = description }) {
        if (values.size < 2) return@Canvas
        val max = values.max().coerceAtLeast(1)
        fun at(i: Int) = Offset(
            size.width * i / (values.size - 1),
            size.height - (size.height - 8.dp.toPx()) * values[i] / max - 2.dp.toPx(),
        )
        val line = Path()
        line.moveTo(at(0).x, at(0).y)
        for (i in 1 until values.size) line.lineTo(at(i).x, at(i).y)
        val area = Path()
        area.addPath(line)
        area.lineTo(size.width, size.height)
        area.lineTo(0f, size.height)
        area.close()
        drawPath(area, color.copy(alpha = 0.14f))
        drawPath(line, color, style = Stroke(3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        if (mark != null && mark in values.indices) drawLine(
            grey, Offset(at(mark).x, 0f), Offset(at(mark).x, size.height), 1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f)),
        )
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
