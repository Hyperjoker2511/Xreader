package app.xreader.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** A-121-1 (owner approval, 2026-11-24): chapter lists longer
 * than this group into ranges of [CHAPTER_RANGE_SIZE]. */
const val CHAPTER_RANGE_THRESHOLD = 100

/** A-121-1: the range size — ranges run 1–100, 101–200, … */
const val CHAPTER_RANGE_SIZE = 100

/**
 * A-121-1 — the chapter-range jump bar: a horizontally
 * scrollable row of range chips ("1–100", "101–200", …) at a
 * long chapter list's head, in the design's list language
 * (the same FilterChip the chapter-settings sheet uses).
 * Selecting a range JUMPS the hosting list to that range's
 * first row — the caller owns the list state and the scroll;
 * this bar only reports the pick and reflects [selectedRange]
 * (which hosts derive from the list's first visible row, so
 * the chip follows manual scrolling too).
 *
 * Hosts render it ONLY above the threshold
 * ([CHAPTER_RANGE_THRESHOLD]); at or under it the list renders
 * exactly as it did before this approval. Ranges are positions
 * in the list AS DISPLAYED (1-based), so the labels always
 * match the rows beneath them whatever the sort order.
 */
@Composable
fun ChapterRangeBar(
    totalCount: Int,
    selectedRange: Int,
    onSelectRange: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val rangeCount = (totalCount + CHAPTER_RANGE_SIZE - 1) /
        CHAPTER_RANGE_SIZE
    Row(
        modifier
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        for (range in 0 until rangeCount) {
            val start = range * CHAPTER_RANGE_SIZE + 1
            val end = minOf(
                (range + 1) * CHAPTER_RANGE_SIZE, totalCount
            )
            FilterChip(
                selected = range == selectedRange,
                onClick = { onSelectRange(range) },
                label = { Text("$start–$end") }
            )
        }
    }
}


/**
 * 1.9.2 drag scrollbar for long chapter lists: a thumb
 * on the right edge; dragging it scrubs the whole list
 * (Moon+ style). Only hosts with >100 chapters show it.
 */
@Composable
fun ChapterDragScrollbar(
    listState: LazyListState,
    totalItems: Int,
    modifier: Modifier = Modifier
) {
    if (totalItems <= CHAPTER_RANGE_THRESHOLD) return
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    Box(
        modifier
            .width(28.dp)
            .fillMaxHeight()
            .pointerInput(totalItems) {
                detectVerticalDragGestures { change, _ ->
                    change.consume()
                    val fraction = (change.position.y / size.height)
                        .coerceIn(0f, 1f)
                    val target = (fraction * (totalItems - 1))
                        .toInt().coerceIn(0, totalItems - 1)
                    scope.launch {
                        listState.scrollToItem(target)
                    }
                }
            },
        contentAlignment = Alignment.TopEnd
    ) {
        val info = listState.layoutInfo
        val first = info.visibleItemsInfo.firstOrNull()?.index ?: 0
        val fraction = if (totalItems > 1) {
            first.toFloat() / (totalItems - 1)
        } else {
            0f
        }
        Box(
            Modifier
                .padding(end = 4.dp, top = 8.dp)
                .offset {
                    val trackPx = with(density) {
                        (info.viewportEndOffset -
                            info.viewportStartOffset).toFloat()
                    }
                    IntOffset(
                        0,
                        (fraction * (trackPx - 160f))
                            .toInt().coerceAtLeast(0)
                    )
                }
                .width(6.dp)
                .fillMaxHeight(0.12f)
                .background(
                    MaterialTheme.colorScheme.primary
                        .copy(alpha = 0.55f),
                    RoundedCornerShape(3.dp)
                )
        )
    }
}
