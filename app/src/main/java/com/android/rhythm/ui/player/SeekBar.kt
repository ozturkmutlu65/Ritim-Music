package com.android.rhythm.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/**
 * A thin seek bar, like Spotify's: a line with a small round thumb that grows while dragged.
 *
 * @param fraction Played part, 0..1
 * @param onSeeking Called while dragging with the fraction under the finger (null when done)
 * @param onSeek Called with the final fraction
 */
@Composable
fun SeekBar(
    fraction: Float,
    onSeeking: (Float?) -> Unit,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Color.White,
    trackColor: Color = Color.White.copy(alpha = 0.3f),
) {
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableStateOf(0f) }
    val currentOnSeeking by rememberUpdatedState(onSeeking)
    val currentOnSeek by rememberUpdatedState(onSeek)

    val shown = if (dragging) dragFraction else fraction.coerceIn(0f, 1f)

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(28.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val value = (offset.x / size.width).coerceIn(0f, 1f)
                    currentOnSeek(value)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        dragging = true
                        dragFraction = (offset.x / size.width).coerceIn(0f, 1f)
                        currentOnSeeking(dragFraction)
                    },
                    onDragEnd = {
                        dragging = false
                        currentOnSeeking(null)
                        currentOnSeek(dragFraction)
                    },
                    onDragCancel = {
                        dragging = false
                        currentOnSeeking(null)
                    },
                ) { change, _ ->
                    change.consume()
                    dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                    currentOnSeeking(dragFraction)
                }
            },
    ) {
        val centerY = size.height / 2
        val stroke = 4.dp.toPx()
        val thumbRadius = (if (dragging) 8.dp else 6.dp).toPx()
        val x = size.width * shown

        drawLine(
            color = trackColor,
            start = Offset(0f, centerY),
            end = Offset(size.width, centerY),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = color,
            start = Offset(0f, centerY),
            end = Offset(x, centerY),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawCircle(
            color = color,
            radius = thumbRadius,
            center = Offset(x, centerY),
        )
    }
}
