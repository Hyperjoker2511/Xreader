package app.xreader.ui.reader
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateIntOffsetAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkAdd
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.LightMode
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerId
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.xreader.data.engine.LocatorJson
import app.xreader.data.engine.OutlineEntry
import app.xreader.data.engine.PdfPageClip
import app.xreader.data.engine.PdfPageFilter
import app.xreader.data.engine.PdfProbeState
import app.xreader.data.engine.PdfRenderSlot
import app.xreader.data.engine.PdfSession
import app.xreader.data.engine.PdfStripState
import app.xreader.data.parse.PageCharGeometry
import app.xreader.data.parse.PdfCharRect
import app.xreader.data.parse.PdfLineIndex
import app.xreader.data.parse.pdfCharIndexAt
import app.xreader.data.parse.pdfMergedLineRects
import app.xreader.data.parse.resolvePdfWordRange
import app.xreader.ui.localreader.AutoScrollController
import app.xreader.ui.localreader.AutoScrollEngine
import app.xreader.ui.localreader.NormalizedRect
import app.xreader.ui.localreader.PDF_BASE_SCALE
import app.xreader.ui.localreader.PDF_PLACEHOLDER_SPINNER_DELAY_MS
import app.xreader.ui.localreader.PDF_REFINE_CLIP_MARGIN
import app.xreader.ui.localreader.PDF_ZOOM_SUPERSAMPLE
import app.xreader.ui.localreader.PdfDocSettings
import app.xreader.ui.localreader.PdfFitGeometry
import app.xreader.ui.localreader.PdfFitMode
import app.xreader.ui.localreader.PdfPageZoomState
import app.xreader.ui.localreader.PdfPlaceholderSpec
import app.xreader.ui.localreader.PdfScrollModel
import app.xreader.ui.localreader.PdfSpreadMath
import app.xreader.ui.localreader.PdfSurfaceZoomState
import app.xreader.core.motion.SpringMotionEngine
import app.xreader.core.motion.toSpec
import app.xreader.ui.localreader.SelectionNoteEditor
import app.xreader.ui.localreader.StoredSelectionHighlight
import app.xreader.ui.localreader.TapLayoutPreset
import app.xreader.ui.localreader.TapZoneAction
import app.xreader.ui.localreader.pdfBaseSlotWidthPx
import app.xreader.ui.localreader.pdfDisplayedSizePx
import app.xreader.ui.localreader.pdfPagerUserScrollEnabled
import app.xreader.ui.localreader.pdfPlaceholderSpec
import app.xreader.ui.localreader.pdfRenderViewportPx
import app.xreader.ui.localreader.pdfTapCentredPan
import app.xreader.ui.localreader.pdfTapObserver
import app.xreader.ui.localreader.pdfVisibleClip
import app.xreader.ui.localreader.resolvedForDisplay
import app.xreader.ui.localreader.smartScrollLockConsumesHorizontal
import app.xreader.ui.localreader.tapActionFor
import app.xreader.ui.localreader.withFilter
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

// Code map: PDF filmstrip seek row and cell-width math, split verbatim from PdfPagesSurface.kt. Owns: PdfFilmstripRow, pdfCellRenderWidthPx/pdfCellSlotWidthPx, pdfXYTapObserver. Must never break: slot width math the paged/continuous bodies prefetch with.

private const val FILMSTRIP_PREVIEW_BASE_WIDTH_PX = 384

/**
 * v1.7 MR-2 (P4): the filmstrip seek row — one thumbnail
 * per page, horizontally scrolling, the current page
 * outlined in the accent. Tapping a thumb seeks through
 * the same door the slider uses ([onSeek] →
 * `goToPdfPage`); when the page changes by any other
 * door, the strip follows and re-centres on it.
 *
 * Render-slot discipline (the P4 checkpoint, code 125
 * F8): thumbs are the session's PREVIEW pass requested at
 * [PdfRenderSlot.P3] — the filmstrip's own speculative
 * class, below prefetch. The shipped P2 was the defect:
 * P2 tickets are distance-judged against the prefetch
 * window, so every thumb beyond ~6 pages of the settled
 * page was dropped terminally and stayed a dark
 * number-only card. P3 is never distance-judged, so a
 * thumb renders wherever the strip shows it; a strip full
 * of thumbs still never delays the visible page's P0
 * render or a landing's P1 — the scheduler serves P3
 * only with otherwise-idle capacity.
 */
