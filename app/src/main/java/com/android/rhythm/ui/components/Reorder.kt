package com.android.rhythm.ui.components

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.zIndex
import com.android.rhythm.R

/**
 * Drag and drop in a lazy list: drag an item by its handle over others to move it.
 *
 * While dragging, [onMove] is called each time the item passes another one, with their keys,
 * so the list can be reordered right away; [onDrop] when it's let go, to save the new order.
 */
class ReorderState(
    private val listState: LazyListState,
    private val onMove: (from: Any, to: Any) -> Unit,
    private val onDrop: (key: Any) -> Unit,
    private val canMoveOver: (Any) -> Boolean,
) {
    var draggingKey by mutableStateOf<Any?>(null)
        private set

    /** How far the dragged item is from its place in the list */
    var offset by mutableFloatStateOf(0f)
        private set

    fun start(key: Any) {
        draggingKey = key
        offset = 0f
    }

    fun drag(delta: Float) {
        val key = draggingKey ?: return
        offset += delta

        val visible = listState.layoutInfo.visibleItemsInfo
        val current = visible.firstOrNull { it.key == key } ?: return
        val center = current.offset + offset + current.size / 2f

        val target = visible.firstOrNull { item ->
            item.key != key && canMoveOver(item.key) &&
                    center >= item.offset && center < item.offset + item.size
        } ?: return

        onMove(key, target.key)
        // The item now sits where the target was: keep it under the finger
        offset += current.offset - target.offset
    }

    fun end() {
        val key = draggingKey ?: return
        draggingKey = null
        offset = 0f
        onDrop(key)
    }
}

@Composable
fun rememberReorderState(
    listState: LazyListState,
    onMove: (from: Any, to: Any) -> Unit,
    onDrop: (key: Any) -> Unit,
    canMoveOver: (Any) -> Boolean = { true },
): ReorderState {
    val currentOnMove by rememberUpdatedState(onMove)
    val currentOnDrop by rememberUpdatedState(onDrop)
    val currentCanMoveOver by rememberUpdatedState(canMoveOver)
    return remember(listState) {
        ReorderState(
            listState = listState,
            onMove = { from, to -> currentOnMove(from, to) },
            onDrop = { currentOnDrop(it) },
            canMoveOver = { currentCanMoveOver(it) },
        )
    }
}

/**
 * Put on each item of a reorderable list: lifts the dragged one, slides the others.
 */
@Composable
fun LazyItemScope.reorderableItem(state: ReorderState, key: Any): Modifier =
    when (state.draggingKey == key) {
        true -> Modifier
            .zIndex(1f)
            .graphicsLayer {
                translationY = state.offset
                shadowElevation = 16f
            }

        false -> Modifier.animateItem()
    }

/**
 * The handle to drag an item by.
 */
@Composable
fun DragHandle(state: ReorderState, key: Any, modifier: Modifier = Modifier) {
    Icon(
        imageVector = Icons.Rounded.DragHandle,
        contentDescription = stringResource(R.string.reorder),
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.pointerInput(key) {
            detectDragGestures(
                onDragStart = { state.start(key) },
                onDragEnd = { state.end() },
                onDragCancel = { state.end() },
            ) { change, amount ->
                change.consume()
                state.drag(amount.y)
            }
        },
    )
}
