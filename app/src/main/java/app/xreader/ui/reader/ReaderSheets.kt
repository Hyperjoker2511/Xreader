package app.xreader.ui.reader

// Code map: Reader sheets. Owns: in-reader option sheets. Must never break: per-book settings stay per-book, progress never lost.
import app.xreader.ui.theme.aiAccentColor
import app.xreader.ui.theme.errorTextColor
import app.xreader.ui.theme.primaryTextColor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.FindReplace
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.xreader.ui.localreader.toggledNight
import app.xreader.ui.localreader.withFilter
import app.xreader.data.db.Bookmark
import app.xreader.data.db.Chapter
import app.xreader.data.db.Highlight
import app.xreader.data.reader.EyeModelState
import app.xreader.data.reader.OverlayPlayer
import app.xreader.data.reader.ReadAloudController
import app.xreader.domain.reader.EyeState
import app.xreader.domain.reader.PageTurnOverride
import app.xreader.domain.reader.TermPair
import app.xreader.domain.reader.PageTurnTier
import app.xreader.domain.reader.ReaderAlignment
import app.xreader.domain.reader.ReaderFontChoice
import app.xreader.domain.reader.ReaderConfig
import app.xreader.domain.reader.ReaderMode
import app.xreader.domain.reader.SleepMode
import app.xreader.domain.reader.Soundscape
import app.xreader.ui.common.CHAPTER_RANGE_SIZE
import app.xreader.ui.common.CHAPTER_RANGE_THRESHOLD
import app.xreader.ui.common.ChapterRangeBar
import app.xreader.ui.common.ElasticSlider
import app.xreader.ui.common.NocturneChip
import app.xreader.ui.common.NocturneSwitch
import app.xreader.ui.common.PrimaryPill
import app.xreader.ui.common.RowItem
import app.xreader.ui.common.SectionHeader
import app.xreader.domain.reader.PagedDirection
import app.xreader.domain.reader.TapZoneLayout
import kotlinx.coroutines.launch
import app.xreader.ui.theme.Contrast
import app.xreader.ui.theme.ReaderPalettes
import app.xreader.ui.theme.maxContrast
import kotlin.math.roundToInt

