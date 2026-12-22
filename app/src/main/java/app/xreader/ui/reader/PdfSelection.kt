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

// Code map: On-page PDF selection state and geometry, split verbatim from PdfPagesSurface.kt. Owns: PdfPageSelection, dialog state, bar registration, pdfSelectionAt, handle geometry, pdfEntryDragRange. Must never break: selection owns its page geometry copy; handle draw equals grab test.

// ── MR-2b: on-page selection (shared by both bodies) ────────────

/**
 * A live Pages-form selection on one page: [start, end)
 * char offsets into the page's strip text — the stored
 * form's own shape (StoredSelectionHighlight.charStart /
 * charEnd) — over the selection's OWN copy of the page
 * geometry (Revision 1, B3: the session cache may evict; a
 * live selection never loses the ground under its handles).
 */
internal class PdfPageSelection(
    val geometry: PageCharGeometry,
    start: Int,
    end: Int
) {
    var start by mutableStateOf(start)
    var end by mutableStateOf(end)

    val text: String
        get() {
            val length = geometry.pageText.length
            val s = start.coerceIn(0, length)
            val e = end.coerceIn(s, length)
            return geometry.pageText.substring(s, e)
        }
}

/** The follow-on surfaces a page's selection can open —
 * one holder per page host (paged cell / continuous item),
 * rendered by [PdfSelectionDialogs]. */
internal class PdfSelectionDialogState {
    var noteDraft by mutableStateOf<PdfPageSelection?>(null)
    var editing by mutableStateOf<StoredSelectionHighlight?>(null)
    var dictionary by mutableStateOf<Pair<String, String?>?>(null)

    fun clearAll() {
        noteDraft = null
        editing = null
        dictionary = null
    }
}

/**
 * MR-4 (R1): a continuous-body selection's registration
 * with the surface-level action bar. The bar is hosted in
 * the surface's outermost box (both hosts seat it the same
 * way), so the item that owns the live selection registers
 * itself — its page, its selection, and its action closures
 * (which keep pointing at the item's own dialogs/clipboard
 * state) — and unregisters when the selection clears or the
 * item leaves composition.
 *
 * SelectionBar (Revision 1, Critic F9): the bar's state
 * travels as [MutableState] objects the OWNING ITEM creates
 * and the surface host reads/writes directly — a state
 * object cannot go stale by construction, where a value
 * snapshot in the registration could. [barState] is the
 * bar's hoisted state; [dismissing] is §9.3's post-action
 * fade flag; [dialogOpen] is the item's follow-on-dialog
 * report for the back chain's armed aggregate (Critic F1);
 * [requestClear] is the back chain's clear route into the
 * item-owned selection state (Readiness F4) — built by the
 * owning item, invoked by the body when the screen's clear
 * nonce bumps.
 */
internal class PdfContinuousBarRegistration(
    val page: Int,
    val selection: PdfPageSelection,
    val barState: MutableState<SelectionBarState>,
    val dismissing: MutableState<Boolean>,
    val dialogOpen: MutableState<Boolean>,
    val requestClear: () -> Unit,
    val onCopy: () -> Unit,
    val onHighlight: () -> Unit,
    val onNote: () -> Unit,
    val onDictionary: () -> Unit,
    val onApplyHighlight: (tintArgb: Int, style: HighlightStyle) -> Unit,
    val onRemoveHighlight: () -> Unit,
    val onDismiss: () -> Unit
)

/** The selection's start from a press at page point
 * ([xPt], [yPt]): hit char → its word (A4's outward snap
 * with the whitespace scan), or null when the press lands
 * on a wordless line. Shared by both bodies' entries. */
internal fun pdfSelectionAt(
    geometry: PageCharGeometry,
    xPt: Float,
    yPt: Float
): PdfPageSelection? {
    val index = pdfCharIndexAt(geometry, xPt, yPt) ?: return null
    val word = resolvePdfWordRange(geometry.pageText, index)
        ?: return null
    return PdfPageSelection(geometry, word.first, word.last + 1)
}