@Composable
internal fun PdfFilmstripRow(
    session: PdfSession,
    currentPage: Int,
    pageCount: Int,
    rtlPaging: Boolean,
    onSeek: (Int) -> Unit
) {
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val thumbWidthPx = with(density) { 46.dp.toPx() }
    // Follow: when the page changes elsewhere (turns,
    // contents, go-to), bring its thumb to the middle of
    // the strip. The offset is computed from the strip's
    // own laid-out viewport, so it holds at any width.
    LaunchedEffect(currentPage) {
        val viewport = listState.layoutInfo.viewportEndOffset -
            listState.layoutInfo.viewportStartOffset
        val offset = if (viewport > 0) {
            -(viewport / 2 - thumbWidthPx.toInt() / 2)
        } else {
            0
        }
        listState.animateScrollToItem(currentPage, offset)
    }
    LazyRow(
        state = listState,
        reverseLayout = rtlPaging,
        modifier = Modifier.fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(pageCount, key = { page -> page }) { page ->
            var thumb by remember(page) { mutableStateOf<Bitmap?>(null) }
            LaunchedEffect(page) {
                thumb = session.renderPreview(
                    page,
                    FILMSTRIP_PREVIEW_BASE_WIDTH_PX,
                    slot = PdfRenderSlot.P3
                )
            }
            val aspect = pdfPlaceholderSpec(
                page, session.pagePointsSizePeek(page)
            ).aspect
            Box(
                Modifier
                    .width(46.dp)
                    .aspectRatio(aspect)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0xFF161822))
                    .then(
                        if (page == currentPage) {
                            Modifier.border(
                                2.dp,
                                app.xreader.ui.theme.LocalSelectionTint.current,
                                RoundedCornerShape(4.dp)
                            )
                        } else {
                            Modifier
                        }
                    )
                    .clickable { onSeek(page) },
                contentAlignment = Alignment.Center
            ) {
                val bitmap = thumb
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = session.displayLabelFor(page),
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                } else {
                    Text(
                        "${page + 1}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}


internal fun pdfCellRenderWidthPx(
    session: PdfSession,
    page: Int,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    fitMode: PdfFitMode
): Int {
    // v1.5.12 (P4 / contract §3.6): PEEK only — a miss must
    // never fetch through the provider here (this runs inside
    // `remember` during cell composition; the fetching variant
    // could run a lock-contending openPage on the main
    // thread). On a miss the cell renders at the viewport
    // fallback and the size is requested asynchronously
    // (PdfSession.requestPageSizeAsync); the size-table
    // version key recomposes the cell once it lands.
    val points = session.pagePointsSizePeek(page) ?: return viewportWidthPx
    return PdfFitGeometry.renderSizePx(
        pageWidthPt = points.first,
        pageHeightPt = points.second,
        viewportWidthPx = viewportWidthPx,
        viewportHeightPx = viewportHeightPx,
        fitMode = fitMode,
        oversample = PDF_BASE_SCALE
    ).first / PDF_BASE_SCALE.toInt().coerceAtLeast(1)
}

/** v1.5.28: the width the paged cell's BASE SLOT renders at —
 * the fit width supersampled by [PDF_ZOOM_SUPERSAMPLE] for
 * the zoom layer (one texture, transformed during gestures —
 * the Komikku mirror, build-logs/V1528-ZOOM-MAP.md §3.3),
 * pixel-capped at the session's refine budget so a slot never
 * costs more than a refine render (2 GB perf pass: ~2.5 MP on
 * the MINIMAL tier — see [pdfBaseSlotWidthPx]). Shared by the cell and the
 * paged body's prefetch, exactly like [pdfCellRenderWidthPx],
 * so a prefetched page lands under the key the cell asks for.
 * On a size-table miss the fit-width fallback is returned
 * (the cell re-keys when the size lands). */
internal fun pdfCellSlotWidthPx(
    session: PdfSession,
    page: Int,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    fitMode: PdfFitMode
): Int {
    val displayWidth = pdfCellRenderWidthPx(
        session, page, viewportWidthPx, viewportHeightPx, fitMode
    )
    val points = session.pagePointsSizePeek(page) ?: return displayWidth
    // 2 GB perf pass (F2): the pixel cap is tier-aware — on
    // MINIMAL the slot is capped at ~2.5 MP (see
    // pdfBaseSlotWidthPx) so the budgeted prefetch window
    // keeps ≥2 resident pages; STANDARD/FULL compute exactly
    // the pre-pass numbers.
    return pdfBaseSlotWidthPx(
        displayWidthPx = displayWidth,
        pageWidthPt = points.first,
        pageHeightPt = points.second,
        tier = session.tier,
        refineMaxPixels = PdfSession.REFINE_MAX_PIXELS,
        supersample = PDF_ZOOM_SUPERSAMPLE
    )
}

/**
 * v1.5.10 (G2): a watch-only tap observer reporting BOTH
 * fractions — the nine-zone preset needs Y, which the shipped
 * x-only [pdfTapObserver] does not report. Same contract as
 * the shipped observer (initial pass, consumes nothing, clean
 * single taps only); used only when a non-default tap preset
 * is active, so the default road is byte-identical.
 */
internal fun Modifier.pdfXYTapObserver(
    onTap: (xFraction: Float, yFraction: Float) -> Unit
): Modifier = pointerInput(onTap) {
    awaitEachGesture {
        val down = awaitFirstDown(
            requireUnconsumed = false,
            pass = PointerEventPass.Initial
        )
        val downPosition = down.position
        val downTime = down.uptimeMillis
        var sawSecondPointer = false
        var moved = false
        var upTime = 0L
        var upPosition = downPosition
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (event.changes.size > 1) sawSecondPointer = true
            for (change in event.changes) {
                if (kotlin.math.abs(change.position.x - downPosition.x) >
                    viewConfiguration.touchSlop ||
                    kotlin.math.abs(change.position.y - downPosition.y) >
                    viewConfiguration.touchSlop
                ) {
                    moved = true
                }
                if (!change.pressed) {
                    upTime = change.uptimeMillis
                    upPosition = change.position
                }
            }
            if (event.changes.all { !it.pressed }) break
        }
        val isCleanTap = !sawSecondPointer && !moved &&
            upTime > 0L && (upTime - downTime) <= 400L
        if (isCleanTap && size.width > 0 && size.height > 0) {
            onTap(
                (upPosition.x / size.width).coerceIn(0f, 1f),
                (upPosition.y / size.height).coerceIn(0f, 1f)
            )
        }
    }
}