// ---------------------------------------------------------------------------
// Settings (PLAN §2.4 #8): every control writes through ReaderPrefs and
// re-renders the reader behind the sheet — the preview is the book itself.
// ---------------------------------------------------------------------------

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ReaderSettingsSheet(
    config: ReaderConfig,
    effectiveTier: PageTurnTier,
    userFonts: List<String>,
    eyeState: EyeState,
    eyeMessage: String?,
    eyeModelState: EyeModelState = EyeModelState.UNKNOWN,
    onUpdate: ((ReaderConfig) -> ReaderConfig) -> Unit,
    onImportFont: () -> Unit,
    /** v1.0.1: jumps to the Customise screen's reader part. */
    onOpenCustomise: () -> Unit = {},
    /** v1.0.2 (R18): "This book / All books" scope for colours &
     * text size; the rest of the sheet is global by design. */
    settingsScope: ReaderSettingsScope = ReaderSettingsScope.ALL_BOOKS,
    onScopeChange: (ReaderSettingsScope) -> Unit = {},
    hasBookOverride: Boolean = false,
    onClearBookOverride: () -> Unit = {},
    /** v1.0.2 (sweep): save a word from this chapter to
     * "Words I'm learning". */
    onSaveWord: (String) -> Unit = {},
    /** P0 (Reader Terms): this book's own term pairs — the
     * index row shows their count. Patch 11: the pairs
     * themselves live on their own full PAGE now (the owner's
     * anti-clutter word); the sheet keeps only the door, and
     * [onOpenBookTerms] opens that page. Display-only: the
     * book's own text is never changed. */
    bookTerms: List<TermPair> = emptyList(),
    onOpenBookTerms: () -> Unit = {},
    /** Dec-7 update (§B/§C): the Options tab's doors — Search in
     * this book (C-11: opens BookSearchSheet, the full-text
     * search), Ask AI (the full page), Focus (its own sheet) and
     * Listen (its own sheet; speech rate's home, C-15). */
    onOpenSearchInBook: () -> Unit = {},
    onOpenAskAi: () -> Unit = {},
    onOpenFocus: () -> Unit = {},
    onOpenListenSheet: () -> Unit = {},
    /** Dec-7 update (§C, C-16): the plate colour filter — a
     * per-book EPUB plate choice (LocalReaderPrefs), shown in
     * the Theme tab only when the host passes a value (prepared
     * EPUBs). NOT ReaderConfig.imageMode — that manga reading
     * mode lives in Layout's manga set. */
    plateFilter: app.xreader.ui.localreader.EpubPlateFilter? = null,
    onPlateFilterChange: (app.xreader.ui.localreader.EpubPlateFilter) -> Unit = {},
    /** Nocturne §5.11: the reader chrome's Theme tile opens this
     * sheet straight on the "page" sub-page. */
    initialPage: String = "index",
    /** v1.3.2 (item 86): the resolved family for the font shelf's
     * live preview (the screen resolves it so user fonts work). */
    previewFontFamily: androidx.compose.ui.text.font.FontFamily =
        app.xreader.ui.theme.LiterataSerif,
    /** v1.5.0 (Part C): the manga section — present only for
     * image chapters. Every control writes THIS series'
     * override (option-scope tier 2); the full global surface
     * lives in Settings → Customise. */
    mangaSettings: MangaSettings? = null,
    onMangaModeChange: (app.xreader.domain.reader.ImageReaderMode) -> Unit = {},
    onMangaTapLayoutChange: (app.xreader.domain.reader.MangaTapLayout?) -> Unit = {},
    onMangaOrientationChange: (app.xreader.domain.reader.MangaOrientation?) -> Unit = {},
    onMangaCropChange: (Boolean?) -> Unit = {},
    mangaHasOverrides: Boolean = false,
    onResetMangaOverrides: () -> Unit = {},
    /** v1.7 OE-1 (R21): a PDF's page settings — present
     * only for a PDF read in this reader. The retired
     * printed surface's display sheet, re-homed: Pages-mode
     * controls on the one reader's own settings sheet. The
     * mode switch itself rides the reader's bar (OQ4),
     * never this sheet. */
    pdfPagesSettings: app.xreader.ui.localreader.PdfDocSettings? = null,
    onPdfSettingsChange: (
        (app.xreader.ui.localreader.PdfDocSettings) ->
            app.xreader.ui.localreader.PdfDocSettings
    ) -> Unit = {},
    pdfAutoResolvedFilter: app.xreader.data.engine.PdfPageFilter =
        app.xreader.data.engine.PdfPageFilter.NONE,
    pdfAutoScrollOn: Boolean = false,
    onPdfAutoScrollToggle: (Boolean) -> Unit = {},
    /** D13: this book's footnotes-in-text value — present
     * only for a prepared EPUB in this reader (the screen
     * passes null otherwise, and the section never renders).
     * The switch writes THIS book's override (option-scope:
     * a change inside the reader is per-book); the global
     * default lives in Settings → Customise. */
    footnotesInText: Boolean? = null,
    onFootnotesInTextChange: (Boolean) -> Unit = {},
    /** MR-6 (Items 8/9): the display-time text transforms —
     * the Simplified↔Traditional render mode (every text
     * format) and, for TXT books only ([showTxtTrims]), the
     * two trim switches. All three are global settings; the
     * screen wires them to TxtPrefs, and a change re-derives
     * the open book's display copies immediately. */
    scriptMode: app.xreader.data.prefs.ScriptMode =
        app.xreader.data.prefs.ScriptMode.OFF,
    onScriptModeChange: (app.xreader.data.prefs.ScriptMode) -> Unit = {},
    showTxtTrims: Boolean = false,
    trimBlankLines: Boolean = false,
    onTrimBlankLinesChange: (Boolean) -> Unit = {},
    trimPageTopBlanks: Boolean = false,
    onTrimPageTopBlanksChange: (Boolean) -> Unit = {}
) {
    // Dec-7 update (§C, Goldfish C-15…C-17): the sheet is ONE
    // sheet with four tabs — Text · Layout · Theme · Options —
    // Kaiw's shape. Every control below is the same control with
    // the same stored value and the same prefs key, re-homed;
    // no default moved. The scope control stays pinned ABOVE
    // the tabs, labelled with its partial meaning exactly as
    // before: it covers colours & text size only — the rest of
    // the sheet is global by design (C-17).
    var page by remember(initialPage) {
        mutableStateOf(
            when (initialPage) {
                "reading" -> "reading"
                "theme" -> "theme"
                "extras" -> "extras"
                else -> "page"
            }
        )
    }
    val isM3Settings = app.xreader.ui.theme.LocalDesignState
        .current.design !=
        app.xreader.data.prefs.AppDesign.NOCTURNE
    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(
                horizontal = if (isM3Settings) 16.dp else 24.dp,
                vertical = 8.dp
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (isM3Settings) {
            Text(
                "Reading settings",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.padding(top = 4.dp)
            )
        } else {
            SectionHeader(title = "Reading settings", eyebrow = "Reader",
    modifier = Modifier,
    actionText = null,
    onAction = null,

            )
        }
        // C-17: the pinned scope control — its label keeps
        // saying what it covers (colours & text size); nothing
        // about its meaning widened with the tab move.
        SheetSection("Apply colours & text size to") {
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SheetChip(
                    label = "All books",
                    selected = settingsScope == ReaderSettingsScope.ALL_BOOKS,
                    onClick = { onScopeChange(ReaderSettingsScope.ALL_BOOKS) },
                    modifier = Modifier,
                    dotColor = null,

                )
                SheetChip(
                    label = "This book only",
                    selected = settingsScope == ReaderSettingsScope.THIS_BOOK,
                    onClick = { onScopeChange(ReaderSettingsScope.THIS_BOOK) },
                    modifier = Modifier,
                    dotColor = null,

                )
            }
            Text(
                "Colours & text size only — everything else in " +
                    "this sheet applies to every book.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (hasBookOverride) {
                Text(
                    "This book has its own colours/text size.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = onClearBookOverride) {
                    Text("Use the global look for this book")
                }
            }
        }
        TabRow(
            selectedTabIndex = when (page) {
                "page" -> 0
                "reading" -> 1
                "theme" -> 2
                else -> 3
            }
        ) {
            listOf(
                "Text" to "page",
                "Layout" to "reading",
                "Theme" to "theme",
                "Options" to "extras"
            ).forEach { (label, target) ->
                Tab(
                    selected = page == target,
                    onClick = { page = target },
                    text = { Text(label) }
                )
            }
        }
        when (page) {
            "reading" -> {
                // v1.7 OE-1 (R21): a PDF's page settings
                // stand at the TOP of the index — one
                // sheet-open, no door-hunting (the F1
                // principle, kept).
                val pdfSettings = pdfPagesSettings
                if (pdfSettings != null) {
                    SheetSection("PDF pages") {
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SheetChip(
                                label = "Page by page",
                                selected = pdfSettings.scrollModel ==
                                    app.xreader.ui.localreader
                                        .PdfScrollModel.PAGED,
                                onClick = {
                                    onPdfSettingsChange {
                                        it.copy(
                                            scrollModel =
                                                app.xreader.ui.localreader
                                                    .PdfScrollModel.PAGED
                                        )
                                    }
                                },
                                modifier = Modifier,
                                dotColor = null
                            )
                            SheetChip(
                                label = "Scroll down",
                                selected = pdfSettings.scrollModel ==
                                    app.xreader.ui.localreader
                                        .PdfScrollModel.CONTINUOUS,
                                onClick = {
                                    onPdfSettingsChange {
                                        it.copy(
                                            scrollModel =
                                                app.xreader.ui.localreader
                                                    .PdfScrollModel.CONTINUOUS
                                        )
                                    }
                                },
                                modifier = Modifier,
                                dotColor = null
                            )
                        }
                        if (pdfSettings.scrollModel ==
                            app.xreader.ui.localreader
                                .PdfScrollModel.PAGED
                        ) {
                            androidx.compose.foundation.layout.FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SheetChip(
                                    label = "Fit page",
                                    selected = pdfSettings.fitMode ==
                                        app.xreader.ui.localreader
                                            .PdfFitMode.FIT_PAGE,
                                    onClick = {
                                        onPdfSettingsChange {
                                            it.copy(
                                                fitMode =
                                                    app.xreader.ui.localreader
                                                        .PdfFitMode.FIT_PAGE
                                            )
                                        }
                                    },
                                    modifier = Modifier,
                                    dotColor = null
                                )
                                SheetChip(
                                    label = "Fit width",
                                    selected = pdfSettings.fitMode ==
                                        app.xreader.ui.localreader
                                            .PdfFitMode.FIT_WIDTH,
                                    onClick = {
                                        onPdfSettingsChange {
                                            it.copy(
                                                fitMode =
                                                    app.xreader.ui.localreader
                                                        .PdfFitMode.FIT_WIDTH
                                            )
                                        }
                                    },
                                    modifier = Modifier,
                                    dotColor = null
                                )
                            }
                            SheetSwitch(
                                label = "Two-page spread in landscape",
                                checked = pdfSettings.spread,
                                onChange = { value ->
                                    onPdfSettingsChange {
                                        it.copy(spread = value)
                                    }
                                }
                            )
                            SheetSwitch(
                                label = "Right-to-left paging",
                                checked = pdfSettings.rtlPaging,
                                onChange = { value ->
                                    onPdfSettingsChange {
                                        it.copy(rtlPaging = value)
                                    }
                                }
                            )
                        }
                    }
                    SheetSection("Page edges & colour") {
                        SheetSlider(
                            label = "Trim page edges",
                            valueText = "${(pdfSettings.edgeTrim * 100).toInt()}%",
                            value = pdfSettings.edgeTrim,
                            range = 0f..0.20f,
                            onChange = { value ->
                                onPdfSettingsChange {
                                    it.copy(edgeTrim = value)
                                }
                            }
                        )
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val filterLabels = listOf(
                                app.xreader.data.engine.PdfPageFilter.NONE
                                    to "As printed",
                                app.xreader.data.engine.PdfPageFilter.INVERT
                                    to "Invert",
                                app.xreader.data.engine.PdfPageFilter
                                    .BLACK_AND_WHITE to "Black & white",
                                app.xreader.data.engine.PdfPageFilter
                                    .INVERT_BLACK_AND_WHITE to "Invert B&W",
                                app.xreader.data.engine.PdfPageFilter
                                    .SEPIA_PAGE to "Sepia page",
                                app.xreader.data.engine.PdfPageFilter
                                    .SOFT_GREY to "Soft grey"
                            )
                            filterLabels.forEach { (filter, label) ->
                                SheetChip(
                                    label = label,
                                    selected = pdfSettings.filter == filter &&
                                        !pdfSettings.autoContrast,
                                    onClick = {
                                        onPdfSettingsChange {
                                            it.withFilter(filter)
                                        }
                                    },
                                    modifier = Modifier,
                                    dotColor = null
                                )
                            }
                            SheetChip(
                                label = "Auto (smart contrast)",
                                selected = pdfSettings.autoContrast,
                                onClick = {
                                    onPdfSettingsChange {
                                        it.copy(autoContrast = true)
                                    }
                                },
                                modifier = Modifier,
                                dotColor = null
                            )
                        }
                        SheetSwitch(
                            label = "Night pages",
                            checked = !pdfSettings.autoContrast &&
                                (pdfSettings.filter ==
                                    app.xreader.data.engine.PdfPageFilter
                                        .INVERT ||
                                    pdfSettings.filter ==
                                    app.xreader.data.engine.PdfPageFilter
                                        .INVERT_BLACK_AND_WHITE),
                            onChange = {
                                onPdfSettingsChange {
                                    it.toggledNight(pdfAutoResolvedFilter)
                                }
                            }
                        )
                    }
                    SheetSection("Comfort") {
                        SheetSwitch(
                            label = "Volume keys turn pages",
                            checked = pdfSettings.volumeKeyTurn,
                            onChange = { value ->
                                onPdfSettingsChange {
                                    it.copy(volumeKeyTurn = value)
                                }
                            }
                        )
                        SheetSwitch(
                            label = "Keep screen on",
                            checked = pdfSettings.keepScreenOn,
                            onChange = { value ->
                                onPdfSettingsChange {
                                    it.copy(keepScreenOn = value)
                                }
                            }
                        )
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val orientations = listOf(
                                app.xreader.ui.localreader
                                    .ReaderOrientation.FREE to "Free",
                                app.xreader.ui.localreader
                                    .ReaderOrientation.PORTRAIT to "Portrait",
                                app.xreader.ui.localreader
                                    .ReaderOrientation.LANDSCAPE to "Landscape"
                            )
                            orientations.forEach { (orientation, label) ->
                                SheetChip(
                                    label = label,
                                    selected =
                                        pdfSettings.orientation == orientation,
                                    onClick = {
                                        onPdfSettingsChange {
                                            it.copy(orientation = orientation)
                                        }
                                    },
                                    modifier = Modifier,
                                    dotColor = null
                                )
                            }
                        }
                        SheetSwitch(
                            label = "Auto-scroll",
                            checked = pdfAutoScrollOn,
                            onChange = onPdfAutoScrollToggle
                        )
                        if (pdfAutoScrollOn) {
                            SheetSlider(
                                label = "Auto-scroll speed",
                                valueText = String.format(
                                    "%.1f×", pdfSettings.autoScrollSpeed
                                ),
                                value = pdfSettings.autoScrollSpeed.toFloat(),
                                range = 0.25f..4f,
                                onChange = { value ->
                                    onPdfSettingsChange {
                                        it.copy(
                                            autoScrollSpeed =
                                                value.toDouble()
                                        )
                                    }
                                }
                            )
                        }
                        if (pdfSettings.zoom > 1.01f) {
                            TextButton(
                                onClick = {
                                    onPdfSettingsChange {
                                        it.copy(zoom = 1f)
                                    }
                                }
                            ) {
                                Text("Reset zoom")
                            }
                        }
                    }
                }

                SheetSection("Reading mode") {
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SheetChip(
                            label = "Pages",
                            selected = config.mode == ReaderMode.PAGED,
                            onClick = { onUpdate { it.copy(mode = ReaderMode.PAGED) } },
                            modifier = Modifier,
                            dotColor = null,
                        
                        )
                        SheetChip(
                            label = "Scroll",
                            selected = config.mode == ReaderMode.SCROLL,
                            onClick = { onUpdate { it.copy(mode = ReaderMode.SCROLL) } },
                            modifier = Modifier,
                            dotColor = null,
                        
                        )
                    }
                }

                SheetSection("Moving between chapters") {
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            app.xreader.domain.reader.ChapterTransition.CONTINUOUS to "Continuous",
                            app.xreader.domain.reader.ChapterTransition.CHAPTER_BY_CHAPTER to
                                "Chapter by chapter"
                        ).forEach { (value, label) ->
                            SheetChip(
                                label = label,
                                selected = config.chapterTransition == value,
                                onClick = { onUpdate { it.copy(chapterTransition = value) } },
                                modifier = Modifier,
                                dotColor = null,
                            
                            )
                        }
                    }
                    // v1.7 Moon+ standard fix (Part 3): the
                    // chapter-end wall's scope, riding directly
                    // under the transition it belongs to (the
                    // wall only exists in Chapter by chapter).
                    Text(
                        "Chapter-end wall",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            app.xreader.domain.reader.ChapterEndWall.FOR_EPUB_BOOKS to
                                "For EPUB books",
                            app.xreader.domain.reader.ChapterEndWall.EVERY_BOOK to
                                "Every book",
                            app.xreader.domain.reader.ChapterEndWall.OFF to "Off"
                        ).forEach { (value, label) ->
                            SheetChip(
                                label = label,
                                selected = config.chapterEndWall == value,
                                onClick = { onUpdate { it.copy(chapterEndWall = value) } },
                                modifier = Modifier,
                                dotColor = null,
                            )
                        }
                    }
                    Text(
                        "Keyboard control",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            app.xreader.domain.reader.KeyboardPreset.STANDARD to "Arrows + space",
                            app.xreader.domain.reader.KeyboardPreset.PAGE_KEYS to "Page keys",
                            app.xreader.domain.reader.KeyboardPreset.OFF to "Off"
                        ).forEach { (value, label) ->
                            SheetChip(
                                label = label,
                                selected = config.keyboardPreset == value,
                                onClick = { onUpdate { it.copy(keyboardPreset = value) } },
                                modifier = Modifier,
                                dotColor = null,
                            
                            )
                        }
                    }
                }

                SheetSection("Page turns") {
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SheetChip(
                            label = "Automatic",
                            selected = config.turnOverride == PageTurnOverride.AUTO,
                            onClick = {
                                onUpdate { it.copy(turnOverride = PageTurnOverride.AUTO) }
                            },
                            modifier = Modifier,
                            dotColor = null,
                        
                        )
                        SheetChip(
                            label = "Curl",
                            selected = config.turnOverride == PageTurnOverride.FULL,
                            onClick = {
                                onUpdate { it.copy(turnOverride = PageTurnOverride.FULL) }
                            },
                            modifier = Modifier,
                            dotColor = null,
                        
                        )
                        SheetChip(
                            label = "Gooey",
                            selected = config.turnOverride == PageTurnOverride.MID,
                            onClick = {
                                onUpdate { it.copy(turnOverride = PageTurnOverride.MID) }
                            },
                            modifier = Modifier,
                            dotColor = null,
                        
                        )
                        SheetChip(
                            label = "Fade",
                            selected = config.turnOverride == PageTurnOverride.MINIMAL,
                            onClick = {
                                onUpdate { it.copy(turnOverride = PageTurnOverride.MINIMAL) }
                            },
                            modifier = Modifier,
                            dotColor = null,
                        
                        )
                    }
                    Text(
                        "On this device: ${tierLabel(effectiveTier)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                SheetSection("Taps & keys") {
                    Text(
                        "Tap zones",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SheetChip(
                            label = "Standard",
                            selected = config.tapZoneLayout == TapZoneLayout.STANDARD,
                            onClick = { onUpdate { it.copy(tapZoneLayout = TapZoneLayout.STANDARD) } },
                            modifier = Modifier,
                            dotColor = null,
                        
                        )
                        SheetChip(
                            label = "Reversed",
                            selected = config.tapZoneLayout == TapZoneLayout.REVERSED,
                            onClick = { onUpdate { it.copy(tapZoneLayout = TapZoneLayout.REVERSED) } },
                            modifier = Modifier,
                            dotColor = null,
                        
                        )
                        SheetChip(
                            label = "Nine-zone",
                            selected = config.tapZoneLayout == TapZoneLayout.NINE_ZONE,
                            onClick = { onUpdate { it.copy(tapZoneLayout = TapZoneLayout.NINE_ZONE) } },
                            modifier = Modifier,
                            dotColor = null,
                        
                        )
                        SheetChip(
                            label = "Off",
                            selected = config.tapZoneLayout == TapZoneLayout.OFF,
                            onClick = { onUpdate { it.copy(tapZoneLayout = TapZoneLayout.OFF) } },
                            modifier = Modifier,
                            dotColor = null,
                        
                        )
                    }
                    Text(
                        "Page order",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SheetChip(
                            label = "Left to right",
                            selected = config.pagedDirection == PagedDirection.LTR,
                            onClick = { onUpdate { it.copy(pagedDirection = PagedDirection.LTR) } },
                            modifier = Modifier,
                            dotColor = null,
                        
                        )
                        SheetChip(
                            label = "Right to left",
                            selected = config.pagedDirection == PagedDirection.RTL,
                            onClick = { onUpdate { it.copy(pagedDirection = PagedDirection.RTL) } },
                            modifier = Modifier,
                            dotColor = null,
                        
                        )
                    }
                    SheetSwitch(
                        label = "Two-page spread on wide screens",
                        checked = config.twoPageSpread,
                        onChange = { v -> onUpdate { it.copy(twoPageSpread = v) } }
                    )
                }

                // v1.2.0 (WS2, manga zoom Option A): Mihon's
                // long-strip zoom settings, exact labels.
                SheetSection("Zoom") {
                    SheetSwitch(
                        label = "Double-tap to zoom",
                        checked = config.doubleTapToZoom,
                        onChange = { v -> onUpdate { it.copy(doubleTapToZoom = v) } }
                    )
                    SheetSwitch(
                        label = "Disable zoom out",
                        checked = config.disableZoomOut,
                        onChange = { v -> onUpdate { it.copy(disableZoomOut = v) } }
                    )
                }

                SheetSlider(
                    label = "Side margins",
                    valueText = "${config.marginHorizontalDp.roundToInt()} dp",
                    value = config.marginHorizontalDp,
                    range = 0f..72f,
                    onChange = { v -> onUpdate { it.copy(marginHorizontalDp = v) } }
                )
                SheetSlider(
                    label = "Top & bottom margins",
                    valueText = "${config.marginVerticalDp.roundToInt()} dp",
                    value = config.marginVerticalDp,
                    range = 0f..64f,
                    onChange = { v -> onUpdate { it.copy(marginVerticalDp = v) } }
                )

                val manga = mangaSettings
                if (manga != null) {
                    Text(
                        "These apply to this series only. The " +
                            "defaults for every series live in " +
                            "Settings → Customise.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    SheetSection("Reading mode") {
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (option in app.xreader.domain.reader
                                .ImageReaderMode.entries) {
                                SheetChip(
                                    label = option.label,
                                    selected = manga.mode == option,
                                    onClick = { onMangaModeChange(option) },
                                    modifier = Modifier,
                                    dotColor = null,

                                )
                            }
                        }
                    }
                    SheetSection("Tap zones") {
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (option in app.xreader.domain.reader
                                .MangaTapLayout.entries) {
                                SheetChip(
                                    label = option.label,
                                    selected = manga.tapLayout == option,
                                    onClick = {
                                        onMangaTapLayoutChange(option)
                                    },
                                    modifier = Modifier,
                                    dotColor = null,

                                )
                            }
                        }
                    }
                    SheetSection("Screen direction") {
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            for (option in app.xreader.domain.reader
                                .MangaOrientation.entries) {
                                SheetChip(
                                    label = option.label,
                                    selected = manga.orientation == option,
                                    onClick = {
                                        onMangaOrientationChange(option)
                                    },
                                    modifier = Modifier,
                                    dotColor = null,

                                )
                            }
                        }
                    }
                    SheetSection("Page edges") {
                        SheetSwitch(
                            label = "Crop white/black borders",
                            checked = manga.cropBorders,
                            onChange = { onMangaCropChange(it) }
                        )
                    }
                    if (mangaHasOverrides) {
                        TextButton(onClick = onResetMangaOverrides) {
                            Text("Reset this series' manga settings")
                        }
                    }
                }
            }

            "page" -> {
                // v1.5.40: this page leads with what a reader
                // reaches for — text size, paragraph spacing
                // and the colours (presets + the colour wheel);
                // themes and fonts sit below them.
                DottedFontSizeSlider(
                    fontSizeSp = config.fontSizeSp,
                    onChange = { v -> onUpdate { it.copy(fontSizeSp = v) } }
                )

                // v1.3.2 (item 87): the spacing choice in plain
                // words — three named stops writing the same
                // stored dp value; v1.5.41 adds the exact-gap
                // slider back beneath them (see the section).
                SheetSection("Paragraph spacing") {
                    // v1.5.41 (audit item 3): the three named
                    // stops stay as quick picks, and the slider
                    // beneath sets the exact gap — the stored
                    // value was always a plain dp float, so a
                    // custom gap needs no storage change. Chips
                    // now light ONLY on an exact match (the old
                    // nearest-stop match lit a chip for values
                    // that were not that stop); a custom value
                    // lights none and the slider's readout says
                    // "Custom" — the state is never dressed up
                    // as a preset. Both ways stay in sync: a
                    // chip tap moves the slider, the slider
                    // landing exactly on a stop lights its chip.
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        for (spacing in
                            app.xreader.domain.reader.ParagraphSpacing.entries) {
                            SheetChip(
                                label = spacing.label,
                                selected =
                                    app.xreader.domain.reader.ParagraphSpacing
                                        .exact(config.paragraphSpacingDp) == spacing,
                                onClick = {
                                    onUpdate {
                                        it.copy(paragraphSpacingDp = spacing.dp)
                                    }
                                },
                                modifier = Modifier,
                                dotColor = null,
                            )
                        }
                    }
                    val spacingExact =
                        app.xreader.domain.reader.ParagraphSpacing
                            .exact(config.paragraphSpacingDp)
                    SheetSlider(
                        label = "Exact gap",
                        valueText = if (spacingExact != null) {
                            "${config.paragraphSpacingDp.roundToInt()} dp" +
                                " · ${spacingExact.label}"
                        } else {
                            "${config.paragraphSpacingDp.roundToInt()} dp" +
                                " · Custom"
                        },
                        value = config.paragraphSpacingDp,
                        range = app.xreader.domain.reader
                            .ReaderValidation.PARAGRAPH_SPACING_RANGE,
                        onChange = { v ->
                            onUpdate { it.copy(paragraphSpacingDp = v) }
                        }
                    )
                    // v1.7 (code 106): Moon+'s first-line
                    // indent, beside the spacing it pairs
                    // with (at the Moon+ defaults paragraphs
                    // separate by this indent alone). The
                    // depth is Moon+'s factory 2 em, carried
                    // in the config; the sheet's door is the
                    // plain on/off.
                    SheetSwitch(
                        label = "Indent the first line of paragraphs",
                        checked = config.paragraphIndent,
                        onChange = { v ->
                            onUpdate { it.copy(paragraphIndent = v) }
                        }
                    )
                }
                // D13 (Moon+ copy): the footnotes switch,
                // Moon+'s own words for it. Per-book here (the
                // option-scope rule); the global default is in
                // Customise. A prepared EPUB only.
                if (footnotesInText != null) {
                    SheetSection("Footnotes") {
                        SheetSwitch(
                            label = "Show footnotes directly in chapter text",
                            checked = footnotesInText,
                            onChange = onFootnotesInTextChange
                        )
                        Text(
                            "For this book only. Takes effect the " +
                                "next time this book opens.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SheetSection("Font") {
                    // v1.3.2 (item 86): a live preview in the
                    // currently chosen font — the shelf answers
                    // "what will it look like" before a tap.
                    val previewFamily = previewFontFamily
                    Text(
                        text = "The night was cold, and the river " +
                            "carried the lantern light a long way " +
                            "downstream.",
                        fontFamily = previewFamily,
                        fontSize = config.fontSizeSp.sp,
                        lineHeight = (config.fontSizeSp *
                            config.lineHeightMultiplier).sp,
                        color = primaryTextColor(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                    )
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        for ((label, choice) in listOf(
                            "Literata" to ReaderFontChoice.LITERATA,
                            "Lora" to ReaderFontChoice.LORA,
                            "Merriweather" to ReaderFontChoice.MERRIWEATHER,
                            "Noto Serif" to ReaderFontChoice.NOTO_SERIF,
                            "Jakarta" to ReaderFontChoice.JAKARTA,
                            "Inter" to ReaderFontChoice.INTER
                        )) {
                            SheetChip(
                                label = label,
                                selected = config.fontChoice == choice,
                                onClick = {
                                    onUpdate { it.copy(fontChoice = choice) }
                                },
                                modifier = Modifier,
                                dotColor = null,
                            )
                        }
                    }
                    for (fontName in userFonts) {
                        SheetChip(
                            label = fontName,
                            selected = config.fontChoice == ReaderFontChoice.USER &&
                                config.userFontName == fontName,
                            onClick = {
                                onUpdate {
                                    it.copy(
                                        fontChoice = ReaderFontChoice.USER,
                                        userFontName = fontName
                                    )
                                }
                            },
                            modifier = Modifier.padding(top = 6.dp),
                            dotColor = null,
                        
                        )
                    }
                    Text(
                        "Import a font (.ttf / .otf)",
                        color = primaryTextColor(),
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier
                            .clickable { onImportFont() }
                            .padding(top = 8.dp)
                    )
                }

                SheetSlider(
                    label = "Line height",
                    valueText = "%.2f×".format(config.lineHeightMultiplier),
                    value = config.lineHeightMultiplier,
                    range = 1.1f..2.2f,
                    onChange = { v -> onUpdate { it.copy(lineHeightMultiplier = v) } }
                )
                SheetSection("Alignment") {
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SheetChip(
                            label = "Left",
                            selected = config.alignment == ReaderAlignment.LEFT,
                            onClick = { onUpdate { it.copy(alignment = ReaderAlignment.LEFT) } },
                            modifier = Modifier,
                            dotColor = null,
                        
                        )
                        SheetChip(
                            label = "Justified",
                            selected = config.alignment == ReaderAlignment.JUSTIFY,
                            onClick = {
                                onUpdate { it.copy(alignment = ReaderAlignment.JUSTIFY) }
                            },
                            modifier = Modifier,
                            dotColor = null,
                        
                        )
                    }
                }

                    SheetSwitch(
                        label = "Bionic reading (bold word starts)",
                        checked = config.bionicReading,
                        onChange = { v -> onUpdate { it.copy(bionicReading = v) } }
                    )
                // MR-6 (Items 8/9): display-time text display —
                // the Simplified↔Traditional render toggle and
                // the TXT trim switches. Display only: the book's
                // stored text never changes.
                SheetSection("Text display") {
                    Text(
                        "Chinese script",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            app.xreader.data.prefs.ScriptMode.OFF to "As written",
                            app.xreader.data.prefs.ScriptMode.TO_TRADITIONAL to
                                "Traditional",
                            app.xreader.data.prefs.ScriptMode.TO_SIMPLIFIED to
                                "Simplified"
                        ).forEach { (value, label) ->
                            SheetChip(
                                label = label,
                                selected = scriptMode == value,
                                onClick = { onScriptModeChange(value) },
                                modifier = Modifier,
                                dotColor = null,
                            )
                        }
                    }
                    if (showTxtTrims) {
                        SheetSwitch(
                            label = "Trim blank lines and spaces (TXT)",
                            checked = trimBlankLines,
                            onChange = onTrimBlankLinesChange
                        )
                        SheetSwitch(
                            label = "Trim blank lines at the top of the page (TXT)",
                            checked = trimPageTopBlanks,
                            onChange = onTrimPageTopBlanksChange
                        )
                    }
                }
            }

            "theme" -> {
                SheetSection("Page theme") {
                    // v1.0.6.2 (F8c): exactly THREE cards in ONE
                    // visible row — AMOLED (default), Sepia, Paper.
                    // Ember dark is gone; the custom colours live
                    // in the "Custom colours" row below the cards.
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        ReaderPalettes.forEach { palette ->
                            val effective = palette.maxContrast(config.highContrastText)
                            val selected = config.paletteName == palette.name
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    Modifier
                                        .fillMaxWidth()
                                        .height(118.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(effective.background)
                                        .border(
                                            width = if (selected) 3.dp else 1.dp,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.outline
                                            },
                                            shape = RoundedCornerShape(16.dp)
                                        )
                                        .clickable {
                                            onUpdate { it.copy(paletteName = palette.name) }
                                        }
                                        .padding(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        "The Moon Gate",
                                        color = effective.text,
                                        style = MaterialTheme.typography.labelMedium,
                                        maxLines = 1
                                    )
                                    Text(
                                        "The gate opened at dawn, and the river ran silver beneath it.",
                                        color = effective.text,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 3
                                    )
                                    Text(
                                        "Chapter 12",
                                        color = effective.muted,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 1
                                    )
                                }
                                Text(
                                    palette.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                    SheetSwitch(
                        label = "High contrast text",
                        checked = config.highContrastText,
                        onChange = { v -> onUpdate { it.copy(highContrastText = v) } }
                    )
                }

                SheetSection("Custom colours") {
                    // v1.5.40: which colour the wheel is picking
                    // ("page" / "words"), or null when it is shut.
                    var wheelFor by remember { mutableStateOf<String?>(null) }
                    val pageChoices = listOf(
                        "Black" to 0xFF000000L, "Deep blue" to 0xFF0E1524L,
                        "Deep green" to 0xFF14201AL, "Brown" to 0xFF211712L,
                        "Cream" to 0xFFF5EDDCL, "White" to 0xFFFFFFFFL
                    )
                    val textChoices = listOf(
                        "White" to 0xFFFFFFFFL, "Cream" to 0xFFEFDFC8L,
                        "Pale blue" to 0xFFD7E3F4, "Pale green" to 0xFFDCE8D8,
                        "Black" to 0xFF000000L, "Dark brown" to 0xFF2A1D12L
                    )
                    Text("Page", style = MaterialTheme.typography.labelMedium)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        pageChoices.forEach { (label, argb) ->
                            SheetChip(
                                label = label,
                                selected = config.paletteName == "Custom" &&
                                    config.customPageArgb == argb,
                                onClick = {
                                    onUpdate { it.copy(paletteName = "Custom", customPageArgb = argb) }
                                },
                                modifier = Modifier,
                                dotColor = null,

                            )
                        }
                    }
                    // v1.5.41: the wheel's door is a full-width
                    // button under each colour — on the v1.5.40
                    // phone proof the small text links here were
                    // "very hidden" and the wheel went unfound.
                    app.xreader.ui.common.PickExactColourButton(
                        onClick = { wheelFor = "page" }
                    )
                    Text("Words", style = MaterialTheme.typography.labelMedium)
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        textChoices.forEach { (label, argb) ->
                            SheetChip(
                                label = label,
                                selected = config.paletteName == "Custom" &&
                                    config.customTextArgb == argb,
                                onClick = {
                                    onUpdate { it.copy(paletteName = "Custom", customTextArgb = argb) }
                                },
                                modifier = Modifier,
                                dotColor = null,
                            
                            )
                        }
                    }
                    // v1.5.41: the second door, for the word
                    // colour — same button, same wheel, writing
                    // the same custom colour the chips write.
                    app.xreader.ui.common.PickExactColourButton(
                        onClick = { wheelFor = "words" }
                    )
                    when (wheelFor) {
                        "page" -> app.xreader.ui.common.ColourWheelPickerDialog(
                            title = "Page colour",
                            initialArgb = config.customPageArgb,
                            onDismiss = { wheelFor = null },
                            onPick = { argb ->
                                onUpdate {
                                    it.copy(
                                        paletteName = "Custom",
                                        customPageArgb = argb
                                    )
                                }
                                wheelFor = null
                            }
                        )
                        "words" -> app.xreader.ui.common.ColourWheelPickerDialog(
                            title = "Word colour",
                            initialArgb = config.customTextArgb,
                            onDismiss = { wheelFor = null },
                            onPick = { argb ->
                                onUpdate {
                                    it.copy(
                                        paletteName = "Custom",
                                        customTextArgb = argb
                                    )
                                }
                                wheelFor = null
                            }
                        )
                    }
                    if (config.paletteName == "Custom") {
                        val ratio = app.xreader.ui.theme.Contrast.ratio(
                            androidx.compose.ui.graphics.Color(config.customTextArgb.toInt()),
                            androidx.compose.ui.graphics.Color(config.customPageArgb.toInt())
                        )
                        if (ratio < 4.5) {
                            Text(
                                "Hard to read — too close in brightness. Pick lighter words or a darker page.",
                                style = MaterialTheme.typography.bodySmall,
                                color = app.xreader.ui.theme.errorTextColor()
                            )
                        } else {
                            Text(
                                "That pair is easy to read.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                SheetSection("Brightness") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "Use the phone's brightness",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                        // Code 128 (audit X1): the face's
                        // switch (SheetSwitchControl).
                        SheetSwitchControl(
                            checked = config.brightness == null,
                            onChange = { system ->
                                onUpdate { it.copy(brightness = if (system) null else 0.7f) }
                            }
                        )
                    }
                    if (config.brightness != null) {
                        // Code 128 (audit Y9): the sheet's own
                        // slider — ElasticSlider, the control
                        // inside every SheetSlider beside this
                        // one — not the one bare stock Slider
                        // the sheet still carried.
                        ElasticSlider(
                            value = config.brightness,
                            onValueChange = { v -> onUpdate { it.copy(brightness = v) } },
                            valueRange = 0.05f..1f
                        )
                    }
                }

                SheetSlider(
                    label = "Warm light",
                    valueText = if (config.warmLight == 0f) "Off"
                    else "${(config.warmLight * 100).roundToInt()}%",
                    value = config.warmLight,
                    range = 0f..0.6f,
                    onChange = { v -> onUpdate { it.copy(warmLight = v) } }
                )
                // Dec-7 update (§C, C-16): the plate colour
                // filter — a per-book EPUB plate choice, NOT
                // ReaderConfig.imageMode (the manga reading mode,
                // which lives in Layout's manga set). Rendered only
                // when the host passes a value (prepared EPUBs).
                if (plateFilter != null) {
                    SheetSection("Illustrations") {
                        Text(
                            "Plate colour filter — how this book's " +
                                "pictures are shown in the plate viewer.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(
                                app.xreader.ui.localreader.EpubPlateFilter.ORIGINAL
                                    to "As printed",
                                app.xreader.ui.localreader.EpubPlateFilter.DARKEN
                                    to "Darken",
                                app.xreader.ui.localreader.EpubPlateFilter.INVERT
                                    to "Invert"
                            ).forEach { (filter, label) ->
                                SheetChip(
                                    label = label,
                                    selected = plateFilter == filter,
                                    onClick = { onPlateFilterChange(filter) },
                                    modifier = Modifier,
                                    dotColor = null,
                                )
                            }
                        }
                    }
                }
            }

            else -> {                // Dec-7 update (§B/§C): the doors that used to
                // ride the dock and the old index — Search in
                // this book (C-11: opens BookSearchSheet, the
                // full-text search, by name), Ask AI (the full
                // page), Focus (its own sheet), Listen (its own
                // sheet — speech rate lives there, C-15), Terms,
                // and the Customise jump.
                SheetSection("Doors") {
                    RowItem(
                        icon = Icons.Filled.Search,
                        label = "Search in this book",
                        value = "Find words anywhere in this book",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onOpenSearchInBook,
                        badge = null,

                    )
                    RowItem(
                        icon = Icons.Filled.AutoAwesome,
                        label = "Ask AI",
                        value = "Summary · catch-up · lore chat",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onOpenAskAi,
                        badge = null,

                    )
                    RowItem(
                        icon = Icons.Filled.Timer,
                        label = "Focus",
                        value = "Timer · soundscape",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onOpenFocus,
                        badge = null,

                    )
                    RowItem(
                        icon = Icons.Filled.Headphones,
                        label = "Listen settings",
                        value = "Voice · speed · sleep timer",
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onOpenListenSheet,
                        badge = null,

                    )
                    RowItem(
                        icon = Icons.Filled.FindReplace,
                        label = "Terms for this book",
                        value = if (bookTerms.isEmpty()) {
                            "Name fixes for this book"
                        } else {
                            "${bookTerms.size} saved"
                        },
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onOpenBookTerms,
                        badge = null,

                    )
                }
                TextButton(onClick = onOpenCustomise) {
                    Text("Open the Customise screen — colours, glass, layout and more")
                }
                SheetSection("On the page") {
                    SheetSwitch(
                        label = "Clock on the page",
                        checked = config.showPageOverlay,
                        onChange = { v -> onUpdate { it.copy(showPageOverlay = v) } }
                    )
                    SheetSwitch(
                        label = "Reading line",
                        checked = config.readingLine,
                        onChange = { v -> onUpdate { it.copy(readingLine = v) } }
                    )
                }
                SheetSection("Auto-scroll") {
                    SheetSwitch(
                        label = "Auto-scroll / auto page-turn",
                        checked = config.autoScrollEnabled,
                        onChange = { v -> onUpdate { it.copy(autoScrollEnabled = v) } }
                    )
                    SheetSlider(
                        label = "Speed — ${autoScrollSpeedLabel(config.autoScrollSpeed)}",
                        valueText = "%.1f×".format(config.autoScrollSpeed),
                        value = config.autoScrollSpeed,
                        range = 0.25f..3f,
                        onChange = { v -> onUpdate { it.copy(autoScrollSpeed = v) } }
                    )
                }

                SheetSection("Keys & screen") {
                    SheetSwitch(
                        label = "Volume keys turn pages",
                        checked = config.volumeKeyTurn,
                        onChange = { v -> onUpdate { it.copy(volumeKeyTurn = v) } }
                    )
                    SheetSwitch(
                        label = "Keep the screen on while reading",
                        checked = config.keepScreenOn,
                        onChange = { v -> onUpdate { it.copy(keepScreenOn = v) } }
                    )
                    SheetSwitch(
                        label = "e-Ink mode (no animation, instant turns)",
                        checked = config.eInkMode,
                        onChange = { v -> onUpdate { it.copy(eInkMode = v) } }
                    )
                }

                SheetSection("Words I'm learning") {
                    var wordText by remember { mutableStateOf("") }
                    var wordSavedNote by remember { mutableStateOf(false) }
                    Text(
                        "Save a word with its sentence — find it in Me → Words I'm learning.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = wordText,
                            onValueChange = {
                                wordText = it
                                wordSavedNote = false
                            },
                            label = { Text("Word") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(
                            onClick = {
                                onSaveWord(wordText)
                                wordText = ""
                                wordSavedNote = true
                            },
                            enabled = wordText.trim().length >= 2
                        ) { Text("Save") }
                    }
                    if (wordSavedNote) {
                        Text(
                            "Saved ✓ — review it from Me → Words I'm learning.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.secondary
                        )
                    }
                }

                SheetSection("Labs — experimental") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "Eye-tracking page turns — EXPERIMENTAL",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                // A3: while the one-time pack is
                                // not on the device yet, the toggle's
                                // subtitle says what turning it on
                                // will do instead of just "Off".
                                if (eyeState == EyeState.OFF &&
                                    (eyeModelState == EyeModelState.NOT_DOWNLOADED ||
                                        eyeModelState == EyeModelState.UNKNOWN)
                                ) {
                                    "Turning this on downloads a one-time " +
                                        "pack from Google Play services."
                                } else {
                                    eyeStatusText(eyeState, eyeMessage, eyeModelState)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // Code 128 (audit X1): the face's
                        // switch (SheetSwitchControl).
                        SheetSwitchControl(
                            checked = config.eyeTracking,
                            onChange = { v -> onUpdate { it.copy(eyeTracking = v) } }
                        )
                    }
                    Text(
                        "Uses the front camera on this device only — nothing is recorded or sent anywhere.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(Modifier.height(16.dp))
    }
}

/** Plain-words auto-scroll speed (QuickNovel lesson: label speeds
 * in words, not just numbers). */
fun autoScrollSpeedLabel(speed: Float): String = when {
    speed < 0.75f -> "Slow"
    speed <= 1.5f -> "Medium"
    else -> "Fast"
}

fun tierLabel(tier: PageTurnTier): String = when (tier) {
    PageTurnTier.FULL -> "Full page curl"
    PageTurnTier.MID -> "Gooey edge-bend"
    PageTurnTier.MINIMAL -> "Crossfade (light mode for this device)"
    PageTurnTier.EINK -> "e-Ink instant"
}

fun eyeStatusText(
    state: EyeState,
    message: String?,
    modelState: EyeModelState
): String = when {
    // A3: the one-time pack's state takes precedence over the
    // generic STARTING line — a first use is waiting on the
    // download, not on the camera.
    modelState == EyeModelState.DOWNLOADING ->
        "Downloading the eye-tracking pack (one time only)…"
    modelState == EyeModelState.UNAVAILABLE_NO_GMS ->
        "Eye tracking needs Google Play services to download its " +
            "one-time pack; this device doesn't have it."
    modelState == EyeModelState.NOT_DOWNLOADED && state == EyeState.STARTING ->
        "Eye tracking will start when its one-time pack has downloaded."
    else -> when (state) {
        EyeState.OFF -> "Off"
        EyeState.WAITING_PERMISSION -> "Waiting for camera permission…"
        EyeState.STARTING -> "Starting the camera…"
        EyeState.ACTIVE -> "On — double-blink, nod, or look down to turn"
        EyeState.UNAVAILABLE -> message ?: "Not available on this device"
        EyeState.PERMISSION_DENIED -> message ?: "Camera permission was not given"
        EyeState.FAILED -> message ?: "Stopped after an error"
    }
}

// Code 128 (audit X1): the reader sheets' choice chip and
// switch, wearing the active face. Until now every chip row
// in these sheets rendered the NocturneKit chip and every
// switch the NocturneSwitch in BOTH faces — the Material 3
// settings sheet branched only its padding, titles and cards
// (the sheet's own isM3Settings), so its controls were
// Nocturne's inside an M3 container: the owner's "material 3
// on the old design" in miniature. Under the Material 3 face
// the chip is the face's FilterChip and the switch the stock
// Switch (the same gate the sheet itself uses: design !=
// NOCTURNE); under Nocturne both delegate to the kit exactly
// as before. Signatures mirror the kit's so call sites only
// changed their name.
@Composable
private fun SheetChip(
    label: String,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    dotColor: androidx.compose.ui.graphics.Color? = null,
    onClick: (() -> Unit)? = null
) {
    if (app.xreader.ui.theme.LocalDesignState.current.design !=
        app.xreader.data.prefs.AppDesign.NOCTURNE
    ) {
        androidx.compose.material3.FilterChip(
            selected = selected,
            onClick = onClick ?: {},
            label = { Text(label) },
            modifier = modifier,
            leadingIcon = if (dotColor != null) {
                {
                    Box(
                        Modifier
                            .size(6.dp)
                            .background(
                                dotColor,
                                androidx.compose.foundation.shape
                                    .CircleShape
                            )
                    )
                }
            } else {
                null
            }
        )
    } else {
        NocturneChip(
            label = label,
            modifier = modifier,
            selected = selected,
            dotColor = dotColor,
            onClick = onClick
        )
    }
}

@Composable
private fun SheetSwitchControl(
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    if (app.xreader.ui.theme.LocalDesignState.current.design !=
        app.xreader.data.prefs.AppDesign.NOCTURNE
    ) {
        androidx.compose.material3.Switch(
            checked = checked,
            onCheckedChange = onChange
        )
    } else {
        NocturneSwitch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier,
            enabled = true
        )
    }
}

