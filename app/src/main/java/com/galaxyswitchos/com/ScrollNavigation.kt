package com.galaxyswitchos.com

import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

// BLOQUE: LÍMITES VISIBLES Y REVELADO DEL FOCO
internal fun LayoutCoordinates.unclippedControlBounds(): Rect {
    val origin = positionInRoot()
    return Rect(origin.x, origin.y, origin.x + size.width, origin.y + size.height)
}

/** Make controller focus reveal the whole control in all its scrolling ancestors. */
internal fun Modifier.revealOnFocus(onRevealed: suspend () -> Unit = {}): Modifier = composed {
    val requester = remember { BringIntoViewRequester() }
    val scope = rememberCoroutineScope()
    var job by remember { mutableStateOf<Job?>(null) }
    var controlSize by remember { mutableStateOf(IntSize.Zero) }
    val margin = with(LocalDensity.current) { 4.dp.toPx() }
    val finishReveal by rememberUpdatedState(onRevealed)
    DisposableEffect(Unit) { onDispose { job?.cancel() } }
    bringIntoViewRequester(requester)
        .onSizeChanged { controlSize = it }
        .onFocusChanged {
            job?.cancel()
            if (it.hasFocus)
                job = scope.launch {
                    withFrameNanos {}
                    requester.bringIntoView(
                        Rect(
                            -margin,
                            -margin,
                            controlSize.width + margin,
                            controlSize.height + margin,
                        )
                    )
                    finishReveal()
                }
        }
}

// BLOQUE: MEDIDAS DE LAS BARRAS DE DESPLAZAMIENTO
internal data class ScrollRailMetrics(val position: Float, val visibleFraction: Float)

internal fun scrollRailMetrics(offset: Float, range: Float, viewport: Float): ScrollRailMetrics =
    if (range <= 0f || viewport <= 0f) ScrollRailMetrics(0f, 1f)
    else
        ScrollRailMetrics(
            (offset / range).coerceIn(0f, 1f),
            (viewport / (range + viewport)).coerceIn(0f, 1f),
        )

internal fun gridScrollRailMetrics(
    count: Int,
    columns: Int,
    rowHeight: Int,
    spacing: Int,
    viewport: Int,
    beforePadding: Int,
    afterPadding: Int,
    firstIndex: Int,
    firstOffset: Int,
    canScrollBackward: Boolean,
    canScrollForward: Boolean,
): ScrollRailMetrics {
    if (count <= 0 || columns <= 0 || rowHeight <= 0 || viewport <= 0)
        return ScrollRailMetrics(0f, 1f)
    val rows = (count + columns - 1) / columns
    val content = rows.toFloat() * rowHeight + (rows - 1) * spacing + beforePadding + afterPadding
    val range = (content - viewport).coerceAtLeast(0f)
    if (range == 0f) return ScrollRailMetrics(0f, 1f)
    val offset = (firstIndex / columns).toFloat() * (rowHeight + spacing) + firstOffset
    val position =
        when {
            !canScrollBackward -> 0f
            !canScrollForward -> 1f
            else -> (offset / range).coerceIn(0f, 1f)
        }
    return ScrollRailMetrics(position, (viewport / content).coerceIn(0f, 1f))
}

/** Zero while the selected element is fully visible; only reveal the hidden edge. */
internal fun revealScrollDelta(
    start: Float,
    length: Float,
    viewportStart: Float,
    viewportEnd: Float,
    margin: Float = 0f,
): Float =
    when {
        start < viewportStart + margin -> start - viewportStart - margin
        start + length > viewportEnd - margin -> start + length - viewportEnd + margin
        else -> 0f
    }

// BLOQUE: DESPLAZAMIENTO DE LISTAS Y CUADRÍCULAS
internal suspend fun androidx.compose.foundation.lazy.LazyListState.revealListItem(index: Int) {
    val count = layoutInfo.totalItemsCount
    if (index !in 0 until count) return
    if (index == 0) {
        if (canScrollBackward) animateScrollToItem(0)
        return
    }
    if (index == count - 1) {
        if (canScrollForward) animateScrollToItem(index)
        return
    }
    repeat(2) {
        val layout = layoutInfo
        val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
        val anchor =
            layout.visibleItemsInfo.minByOrNull { kotlin.math.abs(it.index - index) } ?: return
        val first = layout.visibleItemsInfo.first()
        val last = layout.visibleItemsInfo.last()
        val pitch =
            if (first.index != last.index)
                (last.offset - first.offset).toFloat() / (last.index - first.index)
            else anchor.size + layout.mainAxisItemSpacing.toFloat()
        val start = item?.offset?.toFloat() ?: (anchor.offset + (index - anchor.index) * pitch)
        val length = item?.size?.toFloat() ?: anchor.size.toFloat()
        val delta =
            revealScrollDelta(
                start,
                length,
                layout.viewportStartOffset.toFloat(),
                layout.viewportEndOffset.toFloat(),
            )
        if (kotlin.math.abs(delta) < .5f) return
        animateScrollBy(delta, androidx.compose.animation.core.tween(160))
        withFrameNanos {}
    }
}

internal suspend fun androidx.compose.foundation.lazy.grid.LazyGridState.revealGridItem(
    index: Int,
    lanes: Int,
    margin: Float = 0f,
    uniformMotion: Boolean = false,
) {
    val count = layoutInfo.totalItemsCount
    if (index !in 0 until count || lanes <= 0) return
    val line = index / lanes
    val lastLine = (count - 1) / lanes
    if (!uniformMotion && line == 0) {
        if (canScrollBackward) animateScrollToItem(0)
        return
    }
    if (!uniformMotion && line == lastLine) {
        if (canScrollForward) animateScrollToItem(count - 1)
        return
    }
    repeat(2) {
        val layout = layoutInfo
        val horizontal =
            layout.orientation == androidx.compose.foundation.gestures.Orientation.Horizontal
        val item = layout.visibleItemsInfo.firstOrNull { it.index == index }
        val anchor =
            layout.visibleItemsInfo.minByOrNull { kotlin.math.abs(it.index / lanes - line) }
                ?: return
        val length = if (horizontal) anchor.size.width else anchor.size.height
        val anchorOffset = if (horizontal) anchor.offset.x else anchor.offset.y
        val actualOffset = item?.let { if (horizontal) it.offset.x else it.offset.y }
        val start =
            actualOffset?.toFloat()
                ?: (anchorOffset +
                        (line - anchor.index / lanes) * (length + layout.mainAxisItemSpacing))
                    .toFloat()
        // Keep both edges on the same pixel-based animation; scrolling clamps naturally at the
        // ends.
        val delta =
            revealScrollDelta(
                start,
                length.toFloat(),
                layout.viewportStartOffset.toFloat(),
                layout.viewportEndOffset.toFloat(),
                margin,
            )
        if (kotlin.math.abs(delta) < .5f) return
        animateScrollBy(
            delta,
            androidx.compose.animation.core.tween(if (uniformMotion) 220 else 160),
        )
        withFrameNanos {}
    }
}
