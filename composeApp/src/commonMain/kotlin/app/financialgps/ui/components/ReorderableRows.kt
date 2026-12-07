package app.financialgps.ui.components

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import app.financialgps.ui.theme.AppSpacing
import kotlin.math.abs

internal fun List<Long>.moveTo(from: Long, to: Long): List<Long> = toMutableList().apply {
    val target = indexOf(to)
    removeAt(indexOf(from))
    add(target, from)
}

@Composable
internal fun <T> ReorderableRows(
    items: List<T>,
    itemId: (T) -> Long,
    itemName: (T) -> String,
    enabled: Boolean,
    onMove: (Long, Long) -> Unit,
    spacing: androidx.compose.ui.unit.Dp = AppSpacing.md,
    row: @Composable (item: T, modifier: Modifier, handle: Modifier, lifted: Boolean) -> Unit,
) {
    val ids = items.map(itemId)
    val centers = remember(ids) { mutableMapOf<Long, Float>() }
    var moving by remember(ids) { mutableStateOf<Long?>(null) }
    var distance by remember(ids) { mutableFloatStateOf(0f) }
    Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
        items.forEachIndexed { index, item ->
            val id = ids[index]
            key(id) {
                val lifted = moving == id
                val drag = rememberDraggableState { distance += it }
                val handle = Modifier.size(AppSpacing.minimumTouchTarget)
                    .draggable(
                        drag, Orientation.Vertical, enabled = enabled && ids.size > 1,
                        onDragStarted = { distance = 0f; moving = id },
                        onDragStopped = {
                            val origin = centers[id]
                            val target = origin?.let { start ->
                                ids.filter { it in centers }.minByOrNull { abs(centers.getValue(it) - start - distance) }
                            }
                            moving = null
                            distance = 0f
                            if (target != null && target != id) onMove(id, target)
                        },
                    )
                    .semantics {
                        contentDescription = "Reorder ${itemName(item)}"
                        if (enabled) customActions = buildList {
                            if (index > 0) add(CustomAccessibilityAction("Move up") {
                                onMove(id, ids[index - 1])
                                true
                            })
                            if (index < ids.lastIndex) add(CustomAccessibilityAction("Move down") {
                                onMove(id, ids[index + 1])
                                true
                            })
                        }
                    }
                row(
                    item,
                    Modifier.zIndex(if (lifted) 1f else 0f)
                        .onGloballyPositioned { if (!lifted) centers[id] = it.positionInRoot().y + it.size.height / 2f }
                        .graphicsLayer { translationY = if (lifted) distance else 0f },
                    handle,
                    lifted,
                )
            }
        }
    }
}