@Composable
private fun SheetSection(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        SectionHeader(title = title,
    modifier = Modifier,
    eyebrow = null,
    actionText = null,
    onAction = null,

        )
        content()
    }
}

@Composable
private fun SheetSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit
) {
    Column {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                valueText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        // Patch 13 (Elastic Slider): every sheet slider gains
        // the rubber-band feel through this one swap; onChange
        // stays LIVE on every movement, exactly as before.
        ElasticSlider(value = value, onValueChange = onChange, valueRange = range)
    }
}

/**
 * Dec-7 update (§C): Kaiw's font-size interaction — a slider
 * with DOTS at the preset sizes readers actually use
 * (14/16/18/20/24) and preset chips beneath it. The interaction
 * is Kaiw's; the RANGE and step are Xreader's own (12–34 sp,
 * continuous, the ReaderValidation range) and the default does
 * not move — a value between presets lights no chip, exactly
 * like the paragraph-gap custom state.
 */
@Composable
private fun DottedFontSizeSlider(
    fontSizeSp: Float,
    onChange: (Float) -> Unit
) {
    val presets = listOf(14f, 16f, 18f, 20f, 24f)
    val range = app.xreader.domain.reader.ReaderValidation.FONT_SIZE_RANGE
    Column {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Text size", style = MaterialTheme.typography.bodyMedium)
            Text(
                "${fontSizeSp.roundToInt()} sp",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ElasticSlider(
            value = fontSizeSp,
            onValueChange = onChange,
            valueRange = range
        )
        // The dots: one per preset, positioned on the slider's
        // own scale.
        Box(Modifier.fillMaxWidth().height(8.dp)) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(8.dp)) {
                val span = range.endInclusive - range.start
                presets.forEach { preset ->
                    val fraction = (preset - range.start) / span
                    drawCircle(
                        color = androidx.compose.ui.graphics.Color.Gray,
                        radius = 3.dp.toPx(),
                        center = androidx.compose.ui.geometry.Offset(
                            x = fraction * size.width,
                            y = size.height / 2f
                        )
                    )
                }
            }
        }
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            presets.forEach { preset ->
                SheetChip(
                    label = "${preset.roundToInt()}",
                    selected = fontSizeSp == preset,
                    onClick = { onChange(preset) },
                    modifier = Modifier,
                    dotColor = null,
                )
            }
        }
    }
}

