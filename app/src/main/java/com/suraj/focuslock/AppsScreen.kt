package com.suraj.focuslock

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun AppsScreen(modifier: Modifier, state: State, apps: List<AppInfo>, change: Change) {
    var search by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("All") }
    var options by remember { mutableStateOf<AppInfo?>(null) }
    val categories = remember(apps) { listOf("All") + apps.map { it.category }.distinct().sorted() }
    val shown = remember(apps, search, category) {
        apps.filter {
            it.name.contains(search, ignoreCase = true) && (category == "All" || it.category == category)
        }
    }

    Column(modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Spacer(Modifier.height(8.dp))
        Heading("Apps")
        Choices(profileNames.map { it to it }, state.profile) { change { setProfile(it) } }
        OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            label = { Text("Search apps (${state.blocked.size} blocked)") },
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            categories.forEach { name -> Pill(name, selected = name == category) { category = name } }
        }
        if (category != "All") Pill("Block all $category apps in ${state.profile}", Modifier.fillMaxWidth()) {
            change { blockAll(apps.filter { it.category == category }.map { it.pkg }) }
        }
        Text("Swipe right to block or unblock. Swipe left or tap for more.", style = MaterialTheme.typography.bodySmall)
        LazyColumn(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(shown, key = { it.pkg }) { app ->
                val blocked = app.pkg in state.blocked
                // Strict mode never lets a rule that is in use be removed.
                val canToggle = !(blocked && state.strict && state.inUse(state.profile))
                SwipeRow(
                    right = if (blocked) "Unblock" else "Block",
                    onRight = { if (canToggle) change { setBlocked(app.pkg, !blocked) } },
                    onLeft = { options = app },
                ) {
                    AppIcon(app)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(app.name, style = MaterialTheme.typography.titleMedium)
                        val notes = listOfNotNull(
                            state.limits[app.pkg]?.let { "$it min a day" },
                            "pause".takeIf { app.pkg in state.pause },
                            "watched".takeIf { app.pkg in state.watched },
                        )
                        Text(
                            if (notes.isEmpty()) app.category else notes.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = blocked,
                        onCheckedChange = { change { setBlocked(app.pkg, it) } },
                        enabled = canToggle,
                    )
                }
            }
        }
    }

    options?.let { app ->
        val paused = app.pkg in state.pause
        val watched = app.pkg in state.watched
        AlertDialog(
            onDismissRequest = { options = null },
            title = { Text(app.name) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Label("Daily limit")
                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        listOf(0, 15, 30, 60, 120).forEach { m ->
                            Pill(
                                if (m == 0) "None" else "$m min",
                                selected = (state.limits[app.pkg] ?: 0) == m,
                                enabled = !state.locked,
                            ) { change { setLimit(app.pkg, m) } }
                        }
                    }
                    Label("Extras")
                    Pill(
                        if (paused) "10 second pause is on" else "Add a 10 second pause",
                        Modifier.fillMaxWidth(),
                        selected = paused,
                        enabled = !(paused && state.locked),
                    ) { change { setPause(app.pkg, !paused) } }
                    Pill(
                        if (watched) "Watched in Insights" else "Watch in Insights",
                        Modifier.fillMaxWidth(),
                        selected = watched,
                    ) { change { setWatched(app.pkg, !watched) } }
                }
            },
            confirmButton = { TextButton(onClick = { options = null }) { Text("Done") } },
        )
    }
}

@Composable
private fun SwipeRow(
    right: String,
    onRight: () -> Unit,
    onLeft: () -> Unit,
    content: @Composable RowScope.() -> Unit,
) {
    var offset by remember { mutableFloatStateOf(0f) }
    val shown by animateFloatAsState(offset, label = "swipe")
    val tap = rememberTap()
    val limit = 220f

    Box {
        if (shown > 20f) Text(right, Modifier.align(Alignment.CenterStart).padding(start = 16.dp))
        if (shown < -20f) Text("Options", Modifier.align(Alignment.CenterEnd).padding(end = 16.dp))
        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = Modifier.offset { IntOffset(shown.roundToInt(), 0) }
                .draggable(
                    orientation = Orientation.Horizontal,
                    state = rememberDraggableState { offset = (offset + it).coerceIn(-limit, limit) },
                    onDragStopped = {
                        if (offset > limit * 0.6f) { tap(); onRight() }
                        if (offset < -limit * 0.6f) { tap(); onLeft() }
                        offset = 0f
                    },
                )
                .clickable { onLeft() },
        ) {
            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically, content = content)
        }
    }
}
