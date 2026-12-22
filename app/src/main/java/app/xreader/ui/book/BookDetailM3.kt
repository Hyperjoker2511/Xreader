// Code map: Material 3 book-detail layout (split from BookDetailScreen.kt, verbatim move).
// Owns the Material 3 forms of Book Details; Nocturne rendering untouched.
// Behaviour-preserving cleanup only — see CODEMAP.md and CONSTRAINTS.md.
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


// Code 120 completion — this page's Material 3 layout
// (DESIGN-M3 §2.5 R8 + addendum A4/M1). The three composables
// below render ONLY on the Material 3 branches in
// BookDetailScreen (BookDetailScreen.kt); the Nocturne
// design never calls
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
internal fun M3StatusToggleGroup(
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
internal fun M3BookChrome(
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
internal fun M3BookStage(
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
internal fun M3StageActions(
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
