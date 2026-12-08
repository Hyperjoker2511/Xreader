package app.xreader.ui.book
import app.xreader.ui.theme.NocturneOverline
import app.xreader.ui.theme.aiAccentColor
import app.xreader.ui.theme.errorTextColor
import app.xreader.ui.theme.primaryTextColor
import app.xreader.ui.theme.sageTextColor
import app.xreader.ui.theme.LocalUiMetrics
import app.xreader.ui.theme.bottomContentPadding

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Share
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FiberNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.PauseCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SplitButtonDefaults
import androidx.compose.material3.SplitButtonLayout
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ToggleButton
import androidx.compose.material3.ToggleButtonDefaults
import androidx.compose.material3.ToggleButtonShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import app.xreader.data.db.Chapter
import app.xreader.data.db.DownloadState
import app.xreader.data.library.ReadingStatus
import app.xreader.ui.common.CHAPTER_RANGE_SIZE
import app.xreader.ui.common.CHAPTER_RANGE_THRESHOLD
import app.xreader.ui.common.ChapterRangeBar
import app.xreader.ui.common.EmptyState
import app.xreader.ui.common.GlassCard
import app.xreader.ui.common.GlassSheetActionRow
import app.xreader.ui.common.XreaderPrimaryButton
import coil.compose.AsyncImage
import java.io.File

/**
 * Book Detail — Nocturne Violet reskin (2026-10-30, the user's
 * Stitch design system; reference: design/nocturne-violet/screens/
 * novel-details.html). Centred hero with violet halos and a
 * glowing cover, badge + tag chips, the big Continue pill, a
 * 4-tile quick-action row, the source banner, the reading-
 * progress card, the synopsis card and the chapter list in the
 * design's row styling.
 *
 * VISUAL RESKIN ONLY: every function the Ember-era screen had
 * survives in the new layout (favourite, reading status + Track,
 * exports, highlights, refresh, Catch me up, Lore, next unread,
 * chapter search/filters, progressive loading + Load full list,
 * per-chapter + bulk downloads, the chapters recovery doors,
 * tags, other sources/merge, reviews/comments/related, AI
 * suggestions, cleanup/remove, both dialogs, the download
 * sheet). Colours come from the ACTIVE scheme's Material roles
 * (the "Nocturne violet" scheme in AppSchemes carries the exact
 * design hexes), so the user's customiser keeps working; real
 * backdrop blur comes from the existing Haze glass path
 * (GlassCard / frostedGlass) wherever the design wants glass.
 *
 * Code 120 completion (owner, 2026-11-24: "Not frozen I said
 * okay"): the page is NOT frozen. Under the Material 3 design
 * it takes that design's layout (DESIGN-M3 §2.5 R8 — flexible
 * large app bar, cover header, ButtonGroup + SplitButton
 * actions; M3BookChrome / M3BookStage / M3StageActions at
 * the end of this file — code 122 rebuilt the M3 form as
 * The Stage, DESIGN-M3-BOOKPAGE-V2 option B), branched on
 * LocalDesignState. Under
 * Nocturne every branch renders exactly the shipped page; the
 * colour pin (BookDetailTheme) and the cover Content scheme
 * keep working on both paths.
 */
@OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class
)
@Composable
fun BookDetailScreen(
    viewModel: BookDetailViewModel,
    /** Code 125 (F9): the container passes through to the
     * Editorial page (it carried the retired Ask AI sheet's
     * brain before this build; the full Ask AI page builds
     * its own view model on its own route). */
    container: app.xreader.di.AppContainer,
    coverFile: (String?) -> File?,
    assetFile: (bookId: Long, fileName: String) -> File,
    onBack: () -> Unit,
    onReadChapter: (chapterIndex: Int) -> Unit,
    /** v1.5.6 (§3.2): Contents taps on an in-place local book
     * carry the outline entry's target JSON (e.g. {"section": 4})
     * straight to the local reader. Null = fall back to the
     * chapter-index door (resume point). */
    onReadLocalTarget: ((bookId: Long, targetJson: String) -> Unit)? = null,
    onExportEpub: () -> Unit,
    onExportCbz: () -> Unit,
    onOpenLore: () -> Unit = {},
    onOpenRelated: (Long) -> Unit = {},
    onOpenTag: (String) -> Unit = {},
    /** Code 125 (F9): Ask AI is a full page now — the book
     * page's AI doors navigate to it (continue chapter +
     * chapter id; illustrate starts the paint) instead of
     * opening the sheet. Back returns here. */
    onOpenAiPage: (
        chapterIndex: Int, chapterId: Long?, illustrate: Boolean
    ) -> Unit = { _, _, _ -> },
    /** v1.0.2 (R26): find an AI-suggested title across sources. */
    onFindTitle: (String) -> Unit = {},
    /** v1.0.5 (B1): the Chapters section's "Go to Repair" door —
     * lands on the source's Details page, where Repair lives. */
    onOpenSourceDetails: (extensionId: Long) -> Unit = {},
    /** v1.0.6 (W4.3): the Chapters section's site-check door —
     * opens the app-styled check screen for this book's source. */
    onSiteCheck: (extensionId: Long) -> Unit = {},
    /** v1.3.2 (scope A2): the session hand-off door — when a
     * chapters failure is a site check or a sign-in gate, the
     * recovery card offers the one-time sanctioned screen
     * (solve the check / sign in) as its primary action. */
    onSessionHandoff: (
        extensionId: Long,
        kind: app.xreader.data.extension.SessionNeed.Kind
    ) -> Unit = { _, _ -> }
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val engineLabel by viewModel.engineLabel.collectAsStateWithLifecycle()
    // MR-6 Item 5: the per-book encoding door's state.
    val encodingDoor by viewModel.encodingDoor.collectAsStateWithLifecycle()
    // v1.5.6 (§3): in-place local books show their own Contents
    // (local_outline) instead of chapter rows.
    val localOutline by viewModel.localOutline.collectAsStateWithLifecycle()
    val book = state.book
    // Code 120 completion (R8): the design branch for this
    // page. Under Nocturne nothing below reads these values
    // and the page renders exactly as shipped. The scroll
    // behavior is a plain state holder, remembered
    // unconditionally so composition slots never move; only
    // the M3 chrome and the M3 list connection read it.
    val designState = app.xreader.ui.theme.LocalDesignState.current
    // Code 124: the MATERIAL3 design is removed — the shared
    // page serves Nocturne only (the Material 3 design routes
    // to EditorialBookDetail below), so its M3 gates read
    // false and Nocturne renders exactly as shipped.
    val isM3Book = false
    // Code 123: the Editorial book page — the approved Paper &
    // Sage Details copy, alive, in its own composition
    // (EditorialBookDetail). The shared dialogs it needs
    // (story recap, un-favourite prompt) render inside it.
    if (designState.design ==
        app.xreader.data.prefs.AppDesign.EDITORIAL
    ) {
        EditorialBookDetail(
            state = state,
            localOutline = localOutline,
            viewModel = viewModel,
            container = container,
            coverFile = coverFile,
            onOpenTag = onOpenTag,
            onOpenRelated = onOpenRelated,
            onFindTitle = onFindTitle,
            onOpenSourceDetails = onOpenSourceDetails,
            onSiteCheck = onSiteCheck,
            onSessionHandoff = onSessionHandoff,
            onBack = onBack,
            onReadChapter = onReadChapter,
            onReadLocalTarget = onReadLocalTarget,
            onOpenLore = onOpenLore,
            onOpenAiPage = onOpenAiPage,
            onExportEpub = onExportEpub,
            onExportCbz = onExportCbz
        )
        return
    }
    // Code 122 (conviction §0): NO scroll behavior is created
    // here any more. The 121 build attached an orphaned
    // exitUntilCollapsed connection to the M3 list while no
    // bar ever received the behavior, so it consumed every
    // upward scroll delta forever and the page could not
    // scroll. The Stage's bar is static; nothing consumes
    // the list's deltas.
    // v1.0.5 (B2/E6): the Download sheet's open state — the three
    // choices (all / next 10 / latest unread) live there, beside
    // Start reading, never only in a long-press sheet.
    var downloadSheetOpen by remember { mutableStateOf(false) }
    /** Code 121 (R8): the "See all chapters" tall sheet's open
     * state (M3 only — the inline list is capped; see
     * the DesignState.bookChaptersCap knob below). */
    var allChaptersSheetOpen by remember { mutableStateOf(false) }
    /** v1.7 Patch 1 (item 1): the remove-from-library
     * confirm, hoisted to the screen so the visible
     * action-area door opens the SAME dialog the buried
     * cleanup button opened (BookCleanupActions below). */
    var confirmRemove by remember { mutableStateOf(false) }
    /** v1.5.8 (J2/E3): the chapter-settings sheet's open state —
     * sort/display choices + the scanlator filter live there. */
    var chapterSettingsOpen by remember { mutableStateOf(false) }
    // v1.0.7 (draw-check ask): chapter search + filters — a
    // 1,692-chapter list can't be scrolled by hand, and a
    // novel split into parts buries Part 1 under Part 2.
    // D4 (Dec-7 update, Q7): Kaiw's Chapters / For You tab
    // pair — the lower page switches between the chapter
    // list and this book's local-pool recommendations.
    var bookTab by remember(state.book?.id) {
        mutableStateOf(BookPageTab.CHAPTERS)
    }
    // D4: chapter multi-select — a long-press on a chapter
    // row enters it; taps then toggle instead of opening.
    var selectedChapterIds by remember(state.book?.id) {
        mutableStateOf<Set<Long>>(emptySet())
    }
    fun toggleChapterSelection(chapter: Chapter) {
        selectedChapterIds = if (chapter.id in selectedChapterIds) {
            selectedChapterIds - chapter.id
        } else {
            selectedChapterIds + chapter.id
        }
    }
    val forYouBooks by viewModel.forYouBooks
        .collectAsStateWithLifecycle()
    // Code 143 (A2): whether the For You tab's posters are
    // the labelled fallback ("From your sources") rather
    // than the primary same-source / shared-tag result.
    val forYouFallback by viewModel.forYouFallback
        .collectAsStateWithLifecycle()
    var chapterQuery by remember { mutableStateOf("") }
    // v1.5.7 (Finding 5, second bug): the "Jump to chapter…"
    // field's OWN text. The field used to BE chapterQuery, so
    // every keystroke filtered the list by row text — typing
    // "1" showed "863 of 1200" rows whose dates/titles contain
    // a "1". The field's text is separate state: a purely
    // numeric entry is a JUMP (ChapterJump — scroll +
    // highlight) and, since v1.5.38 (Fix C2), ALSO a number
    // search: it sets chapterQuery, whose number rung is an
    // exact identity match, so the list narrows to the named
    // chapter without the old substring flood. Non-numeric
    // text flows into chapterQuery as the text search,
    // exactly as before. The field, its placeholder and its
    // styling are byte-identical — behaviour only.
    var jumpFieldText by remember { mutableStateOf("") }
    /** The chapter row a jump landed on (transient highlight,
     * reusing the current chapter's container treatment). */
    var jumpTargetId by remember { mutableStateOf<Long?>(null) }
    /** Display position a jump is waiting to scroll to, once
     * the window has grown enough to compose the row. */
    var pendingJumpPos by remember { mutableStateOf(-1) }
    val chapterListState =
        androidx.compose.foundation.lazy.rememberLazyListState()
    var chapterStateFilter by remember {
        mutableStateOf(
            app.xreader.domain.reader.ChapterListFilter.State.ALL
        )
    }
    var chapterPartFilter by remember { mutableStateOf<String?>(null) }
    // Nocturne reskin: the reference's sort toggle. Default is
    // reading order (oldest first) — the order this screen has
    // always shown; the toggle flips the DISPLAY only, never
    // the stored list, progress or edge-loading maths.
    var newestFirst by remember { mutableStateOf(false) }
    val chapterParts = remember(state.chapters) {
        app.xreader.domain.reader.ChapterListFilter
            .availableParts(state.chapters)
    }
    val visibleChapters = remember(
        state.chapters, chapterQuery, chapterStateFilter, chapterPartFilter
    ) {
        app.xreader.domain.reader.ChapterListFilter.apply(
            state.chapters, chapterQuery, chapterStateFilter,
            chapterPartFilter
        )
    }
    // v1.3.2 (items 78c/79): the display order is keyed to
    // each chapter's OWN number, never to stored position —
    // under "Oldest" a newest-first stored list displays
    // ascending by identity; under "Newest", descending.
    val displayChapters = remember(visibleChapters, newestFirst) {
        app.xreader.domain.reader.ChapterDisplayOrder.ordered(
            visibleChapters, newestFirst
        )
    }
    // v1.3.1 (V120-CHECK 54): windowed chapter display — the
    // list renders 100 rows at a time, never the whole book
    // (a 3,229-row list never exists in full; the 2 GB tier
    // thanks this too). Display-only: stored order and the
    // full data set are untouched, and the window follows
    // the current display order in both sort directions.
    // The window resets when the book, the search or the
    // sort changes. v1.5.37 (S6): the window's end is a
    // scroll sentinel, not a button — composing it grows
    // the window by 200 and calls the same near-edge growth
    // the scroll path uses, so reaching past the fetched
    // range pulls the next chunk — never a background full
    // load.
    var chapterWindow by remember(
        state.book?.id, chapterQuery, chapterStateFilter,
        chapterPartFilter, newestFirst
    ) { mutableStateOf(100) }
    val displayedChapters = remember(displayChapters, chapterWindow) {
        displayChapters.take(chapterWindow)
    }
    // A jump target (the Continue chapter) beyond the window
    // expands the window to reach it — search and Continue
    // must never be fenced off by the window.
    LaunchedEffect(displayChapters, state.continueChapterIndex) {
        val pos = displayChapters.indexOfFirst {
            it.index == state.continueChapterIndex
        }
        if (pos >= chapterWindow) chapterWindow = pos + 1
    }
    // v1.5.37 (combined build, S6): the near-edge growth
    // trigger is HOISTED here — one flow over the list's
    // visible items reports the furthest visible chapter's
    // stored index to the same growth trigger the rows used
    // to fire individually. (The per-row LaunchedEffect it
    // replaces ran the trigger — and, behind it, a full-list
    // head-missing scan on the main thread — for every row
    // composed during a fling: BIG-BOOK-REFRESH-FORENSICS
    // Q8b, half of the big-list smear.)
    LaunchedEffect(chapterListState, displayChapters) {
        snapshotFlow {
            val byId = displayChapters.associateBy { it.id }
            chapterListState.layoutInfo.visibleItemsInfo
                .mapNotNull { item ->
                    ((item.key as? String)
                        ?.removePrefix("chapter-")
                        ?.toLongOrNull())
                        ?.let { byId[it]?.index }
                }
                .maxOrNull()
        }
            .distinctUntilChanged()
            .collect { maxIndex ->
                if (maxIndex != null) {
                    viewModel.onChapterNearEdge(maxIndex)
                }
            }
    }
    val chapterFilterActive = chapterQuery.isNotBlank() ||
        chapterStateFilter !=
        app.xreader.domain.reader.ChapterListFilter.State.ALL ||
        chapterPartFilter != null
    // Code 121 (R8): under Material 3 the inline chapter list
    // is capped by the spec's knob (W8: DesignState.bookChaptersCap
    // — FIFTY → 50, ALL → unbounded; D-121-W3-1 retired). The cap applies
    // to the plain list only: a search/filter result is already
    // the reader's own shortlist and keeps the windowed form.
    // The full list lives behind "See all chapters" (the tall
    // sheet in S18's composition, hosted by this page).
    val m3InlineCap = when (designState.bookChaptersCap) {
        app.xreader.data.prefs.M3BookChaptersCap.FIFTY -> 50
        app.xreader.data.prefs.M3BookChaptersCap.ALL -> Int.MAX_VALUE
    }
    val m3CapActive = isM3Book && !chapterFilterActive
    val m3InlineChapters = if (m3CapActive) {
        displayChapters.take(m3InlineCap)
    } else {
        displayedChapters
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    val clipboard = LocalClipboardManager.current
    // Phase 6: highlights → Markdown, saved where the user picks.
    val markdownLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts
            .CreateDocument("text/markdown")
    ) { uri ->
        if (uri != null) {
            val stream = runCatching {
                context.contentResolver.openOutputStream(uri)
            }.getOrNull()
            if (stream != null) {
                viewModel.exportHighlightsMarkdown(stream) { message ->
                    viewModel.notifyMessage(message)
                }
            }
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // Reference top chrome: back chevron, "Book Details",
        // favourite bookmark. Translucent black in the HTML;
        // here the solid canvas (the list scrolls in its own
        // column below, so there is nothing to blur behind it).
        // Code 120 completion (R8): under Material 3 the chrome
        // is the design's app bar instead — the flexible large
        // form, or the small bar when the header knob picks the
        // compact bar. Nocturne keeps the shipped row.
        if (isM3Book) {
            // Code 121 (R8): the small top app bar on the
            // content-colour band — favourite toggle, share,
            // overflow (Refresh / Export doors, the same real
            // actions the page's More rows carry). The 120
            // header knob (flexible large / compact forms) is
            // retired by the from-scratch spec: R8 has ONE bar.
            M3BookChrome(
                title = book?.title,
                favourite = state.favourite,
                showActions = book != null,
                isSourceBook = book?.sourceType ==
                    app.xreader.data.db.SourceType.EXTENSION,
                onBack = onBack,
                onToggleFavourite = {
                    viewModel.setFavourite(!state.favourite)
                },
                onShare = {
                    val shareBook = book
                    if (shareBook != null) {
                        val intent = android.content.Intent(
                            android.content.Intent.ACTION_SEND
                        ).apply {
                            type = "text/plain"
                            putExtra(
                                android.content.Intent.EXTRA_TEXT,
                                listOfNotNull(
                                    shareBook.title,
                                    shareBook.author.takeIf {
                                        it.isNotBlank()
                                    }
                                ).joinToString(" — ")
                            )
                        }
                        runCatching {
                            context.startActivity(
                                android.content.Intent.createChooser(
                                    intent, "Share book"
                                )
                            )
                        }
                    }
                },
                onRefresh = { viewModel.refreshChapters() },
                onExportEpub = onExportEpub,
                onExportCbz = onExportCbz
            )
        } else {
        Row(
            Modifier
                .statusBarsPadding()
                .padding(start = 8.dp, end = 8.dp, top = LocalUiMetrics.current.topGap, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                "Book Details",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 4.dp)
            )
            if (book != null) {
                IconButton(
                    onClick = { viewModel.setFavourite(!state.favourite) }
                ) {
                    Icon(
                        if (state.favourite) {
                            Icons.Filled.Bookmark
                        } else {
                            Icons.Filled.BookmarkBorder
                        },
                        contentDescription = if (state.favourite) {
                            "Remove from Favourites"
                        } else {
                            "Add to Favourites"
                        },
                        tint = if (state.favourite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
        }
        if (book == null) {
            // v1.0.1: never flash "not found" while the row is still
            // loading — the genuine state is only for a book that was
            // actually deleted, and it offers the way back.
            if (state.loading) {
                Column(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    CircularProgressIndicator()
                }
            } else {
                EmptyState(
                    title = "Book not found",
                    message = "This book isn't in your library anymore.",
                    modifier = Modifier.weight(1f),
                    actionLabel = "Back to library",
                    onAction = onBack
                )
            }
            return@Column
        }
        LaunchedEffect(book.id) {
            viewModel.loadEnrichment()
            viewModel.loadPalette()
            // D4: the For You tab's pool — snapshot-fed, so
            // asking costs nothing when Explore already
            // filled the pool this session.
            viewModel.loadForYou()
        }
        // v1.0.5 (B1): the Chapters section's pure state — which
        // form it renders and which recovery doors it may offer.
        val section = ChaptersSection.state(
            chapterCount = state.chapters.size,
            chaptersLoading = state.chaptersLoading,
            chaptersError = state.chaptersError,
            isExtensionBook = book.sourceType ==
                app.xreader.data.db.SourceType.EXTENSION,
            remoteId = book.remoteId,
            isLinkSource = state.isLinkSource,
            needsSiteCheck = state.sourceNeedsSiteCheck
        )
        // v1.5.7 (Finding 5): the jump scroll. The chapter rows
        // sit deep inside this page's single LazyColumn, so the
        // scroll index is the chapter's display position plus
        // the number of items the column emits before the first
        // chapter row — counted here from the same conditions
        // that gate those items below. Code 143 (A3):
        // RECOMPUTED for the tiles-up order. The items ahead
        // of the first chapter row are now: hero (1), the
        // progress card when it renders (1), the slimmed cta
        // item — Continue + Refresh only (1), the Chapters /
        // For You tab bar (1), the AI-tiles item when it
        // renders (1 — it carries the same `if (!isM3Book)`
        // guard below, so the count carries the same guard),
        // the synopsis (1), the local Contents block when
        // present (header + rows), the legacy re-add offer
        // when present (1), the Chapters header (1), and the
        // filter-empty item when it renders (1). The count is
        // tab-independent: jump-scroll exists only under
        // CHAPTERS, and the AI-tiles item emits under both
        // tabs. When the target row is beyond the display
        // window, the pending effect below first grows the
        // window (the field's own handler already requested
        // it), then scrolls once the row exists. An
        // out-of-range entry sets no pending position at all:
        // the page stays put.
        val chapterRowPrefixCount = 5 +
            (if (state.progress != null || state.downloadedCount > 0) {
                1
            } else {
                0
            }) +
            (if (!isM3Book) 1 else 0) +
            (if (localOutline.isNotEmpty()) {
                1 + localOutline.size
            } else {
                0
            }) +
            (if (book.sourceType ==
                app.xreader.data.db.SourceType.LOCAL_FILE &&
                book.documentUri == null && book.filePath == null &&
                localOutline.isEmpty()
            ) 1 else 0) +
            (if (section.kind == ChaptersSectionKind.LIST &&
                visibleChapters.isEmpty() && state.chapters.isNotEmpty()
            ) 1 else 0)
        LaunchedEffect(pendingJumpPos, displayedChapters.size) {
            val pos = pendingJumpPos
            if (pos >= 0 && pos < displayChapters.size &&
                pos >= displayedChapters.size
            ) {
                // (displayChapters = the full display list;
                // displayedChapters = its windowed head.)
                // The window reset (e.g. the jump cleared a
                // text search, a remember key) or simply hasn't
                // reached the target yet: grow it to the target
                // and let this effect re-run when the row lands.
                chapterWindow = pos + 1
            }
            if (pos >= 0 && pos < displayedChapters.size) {
                // v1.5.38 (Fix C1, V1537-PROOF-FORENSICS §C):
                // the trigger clears in the FINALLY, after the
                // scroll returns — never before it. This effect
                // is keyed on pendingJumpPos, so clearing it
                // first changed the key mid-flight and the
                // restarted effect cancelled the animation in
                // its first frame: every off-screen jump died
                // silently, in every book. The equality guard
                // keeps a NEWER jump typed during this scroll
                // from being clobbered when the old one lands.
                try {
                    chapterListState.animateScrollToItem(
                        chapterRowPrefixCount + pos
                    )
                } finally {
                    if (pendingJumpPos == pos) pendingJumpPos = -1
                }
            }
        }
        // The jump highlight is transient: it fades back to the
        // plain row after a few seconds (the highlight itself
        // is the current chapter's own container treatment).
        LaunchedEffect(jumpTargetId) {
            if (jumpTargetId != null) {
                kotlinx.coroutines.delay(2_800)
                jumpTargetId = null
            }
        }
        val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
        // Tweak 2 (Nocturne): the Continue pill's numbers, derived
        // from the ViewModel's existing progress state only —
        // chapters read + the in-chapter fraction of the chapter
        // being read, over the loaded chapter count.
        val continueChapter = state.chapters.firstOrNull {
            it.index == state.continueChapterIndex
        }
        // v1.5.7 (scope F smoothness): the read count and the
        // newest chapter index are remembered per chapter list
        // — the newest index in particular used to be recomputed
        // by maxOfOrNull INSIDE every chapter row's arguments
        // (a full-list scan per row, per recomposition).
        val readCount = remember(state.chapters) {
            state.chapters.count { it.read }
        }
        val maxChapterIndex = remember(state.chapters) {
            state.chapters.maxOfOrNull { it.index } ?: -1
        }
        val bookPercent = if (state.chapters.isEmpty()) {
            // v1.5.6 (audit §1.5 trap): a local book's progress is
            // locator-keyed — its percentage IS the stored book
            // fraction, never nulled by the empty chapter list.
            if (book.sourceType ==
                app.xreader.data.db.SourceType.LOCAL_FILE &&
                state.progress?.locatorJson != null
            ) {
                (state.progress!!.fraction * 100).toInt().coerceIn(0, 100)
            } else {
                0
            }
        } else {
            val progressNow = state.progress
            val inChapter = if (progressNow != null &&
                continueChapter?.read == false
            ) {
                progressNow.fraction
            } else {
                0f
            }
            (((readCount + inChapter) / state.chapters.size) * 100)
                .toInt().coerceIn(0, 100)
        }
        val statusLabel = when (state.bookMeta.status) {
            ReadingStatus.READING -> "Reading"
            ReadingStatus.COMPLETED -> "Completed"
            ReadingStatus.ON_HOLD -> "On hold"
            ReadingStatus.PLAN_TO_READ -> "Plan to read"
            ReadingStatus.DROPPED -> "Dropped"
            ReadingStatus.NONE -> null
        }
        // Code 122 (conviction §3.4): the RESOLVED chapter's
        // own identity — its parsed number via
        // ChapterDisplayOrder, falling back to its title —
        // never position+1 arithmetic on the stored row
        // index. The hero label, the Stage line and the
        // shared progress card all print this one derivation.
        val continueChapterNumber =
            continueChapter?.let {
                app.xreader.domain.reader.ChapterDisplayOrder
                    .displayNumber(it)
            }
        val continuePlaceLabel = when {
            book.localFormat ==
                app.xreader.data.db.BookFormat.PDF ->
                "Page ${continueChapterNumber ?: (continueChapter?.index?.plus(1))?.toString() ?: "1"}"
            continueChapterNumber != null ->
                "Chapter $continueChapterNumber"
            !continueChapter?.title.isNullOrBlank() ->
                continueChapter?.title?.trim().orEmpty()
            else -> "Chapter 1"
        }
        // The Stage's kicker: "Now reading · Chapter N of M"
        // (or "Not started yet" before any progress exists).
        val stageKicker = if (state.progress == null) {
            "Not started yet"
        } else if (
            book.localFormat ==
            app.xreader.data.db.BookFormat.PDF
        ) {
            "Now reading · $continuePlaceLabel"
        } else {
            "Now reading · $continuePlaceLabel of " +
                "${state.chapters.size}"
        }
        // Code 120 completion (R8): the weighted Box exists so
        // the Read-as-FAB form has somewhere to float; under
        // Nocturne (and the button-group form) it is layout-
        // identical to the list taking the weight itself.
        Box(Modifier.weight(1f)) {
        // Code 125 (F10): pull to refresh at the top, the
        // Library's own behaviour — the same refresh seam
        // the Refresh tile calls. No scroll behaviour is
        // attached anywhere on this page (the code-122
        // orphaned-behavior lesson), so the pull gesture
        // reaches the list.
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = state.chaptersLoading,
            onRefresh = { viewModel.refreshChapters() },
            modifier = Modifier.fillMaxSize()
        ) {
        LazyColumn(
            Modifier.fillMaxSize(),
            // v1.5.7 (Finding 5): the list state the chapter
            // jump scrolls (previously the column had no state,
            // so no programmatic scroll was possible at all).
            state = chapterListState,
            // Design margin 20dp; bottom clearance is the
            // no-dock margin (Patch 6): the book page is
            // dock-hidden for every origin
            // (DockVisibilityPolicy), so the chapter list no
            // longer reserves the old 88dp dock clearance.
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp, top = 4.dp, bottom = bottomContentPadding(LocalUiMetrics.current, dockVisible = false)
            ),
            verticalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            item(key = "hero") {
                if (isM3Book) {
                    // Code 122 (Wave 3): THE STAGE — the full-
                    // bleed cover stage carries the hero AND
                    // the Continue action at its foot; the CTA
                    // item below it carries the document's
                    // action block (the chapter-row prefix
                    // count is 2 on both designs: hero + CTA).
                    M3BookStage(
                        book = book,
                        state = state,
                        coverFile = coverFile,
                        kicker = stageKicker,
                        continuePlaceLabel = continuePlaceLabel,
                        bookPercent = bookPercent,
                        remainingLabel = remainingEstimateLabel(
                            state = state
                        ),
                        onRead = {
                            onReadChapter(state.continueChapterIndex)
                        },
                        onRefresh = { viewModel.refreshChapters() }
                    )
                } else {
                // Reference hero: violet radial halos over the
                // black canvas, the cover centred with a soft
                // violet rim glow, then title / author / badges /
                // genre chips, all centred. (The Ember-era
                // cover-palette backdrop is replaced by the
                // design's own halos; the palette still loads
                // for the Library's use of the shared cache.)
                Box(Modifier.fillMaxWidth()) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = (-48).dp)
                            .size(320.dp)
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.primary
                                            .copy(alpha = 0.16f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    Box(
                        Modifier
                            .align(Alignment.TopStart)
                            .offset(x = (-64).dp, y = 150.dp)
                            .size(240.dp)
                            .background(
                                Brush.radialGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.tertiary
                                            .copy(alpha = 0.13f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                    Column(
                        Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        // Cover with rim glow + rating badge.
                        Box(contentAlignment = Alignment.Center) {
                            Box(
                                Modifier
                                    .size(width = 152.dp, height = 216.dp)
                                    .blur(24.dp)
                                    .background(
                                        MaterialTheme.colorScheme.primary
                                            .copy(alpha = 0.30f),
                                        RoundedCornerShape(14.dp)
                                    )
                            )
                            val coverShape = RoundedCornerShape(14.dp)
                            Box {
                                val heroCover = coverFile(book.coverPath)
                                if (heroCover != null && heroCover.exists()) {
                                    // v1.5.4 (WS-1 item 7): the
                                    // generated cover is the
                                    // loading AND error content —
                                    // "still loading" and "cover
                                    // failed" are no longer the
                                    // same blank violet box (the
                                    // related-row pattern below,
                                    // applied to the hero).
                                    coil.compose.SubcomposeAsyncImage(
                                        model = heroCover,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(width = 144.dp, height = 208.dp)
                                            .clip(coverShape)
                                            .border(
                                                1.dp,
                                                Color.White.copy(alpha = 0.10f),
                                                coverShape
                                            ),
                                        loading = {
                                            app.xreader.ui.library.PlaceholderCover(
                                                title = book.title,
                                                author = book.author,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        },
                                        error = {
                                            app.xreader.ui.library.PlaceholderCover(
                                                title = book.title,
                                                author = book.author,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    )
                                } else if (!book.coverUrl.isNullOrBlank()) {
                                    // v1.5.3 (item 10, finding #3
                                    // A4.3): no local cover file —
                                    // fall back to the book's cover
                                    // URL, the exact behaviour the
                                    // Library grid already has. A
                                    // stored row whose local file
                                    // never landed (or was lost) no
                                    // longer renders a placeholder
                                    // while its URL cover exists.
                                    // v1.5.4 (WS-1 item 7): same
                                    // generated-cover loading/error
                                    // treatment as the file branch.
                                    coil.compose.SubcomposeAsyncImage(
                                        model = book.coverUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(width = 144.dp, height = 208.dp)
                                            .clip(coverShape)
                                            .border(
                                                1.dp,
                                                Color.White.copy(alpha = 0.10f),
                                                coverShape
                                            ),
                                        loading = {
                                            app.xreader.ui.library.PlaceholderCover(
                                                title = book.title,
                                                author = book.author,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        },
                                        error = {
                                            app.xreader.ui.library.PlaceholderCover(
                                                title = book.title,
                                                author = book.author,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        }
                                    )
                                } else {
                                    app.xreader.ui.library.PlaceholderCover(
                                        title = book.title,
                                        author = book.author,
                                        modifier = Modifier
                                            .size(width = 144.dp, height = 208.dp)
                                            .clip(coverShape)
                                    )
                                }
                                book.userRating?.let { rating ->
                                    Surface(
                                        modifier = Modifier
                                            .align(Alignment.TopStart)
                                            .padding(8.dp),
                                        shape = CircleShape,
                                        color = Color.Black.copy(alpha = 0.85f)
                                    ) {
                                        Text(
                                            "★ $rating",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = aiAccentColor(),
                                            modifier = Modifier.padding(
                                                horizontal = 8.dp, vertical = 3.dp
                                            )
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(20.dp))
                        Text(
                            book.title,
                            style = MaterialTheme.typography.headlineMedium,
                            textAlign = TextAlign.Center,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (book.author.isNotBlank()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 6.dp)
                            ) {
                                Text(
                                    "By",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    book.author,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = primaryTextColor()
                                )
                                Box(
                                    Modifier
                                        .size(3.dp)
                                        .background(
                                            MaterialTheme.colorScheme.outline,
                                            CircleShape
                                        )
                                )
                                Text(
                                    statusLabel ?: book.localFormat.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        // Metric badges (reference row): format,
                        // rating, status, chapter count, downloads.
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.padding(top = 14.dp)
                        ) {
                            // v1.3.3 (V132-CHECK 12, scope S8): the
                            // PROVIDER stays visible on the opened
                            // book — its name rides the badge row,
                            // so a book found through grouped
                            // search keeps its origin on its page.
                            // (User-ordered exception to the book
                            // page's then-frozen look: one chip,
                            // same family as its neighbours. The
                            // page has since been unfrozen by the
                            // owner's 2026-11-24 ruling for the
                            // Material 3 layout — this chip
                            // predates that and is unchanged.)
                            if (state.providerName.isNotBlank() &&
                                book.sourceType ==
                                app.xreader.data.db.SourceType.EXTENSION
                            ) {
                                NocturneChip(
                                    text = state.providerName,
                                    dotColor =
                                        MaterialTheme.colorScheme.primary,
                                    textColor =
                                        MaterialTheme.colorScheme.onSurface
                                )
                            }
                            NocturneChip(
                                text = book.localFormat.name,
                                textColor = MaterialTheme.colorScheme.onSurface
                            )
                            book.userRating?.let { rating ->
                                NocturneChip(
                                    text = "★ $rating",
                                    textColor = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            statusLabel?.let { label ->
                                NocturneChip(
                                    text = label,
                                    dotColor = Color(0xFF34D399),
                                    textColor = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            NocturneChip(
                                text = "${
                                    maxOf(book.totalChapters, state.chapters.size)
                                } chapters",
                                textColor = MaterialTheme.colorScheme.onSurface
                            )
                            NocturneChip(
                                text = "${state.downloadedCount}/${state.chapters.size} downloaded",
                                textColor = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        // Genre row (reference): the book's tags
                        // as display chips; tapping opens the tag
                        // page, exactly as the Tags section does.
                        if (state.tags.isNotEmpty()) {
                            androidx.compose.foundation.layout.FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.padding(top = 10.dp)
                            ) {
                                state.tags.take(6).forEach { tag ->
                                    NocturneChip(
                                        text = app.xreader.data.library.TagRegistry
                                            .displayFor(tag.slug),
                                        onClick = { onOpenTag(tag.slug) }
                                    )
                                }
                            }
                        }
                    }
                }
                }
            }

            if (state.progress != null || state.downloadedCount > 0) {
                item(key = "progress") {
                    // Reference reading-progress card: header,
                    // luminescent bar, then the two micro-metric
                    // tiles — time left at the reader's own pace
                    // and what's on the device.
                    val remainingEstimate = remember(state.chapters, state.wpm) {
                        app.xreader.domain.reader.WpmEstimator
                            .estimateRemainingMinutes(
                                state.chapters.map {
                                    app.xreader.domain.reader
                                        .WpmEstimator.ChapterWords(
                                            it.read, it.wordCount
                                        )
                                },
                                state.wpm
                            )
                    }
                    val latestChapterLabel = remember(state.chapters) {
                        app.xreader.domain.reader.ChapterDateText
                            .latestRelative(
                                state.chapters.map { it.dateText }
                            )
                    }
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Filled.History,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    "Reading Progress",
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(start = 8.dp)
                                )
                                Spacer(Modifier.weight(1f))
                                latestChapterLabel?.let { label ->
                                    Text(
                                        "Latest · $label",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    // v1.7 OE-4 patch (Fix B): a PDF's
                                    // place is a page — no chapter
                                    // word, no chapter denominator.
                                    // Code 122 (conviction §3.4): the
                                    // number is the RESOLVED chapter's
                                    // own parsed number (the hero
                                    // sub-line's derivation), never
                                    // position+1 on the stored index.
                                    if (
                                        book.localFormat ==
                                        app.xreader.data.db.BookFormat.PDF
                                    ) {
                                        continuePlaceLabel
                                    } else {
                                        "$continuePlaceLabel" +
                                            " / ${state.chapters.size}"
                                    },
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "$bookPercent%",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = primaryTextColor()
                                )
                            }
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        MaterialTheme.colorScheme
                                            .surfaceContainerHighest
                                    )
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(bookPercent / 100f)
                                        .height(8.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.horizontalGradient(
                                                listOf(
                                                    MaterialTheme.colorScheme
                                                        .tertiary,
                                                    MaterialTheme.colorScheme
                                                        .primary
                                                )
                                            )
                                        )
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme
                                        .surfaceContainer,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            Modifier
                                                .size(28.dp)
                                                .background(
                                                    MaterialTheme.colorScheme
                                                        .surfaceContainerHighest,
                                                    RoundedCornerShape(8.dp)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Filled.Schedule,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme
                                                    .primary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                "TIME LEFT",
                                                style = NocturneOverline,
                                                color = MaterialTheme.colorScheme
                                                    .onSurfaceVariant
                                            )
                                            Text(
                                                if (remainingEstimate.first > 0) {
                                                    app.xreader.domain.reader
                                                        .WpmEstimator.formatMinutes(
                                                            remainingEstimate.first
                                                        ) + " left"
                                                } else {
                                                    "—"
                                                },
                                                style = MaterialTheme.typography
                                                    .labelMedium
                                            )
                                        }
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme
                                        .surfaceContainer,
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Row(
                                        Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            Modifier
                                                .size(28.dp)
                                                .background(
                                                    MaterialTheme.colorScheme
                                                        .surfaceContainerHighest,
                                                    RoundedCornerShape(8.dp)
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Filled.Download,
                                                contentDescription = null,
                                                tint = sageTextColor(),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Column {
                                            Text(
                                                "ON DEVICE",
                                                style = NocturneOverline,
                                                color = MaterialTheme.colorScheme
                                                    .onSurfaceVariant
                                            )
                                            Text(
                                                "${state.downloadedCount} chapters",
                                                style = MaterialTheme.typography
                                                    .labelMedium
                                            )
                                        }
                                    }
                                }
                            }
                            // Sweep addendum: the rhythm line —
                            // shown only when the cadence is
                            // actually knowable (UpdateRhythm).
                            state.expectedNextLabel?.let { label ->
                                Text(
                                    label,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            item(key = "cta") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (isM3Book) {
                        // Code 122 (Wave 3, The Stage): the
                        // document's first block below the stage
                        // — the labelled ButtonGroup, the AI
                        // doors, Refresh and the Remove door
                        // (M3StageActions) — then the carry-over
                        // notes. The Status section below stays
                        // shared with Nocturne.
                        M3StageActions(
                            state = state,
                            book = book,
                            onToggleFavourite = {
                                viewModel.setFavourite(!state.favourite)
                            },
                            onOpenDownloadSheet = {
                                downloadSheetOpen = true
                            },
                            onDownloadChoice = {
                                viewModel.downloadChoice(it)
                            },
                            onDownloadThisChapter = {
                                continueChapter?.let { ch ->
                                    viewModel.downloadChapter(ch)
                                }
                            },
                            onCatchUp = { viewModel.storySoFar() },
                            onOpenLore = onOpenLore,
                            onRefresh = { viewModel.refreshChapters() },
                            onRequestRemove = { confirmRemove = true }
                        )
                        state.carriedOverNote?.let { note ->
                            Text(
                                note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                        }
                        state.progressLinkNote?.let { note ->
                            Text(
                                note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                        }
                    } else {
                    // The big Continue pill (reference): play
                    // disc + label + chapter/progress sub-line +
                    // forward chevron, violet fill with glow.
                    // Tweak 2: mid-read it reads "Continue" with
                    // the current chapter and the book's percent.
                    val continueEnabled = state.readBlockedReason == null
                    // v1.5.1 (item 4): a blocked read NEVER
                    // renders as a live violet Start Reading
                    // pill over an empty chapter state — the
                    // honest state REPLACES the button (the
                    // v1.5.0 field book showed the full-violet
                    // pill and the broken-source warning at
                    // once, and the tap dead-ended in the
                    // reader). The pill below is inert, muted,
                    // and carries the reason itself.
                    if (state.readCtaState ==
                        app.xreader.ui.book.ReadCtaState.CHAPTERS_UNAVAILABLE
                    ) {
                        ChaptersUnavailablePill(
                            reason = state.readBlockedReason!!
                        )
                    } else if (state.readCtaState ==
                        app.xreader.ui.book.ReadCtaState.FINDING_CHAPTERS
                    ) {
                        // v1.5.1 (item 4): while the chapter list
                        // is still loading, the CTA is the SAME
                        // inert, muted pill — never a live violet
                        // button over an unproven chapter state
                        // (a load that never settles can no longer
                        // leave a tappable Start Reading behind).
                        // v1.5.4 (WS-1 item 6c): while a site
                        // check is pending, the pill SAYS so —
                        // a load parked on a challenge must not
                        // claim to be finding chapters.
                        // v1.5.10 (B1): past the honest bound
                        // the pill stops claiming "Finding" and
                        // says the source is slow, with a visible
                        // Retry that re-joins the in-flight call
                        // (never a second walk). A pending site
                        // check still outranks the stall wording.
                        ChaptersUnavailablePill(
                            // v1.5.37 (combined build, item 4):
                            // while the fetch is in flight the
                            // pill headlines the FINDING state —
                            // "Chapters unavailable" is reserved
                            // for the settled failure above.
                            title = "Finding chapters…",
                            reason = when {
                                state.challengePending ->
                                    "Waiting for the site's check…"
                                state.chaptersStalled ->
                                    "Still finding — " +
                                        "this source is slow"
                                else ->
                                    "The chapter list is still " +
                                        "loading from the source."
                            }
                        )
                        if (state.chaptersStalled &&
                            !state.challengePending
                        ) {
                            TextButton(
                                onClick = { viewModel.refreshChapters() },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Retry")
                            }
                        }
                    } else {
                    Surface(
                        onClick = { onReadChapter(state.continueChapterIndex) },
                        enabled = continueEnabled,
                        modifier = Modifier.fillMaxWidth(),
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        shadowElevation = if (continueEnabled) 10.dp else 0.dp
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .background(
                                        MaterialTheme.colorScheme.onPrimary
                                            .copy(alpha = 0.16f),
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.PlayArrow,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary
                                )
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    if (state.progress == null) {
                                        "Start Reading"
                                    } else {
                                        "Continue"
                                    },
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1
                                )
                                Text(
                                    if (state.progress == null) {
                                        continueChapter?.let {
                                            // v1.3.2 (item 79): the
                                            // pill names the chapter
                                            // by its OWN number (the
                                            // identity-first target),
                                            // never by stored position.
                                            // Code 122: an unnumbered
                                            // chapter falls back to
                                            // its title inside the
                                            // sub-line — no
                                            // position arithmetic.
                                            continuePillSubLine(
                                                chapterNumber = app.xreader.domain.reader
                                                    .ChapterDisplayOrder
                                                    .displayNumber(it),
                                                chapterTitle = it.title,
                                                bookPercent = null
                                            )
                                        } ?: "Begin at chapter 1"
                                    } else {
                                        continuePillSubLine(
                                            // Code 122: no position
                                            // fallback — when the
                                            // chapter's own number
                                            // doesn't parse (or the
                                            // chapter isn't resolved),
                                            // the sub-line carries
                                            // its title / the percent
                                            // alone.
                                            chapterNumber = continueChapter?.let {
                                                app.xreader.domain.reader
                                                    .ChapterDisplayOrder
                                                    .displayNumber(it)
                                            },
                                            chapterTitle = continueChapter?.title,
                                            bookPercent = bookPercent,
                                            unitWord = if (
                                                book.localFormat ==
                                                app.xreader.data.db.BookFormat.PDF
                                            ) {
                                                "Page"
                                            } else {
                                                "Chapter"
                                            }
                                        )
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onPrimary
                                        .copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                    }
                    // v1.5.1 (item 4): the blocked reason used
                    // to render as a second line under a still-
                    // violet pill; it now lives inside
                    // ChaptersUnavailablePill above, which
                    // replaces the button outright.
                    // Cycle 1 (F3): the progress carry-over
                    // notes sit right under the Continue pill —
                    // that pill is where the resume they
                    // describe actually happens.
                    state.carriedOverNote?.let { note ->
                        Text(
                            note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    state.progressLinkNote?.let { note ->
                        Text(
                            note,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // v1.5.7 (owner-ordered 2026-11-04, re-demanded
                    // 2026-11-05 — "I told you to add refresh
                    // function on the novel page"): the first-class
                    // Refresh, QuickNovel-style, in the primary
                    // action area in the tiles' own visual language
                    // (same tier-1 tile surface, full width so its
                    // label never crushes the 4-tile row). It calls
                    // the SAME shared-seam refresh the automatic
                    // Finding-5 head heal calls
                    // (BookDetailViewModel.refreshChapters →
                    // SourceBookSync.refresh): new chapters land,
                    // the count + synopsis refresh with it, and a
                    // list that lost its beginning is restored
                    // whole by this same fetch. While it runs the
                    // tile says so and won't re-fire; the result —
                    // count, new chapters, a restored beginning, or
                    // the honest failure — arrives as the page's
                    // usual message, and a failure leaves the
                    // existing list untouched. This is the page's
                    // ONE Refresh: the buried mid-page "Refresh
                    // chapters" text link is removed below.
                    // Manga books from sources ride the same tile:
                    // their lists live in the same store through
                    // the same sync seam (see the scope-F report).
                    if (book.sourceType ==
                        app.xreader.data.db.SourceType.EXTENSION
                    ) {
                        Surface(
                            onClick = { viewModel.refreshChapters() },
                            enabled = !state.chaptersLoading,
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme
                                .surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                Modifier.padding(
                                    horizontal = 12.dp, vertical = 10.dp
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (state.chaptersLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        strokeWidth = 2.dp
                                    )
                                } else {
                                    Icon(
                                        Icons.Filled.Refresh,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme
                                            .onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Text(
                                    if (state.chaptersLoading) {
                                        "Refreshing…"
                                    } else {
                                        "Refresh"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant
                                )
                                Spacer(Modifier.weight(1f))
                                Text(
                                    "Get new chapters from the source",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant
                                )
                            }
                        }
                    }
                    }
                }
            }

            // D4 (Q7): the Chapters / For You tab bar — the
            // lower page's switch. Code 139 (fix plan item 3,
            // Goldfish B11): it now rides directly under the
            // header block (hero + progress + Continue), and the
            // synopsis sits directly under it, before the
            // chapter rows — never buried under the chapter
            // list. The chapter furniture below belongs to the
            // Chapters tab; the For You tab carries this book's
            // local pool plus the AI "More like this" block,
            // re-homed here from the page's tail (D4).
            item(key = "book-tabs") {
                BookPageTabBar(
                    selected = bookTab,
                    onSelect = { bookTab = it }
                )
            }

            // Code 143 (A3): the four AI tiles — Catch me up,
            // Lore, Ask AI, Illustrate — moved UP from below
            // the Status card to directly under the tab bar
            // (owner, 2026-12-08 ~14:41 IST: Status stays
            // down, the four blocks come up). The tiles
            // themselves are byte-for-byte the shipped ones:
            // same sizes, styles and click behaviour. Split
            // from the old ai-tiles item per Goldfish C-A3 —
            // Favourite and Download are not AI tiles and
            // stay below the Status card (the "quick-actions"
            // item in the tail). This item emits under BOTH
            // tabs: book actions are never buried under a
            // tab (A2). The jump prefix count above carries
            // this item's `if (!isM3Book)` guard.
            if (!isM3Book) {
                item(key = "ai-tiles") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuickActionTile(
                                icon = Icons.Filled.History,
                                label = "Catch me up",
                                active = false,
                                onClick = { viewModel.storySoFar() },
                                modifier = Modifier.weight(1f)
                            )
                            QuickActionTile(
                                icon = Icons.Filled.MenuBook,
                                label = "Lore",
                                active = false,
                                onClick = onOpenLore,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        // Code 125 (F9): the AI door pair —
                        // Ask AI + Illustrate. Both navigate
                        // to the full Ask AI page;
                        // Illustrate starts the paint of the
                        // continue chapter's moment once the
                        // page binds. The Ask AI page's bind
                        // target — the continue chapter and
                        // its id.
                        val aiChapterId = state.chapters.firstOrNull {
                            it.index == state.continueChapterIndex
                        }?.id
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuickActionTile(
                                icon = Icons.Filled.AutoAwesome,
                                label = "Ask AI",
                                active = false,
                                onClick = {
                                    onOpenAiPage(
                                        state.continueChapterIndex,
                                        aiChapterId, false
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                            QuickActionTile(
                                icon = Icons.Filled.Image,
                                label = "Illustrate",
                                active = false,
                                onClick = {
                                    onOpenAiPage(
                                        state.continueChapterIndex,
                                        aiChapterId, true
                                    )
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            item(key = "synopsis") {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    // Reference synopsis card: heading + source
                    // chip, 3-line clamp with Read more.
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "Synopsis",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Spacer(Modifier.weight(1f))
                                if (book.sourceType ==
                                    app.xreader.data.db.SourceType.EXTENSION
                                ) {
                                    NocturneChip(text = "From source")
                                }
                            }
                            if (book.description.isNotBlank()) {
                                var expanded by remember {
                                    mutableStateOf(false)
                                }
                                // v1.3.2 (item 76): the expander
                                // answers to the LAYOUT, not a
                                // character count — a synopsis
                                // that visually overflows the
                                // 3-line clamp ALWAYS offers
                                // Read more, at any length (the
                                // old length > 200 rule left
                                // shorter truncated synopses
                                // with no way to read the rest).
                                var synopsisOverflows by remember {
                                    mutableStateOf(
                                        app.xreader.domain.reader
                                            .SynopsisText
                                            .mayOverflow(book.description.length)
                                    )
                                }
                                Text(
                                    book.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                    maxLines = if (expanded) {
                                        Int.MAX_VALUE
                                    } else {
                                        3
                                    },
                                    overflow = TextOverflow.Ellipsis,
                                    onTextLayout = { layout ->
                                        if (!expanded) {
                                            synopsisOverflows =
                                                layout.hasVisualOverflow
                                        }
                                    }
                                )
                                if (expanded || synopsisOverflows) {
                                    TextButton(
                                        onClick = { expanded = !expanded }
                                    ) {
                                        Text(
                                            if (expanded) {
                                                "Show less"
                                            } else {
                                                "Read more"
                                            }
                                        )
                                        Icon(
                                            if (expanded) {
                                                Icons.Filled.ExpandLess
                                            } else {
                                                Icons.Filled.ExpandMore
                                            },
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            } else {
                                // R12/R16: the designed no-synopsis
                                // state — never a silent gap; a
                                // source book can look for its
                                // details on the user's other
                                // sources.
                                Text(
                                    "No synopsis yet for this book.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant
                                )
                                if (book.sourceType ==
                                    app.xreader.data.db.SourceType.EXTENSION
                                ) {
                                    TextButton(
                                        onClick = {
                                            viewModel.findDetailsFromSources()
                                        }
                                    ) {
                                        Text("Find details from a source")
                                    }
                                }
                            }
                            // Next unread (R16): one tap to the
                            // first chapter you haven't finished.
                            val nextUnread = state.chapters
                                .firstOrNull { !it.read }
                            if (nextUnread != null && state.progress != null) {
                                TextButton(
                                    onClick = { onReadChapter(nextUnread.index) }
                                ) {
                                    Text("Next unread: ${nextUnread.title}")
                                }
                            }
                        }
                    }
                    // Book tools (v1.0.5 B4/B3): exports + refresh
                    // + Copy details in ONE wrapping row of pill
                    // buttons — FlowRow keeps every label whole.
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        TextButton(onClick = onExportEpub) { Text("Export EPUB") }
                        TextButton(onClick = onExportCbz) { Text("Export CBZ") }
                        TextButton(
                            onClick = {
                                markdownLauncher.launch(
                                    (book.title.replace(Regex("[^A-Za-z0-9]+"), "-")
                                        .trim('-') + "-highlights.md")
                                )
                            }
                        ) { Text("Highlights (.md)") }
                        // v1.5.7: the buried "Refresh chapters"
                        // text link that used to sit here is
                        // REMOVED — Refresh is now the first-class
                        // action in the primary action row above
                        // (owner-ordered), and the page keeps
                        // exactly one obvious Refresh.
                        TextButton(
                            onClick = {
                                // v1.5.8 (K5): Copy details
                                // tells the truth — chapters
                                // error, the sync-seam log lines
                                // and (Fenrir) the unlock lines
                                // ride along via BookCopyDetails.
                                clipboard.setText(
                                    AnnotatedString(
                                        BookCopyDetails.build(
                                            title = book.title,
                                            author = book.author,
                                            chapterCount = state.chapters.size,
                                            downloadedCount = state.downloadedCount,
                                            statusLabel = statusLabel,
                                            description = book.description,
                                            chaptersError = state.chaptersError,
                                            isFenrirBook = BookCopyDetails.isFenrir(
                                                state.providerName
                                            ),
                                            logEntries =
                                                app.xreader.data.extension
                                                    .DiagnosticLog.entries()
                                        )
                                    )
                                )
                                viewModel.notifyMessage("Book details copied")
                            }
                        ) { Text("Copy details") }
                    }
                }
            }
            if (bookTab == BookPageTab.FOR_YOU) {
                if (forYouBooks.isEmpty()) {
                    item(key = "foryou-empty") {
                        ForYouEmptyLine()
                    }
                } else {
                    // Code 143 (A2, BK-2): the fallback
                    // ranking carries its own plain label —
                    // it is never passed off as "more like
                    // this".
                    if (forYouFallback) {
                        item(key = "foryou-fallback-label") {
                            Text(
                                "From your sources",
                                style = MaterialTheme.typography
                                    .titleLarge
                            )
                        }
                    }
                    items(
                        forYouBooks.chunked(2),
                        key = { rowBooks ->
                            "foryou-${rowBooks.first().identityKey}"
                        }
                    ) { rowBooks ->
                        ForYouPosterRow(
                            books = rowBooks,
                            onOpen = { poolBook ->
                                viewModel.openPoolBook(poolBook) { id ->
                                    onOpenRelated(id)
                                }
                            }
                        )
                    }
                }
                // The AI block keeps its own label and its own
                // mechanism — and shows only when an AI key
                // exists (D4): no key, no dead block in the tab.
                if (state.aiSuggestionsState !=
                    AiSuggestionsState.NO_KEY
                ) {
                    item(key = "ai-suggestions") {
                        AiSuggestionsSection(
                            state = state,
                            engineLabel = engineLabel,
                            onAsk = { viewModel.askAiSuggestions() },
                            onDismiss = {
                                viewModel.dismissAiSuggestion(it)
                            },
                            onFind = onFindTitle
                        )
                    }
                }
            }
            // v1.5.6 (§3.2): an in-place local book's Contents —
            // the book's own outline from its file. Tapping a row
            // hands the entry's target JSON to the local reader
            // via onReadLocalTarget when the shell provided it;
            // otherwise the chapter-index door opens the book at
            // its resume point.

            if (localOutline.isNotEmpty() &&
                bookTab == BookPageTab.CHAPTERS
            ) {
                item(key = "local-contents-header") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            "Contents",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "From the book's own file — it reads exactly as published.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(
                    count = localOutline.size,
                    key = { i -> "local-outline-$i" }
                ) { i ->
                    val entry = localOutline[i]
                    TextButton(
                        onClick = {
                            val targetDoor = onReadLocalTarget
                            if (targetDoor != null) {
                                targetDoor(book.id, entry.targetJson)
                            } else {
                                onReadChapter(entry.idx)
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(entry.title, Modifier.fillMaxWidth())
                    }
                }
            }
            // v1.5.6 (§3.4(b)): the legacy lane's offered re-add —
            // plain words, never forced, never silent.

            if (book.sourceType ==
                app.xreader.data.db.SourceType.LOCAL_FILE &&
                book.documentUri == null && book.filePath == null &&
                localOutline.isEmpty() &&
                bookTab == BookPageTab.CHAPTERS
            ) {
                item(key = "local-readd-offer") {
                    LegacyReAddCard(viewModel = viewModel)
                }
            }
            // v1.0.5 (B1/D26): the Chapters section ALWAYS opens
            // with its header — count and order when there is a
            // list — so the section exists even when the list
            // doesn't. D4: the whole Chapters section — header,
            // state cards, rows — belongs to the Chapters tab;
            // under For You none of it emits (the jump prefix
            // count above only ever runs against this tab).

            if (bookTab == BookPageTab.CHAPTERS) {
            item(key = "chapters-header") {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Chapters",
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (section.kind == ChaptersSectionKind.LIST) {
                            Text(
                                if (chapterFilterActive) {
                                    "  ${visibleChapters.size} of " +
                                        "${section.chapterCount}"
                                } else {
                                    "  (${section.chapterCount})"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.weight(1f))
                            // v1.5.8 (J2/E3): the chapter
                            // settings door — sort/display +
                            // the scanlator filter, one tap
                            // from the list it shapes.
                            TextButton(
                                onClick = { chapterSettingsOpen = true }
                            ) { Text("Chapter settings") }
                            val headerLatest = remember(state.chapters) {
                                app.xreader.domain.reader.ChapterDateText
                                    .latestRelative(
                                        state.chapters.map { it.dateText }
                                    )
                            }
                            headerLatest?.let { label ->
                                Box(
                                    Modifier
                                        .size(6.dp)
                                        .background(
                                            MaterialTheme.colorScheme.primary,
                                            CircleShape
                                        )
                                )
                                Text(
                                    " Latest · $label",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant
                                )
                            }
                        }
                    }
                    // v1.5.4 (WS-8, owner addendum 3 —
                    // supersedes the v1.0.8 announcement below
                    // in history): partiality is INVISIBLE in
                    // the normal flow. The old announcement
                    // card (loaded count + a promise that more
                    // would arrive while reading) is gone —
                    // scrolling to the loaded edge grows the
                    // list silently (each row's edge trigger
                    // resumes the walk from its stored cursor),
                    // and that is the only growth the user
                    // experiences. The ONE allowed surfacing:
                    // a load-more attempt that actually FAILED
                    // shows this plain-words retry row — a
                    // failed load is the only "broke" signal
                    // (owner, 2026-11-04).
                    if (section.kind == ChaptersSectionKind.LIST &&
                        !book.chapterListComplete &&
                        state.chaptersError != null
                    ) {
                        Surface(
                            Modifier.fillMaxWidth(),
                            // v1.5.8 (J15): the one card radius.
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Row(
                                Modifier.padding(
                                    horizontal = 14.dp, vertical = 8.dp
                                ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    "More chapters couldn't be loaded — " +
                                        "the source didn't answer.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = { viewModel.loadFullChapterList() }
                                ) {
                                    Text("Try again")
                                }
                            }
                        }
                    }
                    if (selectedChapterIds.isNotEmpty()) {
                        // D4: while chapters are selected, the
                        // toolbar IS the selection bar — count
                        // and the three batch actions, riding
                        // the existing per-chapter download and
                        // read-state writes.
                        ChapterSelectionBar(
                            count = selectedChapterIds.size,
                            onDownload = {
                                viewModel.downloadChapters(
                                    selectedChapterIds
                                )
                            },
                            onMarkRead = {
                                viewModel.setChaptersRead(
                                    selectedChapterIds, true
                                )
                            },
                            onMarkUnread = {
                                viewModel.setChaptersRead(
                                    selectedChapterIds, false
                                )
                            },
                            onCancel = {
                                selectedChapterIds = emptySet()
                            }
                        )
                    } else if (section.kind == ChaptersSectionKind.LIST) {
                        // Reference utility bar: search capsule +
                        // sort toggle pill. (Reskin change: the
                        // capsule now shows for every list, not
                        // only 30+ chapter ones — the design's
                        // primary chapter tool; the state/part
                        // chips below keep their 30+ gate.)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextField(
                                // v1.5.7 (Finding 5): the field
                                // shows its OWN text now. A purely
                                // numeric entry resolves through
                                // ChapterJump, grows the display
                                // window to the target, and the
                                // pending-scroll effect above
                                // scrolls it into view with the
                                // transient highlight — and since
                                // v1.5.38 (Fix C2) it ALSO sets
                                // chapterQuery, so the number
                                // search narrows the list to the
                                // named chapter (exact identity
                                // rung — never the old substring
                                // flood). Text that isn't purely
                                // numeric keeps the old search
                                // behaviour, unchanged. An entry
                                // that resolves nowhere shows the
                                // filter's empty state: the page
                                // stays put, honestly.
                                value = jumpFieldText,
                                onValueChange = { value ->
                                    jumpFieldText = value
                                    if (ChapterJump.isJumpQuery(value)) {
                                        // v1.5.38 (Fix C2,
                                        // V1537-PROOF-FORENSICS §C):
                                        // numeric text ALSO sets
                                        // chapterQuery — the number
                                        // search the v1.5.7 split
                                        // routed away from the
                                        // filter entirely, leaving
                                        // the field's number rung
                                        // unreachable and the typed
                                        // number visibly doing
                                        // nothing. The filter's
                                        // number rung is an EXACT
                                        // identity match (see
                                        // ChapterListFilter), so the
                                        // old substring flood cannot
                                        // return through this door.
                                        chapterQuery = value
                                        // v1.0.8 (recommendation):
                                        // a chapter number past the
                                        // loaded edge loads forward
                                        // to it (kept from the old
                                        // wiring — the load is the
                                        // same, only the list's
                                        // reaction changed).
                                        ChapterJump.parseNumber(value)
                                            ?.let { number ->
                                                viewModel.onChapterNumberSearch(
                                                    number.toInt()
                                                )
                                            }
                                        // Resolution runs against
                                        // the list AS THE NEW QUERY
                                        // FILTERS IT — the same pure
                                        // derivation the screen
                                        // composes (filter over the
                                        // full list, then display
                                        // order) — so the pending
                                        // position indexes the list
                                        // the effect will actually
                                        // scroll, not the pre-
                                        // keystroke one.
                                        val jumpDisplay =
                                            app.xreader.domain.reader
                                                .ChapterDisplayOrder
                                                .ordered(
                                                    app.xreader.domain
                                                        .reader
                                                        .ChapterListFilter
                                                        .apply(
                                                            state.chapters,
                                                            value,
                                                            chapterStateFilter,
                                                            chapterPartFilter
                                                        ),
                                                    newestFirst
                                                )
                                        val pos = ChapterJump
                                            .resolvePosition(
                                                value, jumpDisplay
                                            )
                                        if (pos >= 0) {
                                            jumpTargetId =
                                                jumpDisplay[pos].id
                                            if (pos >= chapterWindow) {
                                                chapterWindow = pos + 1
                                            }
                                            pendingJumpPos = pos
                                        } else {
                                            jumpTargetId = null
                                            pendingJumpPos = -1
                                        }
                                    } else {
                                        jumpTargetId = null
                                        pendingJumpPos = -1
                                        chapterQuery = value
                                    }
                                },
                                placeholder = { Text("Jump to chapter…") },
                                leadingIcon = {
                                    Icon(
                                        Icons.Filled.Search,
                                        contentDescription = null
                                    )
                                },
                                singleLine = true,
                                shape = CircleShape,
                                colors = TextFieldDefaults.colors(
                                    focusedContainerColor =
                                        MaterialTheme.colorScheme
                                            .surfaceContainerLow,
                                    unfocusedContainerColor =
                                        MaterialTheme.colorScheme
                                            .surfaceContainerLow,
                                    focusedIndicatorColor = Color.Transparent,
                                    unfocusedIndicatorColor = Color.Transparent,
                                    disabledIndicatorColor = Color.Transparent,
                                    cursorColor =
                                        MaterialTheme.colorScheme.primary
                                ),
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                onClick = { newestFirst = !newestFirst },
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme
                                    .surfaceContainerLow
                            ) {
                                Row(
                                    Modifier.padding(
                                        horizontal = 12.dp, vertical = 10.dp
                                    ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.SwapVert,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                        tint = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                                    Text(
                                        if (newestFirst) "Newest" else "Oldest",
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                        // v1.0.7 (draw-check ask): narrow by
                        // read/downloaded state, and jump
                        // straight to a part when the titles
                        // carry one (Part 1 / Part 2 …).
                        if (state.chapters.size >= 30) {
                            androidx.compose.foundation.layout.FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                FilterChip(
                                    selected = chapterStateFilter ==
                                        app.xreader.domain.reader.ChapterListFilter.State.ALL,
                                    onClick = {
                                        chapterStateFilter =
                                            app.xreader.domain.reader.ChapterListFilter.State.ALL
                                    },
                                    label = { Text("All") }
                                )
                                FilterChip(
                                    selected = chapterStateFilter ==
                                        app.xreader.domain.reader.ChapterListFilter.State.UNREAD,
                                    onClick = {
                                        chapterStateFilter =
                                            app.xreader.domain.reader.ChapterListFilter.State.UNREAD
                                    },
                                    label = { Text("Unread") }
                                )
                                FilterChip(
                                    selected = chapterStateFilter ==
                                        app.xreader.domain.reader.ChapterListFilter.State.DOWNLOADED,
                                    onClick = {
                                        chapterStateFilter =
                                            app.xreader.domain.reader.ChapterListFilter.State.DOWNLOADED
                                    },
                                    label = { Text("Downloaded") }
                                )
                                chapterParts.forEach { part ->
                                    FilterChip(
                                        selected = chapterPartFilter == part,
                                        onClick = {
                                            chapterPartFilter =
                                                if (chapterPartFilter == part) {
                                                    null
                                                } else {
                                                    part
                                                }
                                        },
                                        label = { Text(part) }
                                    )
                                }
                            }
                        }
                        // Code 122 (Wave 3, The Stage): the
                        // A-121-1 chapter-range bar rides INLINE
                        // at the head of the chapter list (the
                        // mockup's range strip — one chip for a
                        // short book, 1–100 / 101–200… past the
                        // threshold). It lives INSIDE this header
                        // item so the chapter-row prefix count
                        // above stays exact. A chip tap grows
                        // the window to the range and queues the
                        // same jump scroll the field uses.
                        if (isM3Book && displayChapters.isNotEmpty()) {
                            val rangeStartPos = displayChapters
                                .indexOfFirst {
                                    it.index == state.continueChapterIndex
                                }
                            ChapterRangeBar(
                                totalCount = displayChapters.size,
                                selectedRange = if (rangeStartPos >= 0) {
                                    rangeStartPos / CHAPTER_RANGE_SIZE
                                } else {
                                    0
                                },
                                onSelectRange = { range ->
                                    val pos = range * CHAPTER_RANGE_SIZE
                                    if (pos < displayChapters.size) {
                                        if (pos >= chapterWindow) {
                                            chapterWindow = pos + 1
                                        }
                                        jumpTargetId =
                                            displayChapters[pos].id
                                        pendingJumpPos = pos
                                    }
                                }
                            )
                        }
                    }
                }
            }
            }
            // D4: under the For You tab the section reads as
            // LIST (whose arm emits nothing) — the state cards
            // are Chapters-tab furniture.

            when (
                if (bookTab == BookPageTab.FOR_YOU) {
                    ChaptersSectionKind.LIST
                } else {
                    section.kind
                }
            ) {
                ChaptersSectionKind.LIST -> Unit
                ChaptersSectionKind.LOADING -> item(key = "chapters-state") {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            "Loading the chapter list…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                ChaptersSectionKind.EMPTY_LOCAL -> item(key = "chapters-state") {
                    Text(
                        "This book has no chapters.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                ChaptersSectionKind.ERROR,
                ChaptersSectionKind.EMPTY_SOURCE -> item(key = "chapters-state") {
                    // The recovery-doors card: say what happened,
                    // then offer the ways out — Re-check (the
                    // chapter fetch AND the source's honest
                    // test-drive), the book's own page on the
                    // source's site, and Repair for link sources.
                    GlassCard(Modifier.fillMaxWidth()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                if (section.kind == ChaptersSectionKind.ERROR) {
                                    "The chapter list couldn't be loaded. " +
                                        (state.chaptersError ?: "")
                                } else {
                                    "No chapters were found on the source — " +
                                        "the book is in your library, but its " +
                                        "chapter list came back empty."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (section.kind ==
                                    ChaptersSectionKind.ERROR
                                ) {
                                    errorTextColor()
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            state.recheckNote?.let { note ->
                                Text(
                                    note,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (state.recheckBusy) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        "Checking the source…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            // v1.3.2 (item 77): a switched-off
                            // source gets its one-tap way back,
                            // ahead of everything else on the card.
                            if (state.sourceOff) {
                                XreaderPrimaryButton(
                                    text = "Turn back on and try again",
                                    onClick = {
                                        viewModel.turnBackOnAndRetry()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            // v1.3.2 (scope A2): a check or a
                            // sign-in gate is SOLVABLE — the
                            // hand-off is the card's primary
                            // door, ahead of the re-check.
                            state.sessionNeed?.let { need ->
                                XreaderPrimaryButton(
                                    text = when (need) {
                                        app.xreader.data.extension
                                            .SessionNeed.Kind.SITE_CHECK ->
                                            "Solve the check"
                                        app.xreader.data.extension
                                            .SessionNeed.Kind.SIGN_IN ->
                                            "Sign in to read"
                                    },
                                    onClick = {
                                        book.extensionId?.let {
                                            onSessionHandoff(it, need)
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            XreaderPrimaryButton(
                                text = if (state.recheckBusy) {
                                    "Re-checking…"
                                } else {
                                    "Re-check now"
                                },
                                onClick = { viewModel.recheck() },
                                enabled = !state.recheckBusy,
                                modifier = Modifier.fillMaxWidth()
                            )
                            androidx.compose.foundation.layout.FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (section.canOpenSourcePage) {
                                    TextButton(
                                        onClick = {
                                            uriHandler.openUri(
                                                section.sourcePageUrl!!
                                            )
                                        }
                                    ) { Text("Open the source's page") }
                                }
                                if (section.canGoToRepair) {
                                    TextButton(
                                        onClick = {
                                            book.extensionId?.let {
                                                onOpenSourceDetails(it)
                                            }
                                        }
                                    ) { Text("Go to Repair") }
                                }
                                if (section.canSiteCheck) {
                                    TextButton(
                                        onClick = {
                                            book.extensionId?.let {
                                                onSiteCheck(it)
                                            }
                                        }
                                    ) { Text("Do the site check") }
                                }
                            }
                        }
                    }
                }
            }

            if (bookTab == BookPageTab.CHAPTERS &&
                section.kind == ChaptersSectionKind.LIST &&
                visibleChapters.isEmpty() && state.chapters.isNotEmpty()
            ) {
                item(key = "chapters-filter-empty") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "No chapters match that search or filter.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(
                            onClick = {
                                chapterQuery = ""
                                // v1.5.7: the jump field's own
                                // text clears with the search it
                                // may have fed.
                                jumpFieldText = ""
                                jumpTargetId = null
                                pendingJumpPos = -1
                                chapterStateFilter =
                                    app.xreader.domain.reader.ChapterListFilter.State.ALL
                                chapterPartFilter = null
                            }
                        ) { Text("Clear search & filters") }
                    }
                }
            }

            if (bookTab == BookPageTab.CHAPTERS &&
                section.kind == ChaptersSectionKind.LIST
            ) {
                itemsIndexed(
                    m3InlineChapters, key = { _, ch -> "chapter-${ch.id}" }
                ) { rowIndex, chapter ->
                    // v1.5.37 (S6): no per-row effect and no
                    // animateItem here any more. The growth
                    // trigger is hoisted to one snapshotFlow
                    // over the visible items (above), and the
                    // rows' placement animation — an
                    // underdamped spring on every row — is
                    // what smeared big lists on any shift or
                    // sort flip (BIG-BOOK-REFRESH-FORENSICS
                    // Q8a). Rows now place instantly; the row
                    // content and design are unchanged.
                    // Code 120 fix pass (recheck C1): under
                    // Material 3 the chapter rows are the stock
                    // ListItem R8's token line names, carrying
                    // the same state; Nocturne keeps the shipped
                    // ChapterRow. The argument expressions are
                    // identical on both branches, and the items
                    // block itself is unchanged — the chapter-jump
                    // prefix maths is untouched.
                    if (isM3Book) {
                        M3ChapterRow(
                            chapter = chapter,
                            groupIndex = rowIndex,
                            groupCount = m3InlineChapters.size,
                            isCurrent = chapter.index ==
                                state.continueChapterIndex &&
                                state.progress != null,
                            isJumpTarget = chapter.id == jumpTargetId,
                            isNew = chapter.index == maxChapterIndex &&
                                !chapter.read && state.chapters.size > 1,
                            currentPercent = if (
                                chapter.index == state.continueChapterIndex
                            ) {
                                (state.progress?.fraction?.times(100))?.toInt()
                            } else {
                                null
                            },
                            isStubBody = chapter.id in state.stubChapterIds,
                            minutesLeft = if (
                                app.xreader.data.download.ChapterTruth152
                                    .displayWordCount(
                                        chapter, state.stubChapterIds
                                    ) > 0
                            ) {
                                (app.xreader.data.download.ChapterTruth152
                                    .displayWordCount(
                                        chapter, state.stubChapterIds
                                    ) / state.wpm).toInt()
                                    .coerceAtLeast(1)
                            } else {
                                null
                            },
                            hasStartedReading = hasStartedReading(
                                state.progress?.fraction,
                                state.chapters.any { it.read }
                            ),
                            // D4: multi-select — a tap toggles
                            // while selecting, opens otherwise;
                            // a long press enters selection.
                            selected = chapter.id in selectedChapterIds,
                            onLongClick = {
                                toggleChapterSelection(chapter)
                            },
                            onClick = {
                                if (selectedChapterIds.isNotEmpty()) {
                                    toggleChapterSelection(chapter)
                                } else {
                                    onReadChapter(chapter.index)
                                }
                            },
                            onDownload = { viewModel.downloadChapter(chapter) }
                        )
                    } else {
                    ChapterRow(
                        chapter = chapter,
                        isCurrent = chapter.index == state.continueChapterIndex &&
                            state.progress != null,
                        // v1.5.7 (Finding 5): the jump's
                        // transient highlight, on the current
                        // chapter's own container treatment.
                        isJumpTarget = chapter.id == jumpTargetId,
                        isNew = chapter.index == maxChapterIndex &&
                            !chapter.read && state.chapters.size > 1,
                        currentPercent = if (
                            chapter.index == state.continueChapterIndex
                        ) {
                            (state.progress?.fraction?.times(100))?.toInt()
                        } else {
                            null
                        },
                        isStubBody = chapter.id in state.stubChapterIds,
                        minutesLeft = if (
                            app.xreader.data.download.ChapterTruth152
                                .displayWordCount(chapter, state.stubChapterIds) > 0
                        ) {
                            (app.xreader.data.download.ChapterTruth152
                                .displayWordCount(chapter, state.stubChapterIds) /
                                state.wpm).toInt()
                                .coerceAtLeast(1)
                        } else {
                            null
                        },
                        // v1.7 Patch 1 (item 3c): the current
                        // row's "≈N min left" rides only once
                        // reading has begun.
                        hasStartedReading = hasStartedReading(
                            state.progress?.fraction,
                            state.chapters.any { it.read }
                        ),
                        // D4: multi-select, the same wiring as
                        // the M3 row above.
                        selected = chapter.id in selectedChapterIds,
                        onLongClick = {
                            toggleChapterSelection(chapter)
                        },
                        onClick = {
                            if (selectedChapterIds.isNotEmpty()) {
                                toggleChapterSelection(chapter)
                            } else {
                                onReadChapter(chapter.index)
                            }
                        },
                        onDownload = { viewModel.downloadChapter(chapter) }
                    )
                    }
                }
                if (!m3CapActive && chapterWindow < displayChapters.size) {
                    // v1.5.37 (combined build, S6): the window's
                    // end is a SENTINEL, not a button — the
                    // owner's ask: chapters load as he scrolls.
                    // Composing the sentinel (scrolling to it)
                    // grows the window by 200 and reports the
                    // new window end to the same near-edge
                    // growth the rows use, so reveal and
                    // fetch-streaming are driven by the scroll
                    // itself. The "Showing N of M" line stays
                    // as its label; there is no button to tap.
                    // The LazyColumn's own bottom padding keeps
                    // it clear of the phone's dead bottom strip.
                    item(key = "chapters-window-more") {
                        LaunchedEffect(Unit) {
                            chapterWindow += 200
                            viewModel.onChapterNearEdge(
                                chapterWindow
                            )
                        }
                        Text(
                            "Showing ${displayedChapters.size} of " +
                                "${displayChapters.size} chapters",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant
                        )
                    }
                }
                if (m3CapActive &&
                    displayChapters.size > m3InlineCap
                ) {
                    item(key = "chapters-see-all") {
                        androidx.compose.material3.ListItem(
                            headlineContent = {
                                Text("See all chapters")
                            },
                            supportingContent = {
                                Text(
                                    "${displayChapters.size} chapters"
                                )
                            },
                            trailingContent = {
                                Icon(
                                    Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme
                                        .onSurfaceVariant
                                )
                            },
                            colors = androidx.compose.material3
                                .ListItemDefaults.colors(
                                    containerColor =
                                        MaterialTheme.colorScheme
                                            .surfaceContainer
                                ),
                            modifier = Modifier
                                .clip(MaterialTheme.shapes.medium)
                                .clickable {
                                    allChaptersSheetOpen = true
                                }
                        )
                    }
                }
                // v1.5.4 (WS-8, owner addendum 3): the old
                // tail row here (which told the reader more
                // chapters sat beyond the loaded ones, with a
                // tap-to-load-the-rest door) announced
                // partiality at the end of every incomplete
                // list; it is removed for the same reason as
                // the Chapters-section card. It was NOT
                // load-bearing: composing the last loaded
                // rows fires the edge trigger, which resumes
                // the walk from the cursor stored on the
                // book row — growth at the edge is silent.
            }

            // Code 143 (A2): the whole tail below the
            // chapter rows — the Status / Track / Remove
            // card, the leftover quick-actions, the encoding
            // door, the source banner, tags, progress links,
            // sources-merge, reviews and the cleanup actions
            // — belongs to the CHAPTERS tab. Under FOR_YOU
            // the page is the tab bar, the AI tiles, the
            // synopsis and the recommendation content only:
            // the 142 proof showed this tail rendering
            // unchanged under For You, which is what made
            // the tab read as dead.
            if (bookTab == BookPageTab.CHAPTERS) {
            // Code 139 (fix plan item 3, Goldfish B10/B11): the
            // compact Status / Track / Remove card — the same
            // controls and information the monolithic cta item's
            // tail carried (five status chips, the track toggle
            // with its explanation, the remove door with its
            // note), in one slim card below the chapter rows
            // instead of the old tall slab inside the cta item.
            item(key = "status-track-remove") {
                GlassCard(
                    Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Reading status (v1.0.1, kept): the chips
                        // WRAP (B3/D25). v1.5.4 (owner, 17:46): the
                        // five statuses get their own labelled
                        // section — unheaded, they sat under the
                        // quick-action tiles in the same pill shape
                        // as the genre tags and read as genres
                        // ("The options look like the novel
                        // geners"). The heading is the page's
                        // section style (titleMedium, as Synopsis /
                        // Chapters), and the chips are styled as
                        // the CONTROL they are: the chosen status
                        // fills violet with a check, never the
                        // muted stadium pill of a genre tag.
                        // Behaviour is byte-identical: tap sets,
                        // tap-again clears to NONE.
                        Text(
                            "Status",
                            style = MaterialTheme.typography.labelLarge
                        )
                        // Code 121 (R8): under Material 3 the status
                        // picker is the spec's segmented buttons
                        // (five statuses; tap-again clears to NONE,
                        // the shipped behaviour). Nocturne keeps the
                        // FilterChip row in the else branch.
                        if (isM3Book) {
                            M3StatusToggleGroup(
                                current = state.bookMeta.status,
                                onPick = { picked ->
                                    viewModel.setReadingStatus(
                                        if (state.bookMeta.status == picked) {
                                            ReadingStatus.NONE
                                        } else {
                                            picked
                                        }
                                    )
                                }
                            )
                        } else {
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                // v1.5.3 (item 29): all five donor
                                // statuses, in the donor tab order.
                                ReadingStatus.READING to "Reading",
                                ReadingStatus.ON_HOLD to "On hold",
                                ReadingStatus.PLAN_TO_READ to "Plan to read",
                                ReadingStatus.COMPLETED to "Completed",
                                ReadingStatus.DROPPED to "Dropped"
                            ).forEach { (status, label) ->
                                val statusSelected =
                                    state.bookMeta.status == status
                                FilterChip(
                                    selected = statusSelected,
                                    onClick = {
                                        viewModel.setReadingStatus(
                                            if (state.bookMeta.status == status) {
                                                ReadingStatus.NONE
                                            } else {
                                                status
                                            }
                                        )
                                    },
                                    label = { Text(label) },
                                    leadingIcon = if (statusSelected) {
                                        {
                                            Icon(
                                                Icons.Filled.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    } else {
                                        null
                                    },
                                    colors = androidx.compose.material3
                                        .FilterChipDefaults.filterChipColors(
                                            containerColor =
                                                MaterialTheme.colorScheme
                                                    .surfaceContainerHigh,
                                            labelColor =
                                                MaterialTheme.colorScheme
                                                    .onSurface,
                                            selectedContainerColor =
                                                MaterialTheme.colorScheme
                                                    .primary,
                                            selectedLabelColor =
                                                MaterialTheme.colorScheme
                                                    .onPrimary,
                                            selectedLeadingIconColor =
                                                MaterialTheme.colorScheme
                                                    .onPrimary
                                        ),
                                    border = androidx.compose.material3
                                        .FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = statusSelected,
                                            borderColor =
                                                MaterialTheme.colorScheme
                                                    .outlineVariant,
                                            selectedBorderColor =
                                                MaterialTheme.colorScheme
                                                    .primary
                                        )
                                )
                            }
                        }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            androidx.compose.material3.Switch(
                                checked = state.bookMeta.tracked,
                                onCheckedChange = { viewModel.setTracked(it) }
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    "Track this book",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    "Tell me when new chapters land",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant
                                )
                            }
                        }
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .height(1.dp)
                                .background(
                                    MaterialTheme.colorScheme.outlineVariant
                                )
                        )
                        // v1.7 Patch 1 (item 1): the visible
                        // "Remove from library" door — in the
                        // action area, in the Refresh tile's own
                        // visual language (same tier-1 tile
                        // surface, full width), for books in the
                        // library. Preview rows (never members)
                        // don't get it. It opens the same confirm
                        // dialog the cleanup section's buried
                        // button opened — nothing about the remove
                        // itself changes.
                        if (!isM3Book && book.inLibrary) {
                            Surface(
                                onClick = { confirmRemove = true },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme
                                    .surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    Modifier.padding(
                                        horizontal = 12.dp, vertical = 6.dp
                                    ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = null,
                                        tint = errorTextColor(),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        "Remove from library",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = errorTextColor()
                                    )
                                    Spacer(Modifier.weight(1f))
                                    Text(
                                        "Also removes progress and bookmarks",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Code 143 (A3): the leftover of the old ai-tiles
            // item. The four AI tiles (Catch me up / Lore /
            // Ask AI / Illustrate) moved UP to directly under
            // the tab bar (the "ai-tiles" item above); per
            // Goldfish C-A3 the split leaves Favourite and
            // Download — not AI tiles — here below the Status
            // card, in this renamed item. The tiles themselves
            // are byte-for-byte the shipped ones.
            if (!isM3Book) {
                item(key = "quick-actions") {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Secondary quick actions: Favourite /
                        // Download — the same actions this
                        // screen has always had, in the design's
                        // tactile tiles.
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            QuickActionTile(
                                icon = if (state.favourite) {
                                    Icons.Filled.Bookmark
                                } else {
                                    Icons.Filled.BookmarkBorder
                                },
                                label = if (state.favourite) {
                                    "Favourited"
                                } else {
                                    "Favourite"
                                },
                                active = state.favourite,
                                onClick = { viewModel.setFavourite(!state.favourite) },
                                modifier = Modifier.weight(1f)
                            )
                            if (state.hasUndownloadedChapters) {
                                QuickActionTile(
                                    icon = Icons.Filled.Download,
                                    label = "Download",
                                    active = false,
                                    onClick = { downloadSheetOpen = true },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                QuickActionTile(
                                    icon = Icons.Filled.CheckCircle,
                                    label = "On device",
                                    active = true,
                                    onClick = null,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // MR-6 Item 5: the per-book encoding door — a
            // local TXT book only (the VM publishes
            // visible=false for everything else). Both book
            // faces render this same section (parity).
            if (encodingDoor.visible) {
                item(key = "encoding-door") {
                    EncodingDoorSection(
                        door = encodingDoor,
                        onPick = { viewModel.setBookEncoding(it) },
                        onDismissNote = { viewModel.clearEncodingNote() }
                    )
                }
            }

            if (book.sourceType == app.xreader.data.db.SourceType.EXTENSION) {
                item(key = "source-banner") {
                    // Reference source & network banner: the
                    // host the book came from, how much of it
                    // is on the device, and the site check
                    // (browser-view sources that need setup).
                    // v1.5.4 (WS-8): no Repair door on this
                    // line — beside the chapter count it read
                    // as "this source is broken" on healthy
                    // books (owner, 2026-11-04). Repair lives
                    // on the Chapters recovery card below
                    // (failure states) and on the source's own
                    // Details page, and nowhere beside a
                    // chapter-state line. Addendum 3 (same
                    // evening): no "partial list" marker either
                    // — partiality is invisible; the line shows
                    // the plain loaded count, complete or not.
                    val host = remember(section.sourcePageUrl) {
                        section.sourcePageUrl?.let { url ->
                            runCatching { java.net.URI(url).host }
                                .getOrNull()
                        }
                    }
                    Surface(
                        Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLowest
                    ) {
                        Row(
                            Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                Modifier
                                    .size(8.dp)
                                    .background(
                                        if (state.sourceNeedsSiteCheck) {
                                            Color(0xFFF59E0B)
                                        } else {
                                            Color(0xFF34D399)
                                        },
                                        CircleShape
                                    )
                            )
                            Text(
                                host ?: "Source book",
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "· ${state.chapters.size} loaded",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.weight(1f))
                            if (state.sourceNeedsSiteCheck) {
                                TextButton(
                                    onClick = {
                                        book.extensionId?.let {
                                            onSiteCheck(it)
                                        }
                                    }
                                ) { Text("Site check") }
                            }
                        }
                    }
                }
            }

            item(key = "tags") {
                GlassCard(Modifier.fillMaxWidth()) {
                    TagsSection(
                        state = state,
                        engineLabel = engineLabel,
                        onOpenTag = onOpenTag,
                        onAddTag = { viewModel.addTag(it) },
                        onRemoveTag = { viewModel.removeTag(it) },
                        onSuggest = { viewModel.suggestTagsFromSynopsis() },
                        onSuggestAi = { viewModel.suggestTagsWithAi() },
                        onAcceptSuggestion = { viewModel.acceptTagSuggestion(it) },
                        onDismissSuggestion = { viewModel.dismissTagSuggestion(it) }
                    )
                }
            }

            if (state.linkedCopies.isNotEmpty()) {
                item(key = "progress-links") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        ProgressLinkSection(
                            state = state,
                            onOpenCopy = { id -> onOpenRelated(id) },
                            onUnlink = { viewModel.unlinkCopy(it) }
                        )
                    }
                }
            }

            if (book.sourceType == app.xreader.data.db.SourceType.EXTENSION ||
                state.duplicates.isNotEmpty() || state.mergedCopies.isNotEmpty()
            ) {
                item(key = "sources-merge") {
                    GlassCard(Modifier.fillMaxWidth()) {
                        SourcesMergeSection(
                            state = state,
                            onLoadOtherSources = { viewModel.loadOtherSources() },
                            onOpenCopy = { id -> onOpenRelated(id) },
                            onPreviewMove = { viewModel.previewSwitch(it) },
                            onMerge = { viewModel.mergeDuplicate(it) },
                            onUnmerge = { viewModel.unmerge(it) }
                        )
                    }
                }
            }

            item(key = "reviews") {
                EnrichmentSections(
                    state = state,
                    onOpenRelated = { related ->
                        viewModel.openRelated(related) { id -> onOpenRelated(id) }
                    }
                )
            }
            // D4: the AI "More like this" item that used to
            // sit here is re-homed into the For You tab (see
            // the "ai-suggestions" item under the tab bar) —
            // it is not duplicated at the page's tail.

            item(key = "book-actions") {
                BookCleanupActions(
                    viewModel = viewModel,
                    bookTitle = book.title,
                    isLocalFile = book.sourceType ==
                        app.xreader.data.db.SourceType.LOCAL_FILE,
                    onRemoved = onBack,
                    confirmRemove = confirmRemove,
                    onConfirmRemoveChange = { confirmRemove = it }
                )
            }
            }
        }
        }
        }
    }

    // Phase 5: the story-so-far recap dialog.
    if (state.storyOpen) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissStory() },
            title = { Text("Catch me up — the story so far") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when {
                        state.storyBusy -> Text("Reading your summaries…")
                        state.storyError != null -> Text(
                            state.storyError ?: "",
                            color = errorTextColor()
                        )
                        else -> state.storyBullets?.forEach { bullet ->
                            Text("• $bullet", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { viewModel.dismissStory() }) { Text("Done") }
            }
        )
    }

    // v1.7 Patch 1 (item 1): the un-favourite prompt —
    // Favourites was this book's only claim on the library,
    // so un-favouriting asks whether to also remove the
    // book. Yes removes it (soft remove, downloads stay);
    // No keeps it in the library.
    if (state.askRemoveOnUnfavourite) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissUnfavouriteRemove() },
            title = { Text("Also remove from library?") },
            text = {
                Text(
                    "Favourites was this book's only claim on " +
                        "your library. Remove the book as well?"
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.confirmUnfavouriteRemove { onBack() }
                    }
                ) { Text("Yes, remove it") }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.dismissUnfavouriteRemove() }
                ) { Text("No, keep it") }
            }
        )
    }

    // R11: the deliberate-switch preview — nothing has changed yet;
    // the numbers here are exactly what Confirm will do.
    val preview = state.switchPreview
    val switchCandidate = state.switchCandidate
    if (preview != null && switchCandidate != null) {
        AlertDialog(
            onDismissRequest = { viewModel.dismissSwitch() },
            title = { Text("Move to ${switchCandidate.sourceName}?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "${preview.matchedChapters} of your chapters match " +
                            "on the new source (${preview.newSourceChapters} there).",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (preview.progressChapterIndex >= 0) {
                        Text(
                            "Your place lands at chapter " +
                                "${preview.progressChapterIndex + 1}" +
                                if (preview.progressApproximate) {
                                    " (the nearest earlier match)."
                                } else {
                                    "."
                                },
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Text(
                        "Downloaded chapters stay with the old copy — " +
                            "you can download again on the new source. " +
                            "The old copy is kept, merged, and can be " +
                            "brought back any time.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (!preview.canSwitch) {
                        Text(
                            "Too few chapters match to move safely — " +
                                "this move isn't available.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = errorTextColor()
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.confirmSwitch()
                        onBack()
                    },
                    enabled = preview.canSwitch
                ) { Text("Move this book") }
            },
            dismissButton = {
                TextButton(onClick = { viewModel.dismissSwitch() }) {
                    Text("Stay here")
                }
            }
        )
    }

    // v1.5.8 (J2/E3): the chapter-settings sheet — the donor's
    // sort/display choices the page lacked, plus the per-book
    // scanlator filter (E3's surface). Every control binds the
    // SAME state the list itself reads: sort → newestFirst,
    // display → chapterStateFilter, scanlators → the VM's
    // BookReaderPrefs exclusion set (this book only —
    // option-scope rule).
    if (chapterSettingsOpen) {
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { chapterSettingsOpen = false },
            sheetState = androidx.compose.material3
                .rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                Modifier
                    .verticalScroll(
                        androidx.compose.foundation.rememberScrollState()
                    )
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Chapter settings",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "Order",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !newestFirst,
                        onClick = { newestFirst = false },
                        label = { Text("Oldest first") }
                    )
                    FilterChip(
                        selected = newestFirst,
                        onClick = { newestFirst = true },
                        label = { Text("Newest first") }
                    )
                }
                Text(
                    "Show",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = chapterStateFilter ==
                            app.xreader.domain.reader.ChapterListFilter.State.ALL,
                        onClick = {
                            chapterStateFilter =
                                app.xreader.domain.reader.ChapterListFilter.State.ALL
                        },
                        label = { Text("All chapters") }
                    )
                    FilterChip(
                        selected = chapterStateFilter ==
                            app.xreader.domain.reader.ChapterListFilter.State.UNREAD,
                        onClick = {
                            chapterStateFilter =
                                app.xreader.domain.reader.ChapterListFilter.State.UNREAD
                        },
                        label = { Text("Unread only") }
                    )
                    FilterChip(
                        selected = chapterStateFilter ==
                            app.xreader.domain.reader.ChapterListFilter.State.DOWNLOADED,
                        onClick = {
                            chapterStateFilter =
                                app.xreader.domain.reader.ChapterListFilter.State.DOWNLOADED
                        },
                        label = { Text("Downloaded only") }
                    )
                }
                if (state.allScanlators.isNotEmpty()) {
                    Text(
                        "Scanlators",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        "Untick a scanlator to hide its chapters " +
                            "from this book's list.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    state.allScanlators.forEach { scanlator ->
                        val included =
                            scanlator !in state.excludedScanlators
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.setExcludedScanlators(
                                        if (included) {
                                            state.excludedScanlators + scanlator
                                        } else {
                                            state.excludedScanlators - scanlator
                                        }
                                    )
                                }
                                .padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            androidx.compose.material3.Checkbox(
                                checked = included,
                                onCheckedChange = { nowIncluded ->
                                    viewModel.setExcludedScanlators(
                                        if (nowIncluded) {
                                            state.excludedScanlators - scanlator
                                        } else {
                                            state.excludedScanlators + scanlator
                                        }
                                    )
                                }
                            )
                            Text(
                                scanlator,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // Code 121 (R8): the full chapter list as a TALL modal
    // sheet in S18's Contents composition — the same segmented
    // list items, the same per-chapter state, hosted by the
    // book page (a jump list in the Contents form, not the
    // reader's own sheet and not a new page).
    if (allChaptersSheetOpen && isM3Book) {
        val sheetMaxChapterIndex = state.chapters
            .maxOfOrNull { it.index } ?: -1
        // A-121-1 (owner approval, 2026-11-24): very long
        // chapter lists (>100) gain the range jump bar at the
        // list's head. The selected range follows the list's
        // first visible row; a chip tap jumps the list.
        val allChaptersListState = rememberLazyListState()
        val allChaptersScope = rememberCoroutineScope()
        val chaptersGrouped =
            displayChapters.size > CHAPTER_RANGE_THRESHOLD
        val selectedChapterRange by remember(displayChapters.size) {
            derivedStateOf {
                (allChaptersListState.firstVisibleItemIndex /
                    CHAPTER_RANGE_SIZE).coerceIn(
                    0,
                    ((displayChapters.size - 1) /
                        CHAPTER_RANGE_SIZE).coerceAtLeast(0)
                )
            }
        }
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { allChaptersSheetOpen = false },
            sheetState = androidx.compose.material3
                .rememberModalBottomSheetState(
                    skipPartiallyExpanded = true
                )
        ) {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(
                    "Chapters",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
                if (chaptersGrouped) {
                    ChapterRangeBar(
                        totalCount = displayChapters.size,
                        selectedRange = selectedChapterRange,
                        onSelectRange = { range ->
                            allChaptersScope.launch {
                                allChaptersListState.scrollToItem(
                                    range * CHAPTER_RANGE_SIZE
                                )
                            }
                        }
                    )
                }
                androidx.compose.foundation.lazy.LazyColumn(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 560.dp),
                    state = allChaptersListState,
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    itemsIndexed(
                        displayChapters,
                        key = { _, ch -> "all-chapter-${ch.id}" }
                    ) { rowIndex, chapter ->
                        M3ChapterRow(
                            chapter = chapter,
                            groupIndex = rowIndex,
                            groupCount = displayChapters.size,
                            isCurrent = chapter.index ==
                                state.continueChapterIndex &&
                                state.progress != null,
                            isNew = chapter.index ==
                                sheetMaxChapterIndex &&
                                !chapter.read &&
                                state.chapters.size > 1,
                            currentPercent = if (
                                chapter.index ==
                                state.continueChapterIndex
                            ) {
                                (state.progress?.fraction?.times(100))
                                    ?.toInt()
                            } else {
                                null
                            },
                            isStubBody = chapter.id in
                                state.stubChapterIds,
                            minutesLeft = null,
                            hasStartedReading = hasStartedReading(
                                state.progress?.fraction,
                                state.chapters.any { it.read }
                            ),
                            // D4: the sheet's rows join the
                            // same multi-select (its bar lives
                            // on the page's Chapters header).
                            selected = chapter.id in
                                selectedChapterIds,
                            onLongClick = {
                                toggleChapterSelection(chapter)
                            },
                            onClick = {
                                if (selectedChapterIds.isNotEmpty()) {
                                    toggleChapterSelection(chapter)
                                } else {
                                    allChaptersSheetOpen = false
                                    onReadChapter(chapter.index)
                                }
                            },
                            onDownload = {
                                viewModel.downloadChapter(chapter)
                            }
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }

    // v1.0.5 (B2/E6): the Download choices sheet — the three
    // ranges a reader actually picks, each showing the count it
    // will queue (BookDownloadRanges computes both the sheet's
    // numbers and the tap's queue, so they can't disagree).
    if (downloadSheetOpen) {
        val counts = BookDownloadRanges.counts(state.chapters)
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { downloadSheetOpen = false },
            sheetState = androidx.compose.material3
                .rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            Column(
                Modifier
                    .verticalScroll(
                        androidx.compose.foundation.rememberScrollState()
                    )
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Download chapters",
                    style = MaterialTheme.typography.titleMedium
                )
                GlassSheetActionRow(
                    icon = Icons.Filled.Download,
                    label = "Whole book",
                    caption = "${counts[BookDownloadChoice.ALL] ?: 0} " +
                        "chapters not on this phone yet",
                    enabled = (counts[BookDownloadChoice.ALL] ?: 0) > 0,
                    onClick = {
                        downloadSheetOpen = false
                        viewModel.downloadChoice(BookDownloadChoice.ALL)
                    }
                )
                GlassSheetActionRow(
                    icon = Icons.Filled.FastForward,
                    label = "Next ${BookDownloadRanges.NEXT_COUNT}",
                    caption = "The next " +
                        "${counts[BookDownloadChoice.NEXT_10] ?: 0} " +
                        "chapters in reading order",
                    enabled = (counts[BookDownloadChoice.NEXT_10] ?: 0) > 0,
                    onClick = {
                        downloadSheetOpen = false
                        viewModel.downloadChoice(BookDownloadChoice.NEXT_10)
                    }
                )
                GlassSheetActionRow(
                    icon = Icons.Filled.FiberNew,
                    label = "Up to the latest unread",
                    caption = "${counts[BookDownloadChoice.UP_TO_LATEST_UNREAD] ?: 0} " +
                        "chapters you haven't read yet",
                    enabled = (counts[
                        BookDownloadChoice.UP_TO_LATEST_UNREAD
                    ] ?: 0) > 0,
                    onClick = {
                        downloadSheetOpen = false
                        viewModel.downloadChoice(
                            BookDownloadChoice.UP_TO_LATEST_UNREAD
                        )
                    }
                )
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

/** Nocturne chip: stadium pill on the tier-2 surface — the
 * reference's metric badges (bright text) and genre tags (muted
 * text) share this one shape. */
@Composable
private fun NocturneChip(
    text: String,
    modifier: Modifier = Modifier,
    dotColor: Color? = null,
    textColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    onClick: (() -> Unit)? = null
) {
    val content: @Composable () -> Unit = {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (dotColor != null) {
                Box(
                    Modifier
                        .size(6.dp)
                        .background(dotColor, CircleShape)
                )
            }
            Text(
                text,
                style = MaterialTheme.typography.labelSmall,
                color = textColor,
                maxLines = 1
            )
        }
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) { content() }
    } else {
        Surface(
            modifier = modifier,
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = textColor
        ) { content() }
    }
}

/** One tile of the reference's 4-up quick-action grid: tier-1
 * rounded-2xl block, icon over label; the active state takes
 * the primary tint, exactly like the reference's In Library
 * tile. A null [onClick] renders the tile as a readout. */
@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val tint = if (active) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val body: @Composable () -> Unit = {
        Column(
            Modifier.padding(horizontal = 4.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
    if (onClick != null) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) { body() }
    } else {
        Surface(
            modifier = modifier,
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow
        ) { body() }
    }
}

/** R22 tags: tappable chips (open the tag page), × removes with a
 * correction tombstone, plus add-your-own and synopsis suggestions.
 * INFERRED tags are labelled as suggestions. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun TagsSection(
    state: BookDetailUiState,
    engineLabel: String,
    onOpenTag: (String) -> Unit,
    onAddTag: (String) -> Unit,
    onRemoveTag: (String) -> Unit,
    onSuggest: () -> Unit,
    onSuggestAi: () -> Unit,
    onAcceptSuggestion: (app.xreader.data.ai.TagSuggestion) -> Unit,
    onDismissSuggestion: (app.xreader.data.ai.TagSuggestion) -> Unit
) {
    var draft by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Tags", style = MaterialTheme.typography.titleMedium)
        if (state.tags.isEmpty()) {
            Text(
                "No tags yet. Tags help you find books like this one.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.tags.forEach { tag ->
                    FilterChip(
                        selected = false,
                        onClick = { onOpenTag(tag.slug) },
                        label = {
                            Text(
                                app.xreader.data.library.TagRegistry
                                    .displayFor(tag.slug) +
                                    if (tag.origin ==
                                        app.xreader.data.db.TagOrigin.INFERRED
                                    ) {
                                        " · suggested"
                                    } else {
                                        ""
                                    }
                            )
                        },
                        trailingIcon = {
                            TextButton(onClick = { onRemoveTag(tag.slug) }) {
                                Text("×")
                            }
                        }
                    )
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            androidx.compose.material3.OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                label = { Text("Add a tag") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = {
                    onAddTag(draft)
                    draft = ""
                },
                enabled = draft.isNotBlank()
            ) { Text("Add") }
        }
        TextButton(onClick = onSuggest) { Text("Suggest tags from the synopsis") }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TextButton(
                onClick = onSuggestAi,
                enabled = !state.tagSuggestBusy
            ) {
                Text(
                    if (state.tagSuggestBusy) {
                        "Asking AI…"
                    } else {
                        "AI tag suggestions"
                    }
                )
            }
            app.xreader.ui.ai.EngineChip(label = engineLabel)
        }
        state.tagSuggestNote?.let { note ->
            Text(
                note,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (state.tagSuggestions.isNotEmpty()) {
            Text(
                "The AI suggests — tap ✓ to add a tag, × to dismiss it. " +
                    "Nothing is added until you tap ✓.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                state.tagSuggestions.forEach { suggestion ->
                    FilterChip(
                        selected = false,
                        onClick = { onAcceptSuggestion(suggestion) },
                        label = { Text(suggestion.displayName) },
                        trailingIcon = {
                            Row {
                                TextButton(
                                    onClick = { onAcceptSuggestion(suggestion) }
                                ) { Text("✓") }
                                TextButton(
                                    onClick = { onDismissSuggestion(suggestion) }
                                ) { Text("×") }
                            }
                        }
                    )
                }
            }
        }
    }
}

/** Cycle 1 (F3): same-story copies in the Library that share
 * reading progress with this book — the entries stay
 * separate, only progress is linked, and "Not the same book"
 * severs a wrong link for good. Additive rows in the page's
 * existing section style. */
@Composable
internal fun ProgressLinkSection(
    state: BookDetailUiState,
    onOpenCopy: (Long) -> Unit,
    onUnlink: (Long) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Also in your library", style = MaterialTheme.typography.titleMedium)
        Text(
            "These copies stay separate — only your reading " +
                "progress is shared, so each one opens where " +
                "you left off in the others.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        state.linkedCopies.forEach { copy ->
            Column {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            copy.title,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text(
                            "on ${copy.sourceName}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { onOpenCopy(copy.bookId) }) {
                        Text("Open")
                    }
                }
                TextButton(onClick = { onUnlink(copy.bookId) }) {
                    Text("Not the same book")
                }
            }
        }
    }
}

/** R11 + sweep: other sources for this work, duplicates in the
 * library, and copies this book has absorbed — all with visible,
 * reversible actions. */
@Composable
internal fun SourcesMergeSection(
    state: BookDetailUiState,
    onLoadOtherSources: () -> Unit,
    onOpenCopy: (Long) -> Unit,
    onPreviewMove: (OtherSourceCandidate) -> Unit,
    onMerge: (Long) -> Unit,
    onUnmerge: (Long) -> Unit
) {
    val book = state.book ?: return
    if (book.sourceType != app.xreader.data.db.SourceType.EXTENSION &&
        state.duplicates.isEmpty() && state.mergedCopies.isEmpty()
    ) {
        return
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (book.sourceType == app.xreader.data.db.SourceType.EXTENSION) {
            Text("Other sources", style = MaterialTheme.typography.titleMedium)
            when (state.otherSourcesState) {
                OtherSourcesState.NOT_LOADED -> TextButton(
                    onClick = onLoadOtherSources
                ) { Text("Find this book on my other sources") }
                OtherSourcesState.LOADING -> Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(Modifier.size(18.dp))
                    Text("Looking…", style = MaterialTheme.typography.bodyMedium)
                }
                OtherSourcesState.FAILED -> TextButton(
                    onClick = onLoadOtherSources
                ) { Text("That didn't work — try again") }
                OtherSourcesState.LOADED -> {
                    if (state.otherSources.isEmpty()) {
                        Text(
                            "No other source has this book.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    state.otherSources.forEach { candidate ->
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    candidate.sourceName,
                                    style = MaterialTheme.typography.titleSmall
                                )
                                Text(
                                    if (candidate.inLibraryBookId != null) {
                                        "Already in your library" +
                                            if (candidate.downloadedCount > 0) {
                                                " · ${candidate.downloadedCount} downloaded"
                                            } else {
                                                ""
                                            }
                                    } else {
                                        "Not in your library yet"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (candidate.inLibraryBookId != null) {
                                TextButton(
                                    onClick = { onOpenCopy(candidate.inLibraryBookId) }
                                ) { Text("Open") }
                            }
                            TextButton(onClick = { onPreviewMove(candidate) }) {
                                Text("Move here…")
                            }
                        }
                    }
                }
            }
        }
        if (state.duplicates.isNotEmpty()) {
            Text(
                "Same book, another copy",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                "Merging keeps this book as the one you see; the other " +
                    "copy is hidden, not deleted, and can be unmerged.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            state.duplicates.forEach { duplicate ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            duplicate.title,
                            style = MaterialTheme.typography.bodyMedium
                        )
                        // Code 122 (fix d): the row carries the
                        // full Book entity — say WHICH copy this
                        // is (its format and its size) before
                        // asking for a merge.
                        Text(
                            duplicate.localFormat.name +
                                if (duplicate.totalChapters > 0) {
                                    if (
                                        duplicate.localFormat ==
                                        app.xreader.data.db.BookFormat.PDF
                                    ) {
                                        " · ${duplicate.totalChapters} pages"
                                    } else {
                                        " · ${duplicate.totalChapters} chapters"
                                    }
                                } else {
                                    ""
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { onMerge(duplicate.id) }) {
                        Text("Merge into this book")
                    }
                }
            }
        }
        if (state.mergedCopies.isNotEmpty()) {
            Text("Merged copies", style = MaterialTheme.typography.titleMedium)
            state.mergedCopies.forEach { copy ->
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        copy.title,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { onUnmerge(copy.id) }) { Text("Unmerge") }
                }
            }
        }
    }
}

/**
 * One chapter row in the Nocturne styling (reference chapter
 * list): tier-2 block for unread, tier-1 dimmed for read, the
 * raised tier + violet title + "Current · N%" pill + play disc
 * for the chapter being read, a NEW pill on the newest unread
 * chapter, and the download state at the trailing edge — the
 * same four states (and retry door) the row has always had.
 */
/**
 * v1.5.1 (item 4): the honest state that REPLACES the Start
 * Reading pill when the chapter state is truly empty — same
 * slot, same pill shape (the page's look is unchanged), but
 * muted and inert: it can never read as a live button, and
 * it carries the reason itself.
 *
 * v1.5.37 (combined build, item 4): the headline follows
 * the state — [title] defaults to the settled-failure
 * headline, and the still-loading call site passes its
 * finding headline instead. Until now the pill headlined
 * "Chapters unavailable" even while a fetch was in flight
 * and its own reason line said "Finding chapters…" (the
 * owner's source-tour wart): the error headline now
 * renders only on a settled failure.
 */
@Composable
private fun ChaptersUnavailablePill(
    reason: String,
    title: String = "Chapters unavailable"
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Column(
            Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.labelLarge,
                maxLines = 1
            )
            Text(
                reason,
                style = MaterialTheme.typography.bodySmall,
                color = errorTextColor()
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun ChapterRow(
    chapter: Chapter,
    isCurrent: Boolean,
    isNew: Boolean,
    currentPercent: Int?,
    minutesLeft: Int?,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
    /** v1.5.2 fix (FIX-8c): this chapter's stored body is a stub —
     * no count renders for it anywhere (§14.4). */
    isStubBody: Boolean = false,
    /** v1.5.7 (Finding 5): the jump landed on this row — it
     * takes the current chapter's container treatment while
     * the highlight lasts (the page clears it after a few
     * seconds). No other visual change. */
    isJumpTarget: Boolean = false,
    /** v1.7 Patch 1 (item 3c): reading has begun (progress
     * past zero, or some chapter read) — only then does the
     * current row carry its "≈N min left". A progress row
     * that merely exists at 0% is not started. */
    hasStartedReading: Boolean = false,
    /** D4 (Dec-7 update): chapter multi-select — this row is
     * in the selection (its container takes the picked fill
     * and a check leads the row). */
    selected: Boolean = false,
    /** D4: long-press enters selection (the screen passes its
     * handler; null = no selection on this surface). The click
     * itself rides combinedClickable below — the same gesture
     * pair the Library's rows use — so a long press can never
     * also fire the row's tap. */
    onLongClick: (() -> Unit)? = null
) {
    // v1.5.2 fix (FIX-8c/FIX-6a): the rendered count is the PROVEN
    // count (0 for stubs); the row mark is §12.10's: DOWNLOADED
    // (USER+READY, green tick) vs CACHED (AUTOMATIC+READY, hollow).
    val provenWordCount = if (isStubBody) 0 else chapter.wordCount
    val rowMark = app.xreader.data.download.ChapterTruth152.rowMark(chapter)
    val container = when {
        // D4: a selected row reads as picked above every
        // other treatment.
        selected -> MaterialTheme.colorScheme.primaryContainer
        // R8: the current chapter is highlighted with
        // secondaryContainer.
        isCurrent || isJumpTarget ->
            MaterialTheme.colorScheme.secondaryContainer
        chapter.read -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    val rowInteraction = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = rowInteraction,
                indication = androidx.compose.material3.ripple(),
                onClick = onClick,
                onLongClick = onLongClick
            ),
        // v1.5.8 (J2): the one card radius — 24dp everywhere.
        shape = RoundedCornerShape(24.dp),
        color = container
    ) {
        // v1.3.2 (item 89 — the user's own freeze override, ROW
        // SIZE ONLY): the rows read "somewhat big" on device, so
        // the row is a fifth tighter — vertical padding 12 → 8,
        // the title a step smaller (13sp/17sp against
        // titleSmall's 14/20), and the download buttons
        // visually 36dp (their Material 3 touch target stays
        // 48dp, so they remain comfortably tappable). Colours,
        // shape and layout are exactly as they were.
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (selected) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        chapter.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontSize = 13.sp, lineHeight = 17.sp
                        ),
                        color = when {
                            isCurrent -> primaryTextColor()
                            chapter.read -> MaterialTheme.colorScheme
                                .onSurfaceVariant
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (chapter.read) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = "Read",
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    if (isCurrent) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                "Current" + (currentPercent?.let {
                                    " · $it%"
                                } ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme
                                    .onSecondaryContainer,
                                modifier = Modifier.padding(
                                    horizontal = 6.dp, vertical = 2.dp
                                )
                            )
                        }
                    } else if (isNew) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                "NEW",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme
                                    .onPrimaryContainer,
                                modifier = Modifier.padding(
                                    horizontal = 6.dp, vertical = 2.dp
                                )
                            )
                        }
                    }
                }
                // The chapter's release date rides the same
                // subtitle line, relatively ("· 3 days ago") —
                // absent when the source prints no date.
                // v1.5.7 (scope F smoothness): the relative-date
                // parse is remembered per date text — it used to
                // re-parse on every row recomposition (progress
                // ticks recompose the whole visible list).
                val dateLine = remember(chapter.dateText) {
                    app.xreader.domain.reader.ChapterDateText
                        .relative(chapter.dateText)
                }
                val statusLine = when {
                    isStubBody -> "Locked — sign in to read this chapter"
                    chapter.read -> "Read" +
                        when (rowMark) {
                            app.xreader.data.download.ChapterTruth152.RowMark.DOWNLOADED ->
                                " · Downloaded"
                            app.xreader.data.download.ChapterTruth152.RowMark.CACHED ->
                                " · Cached"
                            else -> ""
                        }
                    isCurrent -> "Continue here" +
                        // v1.7 Patch 1 (item 3c): the "≈N min
                        // left" rides only once reading has
                        // begun — a not-started book shows no
                        // time-left, even though a progress row
                        // may already exist at 0%.
                        (if (hasStartedReading) {
                            minutesLeft?.let { " · ≈$it min left" } ?: ""
                        } else {
                            ""
                        })
                    provenWordCount > 0 -> "$provenWordCount words" +
                        (minutesLeft?.let { " · ≈$it min" } ?: "")
                    else -> ""
                }
                // v1.5.8 (E2): the scanlator rides the meta
                // line dot-separated with the date, donor
                // shape — absent entirely when the source
                // credited nobody (no placeholder).
                val subtitle = listOfNotNull(
                    statusLine.ifEmpty { null },
                    dateLine,
                    chapter.scanlator?.takeIf { it.isNotBlank() }
                ).joinToString(" · ")
                if (subtitle.isNotEmpty()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            when (chapter.downloadState) {
                DownloadState.READY -> if (
                    rowMark == app.xreader.data.download.ChapterTruth152.RowMark.CACHED
                ) {
                    // §12.10: the distinct HOLLOW mark for cache —
                    // never the green downloaded tick.
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = "Cached",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = "Downloaded",
                        tint = sageTextColor()
                    )
                }
                DownloadState.DOWNLOADING, DownloadState.QUEUED -> Icon(
                    Icons.Filled.Schedule,
                    contentDescription = "Queued",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                DownloadState.FAILED -> IconButton(
                    onClick = onDownload,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Filled.ErrorOutline,
                        contentDescription = "Download failed — retry",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
                // Manga programme (M3, additive): a partly
                // downloaded image chapter — some pages are on
                // the phone, the rest aren't. The tap fetches
                // only the missing pages.
                DownloadState.PARTIAL -> IconButton(
                    onClick = onDownload,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Filled.Download,
                        contentDescription = "Partly downloaded — download the rest",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
                DownloadState.NONE -> {
                    if (isCurrent) {
                        Box(
                            Modifier
                                .size(28.dp)
                                .background(
                                    MaterialTheme.colorScheme.primary
                                        .copy(alpha = 0.18f),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = "Continue here",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else if (!chapter.remoteId.isNullOrBlank()) {
                        IconButton(
                            onClick = onDownload,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Filled.Download,
                                contentDescription = "Download chapter"
                            )
                        }
                    } else {
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Code 120 fix pass (recheck C1): the Material 3 form of the
 * chapter row. Design §2.5 R8's token line names `ListItem`
 * for chapter rows, so under M3 the row is the stock
 * component carrying the same per-chapter state the shipped
 * [ChapterRow] carries: the title (with its read tick and
 * Current/NEW chips) as the headline, the status · date ·
 * scanlator line as supporting text, the download-state
 * mark/button in the trailing slot, and the current / jump
 * container treatment (surfaceContainerHigh; read rows
 * surfaceContainerLow) as the item's container colour.
 * Every derivation below is ChapterRow's own, unchanged —
 * only the presentation shell differs. Nocturne never takes
 * this branch.
 */
@OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)
@Composable
private fun M3ChapterRow(
    chapter: Chapter,
    groupIndex: Int = 0,
    groupCount: Int = 1,
    isCurrent: Boolean,
    isNew: Boolean,
    currentPercent: Int?,
    minutesLeft: Int?,
    onClick: () -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier,
    /** The chapter's stored body is a stub — no count
     * renders for it anywhere (§14.4), as in [ChapterRow]. */
    isStubBody: Boolean = false,
    /** The jump landed on this row — it takes the current
     * chapter's container treatment while the highlight
     * lasts, as in [ChapterRow]. */
    isJumpTarget: Boolean = false,
    /** Reading has begun — only then does the current row
     * carry its "≈N min left", as in [ChapterRow]. */
    hasStartedReading: Boolean = false,
    /** D4 (Dec-7 update): chapter multi-select, as in
     * [ChapterRow]. SegmentedListItem owns its click, so the
     * long press rides a tap-gesture detector on the item's
     * modifier and the release-click that follows a long
     * press is swallowed by the guard below — a long press
     * enters selection, it never also opens the chapter. */
    selected: Boolean = false,
    onLongClick: (() -> Unit)? = null
) {
    val provenWordCount = if (isStubBody) 0 else chapter.wordCount
    val rowMark = app.xreader.data.download.ChapterTruth152.rowMark(chapter)
    val container = when {
        selected -> MaterialTheme.colorScheme.primaryContainer
        isCurrent || isJumpTarget ->
            MaterialTheme.colorScheme.surfaceContainerHigh
        chapter.read -> MaterialTheme.colorScheme.surfaceContainerLow
        else -> MaterialTheme.colorScheme.surfaceContainer
    }
    var suppressNextClick by remember { mutableStateOf(false) }
    val dateLine = remember(chapter.dateText) {
        app.xreader.domain.reader.ChapterDateText
            .relative(chapter.dateText)
    }
    val statusLine = when {
        isStubBody -> "Locked — sign in to read this chapter"
        chapter.read -> "Read" +
            when (rowMark) {
                app.xreader.data.download.ChapterTruth152.RowMark.DOWNLOADED ->
                    " · Downloaded"
                app.xreader.data.download.ChapterTruth152.RowMark.CACHED ->
                    " · Cached"
                else -> ""
            }
        isCurrent -> "Continue here" +
            (if (hasStartedReading) {
                minutesLeft?.let { " · ≈$it min left" } ?: ""
            } else {
                ""
            })
        provenWordCount > 0 -> "$provenWordCount words" +
            (minutesLeft?.let { " · ≈$it min" } ?: "")
        else -> ""
    }
    val subtitle = listOfNotNull(
        statusLine.ifEmpty { null },
        dateLine,
        chapter.scanlator?.takeIf { it.isNotBlank() }
    ).joinToString(" · ")
    androidx.compose.material3.SegmentedListItem(
        onClick = {
            // D4: the click a long press leaves behind is
            // swallowed once (see onLongClick above).
            if (suppressNextClick) {
                suppressNextClick = false
            } else {
                onClick()
            }
        },
        shapes = androidx.compose.material3.ListItemDefaults
            .segmentedShapes(
                index = groupIndex,
                count = groupCount
            ),
        supportingContent = if (subtitle.isNotEmpty()) {
            {
                Text(
                    subtitle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        } else {
            null
        },
        trailingContent = {
            when (chapter.downloadState) {
                DownloadState.READY -> if (
                    rowMark == app.xreader.data.download.ChapterTruth152.RowMark.CACHED
                ) {
                    // §12.10: the distinct HOLLOW mark for cache —
                    // never the green downloaded tick.
                    Icon(
                        Icons.Outlined.CheckCircle,
                        contentDescription = "Cached",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Icon(
                        Icons.Filled.CheckCircle,
                        contentDescription = "Downloaded",
                        tint = sageTextColor()
                    )
                }
                DownloadState.DOWNLOADING, DownloadState.QUEUED -> Icon(
                    Icons.Filled.Schedule,
                    contentDescription = "Queued",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
                DownloadState.FAILED -> IconButton(
                    onClick = onDownload,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Filled.ErrorOutline,
                        contentDescription = "Download failed — retry",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
                // Manga programme (M3, additive): a partly
                // downloaded image chapter — some pages are on
                // the phone, the rest aren't. The tap fetches
                // only the missing pages.
                DownloadState.PARTIAL -> IconButton(
                    onClick = onDownload,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Filled.Download,
                        contentDescription = "Partly downloaded — download the rest",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
                DownloadState.NONE -> {
                    if (isCurrent) {
                        Box(
                            Modifier
                                .size(28.dp)
                                .background(
                                    MaterialTheme.colorScheme.primary
                                        .copy(alpha = 0.18f),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Filled.PlayArrow,
                                contentDescription = "Continue here",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    } else if (!chapter.remoteId.isNullOrBlank()) {
                        IconButton(
                            onClick = onDownload,
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Filled.Download,
                                contentDescription = "Download chapter"
                            )
                        }
                    } else {
                        Icon(
                            Icons.Filled.ChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
        },
        colors = androidx.compose.material3.ListItemDefaults
            .segmentedColors(containerColor = container),
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(
                chapter.id
            ) {
                detectTapGestures(
                    onLongPress = {
                        if (onLongClick != null) {
                            suppressNextClick = true
                            onLongClick()
                        }
                    }
                )
            }
    ) {
        // The headline: the title with its read tick and
        // Current/NEW chips, ChapterRow's own headline row.
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (selected) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                chapter.title,
                color = when {
                    isCurrent -> primaryTextColor()
                    chapter.read -> MaterialTheme.colorScheme
                        .onSurfaceVariant
                    else -> MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (chapter.read) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = "Read",
                    tint = Color(0xFF34D399),
                    modifier = Modifier.size(14.dp)
                )
            }
            if (isCurrent) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer
                ) {
                    Text(
                        "Current" + (currentPercent?.let {
                            " · $it%"
                        } ?: ""),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme
                            .onSecondaryContainer,
                        modifier = Modifier.padding(
                            horizontal = 6.dp, vertical = 2.dp
                        )
                    )
                }
            } else if (isNew) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        "NEW",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme
                            .onPrimaryContainer,
                        modifier = Modifier.padding(
                            horizontal = 6.dp, vertical = 2.dp
                        )
                    )
                }
            }
        }
    }
}

/** v1.0.1 provider enrichment sections, in the decluttered order:
 * Reviews → Comments → Readers also read. Honest states only: a source
 * that doesn't offer a section gets one quiet line; a source that
 * offers it but has none says that instead. Local books hide the
 * sections entirely (they were never offered). */
@Composable
internal fun EnrichmentSections(
    state: BookDetailUiState,
    onOpenRelated: (app.xreader.extensionapi.SourceBook) -> Unit
) {
    val book = state.book ?: return
    if (book.sourceType != app.xreader.data.db.SourceType.EXTENSION) return
    if (!state.enrichmentLoaded) return
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Reviews
        Text("Reviews", style = MaterialTheme.typography.titleMedium)
        when {
            state.reviews == null -> Text(
                "This source doesn't share reviews.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            state.reviews.isEmpty() -> Text(
                "No reviews yet for this book on this source.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> {
                val rated = state.reviews.mapNotNull { it.rating }
                if (rated.isNotEmpty()) {
                    Text(
                        "★ %.1f average from ${state.reviews.size} review(s)".format(
                            rated.sum() / rated.size
                        ),
                        style = MaterialTheme.typography.bodyLarge
                    )
                }
                state.reviews.take(10).forEach { review ->
                    Column {
                        Text(
                            review.author +
                                (review.rating?.let { " · ★ $it" } ?: "") +
                                (review.dateText?.let { " · $it" } ?: ""),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            review.text,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
        // Comments
        Text("Comments", style = MaterialTheme.typography.titleMedium)
        when {
            state.comments == null -> Text(
                "This source doesn't share comments.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            state.comments.isEmpty() -> Text(
                "No comments yet for this book on this source.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            else -> state.comments.take(10).forEach { comment ->
                Column {
                    Text(
                        comment.author +
                            (comment.dateText?.let { " · $it" } ?: ""),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(comment.text, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        // Readers also read (reference carousel): the source's
        // related books as a horizontal cover shelf.
        val related = state.related
        if (!related.isNullOrEmpty()) {
            Text("Readers also read", style = MaterialTheme.typography.titleMedium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(related.take(10), key = { it.id }) { other ->
                    Column(
                        Modifier
                            .width(112.dp)
                            .clickable { onOpenRelated(other) }
                    ) {
                        Box(
                            Modifier
                                .size(width = 112.dp, height = 160.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                )
                        ) {
                            if (!other.coverUrl.isNullOrBlank()) {
                                // v1.3.3 (scope S2): a failed cover
                                // renders the designed title cover,
                                // never an invisible box.
                                coil.compose.SubcomposeAsyncImage(
                                    model = other.coverUrl,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                    loading = {
                                        app.xreader.ui.library.PlaceholderCover(
                                            title = other.title,
                                            author = other.author,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    },
                                    error = {
                                        app.xreader.ui.library.PlaceholderCover(
                                            title = other.title,
                                            author = other.author,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                )
                            } else {
                                app.xreader.ui.library.PlaceholderCover(
                                    title = other.title,
                                    author = other.author,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            other.title,
                            style = MaterialTheme.typography.labelMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            other.author ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * v1.0.2 (R26): AI "More like this" — labelled suggestions from
 * the user's own Gemini key. No key → a Set-up line instead of a
 * dead card. Asking is always a deliberate tap (the key is never
 * spent silently), results are cached per book, dismissals are
 * remembered, and nothing is auto-added: Find hands the title to
 * global search, where adding works like any other result.
 */
@Composable
internal fun AiSuggestionsSection(
    state: BookDetailUiState,
    engineLabel: String,
    onAsk: () -> Unit,
    onDismiss: (String) -> Unit,
    onFind: (String) -> Unit
) {
    // Code 122 (Wave 3, The Stage): under Material 3 the
    // READY suggestions render as the mockup's cover grid;
    // Nocturne keeps the shipped rows.
    val isM3Suggestions = false
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "More like this — AI suggestions",
                style = MaterialTheme.typography.titleMedium
            )
            app.xreader.ui.ai.EngineChip(label = engineLabel)
        }
        when (state.aiSuggestionsState) {
            AiSuggestionsState.NO_KEY -> Text(
                "Set up an AI provider in Providers & keys to get AI " +
                    "suggestions for books like this one.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AiSuggestionsState.NOT_ASKED -> {
                Text(
                    "Ask your AI engine for books similar to this one.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = onAsk) { Text("Ask AI") }
            }
            AiSuggestionsState.LOADING -> Text(
                "Asking…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            AiSuggestionsState.FAILED -> {
                Text(
                    "The AI couldn't answer just now.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = onAsk) { Text("Try again") }
            }
            AiSuggestionsState.READY -> {
                if (state.aiSuggestions.isEmpty()) {
                    Text(
                        "No suggestions left — you've dismissed them all.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isM3Suggestions && state.aiSuggestions.isNotEmpty()) {
                    // The Stage's cover grid: three posters to
                    // a row (generated covers — a suggestion is
                    // a title, not a library row, so it has no
                    // cover file of its own), tap finds the
                    // title on the sources, Dismiss stays
                    // under each card.
                    state.aiSuggestions.chunked(3).forEach { rowTitles ->
                        Row(
                            horizontalArrangement =
                                Arrangement.spacedBy(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            rowTitles.forEach { title ->
                                Column(Modifier.weight(1f)) {
                                    app.xreader.ui.common.BookPosterCard(
                                        title = title,
                                        author = null,
                                        coverModel = null,
                                        metaLine = "AI suggestion",
                                        onClick = { onFind(title) }
                                    )
                                    TextButton(
                                        onClick = { onDismiss(title) }
                                    ) {
                                        Text("Dismiss")
                                    }
                                }
                            }
                            repeat(3 - rowTitles.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                } else {
                state.aiSuggestions.forEach { title ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = { onFind(title) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("🔍  $title")
                        }
                        TextButton(onClick = { onDismiss(title) }) {
                            Text("Dismiss")
                        }
                    }
                }
                }
                Text(
                    "Suggestions from your AI engine, based on this book. " +
                        "Tap one to find it on your sources.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

/** v1.0.1 cleanup + removal: visible, labelled, with the size shown
 * BEFORE confirming and honest consequences in plain words. */
/** v1.5.6 (§3.4(b)): the legacy lane's re-add offer card. */
@Composable
internal fun LegacyReAddCard(viewModel: BookDetailViewModel) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val name = runCatching {
            context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                val idx = cursor.getColumnIndex(
                    android.provider.OpenableColumns.DISPLAY_NAME
                )
                if (idx >= 0 && cursor.moveToFirst()) cursor.getString(idx) else null
            }
        }.getOrNull() ?: "book"
        viewModel.reAddPicked(
            displayName = name,
            documentUri = uri.toString(),
            openStream = { context.contentResolver.openInputStream(uri) }
        )
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Re-add the original file to read this book exactly as published.",
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            "This copy was imported by an older version, which kept " +
                "only converted chapters. Adding the original file " +
                "switches the book to reading straight from it — " +
                "your place and bookmarks stay.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Button(onClick = {
            picker.launch(arrayOf("application/epub+zip", "application/pdf", "*/*"))
        }) { Text("Re-add the original file") }
    }
}

@Composable
internal fun BookCleanupActions(
    viewModel: BookDetailViewModel,
    bookTitle: String,
    isLocalFile: Boolean = false,
    onRemoved: () -> Unit,
    /** v1.7 Patch 1 (item 1): the remove confirm is owned
     * by the screen now — the action-area door opens this
     * same dialog. */
    confirmRemove: Boolean,
    onConfirmRemoveChange: (Boolean) -> Unit
) {
    var confirmCleanup by remember { mutableStateOf(false) }
    var confirmPermanent by remember { mutableStateOf(false) }
    val deleteContext = androidx.compose.ui.platform.LocalContext.current
    var sizeBytes by remember { mutableStateOf(0L) }
    LaunchedEffect(confirmCleanup, confirmRemove) {
        if (confirmCleanup || confirmRemove) {
            sizeBytes = viewModel.downloadedSizeBytes()
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        TextButton(onClick = { confirmCleanup = true }) {
            Text("Delete downloaded chapters")
        }
        TextButton(onClick = { onConfirmRemoveChange(true) }) {
            Text(
                "Remove from library",
                color = errorTextColor()
            )
        }
    }
    if (confirmCleanup) {
        AlertDialog(
            onDismissRequest = { confirmCleanup = false },
            title = { Text("Delete downloaded chapters?") },
            text = {
                Text(
                    "This frees ${formatMb(sizeBytes)} on this phone. The book, " +
                        "your place in it and your bookmarks are all kept — " +
                        "chapters can be downloaded again."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmCleanup = false
                    viewModel.deleteDownloadedChapters()
                }) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { confirmCleanup = false }) { Text("Keep them") }
            }
        )
    }
    if (confirmPermanent) {
        // v1.5.6 (§3.7): the permanent option's own warning step.
        AlertDialog(
            onDismissRequest = { confirmPermanent = false },
            title = { Text("Delete from your device?") },
            text = {
                Text(
                    "This also deletes the file from your device — " +
                        "it cannot be undone. Android may ask you to " +
                        "confirm the file delete as well."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmPermanent = false
                    viewModel.removeLocalBook(
                        app.xreader.data.library.LocalBookDeleteMode.PERMANENT,
                        deleteContext
                    ) { onRemoved() }
                }) { Text("Delete everything") }
            },
            dismissButton = {
                TextButton(onClick = { confirmPermanent = false }) { Text("Cancel") }
            }
        )
    }
    if (confirmRemove) {
        // v1.0.5 (D2): the two remove choices stack full-width in
        // the BODY (DialogDangerOption) and "Keep the book" sits
        // alone in the button row.
        AlertDialog(
            onDismissRequest = { onConfirmRemoveChange(false) },
            title = { Text("Remove “$bookTitle”?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (isLocalFile) {
                        // v1.5.6 (§3.7): a local book's three
                        // options — no second copy, YouTube rule.
                        Text(
                            "This book reads from its own file. " +
                                "Deleting the book never touches your " +
                                "file unless you choose the last option."
                        )
                        Spacer(Modifier.height(8.dp))
                        app.xreader.ui.common.DialogDangerOption(
                            label = "Delete book",
                            onClick = {
                                onConfirmRemoveChange(false)
                                viewModel.removeLocalBook(
                                    app.xreader.data.library.LocalBookDeleteMode.DELETE_BOOK,
                                    null
                                ) { onRemoved() }
                            }
                        )
                        app.xreader.ui.common.DialogDangerOption(
                            label = "Delete book and forget my reading",
                            onClick = {
                                onConfirmRemoveChange(false)
                                viewModel.removeLocalBook(
                                    app.xreader.data.library.LocalBookDeleteMode.FORGET,
                                    null
                                ) { onRemoved() }
                            }
                        )
                        app.xreader.ui.common.DialogDangerOption(
                            label = "Permanent delete from my device",
                            onClick = {
                                onConfirmRemoveChange(false)
                                confirmPermanent = true
                            }
                        )
                    } else {
                        Text(
                            // Code 122 (fix e): the words match
                            // the soft door's REAL behaviour
                            // (AppContainer.removeFromLibrarySoft):
                            // "Remove book only" flips the book
                            // out of the library and keeps the
                            // row — progress, bookmarks, History
                            // and your downloads all survive, so
                            // the book can be added back from
                            // History; only the chapter copies
                            // Xreader cached automatically while
                            // reading are freed. The old text
                            // promised progress and bookmarks
                            // would be removed — they are not.
                            "Remove book only takes the book out of your library. " +
                                "Your reading progress, bookmarks and History are " +
                                "kept, and you can add the book back from History " +
                                "any time. Only the chapter copies Xreader cached " +
                                "automatically while you were reading are freed — " +
                                "your downloads stay. Your original file (if you " +
                                "imported one) stays exactly where it is. The " +
                                "second option below deletes the book and its " +
                                "downloaded chapters for good."
                        )
                        Spacer(Modifier.height(8.dp))
                        app.xreader.ui.common.DialogDangerOption(
                            label = "Remove book only",
                            onClick = {
                                onConfirmRemoveChange(false)
                                viewModel.removeFromLibrary(deleteFiles = false) {
                                    onRemoved()
                                }
                            }
                        )
                        app.xreader.ui.common.DialogDangerOption(
                            label = "Remove book and downloaded chapters " +
                                "(${formatMb(sizeBytes)})",
                            onClick = {
                                onConfirmRemoveChange(false)
                                viewModel.removeFromLibrary(deleteFiles = true) {
                                    onRemoved()
                                }
                            }
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { onConfirmRemoveChange(false) }) { Text("Keep the book") }
            }
        )
    }
}

/** v1.7 Patch 1 (item 3b): the Continue pill's sub-line —
 * the chapter is named ONCE. Source chapters are very
 * often titled "Chapter N" themselves, so the old inline
 * build ("Chapter N · <title>") doubled the chapter
 * whenever the title already said it ("Chapter 11 ·
 * Chapter 11"). When the title already carries the
 * chapter's number — exactly, or as its head ("Chapter 11:
 * The Return") — the title alone is the line; otherwise
 * the number and the title stay ("Chapter 11 · The
 * Awakening"). The book percent rides at the end only
 * once reading has begun (null = not started). Pure so
 * the dedupe is pinned by test (Patch1SmallLabelsTest).
 * The number match is word-boundary safe: chapter 1 never
 * matches a "Chapter 11…" title. */
internal fun continuePillSubLine(
    // Code 122: nullable — a chapter whose own number does not
    // parse (ChapterDisplayOrder.displayNumber == null) has NO
    // number segment; the line falls back to the chapter's
    // title alone rather than a fabricated position.
    chapterNumber: String?,
    chapterTitle: String?,
    bookPercent: Int?,
    // v1.7 OE-4 patch (Fix B): a PDF's place is a page, never a
    // fabricated chapter — the pill says "Page N" for PDF books.
    unitWord: String = "Chapter"
): String {
    val title = chapterTitle?.trim().orEmpty()
    val chapterLabel = chapterNumber?.let { "$unitWord $it" }
    val head = when {
        chapterLabel == null -> title
        title.isEmpty() -> chapterLabel
        title.equals(chapterLabel, ignoreCase = true) -> title
        title.startsWith("$chapterLabel ", ignoreCase = true) -> title
        title.startsWith("$chapterLabel:", ignoreCase = true) -> title
        title.startsWith("$chapterLabel — ", ignoreCase = true) -> title
        title.startsWith("$chapterLabel - ", ignoreCase = true) -> title
        else -> "$chapterLabel · $title"
    }
    return when {
        bookPercent != null && head.isNotEmpty() -> "$head · $bookPercent%"
        bookPercent != null -> "$bookPercent%"
        else -> head
    }
}

/** v1.7 Patch 1 (item 3c): reading has begun exactly when
 * the saved progress is past zero or some chapter is
 * marked read. A progress row that merely exists (opened
 * and closed at 0%) is NOT started — the old row gate
 * (`progress != null`) showed "≈N min left" for a book
 * never read. Pure so the gate is pinned by test
 * (Patch1SmallLabelsTest). */
internal fun hasStartedReading(
    progressFraction: Float?,
    anyChapterRead: Boolean
): Boolean = (progressFraction ?: 0f) > 0f || anyChapterRead

/** Code 122 (The Stage): the stage foot's right-hand
 * progress line — "≈N left in book" at the reader's own
 * pace, from the same WpmEstimator derivation the shared
 * progress card uses. Null when the estimate is not
 * knowable (nothing read yet / no word counts), so the
 * stage line simply omits it. */
private fun remainingEstimateLabel(
    state: BookDetailUiState
): String? {
    val estimate = app.xreader.domain.reader.WpmEstimator
        .estimateRemainingMinutes(
            state.chapters.map {
                app.xreader.domain.reader.WpmEstimator.ChapterWords(
                    it.read, it.wordCount
                )
            },
            state.wpm
        )
    return if (estimate.first > 0) {
        "≈" + app.xreader.domain.reader.WpmEstimator
            .formatMinutes(estimate.first) + " left in book"
    } else {
        null
    }
}

private fun formatMb(bytes: Long): String =
    if (bytes >= 1024L * 1024L) "${bytes / (1024L * 1024L)} MB"
    else "${(bytes / 1024L).coerceAtLeast(1)} KB"

// ────────────────────────────────────────────────────────────────
// Code 120 completion — this page's Material 3 layout
// (DESIGN-M3 §2.5 R8 + addendum A4/M1). The three composables
// below render ONLY on the Material 3 branches in
// BookDetailScreen above; the Nocturne design never calls
// them and its rendering is untouched. All state and actions
// are the screen's own — only the forms are the design's.
// ────────────────────────────────────────────────────────────────

/** Code 122 (Wave 3, The Stage): the five statuses as the
 * mockup's EXPRESSIVE TOGGLE GROUP — the picked status
 * expands into a wide filled pill carrying its icon AND its
 * full name; the other four stand as round icon toggles,
 * each with its full name set beneath it. Five statuses, all
 * labelled, nothing clipped, nothing scrolled (the 121
 * segmented row overflowed the screen — conviction §3.3).
 * Tap-again-clear is the caller's behaviour, preserved. */
@OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)
@Composable
private fun M3StatusToggleGroup(
    current: ReadingStatus,
    onPick: (ReadingStatus) -> Unit
) {
    val statuses = listOf(
        Triple(ReadingStatus.READING, "Reading", Icons.Filled.PlayCircle),
        Triple(ReadingStatus.ON_HOLD, "On hold", Icons.Filled.PauseCircle),
        Triple(
            ReadingStatus.PLAN_TO_READ, "Plan to read",
            Icons.Filled.Bookmark
        ),
        Triple(
            ReadingStatus.COMPLETED, "Completed",
            Icons.Filled.CheckCircle
        ),
        Triple(ReadingStatus.DROPPED, "Dropped", Icons.Filled.Cancel)
    )
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top
    ) {
        statuses.forEach { (status, label, icon) ->
            val picked = current == status
            Column(
                modifier = if (picked) {
                    Modifier.weight(1f)
                } else {
                    Modifier.width(52.dp)
                },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (picked) {
                    ToggleButton(
                        checked = true,
                        onCheckedChange = { onPick(status) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        colors = ToggleButtonDefaults.colors(
                            checkedContainerColor =
                                MaterialTheme.colorScheme.primary,
                            checkedContentColor =
                                MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            modifier = Modifier.size(21.dp)
                        )
                        Text(
                            label,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(start = 8.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else {
                    ToggleButton(
                        checked = false,
                        onCheckedChange = { onPick(status) },
                        modifier = Modifier.size(52.dp),
                        shapes = ToggleButtonShapes(
                            shape = CircleShape,
                            pressedShape = CircleShape,
                            checkedShape = CircleShape
                        ),
                        colors = ToggleButtonDefaults.colors(
                            containerColor = Color.Transparent,
                            contentColor =
                                MaterialTheme.colorScheme
                                    .onSurfaceVariant
                        ),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            MaterialTheme.colorScheme.outline
                        ),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Icon(
                            icon,
                            contentDescription = label,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Text(
                    label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (picked) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** R8 chrome (code 121): the SMALL top app bar on the
 * content-colour band — its container is the cover Content
 * scheme's `surfaceContainer` (BookDetailTheme provides that
 * scheme to this subtree when the cover-colour knob is on;
 * otherwise the app scheme's own tone). Trailing: the
 * favourite toggle, share, and the overflow menu carrying the
 * page's source/export doors. */
@OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)
@Composable
private fun M3BookChrome(
    title: String?,
    favourite: Boolean,
    showActions: Boolean,
    isSourceBook: Boolean,
    onBack: () -> Unit,
    onToggleFavourite: () -> Unit,
    onShare: () -> Unit,
    onRefresh: () -> Unit,
    onExportEpub: () -> Unit,
    onExportCbz: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    TopAppBar(
        title = {
            Text(
                title ?: "Book Details",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back"
                )
            }
        },
        actions = {
            if (showActions) {
                IconButton(onClick = onToggleFavourite) {
                    Icon(
                        if (favourite) {
                            Icons.Filled.Bookmark
                        } else {
                            Icons.Filled.BookmarkBorder
                        },
                        contentDescription = if (favourite) {
                            "Remove from Favourites"
                        } else {
                            "Add to Favourites"
                        },
                        tint = if (favourite) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                IconButton(onClick = onShare) {
                    Icon(
                        Icons.Filled.Share,
                        contentDescription = "Share book"
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = "More"
                        )
                    }
                    DropdownMenu(
                        expanded = menuOpen,
                        onDismissRequest = { menuOpen = false }
                    ) {
                        if (isSourceBook) {
                            DropdownMenuItem(
                                text = { Text("Refresh chapters") },
                                onClick = {
                                    menuOpen = false
                                    onRefresh()
                                }
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Export as EPUB") },
                            onClick = {
                                menuOpen = false
                                onExportEpub()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Export as CBZ") },
                            onClick = {
                                menuOpen = false
                                onExportCbz()
                            }
                        )
                    }
                }
            }
        },
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor =
                MaterialTheme.colorScheme.surfaceContainer,
            scrolledContainerColor =
                MaterialTheme.colorScheme.surfaceContainer
        )
    )
}

/** The hero cover in either M3 header form: the book's local
 * cover file, else its cover URL, else the generated
 * placeholder — the shipped hero's own fallback order, with
 * the generated cover as the loading and error content too. */
@Composable
private fun M3BookCover(
    book: app.xreader.data.db.Book,
    coverFile: (String?) -> File?,
    modifier: Modifier = Modifier
) {
    val file = coverFile(book.coverPath)
    when {
        file != null && file.exists() -> {
            coil.compose.SubcomposeAsyncImage(
                model = file,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier,
                loading = {
                    app.xreader.ui.library.PlaceholderCover(
                        title = book.title,
                        author = book.author,
                        modifier = Modifier.fillMaxSize()
                    )
                },
                error = {
                    app.xreader.ui.library.PlaceholderCover(
                        title = book.title,
                        author = book.author,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            )
        }
        !book.coverUrl.isNullOrBlank() -> {
            coil.compose.SubcomposeAsyncImage(
                model = book.coverUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = modifier,
                loading = {
                    app.xreader.ui.library.PlaceholderCover(
                        title = book.title,
                        author = book.author,
                        modifier = Modifier.fillMaxSize()
                    )
                },
                error = {
                    app.xreader.ui.library.PlaceholderCover(
                        title = book.title,
                        author = book.author,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            )
        }
        else -> {
            app.xreader.ui.library.PlaceholderCover(
                title = book.title,
                author = book.author,
                modifier = modifier
            )
        }
    }
}

/** Code 122 (Wave 3): THE STAGE — the M3 book page's hero,
 * a 100% copy of DESIGN-M3-BOOKPAGE-V2 option B
 * (bookpage-v2-b.html). The book is PRESENTED, not filed: a
 * full-bleed stage panel on the cover's own Content scheme
 * (BookDetailTheme provides that scheme to this subtree
 * when the cover-colour knob is on; otherwise the app
 * scheme's tones), lit from above, with the cover at
 * 196×278 centre stage, the kicker, the title beneath it in
 * emphasized headline type, the publisher line and the
 * centred assist chips — and at the stage's foot the
 * full-width Continue button with the progress line and the
 * wavy progress under it. The stage bleeds to the page
 * edges: it cancels the LazyColumn's 20dp side padding and
 * the 4dp top padding, and carries the column's 20dp item
 * spacing inside its own bottom padding. Below the stage
 * the document runs in the page's normal flow (the actions
 * live in [M3StageActions], in the CTA item under the
 * stage). The Continue/read state machine is the shipped
 * one — a blocked or still-finding read renders the honest
 * pill, never a live button. */
@OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)
@Composable
private fun M3BookStage(
    book: app.xreader.data.db.Book,
    state: BookDetailUiState,
    coverFile: (String?) -> File?,
    kicker: String,
    continuePlaceLabel: String,
    bookPercent: Int,
    remainingLabel: String?,
    onRead: () -> Unit,
    onRefresh: () -> Unit
) {
    val stageContainer = MaterialTheme.colorScheme.surfaceContainer
    val stageOn = MaterialTheme.colorScheme.onSurface
    val stageOnVariant = MaterialTheme.colorScheme.onSurfaceVariant
    val stageAccent = MaterialTheme.colorScheme.primary
    Column(
        Modifier
            // Full bleed: the item slot is the column's padded
            // content width (20dp sides, 4dp top), so the stage
            // measures itself at slot+40dp wide, reports its
            // height 4dp shorter, and places itself over the
            // padding on both axes — the panel touches both
            // screen edges and the bar above it.
            .layout { measurable, constraints ->
                val bleedX = 20.dp.roundToPx()
                val bleedTop = 4.dp.roundToPx()
                val fullWidth = constraints.maxWidth + bleedX * 2
                val placeable = measurable.measure(
                    constraints.copy(
                        minWidth = fullWidth,
                        maxWidth = fullWidth
                    )
                )
                layout(fullWidth, placeable.height - bleedTop) {
                    placeable.placeRelative(-bleedX, -bleedTop)
                }
            }
            .background(
                Brush.verticalGradient(
                    listOf(
                        stageContainer,
                        MaterialTheme.colorScheme.surfaceContainerLow
                    )
                )
            )
            .padding(start = 24.dp, end = 24.dp, top = 20.dp, bottom = 6.dp),
        // (bottom 6 + the closing 20dp spacer inside = the
        // mockup's 26dp stage foot padding.)
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        M3BookCover(
            book = book,
            coverFile = coverFile,
            modifier = Modifier
                .size(width = 196.dp, height = 278.dp)
                .clip(RoundedCornerShape(24.dp))
        )
        Text(
            kicker.uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = stageAccent,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 22.dp)
        )
        Text(
            book.title,
            style = MaterialTheme.typography.headlineMediumEmphasized,
            color = stageOn,
            textAlign = TextAlign.Center,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 7.dp, start = 8.dp, end = 8.dp)
        )
        if (book.author.isNotBlank()) {
            Text(
                book.author,
                style = MaterialTheme.typography.bodyMedium,
                color = stageOnVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 7.dp)
            )
        }
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(
                8.dp, Alignment.CenterHorizontally
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 15.dp)
        ) {
            AssistChip(
                onClick = {},
                label = { Text(book.localFormat.name) }
            )
            AssistChip(
                onClick = {},
                label = {
                    Text(
                        "${maxOf(book.totalChapters, state.chapters.size)} chapters"
                    )
                }
            )
            AssistChip(
                onClick = {},
                label = {
                    Text(
                        if (
                            book.sourceType ==
                            app.xreader.data.db.SourceType.LOCAL_FILE
                        ) {
                            "Local file"
                        } else {
                            "Source book"
                        }
                    )
                }
            )
            if (state.providerName.isNotBlank() &&
                book.sourceType ==
                app.xreader.data.db.SourceType.EXTENSION
            ) {
                AssistChip(
                    onClick = {},
                    label = { Text(state.providerName) }
                )
            }
        }
        // The stage's foot: the read state machine. The live
        // form is the full-width Continue (fix b: it owns the
        // whole stage width, its label is never starved by a
        // group measure and never clipped without ellipsis).
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when {
                state.readCtaState ==
                    ReadCtaState.CHAPTERS_UNAVAILABLE -> {
                    ChaptersUnavailablePill(
                        reason = state.readBlockedReason!!
                    )
                }
                state.readCtaState ==
                    ReadCtaState.FINDING_CHAPTERS -> {
                    ChaptersUnavailablePill(
                        title = "Finding chapters…",
                        reason = when {
                            state.challengePending ->
                                "Waiting for the site's check…"
                            state.chaptersStalled ->
                                "Still finding — this source is slow"
                            else ->
                                "The chapter list is still loading " +
                                    "from the source."
                        }
                    )
                    if (state.chaptersStalled &&
                        !state.challengePending
                    ) {
                        TextButton(
                            onClick = onRefresh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Retry")
                        }
                    }
                }
                state.readBlockedReason != null -> {
                    ChaptersUnavailablePill(
                        reason = state.readBlockedReason!!
                    )
                }
                else -> {
                    Button(
                        onClick = onRead,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(ButtonDefaults.LargeContainerHeight),
                        shapes = ButtonDefaults.shapesFor(
                            ButtonDefaults.LargeContainerHeight
                        ),
                        contentPadding = ButtonDefaults.contentPaddingFor(
                            ButtonDefaults.LargeContainerHeight,
                            hasStartIcon = true
                        )
                    ) {
                        Icon(
                            Icons.Filled.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(
                                ButtonDefaults.iconSizeFor(
                                    ButtonDefaults.LargeContainerHeight
                                )
                            )
                        )
                        Text(
                            if (state.progress == null) {
                                "Start reading"
                            } else {
                                // Fix (b)+(c): the FULL label,
                                // carrying the RESOLVED
                                // chapter's own place — never
                                // position+1, never clipped.
                                "Continue · $continuePlaceLabel · $bookPercent%"
                            },
                            style = ButtonDefaults.textStyleFor(
                                ButtonDefaults.LargeContainerHeight
                            ),
                            modifier = Modifier.padding(
                                start = ButtonDefaults.iconSpacingFor(
                                    ButtonDefaults.LargeContainerHeight
                                )
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            continuePlaceLabel +
                                if (
                                    book.localFormat ==
                                    app.xreader.data.db.BookFormat.PDF
                                ) {
                                    ""
                                } else {
                                    " of ${state.chapters.size}"
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = stageOnVariant
                        )
                        Spacer(Modifier.weight(1f))
                        remainingLabel?.let { label ->
                            Text(
                                label,
                                style = MaterialTheme.typography.bodySmall,
                                color = stageOnVariant
                            )
                        }
                    }
                    LinearWavyProgressIndicator(
                        progress = { bookPercent / 100f },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        // The stage ends at the wavy progress (mockup: the
        // panel's own 26dp bottom padding); the document —
        // action row, doors, Status — runs below it in the
        // page's own items, starting with the CTA item's
        // M3StageActions.
        Spacer(Modifier.height(20.dp))
    }
}

/** Code 122 (Wave 3): the document's first block under the
 * Stage — the mockup's labelled action row (Download ·
 * Favourite · Share, every one icon + word; Favourite is a
 * LABELLED toggle, never a bare icon), the Catch me up /
 * Lore tonal door pair, Refresh for source books, and the
 * visible Remove door. Share has no callback of its own: it
 * builds the same share intent the chrome's Share action
 * builds, from the book it is given. */
@OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class
)
@Composable
private fun M3StageActions(
    state: BookDetailUiState,
    book: app.xreader.data.db.Book,
    onToggleFavourite: () -> Unit,
    onOpenDownloadSheet: () -> Unit,
    onDownloadChoice: (BookDownloadChoice) -> Unit,
    onDownloadThisChapter: () -> Unit,
    onCatchUp: () -> Unit,
    onOpenLore: () -> Unit,
    onRefresh: () -> Unit,
    onRequestRemove: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Column(
        modifier,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // ButtonGroup banned until material3 >= 1.6.0
        // (1.5.0 overflow-measure crash): a plain Row of
        // weighted actions carries the same three doors —
        // Download · Favourite · Share — in the same order.
        // (The group's press-width animation on Favourite
        // was a ButtonGroupScope-only modifier and has no
        // Row equivalent; the toggle itself is unchanged.)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            M3DownloadSplit(
                state = state,
                onOpenDownloadSheet = onOpenDownloadSheet,
                onDownloadChoice = onDownloadChoice,
                onDownloadThisChapter = onDownloadThisChapter,
                modifier = Modifier.weight(1f)
            )
            val favInteraction = remember {
                androidx.compose.foundation.interaction
                    .MutableInteractionSource()
            }
            ToggleButton(
                checked = state.favourite,
                onCheckedChange = { onToggleFavourite() },
                modifier = Modifier
                    .weight(1f)
                    .height(ButtonDefaults.MediumContainerHeight),
                interactionSource = favInteraction,
                shapes = ToggleButtonDefaults.shapesFor(
                    ButtonDefaults.MediumContainerHeight
                ),
                colors = ToggleButtonDefaults.colors(
                    containerColor =
                        MaterialTheme.colorScheme
                            .surfaceContainer,
                    contentColor =
                        MaterialTheme.colorScheme.onSurface,
                    checkedContainerColor =
                        MaterialTheme.colorScheme
                            .primaryContainer,
                    checkedContentColor =
                        MaterialTheme.colorScheme
                            .onPrimaryContainer
                )
            ) {
                Icon(
                    if (state.favourite) {
                        Icons.Filled.Bookmark
                    } else {
                        Icons.Filled.BookmarkBorder
                    },
                    contentDescription = null,
                    modifier = Modifier.size(
                        ButtonDefaults.iconSizeFor(
                            ButtonDefaults.MediumContainerHeight
                        )
                    )
                )
                Text(
                    "Favourite",
                    modifier = Modifier.padding(
                        start = ButtonDefaults.iconSpacingFor(
                            ButtonDefaults.MediumContainerHeight
                        )
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalButton(
                onClick = {
                    val intent = android.content.Intent(
                        android.content.Intent.ACTION_SEND
                    ).apply {
                        type = "text/plain"
                        putExtra(
                            android.content.Intent.EXTRA_TEXT,
                            listOfNotNull(
                                book.title,
                                book.author.takeIf {
                                    it.isNotBlank()
                                }
                            ).joinToString(" — ")
                        )
                    }
                    runCatching {
                        context.startActivity(
                            android.content.Intent
                                .createChooser(
                                    intent, "Share book"
                                )
                        )
                    }
                },
                modifier = Modifier
                    .weight(1f)
                    .height(ButtonDefaults.MediumContainerHeight),
                shapes = ButtonDefaults.shapesFor(
                    ButtonDefaults.MediumContainerHeight
                ),
                contentPadding = ButtonDefaults.contentPaddingFor(
                    ButtonDefaults.MediumContainerHeight,
                    hasStartIcon = true
                )
            ) {
                Icon(
                    Icons.Filled.Share,
                    contentDescription = null,
                    modifier = Modifier.size(
                        ButtonDefaults.iconSizeFor(
                            ButtonDefaults.MediumContainerHeight
                        )
                    )
                )
                Text(
                    "Share",
                    modifier = Modifier.padding(
                        start = ButtonDefaults.iconSpacingFor(
                            ButtonDefaults.MediumContainerHeight
                        )
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(
                onClick = onCatchUp,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor =
                        MaterialTheme.colorScheme.tertiaryContainer,
                    contentColor =
                        MaterialTheme.colorScheme.onTertiaryContainer
                )
            ) {
                Icon(
                    Icons.Filled.History,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    "Catch me up",
                    modifier = Modifier.padding(start = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalButton(
                onClick = onOpenLore,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor =
                        MaterialTheme.colorScheme.secondaryContainer,
                    contentColor =
                        MaterialTheme.colorScheme.onSecondaryContainer
                )
            ) {
                Icon(
                    Icons.Filled.MenuBook,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    "Lore",
                    modifier = Modifier.padding(start = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (book.sourceType ==
            app.xreader.data.db.SourceType.EXTENSION
        ) {
            OutlinedButton(
                onClick = onRefresh,
                enabled = !state.chaptersLoading,
                modifier = Modifier.fillMaxWidth()
            ) {
                if (state.chaptersLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Text(
                    if (state.chaptersLoading) {
                        "Refreshing…"
                    } else {
                        "Refresh — get new chapters from the source"
                    },
                    modifier = Modifier.padding(start = 6.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (book.inLibrary) {
            // The Stage's Remove door: an error-role TEXT
            // button; it opens the shared confirmRemove
            // dialog (BookCleanupActions hosts it).
            TextButton(
                onClick = onRequestRemove,
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = MaterialTheme.colorScheme.error
                )
            ) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    "Remove from library",
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
            Text(
                "Takes it out of your library — your place, " +
                    "bookmarks and downloads are kept",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** R8's Download split button (tonal, medium — addendum A4):
 * the leading button opens the shipped download-choices
 * sheet; the trailing chevron opens a menu carrying the
 * sheet's own three choices, counted by the same
 * BookDownloadRanges the sheet uses, so the two can never
 * disagree. When nothing is left to download it renders the
 * honest "On device" state instead, exactly as the shipped
 * tile does. */
@Composable
private fun M3DownloadSplit(
    state: BookDetailUiState,
    onOpenDownloadSheet: () -> Unit,
    onDownloadChoice: (BookDownloadChoice) -> Unit,
    onDownloadThisChapter: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (!state.hasUndownloadedChapters) {
        FilledTonalButton(
            onClick = {},
            enabled = false,
            modifier = modifier.height(
                ButtonDefaults.MediumContainerHeight
            ),
            shapes = ButtonDefaults.shapesFor(
                ButtonDefaults.MediumContainerHeight
            ),
            contentPadding = ButtonDefaults.contentPaddingFor(
                ButtonDefaults.MediumContainerHeight,
                hasStartIcon = true
            )
        ) {
            Icon(
                Icons.Filled.CheckCircle,
                contentDescription = null,
                modifier = Modifier.size(
                    ButtonDefaults.iconSizeFor(
                        ButtonDefaults.MediumContainerHeight
                    )
                )
            )
            Text(
                "On device",
                modifier = Modifier.padding(
                    start = ButtonDefaults.iconSpacingFor(
                        ButtonDefaults.MediumContainerHeight
                    )
                )
            )
        }
        return
    }
    var menuOpen by remember { mutableStateOf(false) }
    Box(modifier) {
        SplitButtonLayout(
            leadingButton = {
                SplitButtonDefaults.TonalLeadingButton(
                    // R8: the main segment downloads ALL.
                    onClick = {
                        onDownloadChoice(BookDownloadChoice.ALL)
                    },
                    shapes = SplitButtonDefaults
                        .leadingButtonShapesFor(
                            SplitButtonDefaults.MediumContainerHeight
                        ),
                    contentPadding = SplitButtonDefaults
                        .leadingButtonContentPaddingFor(
                            SplitButtonDefaults.MediumContainerHeight
                        )
                ) {
                    Icon(
                        Icons.Filled.Download,
                        contentDescription = null,
                        modifier = Modifier.size(
                            ButtonDefaults.iconSizeFor(
                                ButtonDefaults.MediumContainerHeight
                            )
                        )
                    )
                    Text(
                        "Download",
                        modifier = Modifier.padding(
                            start = ButtonDefaults.iconSpacingFor(
                                ButtonDefaults.MediumContainerHeight
                            )
                        )
                    )
                }
            },
            trailingButton = {
                SplitButtonDefaults.TonalTrailingButton(
                    checked = menuOpen,
                    onCheckedChange = { menuOpen = it },
                    shapes = SplitButtonDefaults
                        .trailingButtonShapesFor(
                            SplitButtonDefaults.MediumContainerHeight
                        ),
                    contentPadding = SplitButtonDefaults
                        .trailingButtonContentPaddingFor(
                            SplitButtonDefaults.MediumContainerHeight
                        )
                ) {
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        contentDescription = "Download choices"
                    )
                }
            }
        )
        DropdownMenu(
            expanded = menuOpen,
            onDismissRequest = { menuOpen = false }
        ) {
            val counts = BookDownloadRanges.counts(state.chapters)
            DropdownMenuItem(
                text = {
                    Text(
                        "Whole book — " +
                            "${counts[BookDownloadChoice.ALL] ?: 0} chapters"
                    )
                },
                enabled = (counts[BookDownloadChoice.ALL] ?: 0) > 0,
                onClick = {
                    menuOpen = false
                    onDownloadChoice(BookDownloadChoice.ALL)
                }
            )
            DropdownMenuItem(
                text = { Text("This chapter") },
                enabled = state.continueChapterIndex >= 0 &&
                    state.chapters.isNotEmpty(),
                onClick = {
                    menuOpen = false
                    onDownloadThisChapter()
                }
            )
            DropdownMenuItem(
                text = { Text("Range…") },
                onClick = {
                    menuOpen = false
                    onOpenDownloadSheet()
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        "Next ${BookDownloadRanges.NEXT_COUNT} — " +
                            "${counts[BookDownloadChoice.NEXT_10] ?: 0} chapters"
                    )
                },
                enabled = (counts[BookDownloadChoice.NEXT_10] ?: 0) > 0,
                onClick = {
                    menuOpen = false
                    onDownloadChoice(BookDownloadChoice.NEXT_10)
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        "Up to the latest unread — " +
                            "${counts[BookDownloadChoice.UP_TO_LATEST_UNREAD] ?: 0} chapters"
                    )
                },
                enabled =
                    (counts[BookDownloadChoice.UP_TO_LATEST_UNREAD]
                        ?: 0) > 0,
                onClick = {
                    menuOpen = false
                    onDownloadChoice(
                        BookDownloadChoice.UP_TO_LATEST_UNREAD
                    )
                }
            )
        }
    }
}


/** The encoding choices the MR-6 Item 5 door offers (Moon+'s
 * candidate family; Auto is the detector's own pick). */
internal val ENCODING_CHOICES: List<String> = listOf(
    "UTF-8", "UTF-16LE", "UTF-16BE", "GBK", "Big5",
    "Shift_JIS", "EUC-KR", "windows-1252"
)

/**
 * MR-6 Item 5: the per-book encoding door, shared by both book
 * faces (parity — one section, rendered by the Nocturne page and
 * the Material 3 page alike). Picking a charset re-decodes and
 * re-detects the book in place; the file-gone rule disables the
 * chips and says so in plain words.
 */
@Composable
internal fun EncodingDoorSection(
    door: EncodingDoorState,
    onPick: (String?) -> Unit,
    onDismissNote: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Text(
            "Text encoding",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(4.dp))
        Text(
            when {
                !door.available ->
                    "Source file unavailable — re-import to change encoding."
                door.current != null ->
                    "Using ${door.current} — your choice for this book."
                door.detected != null ->
                    "Auto — detected ${door.detected}."
                else -> "Auto."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (door.available && door.alsoPossible.isNotEmpty()) {
            Spacer(Modifier.height(2.dp))
            Text(
                "Also possible: ${door.alsoPossible.joinToString(" · ")}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (door.available) {
            Spacer(Modifier.height(8.dp))
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = door.current == null,
                    enabled = !door.busy,
                    onClick = { onPick(null) },
                    label = { Text("Auto") }
                )
                for (choice in ENCODING_CHOICES) {
                    FilterChip(
                        selected = door.current == choice,
                        enabled = !door.busy,
                        onClick = { onPick(choice) },
                        label = { Text(choice) }
                    )
                }
            }
            if (door.busy) {
                Spacer(Modifier.height(8.dp))
                Text(
                    "Re-reading the book with the new encoding…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (door.note != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                door.note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clickable { onDismissNote() }
            )
        }
    }
}