/** F1 (post-re-check): the drain a post-long-press exit
 * owes its gesture. Once an entry recogniser's long-press
 * has fired, Rev 1 §11.1's consumption duty runs to the
 * gesture's end — every remaining change of the tracked
 * pointer is consumed until its up/cancel — so the
 * release can never reach the split tap detectors
 * unconsumed (foundation's waitForUpOrCancellation has
 * no long-press timeout, so an unconsumed up could pair
 * with the next tap). The success paths and the geometry
 * waits already consume to the up inline; the early
 * exits call this instead of returning bare. */
internal suspend fun AwaitPointerEventScope
    .drainPdfEntryGesture(pointerId: PointerId) {
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes
            .firstOrNull { it.id == pointerId } ?: continue
        change.consume()
        if (!change.pressed) break
    }
}

/** Code 117 §13: one handle end's geometry, in the
 * overlay's local pixel space — the tip point (the anchor
 * char's bottom corner), the teardrop body's centre, and
 * the grab radius. The Canvas draw and the grab hit test
 * both consume [pdfHandleGeometry]'s output, so what is
 * drawn is exactly what can be grabbed. */
internal class PdfHandleGeom(
    val tip: Offset,
    val centre: Offset,
    val grabRadiusPx: Float,
    val bodyRadiusPx: Float,
    val tipLengthPx: Float
)

/**
 * Code 117 §13: the handle pair's geometry for a
 * selection's [first]/[last] char rects, scaled from page
 * points by [sx]/[sy].
 *
 * Rule 1 — screen-constant size: this overlay sits inside
 * the cell's zoom-transformed layer, so the local
 * dimensions are dp ÷ z (the density conversion, then
 * divided by the cell's current zoom [z]) — on screen the
 * teardrop's body diameter is 22 dp and its tip 9 dp at
 * every zoom, and the 24 dp grab radius is divided the
 * same way.
 *
 * Rule 2 — one helper: both consumers (draw and hit test)
 * take their numbers from here. Per Revision 2 D2, both
 * consumers read z at USE time (the draw inside its draw
 * lambda, the grab loop at each gesture start) — never a
 * composition-captured Float.
 */
internal fun pdfHandleGeometry(
    first: PdfCharRect,
    last: PdfCharRect,
    sx: Float,
    sy: Float,
    z: Float,
    density: Density
): Pair<PdfHandleGeom, PdfHandleGeom> {
    val zoom = if (z > 0f) z else 1f
    val tipPx = with(density) { 9.dp.toPx() } / zoom
    val radiusPx = with(density) { 11.dp.toPx() } / zoom
    val grabPx = with(density) { 24.dp.toPx() } / zoom
    fun end(tip: Offset) = PdfHandleGeom(
        tip = tip,
        centre = tip + Offset(0f, tipPx + radiusPx),
        grabRadiusPx = grabPx,
        bodyRadiusPx = radiusPx,
        tipLengthPx = tipPx
    )
    return end(Offset(first.left * sx, first.bottom * sy)) to
        end(Offset(last.right * sx, last.bottom * sy))
}

/**
 * Code 117 §11.2: the press-drag edge rule for an ENTRY
 * drag (paged + continuous). The entry word-snap happens
 * once, in pdfSelectionAt; extension is CHARACTER-level.
 * The anchor is the entry word's far boundary relative to
 * first travel — moving forward past the word's end pins
 * the anchor at the word's start, moving backward before
 * its start pins it at the word's end; the anchor never
 * changes again. The range is word ∪ span(anchor, finger
 * edge), so it never empties and never inverts.
 *
 * [wordStart]/[wordEnd] are half-open; [index] is the
 * character under the finger. Returns the inclusive range
 * to write and the (possibly newly pinned) anchor.
 */
internal fun pdfEntryDragRange(
    wordStart: Int,
    wordEnd: Int,
    anchor: Int?,
    index: Int
): Pair<IntRange, Int?> {
    var pinned = anchor
    if (pinned == null) {
        when {
            index + 1 > wordEnd -> pinned = wordStart
            index < wordStart -> pinned = wordEnd
            else -> return (wordStart..wordEnd - 1) to null
        }
    }
    val a = pinned!!
    val edge = if (index >= a) index + 1 else index
    val lo = minOf(wordStart, a, edge)
    val hi = maxOf(wordEnd, a, edge)
    return (lo..hi - 1) to a
}
