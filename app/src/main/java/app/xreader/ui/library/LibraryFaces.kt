// Code map: Library face compositions (split from LibraryScreen.kt, verbatim move).
// Owns Material 3 library helpers and the Editorial (Nocturne) library composition.
// Behaviour-preserving cleanup only — see CODEMAP.md and CONSTRAINTS.md.
@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package app.xreader.ui.library
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import app.xreader.ui.theme.LocalDockClearance
import app.xreader.ui.theme.LocalAppSize
import app.xreader.ui.theme.LocalUiMetrics
import app.xreader.ui.theme.effectiveBottomPadding
import app.xreader.ui.theme.errorTextColor
import app.xreader.ui.theme.sageTextColor

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.PlaylistAdd
import androidx.compose.material.icons.filled.PlaylistRemove
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Sort
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.xreader.core.motion.animateProgressAsState
import app.xreader.core.motion.itemEnter
import app.xreader.core.motion.sideSwitchEnter
import app.xreader.core.motion.sideSwitchExit
import app.xreader.core.motion.itemExit
import app.xreader.core.motion.listPlacementSpec
import app.xreader.core.motion.pressBounce
import app.xreader.ui.common.DialogDangerOption
import app.xreader.ui.common.DialogOptionRow
import app.xreader.ui.common.GlassCard
import app.xreader.ui.common.GlassSheetActionRow
import app.xreader.ui.common.KitEmptyState
import app.xreader.ui.common.LoadingState
import app.xreader.ui.common.NocturneChip
import app.xreader.ui.common.NocturneSwitch
import app.xreader.ui.common.PrimaryPill
import app.xreader.ui.common.ProgressPillBar
import app.xreader.ui.common.QuickActionTile
import app.xreader.ui.common.ScreenHeader
import app.xreader.ui.common.SearchCapsule
import app.xreader.ui.common.SectionHeader
import app.xreader.ui.common.StatusPill
import app.xreader.ui.common.XreaderPrimaryButton
import coil.compose.AsyncImage
import coil.request.ImageRequest
import java.io.File


// A separate composition from the Nocturne Library below in
// this file: the Nocturne path never reaches this code, and
// this code reads
// only Material 3 components + the shared atoms (S6).

/** R1's status tabs: All + the five true statuses ONLY.
 * Favourites and Downloaded are flags — they live only in
 * S4's Show checkboxes, never here. The string keys are the
 * LibraryListLogic filter keys; PLAN_TO_READ is filtered
 * locally below (the shared logic has no key for it). */
private val m3StatusTabs: List<Pair<String, String>> = listOf(
    "ALL" to "All",
    "READING" to "Reading",
    "PLAN_TO_READ" to "Plan to read",
    "COMPLETED" to "Completed",
    "ON_HOLD" to "On hold",
    "DROPPED" to "Dropped"
)

private fun m3StatusLabel(
    status: app.xreader.data.library.ReadingStatus
): String = when (status) {
    app.xreader.data.library.ReadingStatus.READING -> "Reading"
    app.xreader.data.library.ReadingStatus.PLAN_TO_READ -> "Plan to read"
    app.xreader.data.library.ReadingStatus.COMPLETED -> "Completed"
    app.xreader.data.library.ReadingStatus.ON_HOLD -> "On hold"
    app.xreader.data.library.ReadingStatus.DROPPED -> "Dropped"
    app.xreader.data.library.ReadingStatus.NONE -> ""
}

// ── Code 122 (Wave 3): the M3 Library as THE EDITORIAL ─────
// A front page built only from MaterialTheme.colorScheme roles
// (DESIGN-M3-LIBRARY-V5-EDITORIAL-2026-11-24, Addendum A token
// map governs: roles, never hex) and the completed page of
// Addendum B: masthead → sections strip → Cover Story → Manga
// Desk → Also in progress → departments. The Novels|Manga side
// switch is gone from this composition: the page covers the
// whole library, manga is found via LibrarySplit.kindOf (the
// same signal the split uses), and the Desk is a door onto a
// manga wall where the five statuses still organise manga.

/** A book's effective department: its set status, else the
 * progress-derived one the M3 tabs have always used (finished
 * → Completed; part-read → Reading). NONE + unstarted stays
 * NONE — it belongs to no department. */
private fun editorialStatusOf(
    state: LibraryUiState,
    shelf: ShelfBook
): app.xreader.data.library.ReadingStatus {
    val status = state.metas[shelf.book.id]?.status
        ?: app.xreader.data.library.ReadingStatus.NONE
    if (status != app.xreader.data.library.ReadingStatus.NONE) return status
    return when {
        shelf.book.finished -> app.xreader.data.library.ReadingStatus.COMPLETED
        shelf.fraction > 0f -> app.xreader.data.library.ReadingStatus.READING
        else -> app.xreader.data.library.ReadingStatus.NONE
    }
}

private fun editorialIsManga(
    state: LibraryUiState,
    shelf: ShelfBook
): Boolean = app.xreader.data.library.LibrarySplit.kindOf(
    shelf.book.id, state.bookKinds
) == app.xreader.data.extension.MediaKind.MANGA

/** The standfirst: the synopsis' (Book.description's) first
 * line, per the design's own fallback rule — null when the
 * book carries no synopsis, and the caller then sets the
 * byline/line alone. */
private fun editorialStandfirst(shelf: ShelfBook): String? =
    shelf.book.description.lines()
        .firstOrNull { it.isNotBlank() }?.trim()?.takeIf { it.isNotBlank() }

/** The small tertiary pill (COVER STORY tag / NEW / FAVOURITE /
 * MANGA tags): tertiaryContainer fill, onTertiaryContainer ink. */
