package app.xreader.ui.reader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Translate
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.xreader.data.prefs.M3ReaderChrome

/**
 * The Material 3 reader chrome — Dec-7 update (§B declutter,
 * Goldfish C-11…C-14 + the owner's Q4 answer):
 *
 *  - The page is bare while reading. On the centre tap the
 *    chrome is exactly three pieces:
 *    1. a slim top strip — Back · the chapter title on ONE
 *       line · Bookmark. No overflow ⋮ (its Go-to-chapter is
 *       the Chapters sheet's new jump field, its Book page
 *       door is a long-press on this title plus the Chapters
 *       sheet header, and its Share was a duplicate of the
 *       book page's share — the payload was the book title as
 *       plain text, which the book page's share covers with
 *       title + author — so the duplicate door is removed);
 *    2. one slim seek strip — Previous chapter · slider ·
 *       Next chapter, with ONE quiet position line
 *       ("Chapter n of N · %"); the PDF page chip and the PDF
 *       mode tile ride its right end, as before. The old
 *       separate progress pill is deleted; the time estimates
 *       moved into the Chapters sheet header and the Listen
 *       sheet;
 *    3. one floating dock of FIVE labelled actions —
 *       Chapters · Translate · Listen · Ask AI · Settings
 *       (Ask AI keeps its dock seat per the owner's Q4 answer;
 *       Focus is the one tile that moved, into the settings
 *       sheet's Options tab; in-book Search likewise lives
 *       behind the Options tab's "Search in this book" door).
 *  - CBZ page world: the text doors stay away (no text to
 *    serve them) — the dock carries Settings alone, as the
 *    shipped gating had it.
 *  - Chrome appears/vanishes with the page tap (the host owns
 *    [visible]) and moves on effect specs only.
 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalMaterial3ExpressiveApi::class,
    ExperimentalFoundationApi::class
)
@Composable
fun M3ReaderChromeBar(
    visible: Boolean,
    @Suppress("UNUSED_PARAMETER") chromeStyle: M3ReaderChrome,
    bookTitle: String,
    chapterTitle: String,
    chapterIndex: Int,
    chapterCount: Int,
    chapterOwnNumber: Float? = null,
    bookFraction: Float,
    bookmarked: Boolean,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onBack: () -> Unit,
    onToggleBookmark: () -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onOpenToc: () -> Unit,
    onOpenListen: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenAi: () -> Unit,
    /** §B/C-13: the dock's Translate door — whole-chapter
     * translation through the existing chapter-translate
     * pipeline, wired by the host. */
    onOpenTranslate: () -> Unit = {},
    pdfPageLabel: String? = null,
    pdfModeLabel: String? = null,
    onTogglePdfMode: () -> Unit = {},
    cbzPageLabel: String? = null,
    /** Tapping the PDF page chip (on the seek strip's right
     * end) opens the page grid sheet. */
    onOpenPageGrid: (() -> Unit)? = null,
    /** The Book page door: a long-press on the top strip's
     * title (and the Chapters sheet header). Null = the host
     * supplies no door and the long-press does nothing. */
    onOpenBookPage: (() -> Unit)? = null,
    onTopBarHeight: (Int) -> Unit = {},
    onBottomBarHeight: (Int) -> Unit = {}
) {
    val effects = MaterialTheme.motionScheme.defaultEffectsSpec<Float>()
    val effectsOffset =
        MaterialTheme.motionScheme.defaultEffectsSpec<androidx.compose.ui.unit.IntOffset>()
    val positionLine = buildString {
        when {
            pdfPageLabel != null -> append(pdfPageLabel)
            cbzPageLabel != null -> append(cbzPageLabel)
            else -> append(
                ReaderCounters.footerLine(
                    chapterIndex, chapterCount, chapterOwnNumber
                )
            )
        }
        append(" · ${(bookFraction * 100).toInt()}%")
    }
    Column(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(effects) + slideInVertically(effectsOffset) { -it / 2 },
            exit = fadeOut(effects) + slideOutVertically(effectsOffset) { -it / 2 }
        ) {
            TopAppBar(
                title = {
                    // One line only: the chapter title. The book
                    // title lives in the Chapters sheet header;
                    // a long-press here is the second Book page
                    // door (§B row 14).
                    Box(
                        Modifier.combinedClickable(
                            onClick = {},
                            onLongClick = { onOpenBookPage?.invoke() }
                        )
                    ) {
                        Text(
                            chapterTitle.ifBlank { bookTitle },
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                },
                actions = {
                    if (cbzPageLabel == null) {
                        IconButton(onClick = onToggleBookmark) {
                            Icon(
                                if (bookmarked) Icons.Filled.Bookmark
                                else Icons.Filled.BookmarkBorder,
                                if (bookmarked) "Remove bookmark" else "Bookmark here",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    scrolledContainerColor =
                        MaterialTheme.colorScheme.surfaceContainer
                ),
                modifier = Modifier.onSizeChanged { onTopBarHeight(it.height) }
            )
        }
        Spacer(Modifier.weight(1f))
        AnimatedVisibility(
            visible = visible,
            enter = fadeIn(effects) + slideInVertically(effectsOffset) { it / 2 },
            exit = fadeOut(effects) + slideOutVertically(effectsOffset) { it / 2 }
        ) {
            app.xreader.ui.common.M3AdaptiveContainer(maxWidth = 720.dp) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .onSizeChanged { onBottomBarHeight(it.height) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // The seek strip: prev · (quiet line + slider) ·
                // next, with the PDF page chip / mode tile on
                // its right end.
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onPreviousChapter,
                            enabled = hasPrevious
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                "Previous chapter"
                            )
                        }
                        M3SeekColumn(
                            positionLine = positionLine,
                            bookFraction = bookFraction,
                            onSeekFraction = onSeekFraction,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onNextChapter, enabled = hasNext) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowForward,
                                "Next chapter"
                            )
                        }
                        if (pdfPageLabel != null) {
                            AssistChip(
                                onClick = { onOpenPageGrid?.invoke() },
                                label = { Text(pdfPageLabel) }
                            )
                        }
                        if (pdfModeLabel != null) {
                            IconButton(onClick = onTogglePdfMode) {
                                Icon(Icons.Filled.Description, pdfModeLabel)
                            }
                        }
                    }
                }
                // The five-action dock.
                Surface(
                    shape = MaterialTheme.shapes.extraLarge,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (cbzPageLabel == null) {
                            M3DockAction(
                                icon = Icons.Filled.List,
                                label = "Chapters",
                                onClick = onOpenToc,
                                modifier = Modifier.weight(1f)
                            )
                            M3DockAction(
                                icon = Icons.Filled.Translate,
                                label = "Translate",
                                onClick = onOpenTranslate,
                                modifier = Modifier.weight(1f)
                            )
                            M3DockAction(
                                icon = Icons.Filled.Headphones,
                                label = "Listen",
                                onClick = onOpenListen,
                                modifier = Modifier.weight(1f)
                            )
                            M3DockAction(
                                icon = Icons.Filled.AutoAwesome,
                                label = "Ask AI",
                                onClick = onOpenAi,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        M3DockAction(
                            icon = Icons.Filled.Settings,
                            label = "Settings",
                            onClick = onOpenSettings,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            }
        }
    }
}

/** The seek strip's middle: the ONE quiet position line
 * (labelMedium, tabular figures) over the stock slider — drag
 * previews, the jump lands on release (the shipped contract). */
@Composable
private fun M3SeekColumn(
    positionLine: String,
    bookFraction: Float,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var sliderFraction by remember { mutableStateOf(bookFraction) }
    var sliderDragging by remember { mutableStateOf(false) }
    LaunchedEffect(bookFraction) {
        if (!sliderDragging) sliderFraction = bookFraction
    }
    Column(modifier) {
        Text(
            positionLine,
            style = TextStyle(
                fontSize = MaterialTheme.typography.labelMedium.fontSize,
                lineHeight = MaterialTheme.typography.labelMedium.lineHeight,
                letterSpacing = MaterialTheme.typography.labelMedium.letterSpacing,
                fontFeatureSettings = "tnum"
            ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        Slider(
            value = sliderFraction,
            onValueChange = {
                sliderDragging = true
                sliderFraction = it
            },
            onValueChangeFinished = {
                sliderDragging = false
                onSeekFraction(sliderFraction)
            },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** One labelled dock action: icon over a small label — the
 * owner's plain-words rule (a dock tile says what it is). */
@Composable
private fun M3DockAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = MaterialTheme.shapes.large,
        color = androidx.compose.ui.graphics.Color.Transparent,
        contentColor = MaterialTheme.colorScheme.onSurface,
        onClick = onClick,
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp)
        ) {
            Icon(icon, label)
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
