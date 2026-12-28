package com.suraj.focuslock

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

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
        shape = RoundedCornerShape(28.dp),
        color = color ?: MaterialTheme.colorScheme.surfaceContainer,
        contentColor = if (color != null) ink else MaterialTheme.colorScheme.onSurface,
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable
fun Heading(text: String) = Text(text, style = MaterialTheme.typography.headlineLarge)

@Composable
fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge)

@Composable
fun Big(text: String) = Text(text, style = MaterialTheme.typography.displaySmall)

/** A row of choices where one is selected. */
@Composable
fun <T> Choices(options: List<Pair<T, String>>, selected: T, pick: (T) -> Unit) {
    @OptIn(ExperimentalLayoutApi::class)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            FilterChip(selected = value == selected, onClick = { pick(value) }, label = { Text(label) })
        }
    }
}

@Composable
fun Bars(values: List<Int>, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().height(96.dp)) {
        if (values.isEmpty()) return@Canvas
        val max = values.max().coerceAtLeast(1)
        val step = size.width / values.size
        val width = step * 0.68f
        values.forEachIndexed { i, v ->
            val h = (size.height * v / max).coerceAtLeast(3.dp.toPx())
            drawRoundRect(
                color,
                topLeft = Offset(i * step + (step - width) / 2, size.height - h),
                size = Size(width, h),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(width / 3),
            )
        }
    }
}

/** A ring that fills as [progress] goes from 0 to 1. */
@Composable
fun Ring(progress: Float, color: Color, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Box(modifier, contentAlignment = Alignment.Center) {
        val track = color.copy(alpha = 0.2f)
        Canvas(Modifier.matchParentSize()) {
            val stroke = Stroke(14.dp.toPx(), cap = StrokeCap.Round)
            val inset = stroke.width / 2
            val arc = Size(size.width - stroke.width, size.height - stroke.width)
            drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = stroke)
            drawArc(color, -90f, 360f * progress.coerceIn(0f, 1f), false, Offset(inset, inset), arc, style = stroke)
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