@Composable
private fun EditorialPill(text: String) {
    androidx.compose.material3.Surface(
        color = MaterialTheme.colorScheme.tertiaryContainer,
        contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
        shape = RoundedCornerShape(6.dp)
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp
            ),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

/**
 * Patch B (gap 61): the Editorial face's cover glow — the
 * same bloom Nocturne's ShelfGridCard draws through
 * BookPosterCard: the book's glow colour as a soft radial
 * (55% at the centre, gone by 0.8 × the card's largest side),
 * drawn BEHIND the card, so it reads as a bloom around the
 * cover, never a tint over it. Null = no glow (the switch's
 * off state, or the shell's scope gate closed).
 */
private fun Modifier.editorialCoverGlow(glowColor: Color?): Modifier =
    if (glowColor != null) {
        drawBehind {
            drawCircle(
                brush = Brush.radialGradient(
                    listOf(
                        glowColor.copy(alpha = 0.55f),
                        Color.Transparent
                    ),
                    radius = size.maxDimension * 0.8f
                ),
                radius = size.maxDimension * 0.8f
            )
        }
    } else {
        this
    }

/** Patch B (gap 61): the glow colour for one book — the
 * exact source ShelfGridCard uses (the designed placeholder
 * palette's vibrant, derived from the title), so both faces
 * bloom in the same colour for the same book. */
@Composable
private fun rememberShelfGlowColor(title: String): Color? =
    remember(title) {
        app.xreader.ui.theme.CoverPaletteExtractor
            .placeholderPalette(title).vibrant
    }

@Composable
private fun EditorialCover(
    shelf: ShelfBook,
    state: LibraryUiState,
    coverFile: (String?) -> File?,
    widthDp: Int,
    heightDp: Int,
    selected: Boolean,
    mangaTag: Boolean,
    modifier: Modifier = Modifier,
    coverGlow: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    // Remembered unconditionally (hook order never depends on
    // the switch); the switch only gates whether it is drawn.
    val glowColor = rememberShelfGlowColor(shelf.book.title)
        .takeIf { coverGlow }
    Box(
        modifier
            .editorialCoverGlow(glowColor)
            .size(width = widthDp.dp, height = heightDp.dp)
            .then(
                if (selected) {
                    Modifier.background(scheme.primary, RoundedCornerShape(14.dp))
                } else {
                    Modifier
                }
            )
            .padding(if (selected) 2.5.dp else 0.dp)
    ) {
        app.xreader.ui.common.M3CoverThumbnail(
            title = shelf.book.title,
            author = shelf.book.author.takeIf { it.isNotBlank() },
            coverModel = coverFile(shelf.book.coverPath)?.takeIf { it.exists() }
                ?: shelf.book.coverUrl?.takeIf { it.isNotBlank() },
            modifier = Modifier.fillMaxSize(),
            shape = RoundedCornerShape(12.dp)
        )
        if (mangaTag) {
            Box(Modifier.align(Alignment.TopEnd).padding(7.dp)) {
                EditorialPill("MANGA")
            }
        }
        if (selected) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(7.dp)
                    .size(23.dp)
                    .background(scheme.primary, androidx.compose.foundation.shape.CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Check,
                    contentDescription = "Selected",
                    tint = scheme.onPrimary,
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        if (state.libraryPrefs.showBadges &&
            shelf.fraction > 0f && shelf.fraction < 1f
        ) {
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(5.dp)
                    .background(scheme.scrim.copy(alpha = 0.45f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(shelf.fraction.coerceIn(0f, 1f))
                        .height(5.dp)
                        .background(scheme.primary)
                )
            }
        }
    }
}

/** One cover card on a shelf / beneath a department feature:
 * cover (selection ring + check + NEW pill per the design),
 * title, and the caller's sub-line. */
@Composable
private fun EditorialCoverCard(
    shelf: ShelfBook,
    state: LibraryUiState,
    coverFile: (String?) -> File?,
    subLine: String,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    coverGlow: Boolean = false
) {
    val manga = editorialIsManga(state, shelf)
    val widthDp = if (manga) 92 else 104
    Column(
        Modifier
            .width(widthDp.dp)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        EditorialCover(
            shelf = shelf, state = state, coverFile = coverFile,
            widthDp = widthDp, heightDp = 148,
            selected = selected, mangaTag = manga,
            coverGlow = coverGlow
        )
        Spacer(Modifier.height(8.dp))
        Text(
            shelf.book.title,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            modifier = Modifier.padding(top = 2.dp)
        ) {
            val newCount = if (state.libraryPrefs.showBadges) {
                state.metas[shelf.book.id]?.newChapterCount ?: 0
            } else {
                0
            }
            if (newCount > 0) {
                EditorialPill("$newCount NEW")
            }
            Text(
                subLine,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/** A ruled section header: letterspaced title, its count, and
 * the primary See-all door. */
@Composable
private fun EditorialSectionHeader(
    title: String,
    countText: String,
    onSeeAll: (() -> Unit)? = null
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.ExtraBold, letterSpacing = 1.6.sp
            )
        )
        Text(
            countText,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 8.dp)
        )
        if (onSeeAll != null) {
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.clickable { onSeeAll() },
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "See all",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** The status line a department feature / beneath-row carries,
 * from real state only: percent, status words, downloaded. */
private fun editorialFeatureLine(
    state: LibraryUiState,
    shelf: ShelfBook
): String {
    val status = editorialStatusOf(state, shelf)
    val pct = (shelf.fraction * 100).toInt()
    val downloaded = (state.downloadCounts[shelf.book.id]?.downloaded ?: 0) > 0
    return when (status) {
        app.xreader.data.library.ReadingStatus.COMPLETED -> "Finished · 100% read"
        app.xreader.data.library.ReadingStatus.DROPPED -> "Dropped · $pct% read"
        app.xreader.data.library.ReadingStatus.PLAN_TO_READ ->
            "Plan · not started" + if (downloaded) " · downloaded" else ""
        app.xreader.data.library.ReadingStatus.ON_HOLD ->
            if (shelf.fraction > 0f) "$pct% read · on hold" else "On hold"
        app.xreader.data.library.ReadingStatus.READING -> "$pct% read"
        app.xreader.data.library.ReadingStatus.NONE ->
            if (shelf.fraction > 0f) "$pct% read" else "Not started"
    }
}

/** A Manga Desk cover line, in the design's format, from real
 * state only: the resolved chapter place ("Ch. <parsed>", from
 * state.placeLabels — the chapter at the book's progress
 * index, labelled by ChapterDisplayOrder) when the book has
 * one, then percent / status / downloaded. A book with no
 * resolved place prints no chapter segment — never a
 * position. */
private fun editorialCoverLine(
    state: LibraryUiState,
    shelf: ShelfBook
): String {
    val status = editorialStatusOf(state, shelf)
    val pct = (shelf.fraction * 100).toInt()
    val downloaded = (state.downloadCounts[shelf.book.id]?.downloaded ?: 0) > 0
    val tail = when (status) {
        app.xreader.data.library.ReadingStatus.ON_HOLD -> "on hold"
        app.xreader.data.library.ReadingStatus.PLAN_TO_READ ->
            "on the plan" + if (downloaded) " · downloaded" else ""
        app.xreader.data.library.ReadingStatus.COMPLETED -> "finished"
        app.xreader.data.library.ReadingStatus.DROPPED -> "dropped"
        else -> if (shelf.fraction > 0f) "$pct%" else "not started"
    }
    val chapterSegment = state.placeLabels[shelf.book.id]
        ?.chapterNumber?.let { "Ch. $it" }
    return listOfNotNull(chapterSegment, tail).joinToString(" · ")
}

@OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)
/** The Editorial tab row: All + the five statuses, in the
 * app's canonical naming, in the design's text-tab form. */
/** Code 124 (D6): the Editorial Library's sort set — the
 * shared LibrarySort four plus Author and Progress, which
 * have no LibrarySort key and order locally (the same
 * arrangement the removed M3 face used). */
private enum class EditorialLibSort {
    RECENTLY_READ, TITLE, AUTHOR, MOST_CHAPTERS, PROGRESS, RECENTLY_ADDED
}

private val editorialTabs: List<Pair<String, String>> = listOf(
    "ALL" to "All",
    "READING" to "Reading",
    "ON_HOLD" to "On hold",
    "PLAN_TO_READ" to "Plan to read",
    "COMPLETED" to "Completed",
    "DROPPED" to "Dropped",
    "NOT_STARTED" to "Not started"
)

private fun editorialTabKey(
    tab: app.xreader.data.prefs.M3LibraryTab
): String = when (tab) {
    app.xreader.data.prefs.M3LibraryTab.ALL -> "ALL"
    app.xreader.data.prefs.M3LibraryTab.READING -> "READING"
    app.xreader.data.prefs.M3LibraryTab.PLAN_TO_READ -> "PLAN_TO_READ"
    app.xreader.data.prefs.M3LibraryTab.COMPLETED -> "COMPLETED"
    app.xreader.data.prefs.M3LibraryTab.ON_HOLD -> "ON_HOLD"
    app.xreader.data.prefs.M3LibraryTab.DROPPED -> "DROPPED"
}

@OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class
)
@Composable
internal fun EditorialLibraryContent(
    state: LibraryUiState,
    candidates: List<CandidateState>,
    viewModel: LibraryViewModel,
    coverFile: (String?) -> File?,
    designState: app.xreader.data.prefs.DesignState,
    onAddBook: () -> Unit,
    onOpenBook: (Long) -> Unit,
    onContinueReading: (bookId: Long, chapterIndex: Int) -> Unit,
    onProfile: () -> Unit,
    onOpenUpdates: () -> Unit,
    onOpenAddList: () -> Unit = {},
    /** Patch B (gap 61): the Library cover glow, already
     * resolved by the shell (switch + scope gate) — the same
     * effective value Nocturne's ShelfGridCard consumes. */
    coverGlow: Boolean = false,
    updateState: app.xreader.ui.update.AppUpdateViewModel.UiState? = null,
    onUpdateNow: () -> Unit = {},
    onDismissUpdate: () -> Unit = {},
    onInstallUpdate: () -> Unit = {},
    onCancelUpdateDownload: () -> Unit = {},
    onOpenUpdateInstallSettings: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    var tabKey by remember {
        mutableStateOf(editorialTabKey(designState.libraryDefaultTab))
    }
    var query by remember { mutableStateOf("") }
    var sort by remember {
        mutableStateOf(EditorialLibSort.RECENTLY_READ)
    }
    var downloadedOnly by remember { mutableStateOf(false) }
    var favouritesOnly by remember { mutableStateOf(false) }
    var sheetOpen by remember { mutableStateOf(false) }
    var notStartedOnly by remember { mutableStateOf(false) }
    var quickActionsFor by remember { mutableStateOf<ShelfBook?>(null) }
    var statusDialogFor by remember { mutableStateOf<ShelfBook?>(null) }
    var removeTarget by remember { mutableStateOf<ShelfBook?>(null) }
    // Code 124 (D2/D3): shelves + multi-select, the same
    // state machinery the Nocturne Library runs — parity:
    // one feature set, two faces.
    var selection by remember { mutableStateOf<Set<Long>?>(null) }
    var manageShelvesOpen by remember { mutableStateOf(false) }
    var shelfPickerFor by remember { mutableStateOf<Set<Long>?>(null) }
    var bulkStatusOpen by remember { mutableStateOf(false) }
    var bulkRemoveOpen by remember { mutableStateOf(false) }
    var bulkRemoveSize by remember { mutableStateOf<String?>(null) }
    // Code 142 (Item 7): the Delete-downloads confirm's
    // pending state (ids + size string), as the Nocturne
    // face carries — one pending state per face.
    var bulkDeleteDownloadsFor by remember {
        mutableStateOf<Set<Long>?>(null)
    }
    var bulkDeleteDownloadsSize by remember {
        mutableStateOf<String?>(null)
    }
    val carouselState = androidx.compose.foundation.lazy
        .rememberLazyListState()

    val sideBooks = remember(state.books, state.bookKinds, state.librarySide) {
        app.xreader.data.library.LibrarySplit.onSide(
            state.books, state.librarySide
        ) { shelf ->
            app.xreader.data.library.LibrarySplit
                .kindOf(shelf.book.id, state.bookKinds)
        }
    }
    fun statusOf(shelf: ShelfBook) = editorialStatusOf(state, shelf)
    // Gap 18: the NOT_STARTED predicate, exactly as
    // LibraryListLogic applies it for Nocturne's filter sheet —
    // no progress, not finished, and the book's own status is
    // not COMPLETED.
    fun matchesNotStarted(shelf: ShelfBook): Boolean {
        val rawStatus = state.metas[shelf.book.id]?.status
            ?: app.xreader.data.library.ReadingStatus.NONE
        return shelf.fraction <= 0f && !shelf.book.finished &&
            rawStatus != app.xreader.data.library.ReadingStatus.COMPLETED
    }
    fun matchesFlags(shelf: ShelfBook): Boolean =
        (!downloadedOnly ||
            (state.downloadCounts[shelf.book.id]?.downloaded ?: 0) > 0) &&
            (!favouritesOnly || shelf.book.id in state.favourites) &&
            (!notStartedOnly || matchesNotStarted(shelf))
    fun matchesQuery(shelf: ShelfBook): Boolean = query.isBlank() ||
        shelf.book.title.lowercase().contains(query.trim().lowercase()) ||
        shelf.book.author.lowercase().contains(query.trim().lowercase())
    fun sorted(books: List<ShelfBook>): List<ShelfBook> = when (sort) {
        EditorialLibSort.RECENTLY_READ ->
            books.sortedByDescending { it.book.lastOpenedAt ?: 0L }
        EditorialLibSort.TITLE ->
            books.sortedBy { it.book.title.lowercase() }
        EditorialLibSort.AUTHOR ->
            books.sortedBy { it.book.author.lowercase() }
        EditorialLibSort.MOST_CHAPTERS ->
            books.sortedByDescending { it.book.totalChapters }
        EditorialLibSort.PROGRESS ->
            books.sortedByDescending { it.fraction }
        EditorialLibSort.RECENTLY_ADDED ->
            books.sortedByDescending { it.book.addedAt }
    }
    // Code 124 (D2): shelf facts, chips and membership —
    // ShelfLogic over this face's own side split, exactly as
    // the Nocturne composition computes them.
    val nowMillis = System.currentTimeMillis()
    val facts = remember(
        sideBooks, state.metas, state.favourites,
        state.bookTags, state.downloadCounts
    ) { state.shelfFactsFor(sideBooks, nowMillis) }
    val shelfChips = remember(
        facts, state.userShelves, state.memberships, state.hiddenBuiltins
    ) {
        app.xreader.data.library.ShelfLogic.chips(
            facts, state.userShelves, state.memberships,
            state.hiddenBuiltins, nowMillis
        )
    }
    val memberFilter = remember(
        state.selectedShelf, facts, state.userShelves, state.memberships
    ) {
        app.xreader.data.library.ShelfLogic.membersFor(
            state.selectedShelf, facts, state.userShelves,
            state.memberships, nowMillis
        )
    }
    // Gap 14: the selected user shelf, for the quick-actions
    // sheet's "Remove from <shelf>" row — the same resolution
    // the Nocturne composition makes.
    val selectedUserShelf = remember(state.selectedShelf, state.userShelves) {
        state.selectedShelf.removePrefix("user:").toLongOrNull()
            ?.let { id -> state.userShelves.firstOrNull { it.id == id } }
    }
    // Gap 20 (determination: the shared LibraryPrefs DO take
    // effect in this face): layout, columns/cover size and
    // showBadges/showContinueReading come from
    // state.libraryPrefs, exactly as Nocturne reads them. The
    // M3 face's own knobs keep their ground where they govern
    // different things (libraryContinueRail ANDs with
    // showContinueReading; shelf density stays a spacing knob).
    // Column resolution mirrors Nocturne: an explicit Customise
    // pick wins; in Auto the Novels side resolves from the
    // Cover size and the Manga side from the width tier — this
    // page's own side padding is 16 dp a side, not 20.
    val showBadges = state.libraryPrefs.showBadges
    val libConfiguration = LocalConfiguration.current
    val libAppSize = LocalAppSize.current
    val libUiMetrics = LocalUiMetrics.current
    val editorialColumns = if (state.libraryPrefs.gridColumnsAuto) {
        if (state.librarySide ==
            app.xreader.data.extension.MediaKind.TEXT
        ) {
            app.xreader.data.library.CoverSizeLogic.resolveColumns(
                availableWidthDp = libConfiguration.screenWidthDp - 32,
                size = state.libraryPrefs.coverSize,
                appSize = libAppSize
            )
        } else {
            libUiMetrics.gridColumns
        }
    } else {
        state.libraryPrefs.gridColumns
    }
    // Gap 17: per-side new-chapter counts for the switch
    // labels — LibrarySplit over the same shelf-scoped metas
    // the Nocturne switch reads.
    val newBySide = remember(state.metas, state.bookKinds) {
        app.xreader.data.library.LibrarySplit
            .newChaptersBySide(state.metas, state.bookKinds)
    }
    // Gap 19: the per-book meta line, Nocturne's ShelfGridCard
    // derivation — chapter count · downloaded · unread, each
    // fragment only when it has something to say.
    fun editorialMetaLine(shelf: ShelfBook): String {
        val downloaded =
            state.downloadCounts[shelf.book.id]?.downloaded ?: 0
        val unread = shelf.book.totalChapters -
            (shelf.fraction * shelf.book.totalChapters).toInt()
        return listOfNotNull(
            if (shelf.book.totalChapters > 0) {
                "${shelf.book.totalChapters} chapters"
            } else {
                null
            },
            if (downloaded > 0) "$downloaded downloaded" else null,
            if (shelf.fraction > 0f && shelf.fraction < 1f &&
                unread > 0
            ) {
                "$unread unread"
            } else {
                null
            }
        ).joinToString(" · ")
    }
    // The carousel: the design's progress rule over the active
    // side, the state's hero leading, the rest by recency.
    val carousel = remember(sideBooks, state.metas, state.continueReading) {
        val pool = sideBooks.filter { it.fraction > 0f && it.fraction < 1f }
            .sortedByDescending { it.book.lastOpenedAt ?: 0L }
        val hero = state.continueReading?.takeIf { h ->
            pool.any { it.book.id == h.book.id }
        }
        if (hero != null) {
            listOf(hero) + pool.filter { it.book.id != hero.book.id }
        } else {
            pool
        }
    }
    val gridBooks = remember(
        sideBooks, state.metas, state.favourites, state.downloadCounts,
        tabKey, sort, downloadedOnly, favouritesOnly, query, memberFilter
    ) {
        val inShelf = if (memberFilter == null) {
            sideBooks
        } else {
            sideBooks.filter { it.book.id in memberFilter }
        }
        sorted(
            inShelf.filter { shelf ->
                val tabMatch = when (tabKey) {
                    "ALL" -> true
                    "READING" -> statusOf(shelf) ==
                        app.xreader.data.library.ReadingStatus.READING
                    "ON_HOLD" -> statusOf(shelf) ==
                        app.xreader.data.library.ReadingStatus.ON_HOLD
                    "PLAN_TO_READ" -> statusOf(shelf) ==
                        app.xreader.data.library.ReadingStatus.PLAN_TO_READ
                    "COMPLETED" -> statusOf(shelf) ==
                        app.xreader.data.library.ReadingStatus.COMPLETED
                    "DROPPED" -> statusOf(shelf) ==
                        app.xreader.data.library.ReadingStatus.DROPPED
                    "NOT_STARTED" -> matchesNotStarted(shelf)
                    else -> true
                }
                tabMatch && matchesFlags(shelf) && matchesQuery(shelf)
            }
        )
    }
    val frontPage = tabKey == "ALL" && query.isBlank() &&
        !downloadedOnly && !favouritesOnly && !notStartedOnly
    val dockClearance = app.xreader.ui.theme.LocalDockClearance.current
    val greeting = remember {
        when (java.util.Calendar.getInstance()
            .get(java.util.Calendar.HOUR_OF_DAY)) {
            in 5..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
    }

    // Patch 1 (ghosting): opaque page root, as Nocturne's.
    Box(
        Modifier
            .fillMaxSize()
            .background(scheme.background)
    ) {
        // Code 124 (D5): pull to refresh, as the Nocturne
        // Library has always had — silent; results land on
        // the Updates page and the +N badges.
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = state.pullRefreshing,
            onRefresh = { viewModel.pullRefresh() },
            modifier = Modifier.fillMaxSize()
        ) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = 4.dp,
                bottom = dockClearance + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(0.dp)
        ) {
            // ── 1–4: the search pill ────────────────────────
            item(key = "paper-search") {
                Surface(
                    color = scheme.surfaceContainer,
                    shape = androidx.compose.foundation.shape.CircleShape,
                    shadowElevation = 2.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                ) {
                    Row(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = { sheetOpen = true }) {
                            Icon(
                                Icons.Filled.Menu,
                                contentDescription = "Filter and sort",
                                tint = scheme.onSurfaceVariant
                            )
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge
                                .copy(color = scheme.onSurface),
                            cursorBrush = SolidColor(scheme.primary),
                            modifier = Modifier.weight(1f),
                            decorationBox = { inner ->
                                if (query.isEmpty()) {
                                    Text(
                                        "Search your library",
                                        style = MaterialTheme
                                            .typography.bodyLarge,
                                        color = scheme.onSurfaceVariant
                                    )
                                }
                                inner()
                            }
                        )
                        if (query.isNotEmpty()) {
                            IconButton(onClick = { query = "" }) {
                                Icon(
                                    Icons.Filled.Close,
                                    contentDescription = "Clear search",
                                    tint = scheme.onSurfaceVariant
                                )
                            }
                        }
                        // The avatar disc: his avatar when set,
                        // else his initial on the peach.
                        // Gap 22 (determination: parity — the
                        // level is information Nocturne's header
                        // pill carries): the disc rides in a
                        // profile pill with "Level N" beside it,
                        // in this face's label type; one tap
                        // target for the whole pill.
                        val avatar = state.avatarFile
                        Row(
                            Modifier
                                .clip(
                                    androidx.compose.foundation.shape
                                        .CircleShape
                                )
                                .clickable { onProfile() }
                                .padding(end = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(7.dp)
                        ) {
                        Box(
                            Modifier
                                .size(36.dp)
                                .clip(
                                    androidx.compose.foundation.shape
                                        .CircleShape
                                )
                                .background(scheme.tertiaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            if (avatar != null) {
                                AsyncImage(
                                    model = app.xreader.ui.common
                                        .rememberSizedImage(
                                            coverFile(avatar), 36, 36
                                        ),
                                    contentDescription = "Your profile",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Text(
                                    state.profileName.trim()
                                        .firstOrNull()?.uppercase() ?: "X",
                                    style = MaterialTheme.typography
                                        .titleMedium.copy(
                                            fontFamily =
                                                app.xreader.ui.theme
                                                    .FrauncesSerif,
                                            fontWeight = FontWeight.Bold
                                        ),
                                    color = scheme.onTertiaryContainer
                                )
                            }
                        }
                        Text(
                            "Level ${state.profileLevel}",
                            style = MaterialTheme.typography.labelLarge,
                            color = scheme.onSurfaceVariant
                        )
                        }
                    }
                }
            }
            // ── S36: the update card, in flow (K12) ─────────
            if (updateState?.cardRelease != null) {
                item(key = "paper-update") {
                    app.xreader.ui.update.UpdateCard(
                        state = updateState,
                        onUpdateNow = onUpdateNow,
                        onDismiss = onDismissUpdate,
                        onInstall = onInstallUpdate,
                        onCancelDownload = onCancelUpdateDownload,
                        onOpenInstallSettings = onOpenUpdateInstallSettings,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                }
            }
            // ── 5–7: greeting, headline, side pill ──────────
            item(key = "paper-head") {
                Column(Modifier.padding(top = 18.dp)) {
                    Text(
                        greeting.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 2.sp
                        ),
                        color = scheme.primary
                    )
                    Text(
                        "Library",
                        style = MaterialTheme.typography.headlineLarge
                            .copy(fontSize = 34.sp),
                        modifier = Modifier.padding(top = 4.dp)
                    )
                    // The Novels / Manga pill — wired to the
                    // app's real side split.
                    Surface(
                        color = scheme.surfaceContainer,
                        shape = androidx.compose.foundation.shape
                            .CircleShape,
                        modifier = Modifier.padding(top = 14.dp)
                    ) {
                        Row(Modifier.padding(4.dp)) {
                            // Gap 17: each side's label carries
                            // its live new-chapter count, via the
                            // shared switchLabel shape Nocturne
                            // uses ("Novels · 3").
                            listOf(
                                app.xreader.data.extension.MediaKind.TEXT
                                    to app.xreader.data.library
                                        .LibrarySplit.switchLabel(
                                            app.xreader.data.extension
                                                .MediaKind.TEXT,
                                            newBySide[
                                                app.xreader.data.extension
                                                    .MediaKind.TEXT
                                            ] ?: 0
                                        ),
                                app.xreader.data.extension.MediaKind.MANGA
                                    to app.xreader.data.library
                                        .LibrarySplit.switchLabel(
                                            app.xreader.data.extension
                                                .MediaKind.MANGA,
                                            newBySide[
                                                app.xreader.data.extension
                                                    .MediaKind.MANGA
                                            ] ?: 0
                                        )
                            ).forEach { (kind, label) ->
                                val picked = state.librarySide == kind
                                Box(
                                    Modifier
                                        .clip(
                                            androidx.compose.foundation
                                                .shape.CircleShape
                                        )
                                        .background(
                                            if (picked) {
                                                scheme.primary
                                            } else {
                                                Color.Transparent
                                            }
                                        )
                                        .clickable {
                                            viewModel.setLibrarySide(kind)
                                        }
                                        .padding(
                                            horizontal = 18.dp,
                                            vertical = 8.dp
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        label,
                                        style = MaterialTheme.typography
                                            .labelLarge,
                                        color = if (picked) {
                                            scheme.onPrimary
                                        } else {
                                            scheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // ── Imports in flight ───────────────────────────
            if (candidates.isNotEmpty()) {
                item(key = "paper-import-head") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 18.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Adding books",
                            style = MaterialTheme.typography.titleLarge
                                .copy(fontSize = 19.sp)
                        )
                        TextButton(onClick = {
                            viewModel.clearFinishedCandidates()
                        }) { Text("Clear finished") }
                    }
                }
                items(candidates, key = { "paper-cand-${it.token()}" }) {
                    candidateState ->
                    Box(Modifier.padding(vertical = 4.dp)) {
                        ImportCandidateCard(
                            state = candidateState,
                            onImport = { viewModel.importCandidate(it) },
                            onDismiss = { viewModel.dismissCandidate(it) },
                            onPassword = { cand, pw ->
                                viewModel.importCandidate(cand, pw)
                            }
                        )
                    }
                }
            }
            // ── 8–15: Continue reading ──────────────────────
            if (frontPage && designState.libraryContinueRail &&
                state.libraryPrefs.showContinueReading &&
                carousel.isNotEmpty() && memberFilter == null
            ) {
                item(key = "paper-continue-head") {
                    Text(
                        "Continue reading",
                        style = MaterialTheme.typography.titleLarge
                            .copy(fontSize = 19.sp),
                        modifier = Modifier.padding(top = 22.dp, bottom = 12.dp)
                    )
                }
                item(key = "paper-continue") {
                    LazyRow(
                        state = carouselState,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        contentPadding = PaddingValues(end = 4.dp)
                    ) {
                        itemsIndexed(
                            carousel,
                            key = { _, it -> "paper-cont-${it.book.id}" }
                        ) { index, shelf ->
                            val lead = index == 0
                            // A4 (code 124): scroll-coupled
                            // centre focus — the card nearest
                            // the row's centre is 250 wide,
                            // cards at the edges 170, width
                            // moving continuously with the
                            // scroll offset.
                            val cardWidth by androidx.compose.runtime
                                .derivedStateOf {
                                    val info = carouselState.layoutInfo
                                    val itemInfo = info.visibleItemsInfo
                                        .firstOrNull { it.index == index }
                                    if (itemInfo == null) {
                                        170.dp
                                    } else {
                                        val viewportCenter =
                                            (info.viewportStartOffset +
                                                info.viewportEndOffset) / 2f
                                        val itemCenter = itemInfo.offset +
                                            itemInfo.size / 2f
                                        // The distance is measured
                                        // against the HALF span
                                        // (centre to edge), so a
                                        // card centred on the row's
                                        // edge really reaches the
                                        // 170 floor — against the
                                        // full span it could only
                                        // ever reach ~210.
                                        val halfSpan =
                                            ((info.viewportEndOffset -
                                                info.viewportStartOffset) / 2f)
                                                .coerceAtLeast(1f)
                                        val f = (kotlin.math.abs(
                                            itemCenter - viewportCenter
                                        ) / halfSpan).coerceIn(0f, 1f)
                                        (250f - 80f * f).dp
                                    }
                                }
                            EditorialContinueCard(
                                shelf = shelf,
                                lead = lead,
                                cardWidth = cardWidth,
                                coverFile = coverFile,
                                coverGlow = coverGlow,
                                onClick = {
                                    if (lead &&
                                        state.continueReading?.book?.id ==
                                        shelf.book.id
                                    ) {
                                        onContinueReading(
                                            shelf.book.id,
                                            state.continueChapterIndex
                                        )
                                    } else {
                                        viewModel.markSeen(shelf.book.id)
                                        onOpenBook(shelf.book.id)
                                    }
                                }
                            )
                        }
                    }
                }
            }
            // ── Gap 16: For you — from tags you follow ──────
            // The same state.forYou row Nocturne renders (the
            // VM scopes it to the active side already), on the
            // front page over the All shelf only.
            if (frontPage && state.forYou.isNotEmpty() &&
                state.selectedShelf == "all" && query.isBlank() &&
                memberFilter == null
            ) {
                item(key = "paper-foryou-head") {
                    Text(
                        "For you — from tags you follow",
                        style = MaterialTheme.typography.titleLarge
                            .copy(fontSize = 19.sp),
                        modifier = Modifier.padding(top = 22.dp, bottom = 12.dp)
                    )
                }
                item(key = "paper-foryou-row") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(end = 4.dp)
                    ) {
                        items(
                            state.forYou,
                            key = { "paper-fy-${it.book.id}" },
                            contentType = { "poster" }
                        ) { shelf ->
                            EditorialCoverCard(
                                shelf = shelf,
                                state = state,
                                coverFile = coverFile,
                                coverGlow = coverGlow,
                                subLine = editorialFeatureLine(state, shelf),
                                selected = selection
                                    ?.contains(shelf.book.id) == true,
                                onClick = {
                                    val current = selection
                                    if (current != null) {
                                        selection =
                                            if (shelf.book.id in current) {
                                                (current - shelf.book.id)
                                                    .ifEmpty { null }
                                            } else {
                                                current + shelf.book.id
                                            }
                                    } else {
                                        viewModel.markSeen(shelf.book.id)
                                        onOpenBook(shelf.book.id)
                                    }
                                },
                                onLongClick = {
                                    val current = selection
                                    if (current != null) {
                                        selection =
                                            if (shelf.book.id in current) {
                                                (current - shelf.book.id)
                                                    .ifEmpty { null }
                                            } else {
                                                current + shelf.book.id
                                            }
                                    } else {
                                        quickActionsFor = shelf
                                    }
                                }
                            )
                        }
                    }
                }
            }
            // ── 16–18: the status tab row ───────────────────
            item(key = "paper-tabs") {
                Column(Modifier.padding(top = 20.dp)) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(22.dp)
                    ) {
                        editorialTabs.forEach { (key, label) ->
                            val picked = tabKey == key
                            Column(
                                Modifier
                                    .clickable { tabKey = key }
                                    .padding(bottom = 8.dp)
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography
                                        .titleSmall.copy(
                                            fontWeight = if (picked) {
                                                FontWeight.SemiBold
                                            } else {
                                                FontWeight.Normal
                                            }
                                        ),
                                    color = if (picked) {
                                        scheme.primary
                                    } else {
                                        scheme.onSurfaceVariant
                                    }
                                )
                                Box(
                                    Modifier
                                        .padding(top = 6.dp)
                                        .height(3.dp)
                                        .fillMaxWidth()
                                        .clip(
                                            RoundedCornerShape(2.dp)
                                        )
                                        .background(
                                            if (picked) {
                                                scheme.primary
                                            } else {
                                                Color.Transparent
                                            }
                                        )
                                )
                            }
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(scheme.outlineVariant)
                    )
                }
            }
            // ── Code 124 (D2/D4): the shelf rail — built-in
            // and user shelves from ShelfLogic, the Manage
            // door, and the Add-a-list door, as the Nocturne
            // Library's chip row carries them.
            item(key = "paper-shelves") {
                androidx.compose.foundation.lazy.LazyRow(
                    Modifier.padding(top = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(
                        shelfChips,
                        key = { "paper-shelf-${it.ref}" }
                    ) { chip ->
                        EditorialShelfChip(
                            label = "${chip.name} · ${chip.count}",
                            selected = state.selectedShelf == chip.ref,
                            onClick = { viewModel.selectShelf(chip.ref) }
                        )
                    }
                    item(key = "paper-shelf-add") {
                        EditorialShelfChip(
                            label = "+ Shelf",
                            selected = false,
                            onClick = { manageShelvesOpen = true }
                        )
                    }
                    item(key = "paper-add-list") {
                        EditorialShelfChip(
                            label = "+ Add a list",
                            selected = false,
                            onClick = onOpenAddList
                        )
                    }
                }
            }
            // ── 19–26: the cover grid ───────────────────────
            if (state.loading) {
                item(key = "paper-loading") {
                    // Code 127 (audit D5): the face's loading
                    // language (LoadingState → the M3 form:
                    // loading indicator + what is happening),
                    // not a bare stock spinner.
                    LoadingState(
                        whatIsHappening = "Loading your library…",
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
            } else if (gridBooks.isEmpty()) {
                item(key = "paper-empty") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            if (state.books.isEmpty()) {
                                "Your library is empty"
                            } else {
                                "Nothing here yet"
                            },
                            style = MaterialTheme.typography.titleLarge
                        )
                        // Gap 21: per-shelf / per-side guidance,
                        // Nocturne's content — which side is
                        // empty and where its books come from,
                        // or which act fills this shelf.
                        Text(
                            when {
                                state.books.isEmpty() ->
                                    "Add a book and it will wait for " +
                                        "you here."
                                sideBooks.isEmpty() ->
                                    if (state.librarySide ==
                                        app.xreader.data.extension
                                            .MediaKind.MANGA
                                    ) {
                                        "No manga here yet. Manga lives " +
                                            "in Explore — open the " +
                                            "Keiyoushi catalogue, add a " +
                                            "series, and it will live on " +
                                            "this side."
                                    } else {
                                        "No novels on this side — your " +
                                            "books are waiting under Manga."
                                    }
                                memberFilter != null -> when {
                                    state.selectedShelf ==
                                        app.xreader.data.library
                                            .ShelfLogic.BUILTIN_BEHIND_ON ->
                                        "You're all caught up — nothing " +
                                            "here is behind."
                                    state.selectedShelf ==
                                        app.xreader.data.library
                                            .ShelfLogic.BUILTIN_FAVOURITES ->
                                        "Nothing here yet. Open a book " +
                                            "and tap Favourite to keep " +
                                            "it here."
                                    app.xreader.data.library.ShelfLogic
                                        .statusForBuiltin(
                                            state.selectedShelf
                                        ) != null ->
                                        "Nothing here yet. Mark a book " +
                                            "as " +
                                            app.xreader.data.library
                                                .ShelfLogic.builtinName(
                                                    state.selectedShelf
                                                ) +
                                            " from its book page."
                                    else ->
                                        "Nothing on this shelf yet. " +
                                            "Long-press a book and choose " +
                                            "“Add to shelf”."
                                }
                                else ->
                                    "No books match this view right now."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant
                        )
                        if (state.books.isEmpty()) {
                            Button(
                                onClick = onAddBook,
                                modifier = Modifier.padding(top = 8.dp)
                            ) {
                                Text("Add a book")
                            }
                        }
                    }
                }
            } else if (state.libraryPrefs.layout ==
                app.xreader.data.library.LibraryLayout.BENTO
            ) {
                // Gap 20: BENTO — alternating rows whose first
                // card is twice as wide, as Nocturne lays it out.
                val bentoRows = gridBooks.chunked(3)
                items(
                    bentoRows,
                    key = { row ->
                        "paper-bento-" + row.joinToString("-") {
                            it.book.id.toString()
                        }
                    }
                ) { rowBooks ->
                    val bigFirst = bentoRows.indexOf(rowBooks) % 2 == 0
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        rowBooks.forEachIndexed { index, shelf ->
                            EditorialGridCard(
                                shelf = shelf,
                                favourite = shelf.book.id in state.favourites,
                                selected = selection
                                    ?.contains(shelf.book.id) == true,
                                newChapters = if (showBadges) {
                                    state.metas[shelf.book.id]
                                        ?.newChapterCount ?: 0
                                } else {
                                    0
                                },
                                showBadges = showBadges,
                                metaLine = editorialMetaLine(shelf),
                                coverFile = coverFile,
                                coverGlow = coverGlow,
                                onClick = {
                                    val current = selection
                                    if (current != null) {
                                        selection =
                                            if (shelf.book.id in current) {
                                                (current - shelf.book.id)
                                                    .ifEmpty { null }
                                            } else {
                                                current + shelf.book.id
                                            }
                                    } else {
                                        viewModel.markSeen(shelf.book.id)
                                        onOpenBook(shelf.book.id)
                                    }
                                },
                                onLongPress = {
                                    val current = selection
                                    if (current != null) {
                                        selection =
                                            if (shelf.book.id in current) {
                                                (current - shelf.book.id)
                                                    .ifEmpty { null }
                                            } else {
                                                current + shelf.book.id
                                            }
                                    } else {
                                        quickActionsFor = shelf
                                    }
                                },
                                onToggleFavourite = {
                                    viewModel.setFavourite(
                                        shelf.book.id,
                                        shelf.book.id !in state.favourites
                                    )
                                },
                                onSetStatus = { statusDialogFor = shelf },
                                onRemove = { removeTarget = shelf },
                                modifier = Modifier.weight(
                                    if (bigFirst && index == 0 &&
                                        rowBooks.size > 1
                                    ) {
                                        2f
                                    } else {
                                        1f
                                    }
                                )
                            )
                        }
                        repeat(3 - rowBooks.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else if (state.libraryPrefs.layout ==
                app.xreader.data.library.LibraryLayout.GRID
            ) {
                items(
                    gridBooks.chunked(editorialColumns),
                    key = { "paper-row-${it.first().book.id}" }
                ) { pair ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEach { shelf ->
                            EditorialGridCard(
                                shelf = shelf,
                                favourite = shelf.book.id in state.favourites,
                                selected = selection
                                    ?.contains(shelf.book.id) == true,
                                newChapters = if (showBadges) {
                                    state.metas[shelf.book.id]
                                        ?.newChapterCount ?: 0
                                } else {
                                    0
                                },
                                showBadges = showBadges,
                                metaLine = editorialMetaLine(shelf),
                                coverFile = coverFile,
                                coverGlow = coverGlow,
                                onClick = {
                                    val current = selection
                                    if (current != null) {
                                        selection =
                                            if (shelf.book.id in current) {
                                                (current - shelf.book.id)
                                                    .ifEmpty { null }
                                            } else {
                                                current + shelf.book.id
                                            }
                                    } else {
                                        viewModel.markSeen(shelf.book.id)
                                        onOpenBook(shelf.book.id)
                                    }
                                },
                                onLongPress = {
                                    val current = selection
                                    if (current != null) {
                                        selection =
                                            if (shelf.book.id in current) {
                                                (current - shelf.book.id)
                                                    .ifEmpty { null }
                                            } else {
                                                current + shelf.book.id
                                            }
                                    } else {
                                        quickActionsFor = shelf
                                    }
                                },
                                onToggleFavourite = {
                                    viewModel.setFavourite(
                                        shelf.book.id,
                                        shelf.book.id !in state.favourites
                                    )
                                },
                                onSetStatus = { statusDialogFor = shelf },
                                onRemove = { removeTarget = shelf },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(editorialColumns - pair.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            } else {
                // Gap 20: COMFORTABLE_LIST / COMPACT_LIST —
                // one M3 list row per book.
                items(
                    gridBooks,
                    key = { "paper-list-${it.book.id}" }
                ) { shelf ->
                    Box(Modifier.padding(top = 10.dp)) {
                        EditorialListRow(
                            shelf = shelf,
                            favourite = shelf.book.id in state.favourites,
                            selected = selection
                                ?.contains(shelf.book.id) == true,
                            newChapters = if (showBadges) {
                                state.metas[shelf.book.id]
                                    ?.newChapterCount ?: 0
                            } else {
                                0
                            },
                            showBadges = showBadges,
                            metaLine = editorialMetaLine(shelf),
                            coverGlow = coverGlow,
                            compact = state.libraryPrefs.layout ==
                                app.xreader.data.library.LibraryLayout
                                    .COMPACT_LIST,
                            coverFile = coverFile,
                            onClick = {
                                val current = selection
                                if (current != null) {
                                    selection =
                                        if (shelf.book.id in current) {
                                            (current - shelf.book.id)
                                                .ifEmpty { null }
                                        } else {
                                            current + shelf.book.id
                                        }
                                } else {
                                    viewModel.markSeen(shelf.book.id)
                                    onOpenBook(shelf.book.id)
                                }
                            },
                            onLongPress = {
                                val current = selection
                                if (current != null) {
                                    selection =
                                        if (shelf.book.id in current) {
                                            (current - shelf.book.id)
                                                .ifEmpty { null }
                                        } else {
                                            current + shelf.book.id
                                        }
                                } else {
                                    quickActionsFor = shelf
                                }
                            }
                        )
                    }
                }
            }
        }
        }
        // ── 27: the Add FAB ─────────────────────────────────
        if (selection == null) {
            Surface(
                color = scheme.tertiaryContainer,
                shape = RoundedCornerShape(18.dp),
                shadowElevation = 4.dp,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = 20.dp,
                        bottom = dockClearance + 4.dp
                    )
                    .size(56.dp)
                    .clickable { onAddBook() }
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = "Add a book",
                        tint = scheme.onTertiaryContainer
                    )
                }
            }
        }
        // Code 124 (D3): the multi-select bar — the same
        // bulk actions the Nocturne Library offers.
        // Code 127 (audit A1) put the face's buttons inside
        // the old bar; the owner's verdict on that proof was
        // "You just added material 3 on the old design."
        // Code 128 (F-C): the bar itself is designed in the
        // face now — the FloatingToolbar container language
        // (surfaceContainerHigh, the theme's extraLarge
        // shape, a 1dp outlineVariant border: the reader
        // selection bar's container, SelectionBar.kt), the
        // count fixed in a header row beside Done where it
        // can never be clipped, and the actions as tonal
        // buttons in a wrapping flow — every button whole
        // at 411dp, no sideways scrolling anywhere.
        selection?.let { picked ->
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = scheme.surfaceContainerHigh,
                shadowElevation = 6.dp,
                border = androidx.compose.foundation.BorderStroke(
                    1.dp, scheme.outlineVariant
                ),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(
                        start = 16.dp, end = 16.dp,
                        bottom = dockClearance + 16.dp
                    )
                    .fillMaxWidth()
            ) {
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${picked.size} selected",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { selection = null }) {
                            Text("Done")
                        }
                    }
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        val barButtonPadding =
                            androidx.compose.foundation.layout
                                .PaddingValues(
                                    horizontal = 12.dp,
                                    vertical = 8.dp
                                )
                        androidx.compose.material3.FilledTonalButton(
                            onClick = { shelfPickerFor = picked },
                            contentPadding = barButtonPadding
                        ) { Text("Add to shelf", maxLines = 1) }
                        androidx.compose.material3.FilledTonalButton(
                            onClick = {
                                viewModel.bulkSetFavourite(picked, true)
                            },
                            contentPadding = barButtonPadding
                        ) { Text("Favourite", maxLines = 1) }
                        androidx.compose.material3.FilledTonalButton(
                            onClick = {
                                viewModel.bulkDownload(picked)
                            },
                            contentPadding = barButtonPadding
                        ) { Text("Download", maxLines = 1) }
                        // Gap 15: bulk Delete downloads — the
                        // same bulkDeleteDownloads path the
                        // Nocturne bar calls. Code 142
                        // (Item 7): routed through the
                        // confirm dialog's pending state —
                        // nothing deletes until Confirm.
                        androidx.compose.material3.FilledTonalButton(
                            onClick = {
                                bulkDeleteDownloadsSize = null
                                bulkDeleteDownloadsFor = picked
                            },
                            contentPadding = barButtonPadding
                        ) { Text("Delete downloads", maxLines = 1) }
                        androidx.compose.material3.FilledTonalButton(
                            onClick = { bulkStatusOpen = true },
                            contentPadding = barButtonPadding
                        ) { Text("Set status…", maxLines = 1) }
                        androidx.compose.material3.FilledTonalButton(
                            onClick = {
                                viewModel.bulkSetStatus(
                                    picked,
                                    app.xreader.data.library.ReadingStatus.COMPLETED
                                )
                                selection = null
                            },
                            contentPadding = barButtonPadding
                        ) { Text("Mark read", maxLines = 1) }
                        androidx.compose.material3.FilledTonalButton(
                            onClick = {
                                bulkRemoveSize = null
                                bulkRemoveOpen = true
                            },
                            colors = androidx.compose.material3
                                .ButtonDefaults.filledTonalButtonColors(
                                    contentColor = scheme.error
                                ),
                            contentPadding = barButtonPadding
                        ) { Text("Remove…", maxLines = 1) }
                    }
                }
            }
        }
    }

    // Set-status dialog: the five statuses, the app's own
    // bulk write carrying the single book.
    // Code 127 (audit C3): M3 single-choice list anatomy —
    // radio rows in the scheme, the current status selected.
    statusDialogFor?.let { shelf ->
        val current = statusOf(shelf)
        AlertDialog(
            onDismissRequest = { statusDialogFor = null },
            title = { Text("Set status") },
            text = {
                Column {
                    listOf(
                        app.xreader.data.library.ReadingStatus.READING,
                        app.xreader.data.library.ReadingStatus.ON_HOLD,
                        app.xreader.data.library.ReadingStatus.PLAN_TO_READ,
                        app.xreader.data.library.ReadingStatus.COMPLETED,
                        app.xreader.data.library.ReadingStatus.DROPPED
                    ).forEach { status ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.bulkSetStatus(
                                        setOf(shelf.book.id), status
                                    )
                                    statusDialogFor = null
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(10.dp)
                        ) {
                            androidx.compose.material3.RadioButton(
                                selected = status == current,
                                onClick = {
                                    viewModel.bulkSetStatus(
                                        setOf(shelf.book.id), status
                                    )
                                    statusDialogFor = null
                                }
                            )
                            Text(m3StatusLabel(status))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { statusDialogFor = null }) {
                    Text("Cancel")
                }
            }
        )
    }
    // Gap 14: the long-press quick-actions sheet — the full
    // Nocturne action set in M3 language (ModalBottomSheet +
    // ListItem rows): Open, Favourite, Add to shelf, Select,
    // Remove from the current user shelf, Download book,
    // Delete downloads, Set status…, Remove from library…
    // Multi-select stays fully reachable: the Select row
    // enters it here, and a long-press while a selection is
    // active toggles membership as before.
    quickActionsFor?.let { target ->
        val isFavourite = target.book.id in state.favourites
        ModalBottomSheet(
            onDismissRequest = { quickActionsFor = null },
            sheetState = rememberModalBottomSheetState(
                skipPartiallyExpanded = true
            )
        ) {
            Column(
                Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text(
                    target.book.title,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(
                        horizontal = 8.dp, vertical = 8.dp
                    )
                )
                EditorialQuickActionRow(
                    icon = Icons.Filled.MenuBook,
                    label = "Open"
                ) {
                    quickActionsFor = null
                    viewModel.markSeen(target.book.id)
                    onOpenBook(target.book.id)
                }
                EditorialQuickActionRow(
                    icon = if (isFavourite) {
                        Icons.Filled.Favorite
                    } else {
                        Icons.Filled.FavoriteBorder
                    },
                    label = if (isFavourite) {
                        "Remove from favourites"
                    } else {
                        "Favourite"
                    }
                ) {
                    viewModel.setFavourite(target.book.id, !isFavourite)
                    quickActionsFor = null
                }
                EditorialQuickActionRow(
                    icon = Icons.Filled.PlaylistAdd,
                    label = "Add to shelf"
                ) {
                    shelfPickerFor = setOf(target.book.id)
                    quickActionsFor = null
                }
                EditorialQuickActionRow(
                    icon = Icons.Filled.CheckBox,
                    label = "Select"
                ) {
                    selection = setOf(target.book.id)
                    quickActionsFor = null
                }
                selectedUserShelf?.takeIf {
                    it.kind == app.xreader.data.db.ShelfKind.MANUAL
                }?.let { shelf ->
                    EditorialQuickActionRow(
                        icon = Icons.Filled.PlaylistRemove,
                        label = "Remove from “${shelf.name}”"
                    ) {
                        viewModel.removeBookFromShelf(
                            target.book.id, shelf.id
                        )
                        quickActionsFor = null
                    }
                }
                EditorialQuickActionRow(
                    icon = Icons.Filled.Download,
                    label = "Download book"
                ) {
                    viewModel.bulkDownload(listOf(target.book.id))
                    quickActionsFor = null
                }
                EditorialQuickActionRow(
                    icon = Icons.Filled.DeleteSweep,
                    label = "Delete downloads"
                ) {
                    // Code 142 (Item 7): pending ids captured
                    // BEFORE quickActionsFor clears.
                    bulkDeleteDownloadsSize = null
                    bulkDeleteDownloadsFor = setOf(target.book.id)
                    quickActionsFor = null
                }
                EditorialQuickActionRow(
                    icon = Icons.Filled.Edit,
                    label = "Set status…"
                ) {
                    statusDialogFor = target
                    quickActionsFor = null
                }
                EditorialQuickActionRow(
                    icon = Icons.Filled.RemoveCircleOutline,
                    label = "Remove from library…",
                    destructive = true
                ) {
                    removeTarget = target
                    quickActionsFor = null
                }
            }
        }
    }
    // S5's one delete sheet, shared with every design.
    app.xreader.ui.common.BookDeleteDialogs(
        book = removeTarget?.book,
        downloadedSizeBytes = { viewModel.downloadedSizeBytes(it) },
        onDismiss = { removeTarget = null },
        onRemoveBook = { book, deleteFiles ->
            viewModel.removeBook(book, deleteFiles)
        },
        onRemoveLocalBook = { book, mode, context ->
            viewModel.removeLocalBook(book, mode, context)
        }
    )
    // Code 124 (D2): the shelf picker + Manage shelves,
    // shared with the Nocturne Library.
    // Code 127 (audit C2): face list-dialog rows, as in the
    // Nocturne copy above (DialogOptionRow branches per face).
    shelfPickerFor?.let { bookIds ->
        AlertDialog(
            onDismissRequest = { shelfPickerFor = null },
            title = { Text("Add to shelf") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val manual = state.userShelves.filter {
                        it.kind == app.xreader.data.db.ShelfKind.MANUAL
                    }
                    if (manual.isEmpty()) {
                        Text(
                            "No shelves yet — create one first.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    manual.forEach { shelf ->
                        DialogOptionRow(
                            label = shelf.name,
                            onClick = {
                                viewModel.addBooksToShelf(bookIds, shelf.id)
                                shelfPickerFor = null
                            }
                        )
                    }
                    DialogOptionRow(
                        label = "New shelf…",
                        onClick = {
                            shelfPickerFor = null
                            manageShelvesOpen = true
                        }
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { shelfPickerFor = null }) {
                    Text("Cancel")
                }
            }
        )
    }
    if (manageShelvesOpen) {
        ManageShelvesDialog(
            state = state,
            onDismiss = { manageShelvesOpen = false },
            onCreate = { name, rule, value ->
                viewModel.createShelf(name, rule, value)
            },
            onRename = { id, name -> viewModel.renameShelf(id, name) },
            onDelete = { id -> viewModel.deleteShelf(id) },
            onMove = { id, up -> viewModel.moveShelf(id, up) },
            onBuiltinHidden = { key, hidden ->
                viewModel.setBuiltinShelfHidden(key, hidden)
            }
        )
    }
    // Code 124 (D3): bulk Set status over the selection.
    // Code 127 (audit C3): the same radio-row anatomy as the
    // single-book dialog — a bulk pick has no single current
    // status, so no row starts selected; tapping a row (or
    // its radio) applies it to the whole selection.
    if (bulkStatusOpen) {
        val picked = selection ?: emptySet()
        AlertDialog(
            onDismissRequest = { bulkStatusOpen = false },
            title = { Text("Set status") },
            text = {
                Column {
                    listOf(
                        app.xreader.data.library.ReadingStatus.READING,
                        app.xreader.data.library.ReadingStatus.ON_HOLD,
                        app.xreader.data.library.ReadingStatus.PLAN_TO_READ,
                        app.xreader.data.library.ReadingStatus.COMPLETED,
                        app.xreader.data.library.ReadingStatus.DROPPED
                    ).forEach { status ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.bulkSetStatus(picked, status)
                                    bulkStatusOpen = false
                                    selection = null
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(10.dp)
                        ) {
                            androidx.compose.material3.RadioButton(
                                selected = false,
                                onClick = {
                                    viewModel.bulkSetStatus(picked, status)
                                    bulkStatusOpen = false
                                    selection = null
                                }
                            )
                            Text(m3StatusLabel(status))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { bulkStatusOpen = false }) {
                    Text("Cancel")
                }
            }
        )
    }
    // Code 124 (D3): bulk remove — the confirm states the
    // exact count + downloaded size, as Nocturne's does.
    if (bulkRemoveOpen) {
        val picked = selection ?: emptySet()
        val pickedBooks = state.books.filter { it.book.id in picked }
        LaunchedEffect(picked) {
            val bytes = viewModel.bulkDownloadedSizeBytes(picked)
            bulkRemoveSize =
                app.xreader.data.files.StorageMeter.formatBytes(bytes)
        }
        AlertDialog(
            onDismissRequest = { bulkRemoveOpen = false },
            title = { Text("Remove ${picked.size} book(s)?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        "Removing also removes reading progress and " +
                            "bookmarks. Downloaded chapters take " +
                            (bulkRemoveSize ?: "…") + "."
                    )
                    Spacer(Modifier.height(8.dp))
                    DialogDangerOption(
                        label = "Remove books only",
                        onClick = {
                            bulkRemoveOpen = false
                            selection = null
                            viewModel.bulkRemoveBooks(
                                pickedBooks.map { it.book }, deleteFiles = false
                            )
                        }
                    )
                    DialogDangerOption(
                        label = "Remove books and downloads",
                        onClick = {
                            bulkRemoveOpen = false
                            selection = null
                            viewModel.bulkRemoveBooks(
                                pickedBooks.map { it.book }, deleteFiles = true
                            )
                        }
                    )
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { bulkRemoveOpen = false }) {
                    Text("Keep them")
                }
            }
        )
    }
    // Code 142 (Item 7): Delete downloads confirms BEFORE
    // anything is deleted — the same dialog as the Nocturne
    // face carries (pending ids + LaunchedEffect size;
    // Confirm runs bulkDeleteDownloads and clears;
    // Cancel/dismiss only clears).
    bulkDeleteDownloadsFor?.let { pending ->
        LaunchedEffect(pending) {
            val bytes = viewModel.bulkDownloadedSizeBytes(pending)
            bulkDeleteDownloadsSize =
                app.xreader.data.files.StorageMeter.formatBytes(bytes)
        }
        AlertDialog(
            onDismissRequest = { bulkDeleteDownloadsFor = null },
            title = {
                Text(
                    if (pending.size == 1) {
                        "Delete this book's downloads?"
                    } else {
                        "Delete downloads for " +
                            "${pending.size} book(s)?"
                    }
                )
            },
            text = {
                Text(
                    "Downloaded chapters take " +
                        (bulkDeleteDownloadsSize ?: "…") + "."
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        bulkDeleteDownloadsFor = null
                        viewModel.bulkDeleteDownloads(pending)
                    }
                ) { Text("Delete downloads") }
            },
            dismissButton = {
                TextButton(
                    onClick = { bulkDeleteDownloadsFor = null }
                ) { Text("Cancel") }
            }
        )
    }
    // S4's extension: the filter/sort sheet behind the
    // hamburger — sort, two live flags, and the updates doors.
    if (sheetOpen) {
        ModalBottomSheet(
            onDismissRequest = { sheetOpen = false },
            sheetState = rememberModalBottomSheetState()
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    "Filter and sort",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 8.dp)
                )
                Text(
                    "Sort",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 2.sp
                    ),
                    color = scheme.primary
                )
                listOf(
                    EditorialLibSort.RECENTLY_READ to "Recently read",
                    EditorialLibSort.TITLE to "Title",
                    EditorialLibSort.AUTHOR to "Author",
                    EditorialLibSort.MOST_CHAPTERS to "Most chapters",
                    EditorialLibSort.PROGRESS to "Progress",
                    EditorialLibSort.RECENTLY_ADDED to "Recently added"
                ).forEach { (value, label) ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { sort = value }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (sort == value) {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = "Current",
                                tint = scheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        } else {
                            Spacer(Modifier.size(18.dp))
                        }
                        Text(label)
                    }
                }
                HorizontalDivider(
                    Modifier.padding(vertical = 8.dp),
                    color = scheme.outlineVariant
                )
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Downloaded only")
                        Text(
                            "Only books with downloaded chapters.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = downloadedOnly,
                        onCheckedChange = { downloadedOnly = it }
                    )
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Favourites only")
                        Text(
                            "Only the books you marked as favourites.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = favouritesOnly,
                        onCheckedChange = { favouritesOnly = it }
                    )
                }
                // Gap 18: the Not started flag, as in
                // Nocturne's filter sheet.
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Not started only")
                        Text(
                            "Only books you haven't started reading.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = notStartedOnly,
                        onCheckedChange = { notStartedOnly = it }
                    )
                }
                HorizontalDivider(
                    Modifier.padding(vertical = 8.dp),
                    color = scheme.outlineVariant
                )
                // Gap 17: the New chapters door carries its
                // live total, as Nocturne's filter sheet does.
                val newChapterCounts = state.metas.values
                    .mapNotNull {
                        it.newChapterCount.takeIf { n -> n > 0 }
                    }
                androidx.compose.material3.ListItem(
                    headlineContent = { Text("New chapters") },
                    supportingContent = {
                        Text(
                            if (newChapterCounts.isNotEmpty()) {
                                "${newChapterCounts.sum()} new across " +
                                    "${newChapterCounts.size} book(s)"
                            } else {
                                "Nothing new right now"
                            }
                        )
                    },
                    leadingContent = {
                        Icon(
                            Icons.Filled.NewReleases,
                            contentDescription = null,
                            tint = scheme.primary
                        )
                    },
                    modifier = Modifier.clickable {
                        sheetOpen = false
                        onOpenUpdates()
                    }
                )
                TextButton(
                    onClick = { viewModel.checkForUpdates() }
                ) {
                    Text(
                        if (state.checkingUpdates) {
                            "Checking for updates…"
                        } else {
                            "Check for updates"
                        }
                    )
                }
            }
        }
    }
}