@Composable
private fun SheetSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        // Code 128 (audit X1): the face's switch via
        // SheetSwitchControl — stock Switch in the Material 3
        // face, NocturneSwitch in Nocturne.
        SheetSwitchControl(checked = checked, onChange = onChange)
    }
}

// ---------------------------------------------------------------------------
// Listen (PLAN §6 hybrid TTS + Media Overlay transport)
// ---------------------------------------------------------------------------

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun ListenSheet(
    ttsState: ReadAloudController.State,
    overlayState: OverlayPlayer.State,
    hasOverlay: Boolean,
    speechRate: Float,
    onTtsPlayPause: () -> Unit,
    onTtsSkipNext: () -> Unit,
    onTtsSkipPrevious: () -> Unit,
    onOverlayPlayPause: () -> Unit,
    onOverlaySeek: (Double) -> Unit,
    onOverlaySkip: (next: Boolean) -> Unit,
    onRateChange: (Float) -> Unit,
    onSleepChange: (SleepMode) -> Unit,
    // Patch 12: the Voice section (this book's engine override +
    // Edge voice pick) and the honest status line's inputs.
    voiceEngine: app.xreader.data.prefs.VoiceEngine =
        app.xreader.data.prefs.VoiceEngine.DEVICE,
    voiceEngineIsOverride: Boolean = false,
    voiceLanguage: String = "en-US",
    voiceChoices: List<app.xreader.data.reader.EdgeVoiceTable.Voice> = emptyList(),
    voiceId: String? = null,
    voiceHasOverride: Boolean = false,
    onVoiceEngineChange: (app.xreader.data.prefs.VoiceEngine) -> Unit = {},
    onVoicePick: (String?) -> Unit = {},
    onVoiceReset: () -> Unit = {},
    // Code 122 (S17, audit #16): the listening-cache line + its
    // own Clear. The host routes the SAME call Customise →
    // Storage's Clear makes (TtsAudioCache.clear via the
    // container); null (the default) = the host supplied no
    // cache door and the section is not drawn — no dead button.
    listeningCacheBytes: Long? = null,
    onClearListeningCache: (() -> Unit)? = null,
    /** Dec-7 update (§B): the time-left line that used to ride
     * the reader's deleted progress pill ("≈52 min left in this
     * chapter · ≈6 h in the book") — looked for here and in the
     * Chapters sheet header now. Null = no honest estimate. */
    timeLeftLine: String? = null,
    // Code 143 (B5): the read-aloud highlight's off switch —
    // the same persisted reader-config field Settings →
    // Text to speech carries; the tint is picked there.
    ttsHighlightEnabled: Boolean = true,
    onTtsHighlightChange: (Boolean) -> Unit = {}
) {
    // Code 121 (S17): under M3 the transport's play/pause is a
    // FAB; Nocturne keeps its shipped icon-button transport.
    val listenDesignState = app.xreader.ui.theme.LocalDesignState.current
    val listenIsM3 = listenDesignState.design !=
        app.xreader.data.prefs.AppDesign.NOCTURNE
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SectionHeader(title = "Listen", eyebrow = "Read aloud",
    modifier = Modifier,
    actionText = null,
    onAction = null,

        )
        if (timeLeftLine != null) {
            Text(
                timeLeftLine,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (hasOverlay) {
            SheetSection("This book's own audio") {
                if (overlayState.errorMessage != null) {
                    Text(
                        overlayState.errorMessage,
                        color = errorTextColor(),
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(onClick = { onOverlaySkip(false) }) {
                            Icon(Icons.Filled.SkipPrevious, "Previous passage")
                        }
                        IconButton(onClick = onOverlayPlayPause) {
                            Icon(
                                if (overlayState.playing) Icons.Filled.Pause
                                else Icons.Filled.PlayArrow,
                                if (overlayState.playing) "Pause" else "Play",
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        IconButton(onClick = { onOverlaySkip(true) }) {
                            Icon(Icons.Filled.SkipNext, "Next passage")
                        }
                        Text(
                            "${formatClock(overlayState.positionSec)} / " +
                                formatClock(overlayState.durationSec),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    // Code 128 (audit Y10): the seek slider
                    // wears the face — ElasticSlider (the
                    // sheet's slider language) in Nocturne,
                    // the stock M3 Slider in the Material 3
                    // face; one bare stock slider in both
                    // faces before.
                    if (listenIsM3) {
                        Slider(
                            value = overlayState.positionSec.toFloat(),
                            onValueChange = { onOverlaySeek(it.toDouble()) },
                            valueRange = 0f..maxOf(1f, overlayState.durationSec.toFloat()),
                            enabled = overlayState.prepared
                        )
                    } else {
                        ElasticSlider(
                            value = overlayState.positionSec.toFloat(),
                            onValueChange = { onOverlaySeek(it.toDouble()) },
                            valueRange = 0f..maxOf(1f, overlayState.durationSec.toFloat()),
                            enabled = overlayState.prepared
                        )
                    }
                    Text(
                        "The words being read are highlighted on the page.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Patch 12: the transport section's header IS the honest
        // status line — which voice surface is actually speaking.
        SheetSection(
            when (ttsState.voiceStatus.surface) {
                app.xreader.data.reader.VoiceSurface.ONLINE ->
                    "Online voice — ${ttsState.voiceStatus.voiceName ?: "Edge"}"
                app.xreader.data.reader.VoiceSurface.OFFLINE ->
                    "Offline voice — ${ttsState.voiceStatus.voiceName ?: "pack"}"
                app.xreader.data.reader.VoiceSurface.DEVICE ->
                    if (ttsState.voiceStatus.fellBack) {
                        "Device voice — online unreachable"
                    } else {
                        "Device voice"
                    }
            }
        ) {
            if (!ttsState.available) {
                Text(
                    ttsState.unavailableMessage ?: "Speech isn't available.",
                    color = errorTextColor(),
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    IconButton(onClick = onTtsSkipPrevious) {
                        Icon(Icons.Filled.SkipPrevious, "Previous sentence")
                    }
                    if (listenIsM3) {
                        FloatingActionButton(
                            onClick = onTtsPlayPause
                        ) {
                            Icon(
                                if (ttsState.playing) Icons.Filled.Pause
                                else Icons.Filled.PlayArrow,
                                if (ttsState.playing) "Pause" else "Read aloud"
                            )
                        }
                    } else {
                        IconButton(onClick = onTtsPlayPause) {
                            Icon(
                                if (ttsState.playing) Icons.Filled.Pause
                                else Icons.Filled.PlayArrow,
                                if (ttsState.playing) "Pause" else "Read aloud",
                                modifier = Modifier.size(36.dp)
                            )
                        }
                    }
                    IconButton(onClick = onTtsSkipNext) {
                        Icon(Icons.Filled.SkipNext, "Next sentence")
                    }
                    Text(
                        if (ttsState.sentenceCount > 0) {
                            "Sentence ${ttsState.sentenceIndex + 1} of ${ttsState.sentenceCount}"
                        } else {
                            "Starts from where you are on the page"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Patch 12: this book's voice — the engine override and,
        // for the online voice, the curated voice for the
        // chapter's language. Writes are per-book only.
        SheetSection("Voice") {
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SheetChip(
                    label = "Device voice",
                    selected = voiceEngine ==
                        app.xreader.data.prefs.VoiceEngine.DEVICE,
                    onClick = {
                        onVoiceEngineChange(
                            app.xreader.data.prefs.VoiceEngine.DEVICE
                        )
                    },
                    modifier = Modifier,
                    dotColor = null,

                )
                SheetChip(
                    label = "Online voice",
                    selected = voiceEngine ==
                        app.xreader.data.prefs.VoiceEngine.EDGE,
                    onClick = {
                        onVoiceEngineChange(
                            app.xreader.data.prefs.VoiceEngine.EDGE
                        )
                    },
                    modifier = Modifier,
                    dotColor = null,

                )
                SheetChip(
                    label = "ElevenLabs",
                    selected = voiceEngine ==
                        app.xreader.data.prefs.VoiceEngine.ELEVENLABS,
                    onClick = {
                        onVoiceEngineChange(
                            app.xreader.data.prefs
                                .VoiceEngine.ELEVENLABS
                        )
                    },
                    modifier = Modifier,
                    dotColor = null,

                )
            }
            if (voiceEngine ==
                app.xreader.data.prefs.VoiceEngine.ELEVENLABS
            ) {
                Text(
                    "Chapter text is sent to ElevenLabs under " +
                        "your own key. The key and the voice " +
                        "live in Settings → Text to speech.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (!voiceEngineIsOverride) {
                Text(
                    "Following the choice for all books (Providers & keys). " +
                        "Picking here changes this book only.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (voiceEngine == app.xreader.data.prefs.VoiceEngine.EDGE) {
                Text(
                    "Chapter text is sent to Microsoft for online voices.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                val defaultVoice = voiceChoices.firstOrNull()
                voiceChoices.forEach { voice ->
                    VoicePickRow(
                        label = voice.displayName,
                        note = if (voice == defaultVoice) {
                            "Default for this language"
                        } else {
                            null
                        },
                        selected = (voiceId ?: defaultVoice?.id) == voice.id,
                        onClick = { onVoicePick(voice.id) }
                    )
                }
                if (voiceChoices.isEmpty()) {
                    Text(
                        "No picked voices for this chapter's language — " +
                            "the language's own online voice reads it.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (voiceHasOverride) {
                TextButton(onClick = onVoiceReset) {
                    Text("Use the settings for all books")
                }
            }
        }

        SheetSection("Speed") {
            // v1.5.41 (audit item 3): the five rates stay as
            // quick picks and the slider beneath sets any rate
            // in the validated range — speech rate is a
            // continuous quantity and was capped at the chips.
            // The stored value was always a plain float, so no
            // storage change; chip selection was already exact,
            // so a custom rate lights no chip.
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (rate in listOf(0.75f, 1f, 1.25f, 1.5f, 2f)) {
                    SheetChip(
                        label = "${rate}×",
                        selected = speechRate == rate,
                        onClick = { onRateChange(rate) },
                        modifier = Modifier,
                        dotColor = null,

                    )
                }
            }
            SheetSlider(
                label = "Exact speed",
                valueText = "%.2f×".format(speechRate),
                value = speechRate,
                range = app.xreader.domain.reader
                    .ReaderValidation.SPEECH_RATE_RANGE,
                onChange = { v -> onRateChange(v) }
            )
        }

        // Code 143 (B5): the highlight switch — off stops
        // the spoken wash and the scroll-follow; the voice
        // keeps reading. The tint lives in Settings → Text
        // to speech.
        SheetSection("Highlight") {
            SheetSwitch(
                label = "Highlight the sentence being read",
                checked = ttsHighlightEnabled,
                onChange = { onTtsHighlightChange(it) }
            )
        }

        SheetSection("Sleep timer") {
            // v1.5.41 (audit item 3): the 10/20/30 picks stay,
            // and the slider beneath sets any length — the
            // timer's model (SleepMode.AfterMinutes) always
            // took a plain minute count, so no storage change.
            // The slider mirrors the active AfterMinutes value
            // when there is one (FocusSheet idiom: presets and
            // slider in sync both ways); a custom length lights
            // no preset chip.
            var customSleepMinutes by remember {
                mutableStateOf(
                    (ttsState.sleepMode as? SleepMode.AfterMinutes)
                        ?.minutes?.toFloat() ?: 20f
                )
            }
            val activeSleepMinutes =
                (ttsState.sleepMode as? SleepMode.AfterMinutes)?.minutes
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SheetChip(
                    label = "Off",
                    selected = ttsState.sleepMode == SleepMode.Off,
                    onClick = { onSleepChange(SleepMode.Off) },
                    modifier = Modifier,
                    dotColor = null,

                )
                for (minutes in listOf(10, 20, 30)) {
                    SheetChip(
                        label = "$minutes min",
                        selected = ttsState.sleepMode == SleepMode.AfterMinutes(minutes),
                        onClick = {
                            customSleepMinutes = minutes.toFloat()
                            onSleepChange(SleepMode.AfterMinutes(minutes))
                        },
                        modifier = Modifier,
                        dotColor = null,

                    )
                }
                SheetChip(
                    label = "End of chapter",
                    selected = ttsState.sleepMode == SleepMode.EndOfChapter,
                    onClick = { onSleepChange(SleepMode.EndOfChapter) },
                    modifier = Modifier,
                    dotColor = null,

                )
            }
            SheetSlider(
                label = "Exact length",
                valueText =
                    "${(activeSleepMinutes?.toFloat() ?: customSleepMinutes).roundToInt()} min",
                value = activeSleepMinutes?.toFloat()
                    ?: customSleepMinutes,
                range = 5f..120f,
                onChange = { v ->
                    customSleepMinutes = v
                    onSleepChange(
                        SleepMode.AfterMinutes(v.roundToInt())
                    )
                }
            )
            val remaining = ttsState.sleepRemainingMs
            if (remaining != null && ttsState.sleepMode != SleepMode.Off) {
                Text(
                    "Stops in ${formatClock(remaining / 1000.0)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        // Code 122 (S17): the listening cache's own line +
        // Clear — drawn only when the host routed the cache
        // door in (see the parameter note).
        if (onClearListeningCache != null) {
            SheetSection("Listening cache") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        if (listeningCacheBytes != null) {
                            "Saved voices on this phone · " +
                                app.xreader.data.files.StorageMeter
                                    .formatBytes(listeningCacheBytes)
                        } else {
                            "Saved voices on this phone"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onClearListeningCache) {
                        Text("Clear")
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/** Patch 12: one curated-voice row in the Listen sheet's Voice
 * section — a radio-style row (ring + filled centre when picked)
 * with the language default marked in words. */
@Composable
private fun VoicePickRow(
    label: String,
    note: String?,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            Modifier
                .size(20.dp)
                .border(
                    2.dp,
                    if (selected) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (selected) {
                Box(
                    Modifier
                        .size(10.dp)
                        .background(
                            MaterialTheme.colorScheme.primary, CircleShape
                        )
                )
            }
        }
        Column {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            if (note != null) {
                Text(
                    note,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatClock(totalSeconds: Double): String {
    val total = totalSeconds.toInt().coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
    else "%d:%02d".format(minutes, seconds)
}

// ---------------------------------------------------------------------------
// Chapter translation (Dec-7 update §B, Goldfish C-13)
// ---------------------------------------------------------------------------

/**
 * The dock Translate door's sheet: whole-chapter translation
 * through the EXISTING pipeline — the host wires
 * [app.xreader.ui.ai.AiSheetViewModel.translateChapter] (the
 * RawTranslator with its glossary/lore inputs) and the reader's
 * showTranslatedChapter/showOriginalChapter toggle. Progress
 * (with the live preview tail), errors and calm notes all ride
 * the AI view model's own state — the same words the Ask AI
 * page shows.
 *
 * NO-KEY behaviour (C-13 — the tile is never dead): with no AI
 * key, or with the translation feature switched off, the sheet
 * says so in plain words (the tree's existing NO_KEY pattern
 * from the Ask AI surface) and offers the door to set up the
 * key — it never renders a Translate button that cannot work.
 */
@Composable
fun ChapterTranslateSheet(
    aiState: app.xreader.ui.ai.AiSheetUiState,
    showingTranslation: Boolean,
    onTranslate: () -> Unit,
    onShowTranslation: () -> Unit,
    onShowOriginal: () -> Unit,
    onSetUpKey: () -> Unit
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SectionHeader(title = "Translate this chapter", eyebrow = "Reader",
    modifier = Modifier,
    actionText = null,
    onAction = null,

        )
        val featureOn = app.xreader.data.prefs.AiFeature.RAW_TRANSLATION in
            aiState.featuresOn
        when {
            !aiState.hasKey -> {
                Text(
                    "Translation needs an AI provider",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    "Add a free Gemini key (aistudio.google.com) or any " +
                        "other provider in More → Providers & keys. Keys stay " +
                        "encrypted on this device and are never synced. " +
                        "Reading works fully without one.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = onSetUpKey) {
                    Text("Set up an AI key")
                }
            }
            !featureOn -> {
                Text(
                    "Chapter translation is switched off",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    "Turn on “Raw translation” for your AI provider in " +
                        "More → Providers & keys, then this door translates " +
                        "the chapter you're reading.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(onClick = onSetUpKey) {
                    Text("Open Providers & keys")
                }
            }
            else -> {
                Text(
                    "Detected: ${aiState.detectedLanguage} — uses the " +
                        "book's glossary and lore. The original is " +
                        "never overwritten.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TextButton(
                    onClick = onTranslate,
                    enabled = !aiState.translating
                ) {
                    Text(
                        if (aiState.translating) {
                            "Translating…"
                        } else if (aiState.translationExists) {
                            "Translate again"
                        } else {
                            "Translate this chapter"
                        }
                    )
                }
                if (aiState.translating) {
                    androidx.compose.material3.LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (aiState.translationPreview.isNotBlank()) {
                        Text(
                            "…" + aiState.translationPreview,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                aiState.translationError?.let { error ->
                    Text(
                        error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = errorTextColor()
                    )
                }
                aiState.translationNote?.let { note ->
                    Text(
                        note,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (aiState.translationExists) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = onShowTranslation,
                            enabled = !showingTranslation
                        ) { Text("Show translation") }
                        TextButton(
                            onClick = onShowOriginal,
                            enabled = showingTranslation
                        ) { Text("Show original") }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ---------------------------------------------------------------------------
// Chapters / Bookmarks / Highlights (PLAN §2.4 #7)
// ---------------------------------------------------------------------------

@Composable
fun TocSheet(
    chapters: List<Chapter>,
    /** MR-4 (R5/R8): the chapters' Contents depth, parallel
     * to [chapters] — FB2 books only today. A size mismatch
     * renders flat. The indent pads the TITLE only (R8:
     * level × 15dp); a chapter is bold when the NEXT chapter
     * is deeper (Moon+'s hasSubChapter seat). */
    chapterLevels: List<Int> = emptyList(),
    currentChapterIndex: Int,
    /** Part 2: the book's own TOC, bridged to chapter
     * positions — when non-empty, the Chapters tab lists
     * THESE entries instead of the raw chapter rows. */
    tocEntries: List<ReaderTocEntry> = emptyList(),
    /** Part 2: the TOC entry the live position has reached
     * (-1 before the first) — the rows' current highlight. */
    currentTocEntryIndex: Int = -1,
    bookmarks: List<Bookmark>,
    highlights: List<Highlight>,
    onJumpChapter: (Int) -> Unit,
    onJumpToPosition: (chapterIndex: Int, charOffset: Int) -> Unit,
    onDeleteBookmark: (Bookmark) -> Unit,
    onDeleteHighlight: (Highlight) -> Unit,
    onEditHighlightNote: (Highlight) -> Unit,
    /** Phase 6: share a highlight as a quote-card PNG. */
    onQuoteCard: (Highlight) -> Unit = {},
    /** Code 122 (S18, audit #17): the current chapter's
     * progress (0f..1f) — the same chapterFraction the reader
     * state already publishes for the chrome. Rendered as the
     * spec's progress line on the current-chapter row only.
     * Null (the default) = the host supplied none and no line
     * is drawn. HOST WIRING: ReaderScreen's TocSheet call must
     * pass state.chapterFraction here. */
    currentChapterProgress: Float? = null,
    /** MR-6 Item 7: the "Re-detect chapters" door (Moon+'s
     * PrefChapters in kind). Non-null only for local TXT books —
     * the host passes it only there, so no other format grows
     * the door. [redetectAvailable] is the file-gone rule: false
     * disables the door and shows the plain words instead. */
    onRedetectChapters: (() -> Unit)? = null,
    redetectAvailable: Boolean = false,
    redetectBusy: Boolean = false,
    redetectNote: String? = null,
    onDismissRedetectNote: () -> Unit = {},
    /** Dec-7 update (§B): the book title for this sheet's
     * header — the top strip no longer carries it, so the
     * Chapters sheet is where the book is named. */
    headerBookTitle: String? = null,
    /** Dec-7 update (§B): the time estimates that used to ride
     * the deleted progress pill ("≈52 min in chapter · ≈6 h in
     * book") — they live in this header now (and in the Listen
     * sheet). Null = the host has no honest estimate. */
    timeEstimateLine: String? = null,
    /** Dec-7 update (§B row 14): the Book page door in this
     * header (the top-strip title's long-press is the other). */
    onOpenBookPage: (() -> Unit)? = null
) {
    // Code 120 (§2.11 Reader): in the Material 3 design the
    // sheet opens on the design's Contents-tab knob; Nocturne
    // opens on Chapters exactly as before.
    val designState = app.xreader.ui.theme.LocalDesignState.current
    var tab by remember {
        mutableIntStateOf(
            if (designState.design !=
                app.xreader.data.prefs.AppDesign.NOCTURNE
            ) {
                when (designState.contentsTab) {
                    app.xreader.data.prefs.M3ContentsTab.CHAPTERS -> 0
                    app.xreader.data.prefs.M3ContentsTab.BOOKMARKS -> 1
                    app.xreader.data.prefs.M3ContentsTab.HIGHLIGHTS -> 2
                }
            } else {
                0
            }
        )
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        SectionHeader(title = "Contents", eyebrow = "This book",
    modifier = Modifier,
    actionText = null,
    onAction = null,

        )
        // Dec-7 update (§B): the sheet header carries the book
        // title (the top strip shows the chapter only), the
        // Book page door, and the time estimates that left the
        // page with the deleted progress pill.
        if (!headerBookTitle.isNullOrBlank()) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    headerBookTitle,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (onOpenBookPage != null) {
                    TextButton(onClick = onOpenBookPage) {
                        Text("Book page")
                    }
                }
            }
        }
        if (timeEstimateLine != null) {
            Text(
                timeEstimateLine,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(8.dp))
        TabRow(selectedTabIndex = tab) {
            // Code 121 (S18): the M3 sheet's tabs are
            // Contents · Bookmarks · Highlights; Nocturne's
            // first tab keeps its shipped "Chapters" name.
            Tab(
                selected = tab == 0, onClick = { tab = 0 },
                text = {
                    Text(
                        if (designState.design !=
                            app.xreader.data.prefs.AppDesign.NOCTURNE
                        ) "Contents" else "Chapters"
                    )
                }
            )
            Tab(
                selected = tab == 1, onClick = { tab = 1 },
                text = { Text("Bookmarks (${bookmarks.size})") }
            )
            Tab(
                selected = tab == 2, onClick = { tab = 2 },
                text = { Text("Highlights (${highlights.size})") }
            )
        }
        // A-121-1 (owner approval, 2026-11-24): in the M3
        // branch only, a Contents list longer than 100 rows
        // gains the range jump bar at its head. The rows
        // counted are the rows shown — the book's own TOC
        // entries when it has them, else the chapter rows.
        // Nocturne and short lists render exactly as before
        // (the tab-0 list state is simply hoisted; its
        // behaviour is unchanged).
        val contentsRowCount = if (tocEntries.isNotEmpty()) {
            tocEntries.size
        } else {
            chapters.size
        }
        val contentsGrouped =
            designState.design !=
                app.xreader.data.prefs.AppDesign.NOCTURNE &&
                contentsRowCount > CHAPTER_RANGE_THRESHOLD
        val contentsListState = rememberLazyListState()
        val contentsScope = rememberCoroutineScope()
        val contentsRange by remember(contentsRowCount) {
            derivedStateOf {
                (contentsListState.firstVisibleItemIndex /
                    CHAPTER_RANGE_SIZE).coerceIn(
                    0,
                    ((contentsRowCount - 1) /
                        CHAPTER_RANGE_SIZE).coerceAtLeast(0)
                )
            }
        }
        when (tab) {
            0 -> Column {
                // MR-6 Item 10: the Contents counter line —
                // Moon+'s `(lastChapter + 1) / chapters.size()`,
                // added for all text formats (the reader chrome
                // already had a counter; the sheet itself did
                // not). Counts the rows shown: the book's own
                // TOC entries when it has them, else chapters.
                val counterCurrent = if (tocEntries.isNotEmpty()) {
                    (currentTocEntryIndex + 1).coerceAtLeast(1)
                } else {
                    currentChapterIndex + 1
                }
                Text(
                    text = "($counterCurrent / $contentsRowCount)",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 4.dp)
                )
                // Dec-7 update (§B row 13, Goldfish C-12): the
                // numeric Go-to-chapter field — NEW here (the
                // ⋮ menu's item rehomed; no jump field existed
                // in this sheet before). It jumps by the row
                // number the list itself shows: a chapter row
                // jumps straight to it; a TOC entry jumps to
                // the entry's own position.
                var jumpText by remember { mutableStateOf("") }
                val jumpTarget = jumpText.trim().toIntOrNull()
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = jumpText,
                        onValueChange = { value ->
                            jumpText = value.filter { it.isDigit() }
                        },
                        label = { Text("Go to chapter") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = {
                            val target = jumpTarget ?: return@TextButton
                            val rowIndex = target - 1
                            if (tocEntries.isNotEmpty()) {
                                tocEntries.getOrNull(rowIndex)?.let { entry ->
                                    onJumpToPosition(
                                        entry.chapterIndex, entry.charOffset
                                    )
                                }
                            } else if (rowIndex in chapters.indices) {
                                onJumpChapter(rowIndex)
                            }
                            jumpText = ""
                        },
                        enabled = jumpTarget != null &&
                            jumpTarget in 1..contentsRowCount
                    ) { Text("Go") }
                }
                // MR-6 Item 7: the re-detect door (TXT only —
                // the host passes the callback only there).
                if (onRedetectChapters != null) {
                    if (redetectNote != null) {
                        Text(
                            text = redetectNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onDismissRedetectNote() }
                                .padding(vertical = 4.dp)
                        )
                    }
                    TextButton(
                        onClick = onRedetectChapters,
                        enabled = redetectAvailable && !redetectBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (redetectBusy) {
                                "Re-detecting chapters…"
                            } else {
                                "Re-detect chapters"
                            }
                        )
                    }
                    if (!redetectAvailable) {
                        Text(
                            text = "Source file unavailable — " +
                                "re-import to re-detect chapters.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }
                }
                if (contentsGrouped) {
                    ChapterRangeBar(
                        totalCount = contentsRowCount,
                        selectedRange = contentsRange,
                        onSelectRange = { range ->
                            contentsScope.launch {
                                contentsListState.scrollToItem(
                                    range * CHAPTER_RANGE_SIZE
                                )
                            }
                        }
                    )
                }
                LazyColumn(
                    state = contentsListState,
                    modifier = Modifier.heightIn(max = 480.dp)
                ) {
                // Micro-build M: the chapter's AI summary no
                // longer rides at the top of Contents (the
                // owner's ruling — Contents is the book's own
                // list, nothing else; summaries live on the
                // book page and in the AI sheet).
                if (tocEntries.isNotEmpty()) {
                    // Part 2: the book's own Contents — the
                    // TOC's entries in the book's order. Each
                    // row carries its target segment's state
                    // (the read tick, the "saved" word) exactly
                    // as chapter rows render it, is highlighted
                    // at the entry the live position has
                    // reached, and jumps to the entry's own
                    // position — fragment offset included.
                    itemsIndexed(
                        tocEntries,
                        key = { index, _ -> "toc-$index" }
                    ) { index, entry ->
                        val segment =
                            chapters.getOrNull(entry.chapterIndex)
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onJumpToPosition(
                                        entry.chapterIndex,
                                        entry.charOffset
                                    )
                                }
                                // Code 121 (S18): the current
                                // chapter sits in
                                // secondaryContainer under M3.
                                .background(
                                    if (designState.design !=
                                        app.xreader.data.prefs
                                            .AppDesign.NOCTURNE &&
                                        index == currentTocEntryIndex
                                    ) {
                                        MaterialTheme.colorScheme
                                            .secondaryContainer
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .padding(
                                    horizontal = 8.dp, vertical = 12.dp
                                ),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "${index + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                                modifier = Modifier
                                    .size(width = 40.dp, height = 20.dp)
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    entry.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (
                                        index == currentTocEntryIndex
                                    ) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                // Code 122 (S18): the current
                                // entry's progress line.
                                if (index == currentTocEntryIndex &&
                                    currentChapterProgress != null
                                ) {
                                    Text(
                                        "${(currentChapterProgress * 100).toInt()}%",
                                        style = MaterialTheme.typography
                                            .bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                                }
                            }
                            if (segment?.read == true) {
                                Icon(
                                    Icons.Filled.Check, "Read",
                                    tint = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            if (segment?.contentPath != null) {
                                Text(
                                    "saved",
                                    style = MaterialTheme.typography
                                        .labelSmall,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                    modifier = Modifier
                                        .padding(start = 8.dp)
                                )
                            }
                        }
                    }
                } else {
                // MR-4 (R8): levels apply only when parallel.
                val levels = if (chapterLevels.size == chapters.size) {
                    chapterLevels
                } else {
                    emptyList()
                }
                itemsIndexed(chapters, key = { _, ch -> ch.id }) { index, chapter ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { onJumpChapter(index) }
                            .background(
                                if (designState.design !=
                                    app.xreader.data.prefs
                                        .AppDesign.NOCTURNE &&
                                    index == currentChapterIndex
                                ) {
                                    MaterialTheme.colorScheme
                                        .secondaryContainer
                                } else {
                                    Color.Transparent
                                }
                            )
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "${index + 1}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(width = 40.dp, height = 20.dp)
                        )
                        Column(
                            Modifier
                                .weight(1f)
                                // R8: the indent pads the
                                // TITLE only — level × 15dp.
                                .padding(
                                    start = ((levels.getOrNull(index) ?: 0) * 15).dp
                                )
                        ) {
                            Text(
                                chapter.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (index == currentChapterIndex) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                // MR-4 (R8): bold when the next
                                // chapter sits deeper (it has
                                // sub-chapters).
                                fontWeight = if (
                                    (levels.getOrNull(index + 1) ?: 0) >
                                    (levels.getOrNull(index) ?: 0)
                                ) {
                                    FontWeight.Bold
                                } else {
                                    null
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            // Code 122 (S18): the current
                            // chapter's progress line.
                            if (index == currentChapterIndex &&
                                currentChapterProgress != null
                            ) {
                                Text(
                                    "${(currentChapterProgress * 100).toInt()}%",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant
                                )
                            }
                        }
                        if (chapter.read) {
                            Icon(
                                Icons.Filled.Check, "Read",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        // v1.0.6.2 (R2): a quiet "saved" word for
                        // chapters already on the phone — it reads
                        // offline and opens instantly.
                        if (chapter.contentPath != null) {
                            Text(
                                "saved",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(start = 8.dp)
                            )
                        }
                    }
                }
                }
                }
            }
            1 -> LazyColumn(Modifier.heightIn(max = 480.dp)) {
                if (bookmarks.isEmpty()) {
                    item {
                        Text(
                            "No bookmarks yet. Tap the bookmark button while " +
                                "reading to mark a place.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                items(bookmarks, key = { it.id }) { bookmark ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                onJumpToPosition(bookmark.chapterIndex, bookmark.charOffset)
                            }
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                bookmark.label.ifBlank {
                                    chapters.getOrNull(bookmark.chapterIndex)?.title
                                        ?: "Chapter ${bookmark.chapterIndex + 1}"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                "Chapter ${bookmark.chapterIndex + 1}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDeleteBookmark(bookmark) }) {
                            Icon(Icons.Filled.Delete, "Remove bookmark")
                        }
                    }
                }
            }
            else -> LazyColumn(Modifier.heightIn(max = 480.dp)) {
                if (highlights.isEmpty()) {
                    item {
                        Text(
                            "No highlights yet. In Scroll mode, press and hold " +
                                "a paragraph to highlight it.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(16.dp)
                        )
                    }
                }
                items(highlights, key = { it.id }) { highlight ->
                    val chapterIndex = chapters.indexOfFirst { it.id == highlight.chapterId }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (chapterIndex >= 0) {
                                    onJumpToPosition(chapterIndex, highlight.startOffset)
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Code 121 (S18): a highlight shows its
                        // stored colour as a dot — the colour is
                        // data, rendered as picked in both
                        // designs (trace T6).
                        Box(
                            Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(
                                    Color(highlightTintForToken(highlight.color))
                                )
                        )
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                highlight.quotedText,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 2, overflow = TextOverflow.Ellipsis
                            )
                            val note = highlight.note
                            Text(
                                if (note != null) "Note: $note"
                                else "Tap the note button to add one",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1, overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { onQuoteCard(highlight) }) {
                            Icon(Icons.Filled.Share, "Share as quote card")
                        }
                        IconButton(onClick = { onEditHighlightNote(highlight) }) {
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, "Edit note")
                        }
                        IconButton(onClick = { onDeleteHighlight(highlight) }) {
                            Icon(Icons.Filled.Delete, "Remove highlight")
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

// ---------------------------------------------------------------------------
// Focus timer (PLAN §2.4 #28)
// ---------------------------------------------------------------------------

@OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    ExperimentalMaterial3Api::class
)
@Composable
fun FocusSheet(
    focus: FocusUiState,
    onStart: (minutes: Int, soundscape: Soundscape) -> Unit,
    onPauseResume: () -> Unit,
    onStop: () -> Unit,
    onAcknowledgeDone: () -> Unit
) {
    var customMinutes by remember { mutableStateOf(25f) }
    var soundscape by remember { mutableStateOf(Soundscape.NONE) }
    // Code 121 (S22): under M3 the sheet's form is the
    // expressive time picker + the wavy progress ring; the
    // Nocturne form below is untouched.
    val focusIsM3 = app.xreader.ui.theme.LocalDesignState.current.design !=
        app.xreader.data.prefs.AppDesign.NOCTURNE
    val focusTimePickerState =
        rememberTimePickerState(
            initialHour = 0, initialMinute = 25, is24Hour = true
        )
    val focusPickerMinutes =
        focusTimePickerState.hour * 60 + focusTimePickerState.minute
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        SectionHeader(title = "Focus timer", eyebrow = "Reader",
    modifier = Modifier,
    actionText = null,
    onAction = null,

        )
        when (focus.state) {
            app.xreader.domain.reader.FocusState.IDLE -> {
                Text(
                    "Read without interruptions. Finishing a full session " +
                        "earns a focus bonus for this book.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (focusIsM3) {
                    TimePicker(
                        state = focusTimePickerState,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (preset in listOf(25, 50)) {
                            SheetChip(
                                label = "$preset min",
                                selected = customMinutes.roundToInt() == preset,
                                onClick = { customMinutes = preset.toFloat() },
                                modifier = Modifier,
                                dotColor = null,

                            )
                        }
                    }
                    SheetSlider(
                        label = "Session length",
                        valueText = "${customMinutes.roundToInt()} min",
                        value = customMinutes,
                        range = 5f..120f,
                        onChange = { customMinutes = it }
                    )
                }
                SheetSection("Soundscape") {
                    androidx.compose.foundation.layout.FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        for (sound in Soundscape.entries) {
                            SheetChip(
                                label = when (sound) {
                                            Soundscape.NONE -> "Quiet"
                                            Soundscape.RAIN -> "Rain"
                                            Soundscape.FIREPLACE -> "Fireplace"
                                            Soundscape.FOREST -> "Forest"
                                        },
                                selected = soundscape == sound,
                                onClick = { soundscape = sound },
                                modifier = Modifier,
                                dotColor = null,
                            
                            )
                        }
                    }
                }
                PrimaryPill(
                    text = "Start focusing",
                    onClick = {
                        onStart(
                            if (focusIsM3) {
                                focusPickerMinutes.coerceIn(1, 120)
                            } else {
                                customMinutes.roundToInt()
                            },
                            soundscape
                        )
                    },
                    modifier = Modifier,
                    enabled = true,

                )
            }
            app.xreader.domain.reader.FocusState.RUNNING,
            app.xreader.domain.reader.FocusState.PAUSED -> {
                if (focusIsM3) {
                    // S22: the running state is the wavy ring
                    // with the remaining time at its centre.
                    Box(
                        Modifier
                            .size(160.dp)
                            .align(Alignment.CenterHorizontally),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularWavyProgressIndicator(
                            progress = {
                                    val total =
                                        focus.durationMinutes * 60_000f
                                    if (total > 0f) {
                                        (focus.remainingMs / total)
                                            .coerceIn(0f, 1f)
                                    } else {
                                        0f
                                    }
                                },
                                modifier = Modifier.size(160.dp)
                            )
                        Text(
                            formatClock(focus.remainingMs / 1000.0),
                            style = MaterialTheme.typography.headlineSmall
                        )
                    }
                } else {
                    Text(
                        formatClock(focus.remainingMs / 1000.0),
                        style = MaterialTheme.typography.displayMedium,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }
                Text(
                    if (focus.state == app.xreader.domain.reader.FocusState.RUNNING) {
                        "Focusing — ${focus.soundscape.name.lowercase()} " +
                            "soundscape, ${focus.durationMinutes} min session"
                    } else {
                        "Paused — a paused session still counts, but the " +
                            "uninterrupted bonus needs a clean run"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PrimaryPill(
                        text = if (focus.state ==
                            app.xreader.domain.reader.FocusState.RUNNING
                        ) "Pause" else "Resume",
                        onClick = onPauseResume,
                        modifier = Modifier,
                        enabled = true,
                    
                    )
                    PrimaryPill(text = "End session", onClick = onStop,
    modifier = Modifier,
    enabled = true,

                    )
                }
            }
            app.xreader.domain.reader.FocusState.DONE -> {
                Text(
                    "Focus complete",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    if (focus.completedUninterrupted) {
                        "A full uninterrupted session — the focus bonus " +
                            "will be added to this book's reading time."
                    } else {
                        "Session finished. Pauses along the way mean no " +
                            "uninterrupted bonus this time."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PrimaryPill(text = "Done", onClick = onAcknowledgeDone,
    modifier = Modifier,
    enabled = true,

                )
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}
