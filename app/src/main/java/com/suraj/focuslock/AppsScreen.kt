package com.suraj.focuslock

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun AppsScreen(modifier: Modifier, state: State, apps: List<AppInfo>, change: Change) {
    var search by remember { mutableStateOf("") }
    var options by remember { mutableStateOf<AppInfo?>(null) }
    val shown = remember(apps, search) { apps.filter { it.name.contains(search, ignoreCase = true) } }
    // Social and video first, since they are the usual distractions.
    val groups = remember(shown) {
        val order = listOf("Social", "Video", "Games")
        shown.groupBy { it.category }.toList().sortedBy { (name, _) ->
            order.indexOf(name).let { if (it < 0) order.size else it }
        }
    }

    LazyColumn(
        modifier.padding(horizontal = 18.dp),
        contentPadding = PaddingValues(top = 12.dp, bottom = TabBarSpace),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Heading("Apps")
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    placeholder = { Text("Search") },
                    singleLine = true,
                    shape = MaterialTheme.shapes.medium,
                    modifier = Modifier.fillMaxWidth(),
                )
                Segmented(profileNames.map { it to it }, state.profile) { change { setProfile(it) } }
                Text(
                    "${state.blocked.size} blocked. Swipe right to block, left or tap for more.",
                    color = Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (apps.isEmpty()) item {
            Box(Modifier.fillMaxWidth().padding(48.dp), Alignment.Center) { CircularProgressIndicator() }
        }
        groups.forEach { (category, list) ->
            item(key = "head-$category") {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        category.uppercase(),
                        Modifier.weight(1f),
                        color = Muted,
                        style = MaterialTheme.typography.labelMedium,
                    )
                    // Blocks every app of this kind, not only the ones the search shows.
                    TextButton(onClick = {
                        change { blockAll(apps.filter { it.category == category }.map { it.pkg }) }
                    }) { Text("Block all") }
                }
            }
            itemsIndexed(list, key = { _, app -> app.pkg }) { index, app ->
                val blocked = app.pkg in state.blocked
                // Strict mode never lets a rule that is in use be removed.
                val canToggle = !(blocked && state.strict && state.inUse(state.profile))
                val top = if (index == 0) 22.dp else 0.dp
                val bottom = if (index == list.lastIndex) 22.dp else 0.dp
                SwipeRow(
                    shape = RoundedCornerShape(top, top, bottom, bottom),
                    right = if (blocked) "Unblock" else "Block",
                    onRight = { if (canToggle) change { setBlocked(app.pkg, !blocked) } },
                    onLeft = { options = app },
                ) {
                    val notes = listOfNotNull(
                        state.limits[app.pkg]?.let { "$it min a day" },
                        "10 second pause".takeIf { app.pkg in state.pause },
                        "watched".takeIf { app.pkg in state.watched },
                    )
                    ListRow(
                        app.name,
                        notes.joinToString(", ").ifEmpty { "Not limited" },
                        leading = { AppIcon(app, 34) },
                        last = index == list.lastIndex,
                    ) {
                        Toggle(blocked, canToggle, "Block ${app.name}") { change { setBlocked(app.pkg, it) } }
                    }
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
    shape: Shape,
    right: String,
    onRight: () -> Unit,
    onLeft: () -> Unit,
    content: @Composable () -> Unit,
) {
    var offset by remember { mutableFloatStateOf(0f) }
    val shown by animateFloatAsState(offset, label = "swipe")
    val tap = rememberTap()
    val limit = 220f

    Box {
        if (shown > 20f) Text(right, Modifier.align(Alignment.CenterStart).padding(start = 16.dp))
        if (shown < -20f) Text("Options", Modifier.align(Alignment.CenterEnd).padding(end = 16.dp))
        Surface(
            shape = shape,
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
            content()
        }
    }
}