/** Code 124 (D2): one shelf chip in this face's pill
 * language — filled primary when picked, container ground
 * otherwise. */
@Composable
private fun EditorialShelfChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        Modifier
            .clip(androidx.compose.foundation.shape.CircleShape)
            .background(
                if (selected) scheme.primary
                else scheme.surfaceContainer
            )
            .clickable { onClick() }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) scheme.onPrimary
            else scheme.onSurfaceVariant
        )
    }
}

/** The copy's Continue carousel card: full-bleed cover, the
 * black scrim, serif title, the % · chapters sub-line, the
 * 4dp progress bar, and — on the lead card only — the play
 * badge. */
@Composable
private fun EditorialContinueCard(
    shelf: ShelfBook,
    lead: Boolean,
    cardWidth: androidx.compose.ui.unit.Dp,
    coverFile: (String?) -> File?,
    onClick: () -> Unit,
    coverGlow: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val pct = (shelf.fraction * 100).toInt()
    val unit = if (
        shelf.book.localFormat ==
        app.xreader.data.db.BookFormat.PDF
    ) {
        "pages"
    } else {
        "ch"
    }
    // Code 124 (E5): shape-morph press feedback, as on the
    // grid cards — corner 28 -> 36 dp under the finger.
    val continueInteraction = remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    val continuePressed by continueInteraction
        .collectIsPressedAsState()
    val continueCorner by androidx.compose.animation.core
        .animateDpAsState(
            if (continuePressed) 36.dp else 28.dp,
            label = "editorialContinueCardMorph"
        )
    // Patch B (gap 61): the glow rides behind the card —
    // drawn before the clip, like Nocturne's poster card, so
    // the bloom escapes the card's corners.
    val continueGlow = rememberShelfGlowColor(shelf.book.title)
        .takeIf { coverGlow }
    Box(
        Modifier
            .width(cardWidth)
            .height(250.dp)
            .editorialCoverGlow(continueGlow)
            .clip(RoundedCornerShape(continueCorner))
            .background(scheme.surfaceContainerHigh)
            .clickable(
                interactionSource = continueInteraction,
                indication = androidx.compose.material3.ripple()
            ) { onClick() }
    ) {
        EditorialCoverImage(
            shelf = shelf,
            coverFile = coverFile,
            modifier = Modifier.fillMaxSize()
        )
        Box(
            Modifier
                .fillMaxWidth()
                .height(150.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color.Transparent,
                            Color.Black.copy(alpha = 0.85f)
                        )
                    )
                )
        )
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(14.dp)
        ) {
            Text(
                shelf.book.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = app.xreader.ui.theme.FrauncesSerif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                ),
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                if (shelf.book.totalChapters > 0) {
                    "$pct% · ${shelf.book.totalChapters} $unit"
                } else {
                    "$pct%"
                },
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.8f),
                modifier = Modifier.padding(top = 3.dp)
            )
            Box(
                Modifier
                    .padding(top = 8.dp)
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Color.White.copy(alpha = 0.3f))
            ) {
                Box(
                    Modifier
                        .fillMaxWidth(shelf.fraction.coerceIn(0f, 1f))
                        .height(4.dp)
                        .background(scheme.primaryContainer)
                )
            }
        }
        if (lead) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp)
                    .size(40.dp)
                    .clip(
                        androidx.compose.foundation.shape.CircleShape
                    )
                    .background(scheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.PlayArrow,
                    contentDescription = "Continue reading",
                    tint = scheme.onPrimaryContainer
                )
            }
        }
    }
}

/** Gap 14: one row of the Editorial quick-actions sheet —
 * a stock M3 ListItem (leading icon, headline), error-roled
 * when destructive. */
@Composable
private fun EditorialQuickActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    androidx.compose.material3.ListItem(
        headlineContent = {
            Text(
                label,
                color = if (destructive) scheme.error else scheme.onSurface
            )
        },
        leadingContent = {
            Icon(
                icon,
                contentDescription = null,
                tint = if (destructive) {
                    scheme.error
                } else {
                    scheme.onSurfaceVariant
                }
            )
        },
        modifier = Modifier.clickable { onClick() }
    )
}

/** Gap 20: one book in the Editorial list layouts
 * (COMFORTABLE_LIST / COMPACT_LIST) — an M3 card row: cover
 * thumb, title, author, the gap-19 meta line, and the
 * badge cluster (Fav / +N / %) at the end. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun EditorialListRow(
    shelf: ShelfBook,
    favourite: Boolean,
    selected: Boolean = false,
    newChapters: Int = 0,
    showBadges: Boolean = true,
    metaLine: String = "",
    compact: Boolean = false,
    coverFile: (String?) -> File?,
    onClick: () -> Unit,
    onLongPress: () -> Unit = {},
    coverGlow: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val pct = (shelf.fraction * 100).toInt()
    val shape = RoundedCornerShape(if (compact) 16.dp else 24.dp)
    Surface(
        color = scheme.surfaceContainerLow,
        shape = shape,
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongPress)
            .then(
                if (selected) {
                    Modifier.border(2.dp, scheme.primary, shape)
                } else {
                    Modifier
                }
            )
    ) {
        Row(
            Modifier.padding(if (compact) 6.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                Modifier
                    // Patch B (gap 61): the row's glow blooms
                    // behind its cover thumb (drawn before the
                    // clip, as on the poster card).
                    .editorialCoverGlow(
                        rememberShelfGlowColor(shelf.book.title)
                            .takeIf { coverGlow }
                    )
                    .size(
                        width = if (compact) 32.dp else 44.dp,
                        height = if (compact) 45.dp else 62.dp
                    )
                    .clip(RoundedCornerShape(12.dp))
                    .background(scheme.surfaceContainerHigh)
            ) {
                EditorialCoverImage(
                    shelf = shelf,
                    coverFile = coverFile,
                    modifier = Modifier.fillMaxSize()
                )
                if (selected) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(3.dp)
                            .size(18.dp)
                            .clip(
                                androidx.compose.foundation.shape.CircleShape
                            )
                            .background(scheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = "Selected",
                            tint = scheme.onPrimary,
                            modifier = Modifier.size(12.dp)
                        )
                    }
                }
            }
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 12.dp)
            ) {
                Text(
                    shelf.book.title,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (shelf.book.author.isNotBlank()) {
                    Text(
                        shelf.book.author,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (metaLine.isNotBlank()) {
                    Text(
                        metaLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(start = 8.dp)
            ) {
                if (favourite) {
                    Icon(
                        Icons.Filled.Favorite,
                        contentDescription = "Favourite",
                        tint = scheme.tertiary,
                        modifier = Modifier.size(16.dp)
                    )
                }
                if (showBadges && newChapters > 0) {
                    EditorialPill("+$newChapters")
                }
                if (showBadges && shelf.fraction > 0f) {
                    Text(
                        "$pct%",
                        style = MaterialTheme.typography.labelSmall
                            .copy(fontWeight = FontWeight.Bold),
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/** The copy's grid card: 24dp card on surface-container-low,
 * the 3:4 cover full-bleed, the ♥ Fav badge, the ⋮ button,
 * the progress chip on every card, title + author below. */
@Composable
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
private fun EditorialGridCard(
    shelf: ShelfBook,
    favourite: Boolean,
    selected: Boolean = false,
    newChapters: Int = 0,
    showBadges: Boolean = true,
    metaLine: String = "",
    coverFile: (String?) -> File?,
    onClick: () -> Unit,
    onLongPress: () -> Unit = {},
    onToggleFavourite: () -> Unit,
    onSetStatus: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    coverGlow: Boolean = false
) {
    var menuOpen by remember { mutableStateOf(false) }
    val scheme = MaterialTheme.colorScheme
    val pct = (shelf.fraction * 100).toInt()
    // Code 124 (E5): shape-morph press feedback — the card's
    // corner breathes 24 -> 32 dp while a finger holds it,
    // the expressive shape language the SplitButton's own
    // press morph speaks, driven by the press interaction.
    val cardInteraction = remember {
        androidx.compose.foundation.interaction.MutableInteractionSource()
    }
    val cardPressed by cardInteraction
        .collectIsPressedAsState()
    val cardCorner by androidx.compose.animation.core
        .animateDpAsState(
            if (cardPressed) 32.dp else 24.dp,
            label = "editorialGridCardMorph"
        )
    val cardShape = RoundedCornerShape(cardCorner)
    // Patch B (gap 61): the glow blooms behind the card —
    // the caller's modifier (weight) stays outermost, the
    // bloom draws behind the Surface's own fill.
    val gridGlow = rememberShelfGlowColor(shelf.book.title)
        .takeIf { coverGlow }
    Surface(
        color = scheme.surfaceContainerLow,
        shape = cardShape,
        shadowElevation = 2.dp,
        modifier = modifier
            .editorialCoverGlow(gridGlow)
            .combinedClickable(
                interactionSource = cardInteraction,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
                onLongClick = onLongPress
            )
            .then(
                if (selected) {
                    Modifier.border(
                        2.dp, scheme.primary, cardShape
                    )
                } else {
                    Modifier
                }
            )
    ) {
        Column(Modifier.padding(8.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    // A1 (code 124): the design's own geometry
                    // (DesignB.tsx:127) — portrait 3:4, never a
                    // wide near-square crop.
                    .aspectRatio(3f / 4f)
                    .clip(RoundedCornerShape(16.dp))
                    .background(scheme.surfaceContainerHigh)
            ) {
                EditorialCoverImage(
                    shelf = shelf,
                    coverFile = coverFile,
                    modifier = Modifier.fillMaxSize()
                )
                if (favourite) {
                    Row(
                        Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .clip(
                                androidx.compose.foundation.shape
                                    .CircleShape
                            )
                            .background(scheme.tertiaryContainer)
                            .clickable { onToggleFavourite() }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = scheme.onTertiaryContainer,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            "Fav",
                            style = MaterialTheme.typography.labelSmall
                                .copy(fontWeight = FontWeight.Bold),
                            color = scheme.onTertiaryContainer
                        )
                    }
                }
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(32.dp)
                        .clip(
                            androidx.compose.foundation.shape.CircleShape
                        )
                        .background(scheme.surface.copy(alpha = 0.85f))
                        .clickable { menuOpen = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.MoreVert,
                        contentDescription = "Book actions",
                        tint = scheme.onSurface,
                        modifier = Modifier.size(18.dp)
                    )
                    // The card ⋮ menu — real actions only,
                    // anchored to this button.
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Open book page") },
                            onClick = {
                                menuOpen = false
                                onClick()
                            }
                        )
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (favourite) {
                                        "Remove from favourites"
                                    } else {
                                        "Add to favourites"
                                    }
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onToggleFavourite()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Set status…") },
                            onClick = {
                                menuOpen = false
                                onSetStatus()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Remove or delete…") },
                            onClick = {
                                menuOpen = false
                                onRemove()
                            }
                        )
                    }
                }
                // Gap 17: the "+N" new-chapters badge, under
                // the ⋮ button (which owns the top-end corner
                // in this face), gated by showBadges at the
                // caller and here.
                if (showBadges && newChapters > 0) {
                    Box(
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 44.dp, end = 6.dp)
                    ) {
                        EditorialPill("+$newChapters")
                    }
                }
                if (showBadges) {
                    Box(
                        Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                            .clip(
                                androidx.compose.foundation.shape.CircleShape
                            )
                            .background(scheme.surface.copy(alpha = 0.9f))
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    ) {
                        Text(
                            "$pct%",
                            style = MaterialTheme.typography.labelSmall
                                .copy(fontWeight = FontWeight.Bold),
                            color = scheme.onSurface
                        )
                    }
                }
                if (selected) {
                    Box(
                        Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(24.dp)
                            .clip(
                                androidx.compose.foundation.shape
                                    .CircleShape
                            )
                            .background(scheme.primary),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = "Selected",
                            tint = scheme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            Text(
                shelf.book.title,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                ),
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 8.dp)
            )
            Text(
                shelf.book.author,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.sp
                ),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            // Gap 19: the meta line under the author —
            // chapters · downloaded · unread.
            if (metaLine.isNotBlank()) {
                Text(
                    metaLine,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.sp
                    ),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** A book's cover: the cached file when there is one, else
 * the source URL, over a container ground carrying the
 * title's serif initial (the mockups' placeholder convention,
 * made real: it shows only until art loads or when a book
 * has no art). */
@Composable
private fun EditorialCoverImage(
    shelf: ShelfBook,
    coverFile: (String?) -> File?,
    modifier: Modifier = Modifier
) {
    val scheme = MaterialTheme.colorScheme
    val file = coverFile(shelf.book.coverPath)
    Box(modifier.background(scheme.surfaceContainerHigh)) {
        Text(
            shelf.book.title.trim().firstOrNull()?.uppercase() ?: "",
            style = MaterialTheme.typography.headlineMedium,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.align(Alignment.Center)
        )
        AsyncImage(
            // Patch 3 perf: decode near drawn size (the
            // largest use is the ~250dp Continue card; one
            // capped size keeps one cache entry per cover).
            model = app.xreader.ui.common.rememberSizedImage(
                file ?: shelf.book.coverUrl, 360, 480
            ),
            contentDescription = shelf.book.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}
