package app.xreader.ui.more

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.xreader.data.prefs.AppDesign
import app.xreader.data.prefs.DesignState
import app.xreader.data.prefs.M3BookAction
import app.xreader.data.prefs.M3BookHeader
import app.xreader.data.prefs.M3CatalogueColumns
import app.xreader.data.prefs.M3ColourSource
import app.xreader.data.prefs.M3ColourStyle
import app.xreader.data.prefs.M3ContentsTab
import app.xreader.data.prefs.M3DensityChoice
import app.xreader.data.prefs.M3DownloadsSort
import app.xreader.data.prefs.M3ExploreSide
import app.xreader.data.prefs.M3GalleryColumns
import app.xreader.data.prefs.M3HistoryGrouping
import app.xreader.data.prefs.M3LibraryTab
import app.xreader.data.prefs.M3ListView
import app.xreader.data.prefs.M3MotionChoice
import app.xreader.data.prefs.M3NavForm
import app.xreader.data.prefs.M3RepoSort
import app.xreader.data.prefs.M3TabLabels
import app.xreader.data.prefs.M3ThemeMode
import app.xreader.data.prefs.M3VocabSort
import app.xreader.ui.common.ColourWheelPickerDialog
import app.xreader.ui.common.NocturneChip
import app.xreader.ui.common.NocturneSwitch
import app.xreader.ui.theme.m3DarkTheme
// Code 121 (R30): the Material 3 Customise page's imports.
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Healing
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import app.xreader.ui.theme.ReaderPalettes
import app.xreader.ui.theme.maxContrast
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.collectAsState
import app.xreader.data.prefs.AppearanceValidation
import app.xreader.ui.common.ColourBar
import app.xreader.ui.common.ColourBarSelection

/**
 * Code 120 (design §2.11 + addendum M1): the Design page of
 * Customise — the whole-app design switch at the top, and below
 * it the Material 3 design's knobs, grouped under their map
 * section names (Colour theme · Navigation · Library & book
 * page · History · Reader · Motion & advanced). Each writes
 * DesignPrefs only, and Nocturne's knobs stay on Nocturne's
 * own pages, untouched. The two designs are independent
 * worlds: switching carries nothing across, and each design
 * resumes exactly as it was left.
 *
 * Code 120 completion (owner, 2026-11-24 — the book page is
 * not frozen, and the M3 design is built fully, all app): the
 * map's remaining knobs are rendered here too — the book-page
 * header/action forms (R8) and the vocabulary sort (R10) and
 * lore view (R11) under Library & book page, Downloads sort +
 * chapter size, the Explore set, and the Profile set with the
 * generated-art columns (R33). Every control below is wired to
 * its surface under Material 3; under Nocturne none of them is
 * shown and no surface reads them.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DesignPageContent(
    state: DesignState,
    viewModel: CustomiseViewModel
) {
    Text(
        "The app's whole design. Each design keeps its own " +
            "colours and settings — switching never carries " +
            "anything across.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    DesignChoiceCard(
        name = "Material 3",
        line = "Paper-warm and editorial — Fraunces serif, " +
            "and your phone's colours or any colour you pick.",
        selected = state.design == AppDesign.EDITORIAL
    ) { viewModel.setDesign(AppDesign.EDITORIAL) }
    DesignChoiceCard(
        name = "Nocturne",
        line = "Violet on black glass — Xreader's own design.",
        selected = state.design == AppDesign.NOCTURNE
    ) { viewModel.setDesign(AppDesign.NOCTURNE) }

    // This page composes inside Nocturne's Customise hub (the
    // family hub carries the Material 3 design's own knobs),
    // so what follows is Nocturne's standing note. Code 124:
    // the code-120 knob set that stood below the cards served
    // the removed MATERIAL3 design only and is gone with it.
    Text(
        "Nocturne's knobs live on the pages below — Colour " +
            "theme, Glass & surfaces, Navigation and the " +
            "rest. Material 3 keeps its own knobs in its own " +
            "Customise.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    DesignSwitch(
        label = "Launch intro",
        description = "The short intro when the app opens.",
        checked = state.launchIntro,
        onChange = viewModel::setLaunchIntro
    )
    // §D5 parity (owner Q6, both faces get the knob):
    // catalogueColumns is the ONE design knob the two faces
    // SHARE — the catalogue reads it under Nocturne too
    // (SourceCatalogScreen), so Nocturne must expose it too;
    // until now only the M3 Explore group did, leaving a
    // Nocturne user no door to it. It stands here on the
    // Design page (the Nocturne hub has no Explore door),
    // in this hub's own chip-row idiom — a label plus a
    // wrapping NocturneChip row, as on every other Nocturne
    // hub page — wired to the SAME setter and the SAME
    // DesignState field the M3 row uses. No new prefs key.
    Text("Catalogue posters", style = MaterialTheme.typography.bodyLarge)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        NocturneChip(
            selected = state.catalogueColumns == M3CatalogueColumns.TWO,
            onClick = { viewModel.setM3CatalogueColumns(M3CatalogueColumns.TWO) },
            label = "Two"
        )
        NocturneChip(
            selected = state.catalogueColumns == M3CatalogueColumns.THREE,
            onClick = { viewModel.setM3CatalogueColumns(M3CatalogueColumns.THREE) },
            label = "Three"
        )
    }
}

/** One design card on the Design page — the Colour theme
 * page's card idiom: name, one line, "In use" when active. */
@Composable
private fun DesignChoiceCard(
    name: String,
    line: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.outline,
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            Text(
                line,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (selected) {
            Text(
                "In use",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
private fun DesignSectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.padding(top = 8.dp)
    )
}

/** A labelled chip choice — the Customise pages' own idiom
 * (label + wrapping FilterChip row). */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun <T> DesignChoice(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onPick: (T) -> Unit
) {
    Text(label, style = MaterialTheme.typography.bodyLarge)
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (value, text) ->
            FilterChip(
                selected = value == selected,
                onClick = { onPick(value) },
                label = { Text(text) }
            )
        }
    }
}

/** A switch row in the Customise idiom (label + description +
 * the kit switch). */
@Composable
private fun DesignSwitch(
    label: String,
    description: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge)
            Text(
                description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        NocturneSwitch(
            checked = checked,
            onCheckedChange = onChange,
            modifier = Modifier,
            enabled = true
        )
    }
}

// ────────────────────────────────────────────────────────────────
// Code 122 (Settings V2 — owner's pick: Option B, the DOOR HUB):
// Customise under Material 3 is a dashboard of eleven door
// cards and NOTHING else — zero controls on the root. Each door
// carries a LIVE state summary read from the same prefs/state
// this page always read (live values in primary), and opens its
// group's own short focused page, composed in Option A's
// language: tonal group cards (surfaceContainerLow) of joined
// rows, spec SingleChoiceSegmentedButtonRows with filled picked
// states + check, spec Switches with check thumbs. Every R30
// group keeps its home and ALL its controls — the inventory is
// exactly the groups the one-page M3CustomisePage held in code
// 121 (Design · Library · Reader · Manga reader · Downloads ·
// Explore · Performance · Accessibility & motion ·
// Sources & repairs · Advanced). Code 139 (B7): Storage
// left this hub — it is its own destination (M3StorageScreen
// below), opened from the Me hub. Nocturne's hub never calls
// this composable.
// ────────────────────────────────────────────────────────────────

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun M3CustomisePage(
    state: CustomiseViewModel.UiState,
    viewModel: CustomiseViewModel,
    onBack: () -> Unit
) {
    val design = state.design
    val appearance = state.appearance
    val library = state.library
    val reader = state.reader
    val repairCount by viewModel.repairCount.collectAsState()
    var confirmReset by remember { mutableStateOf(false) }
    var confirmLegacy by remember { mutableStateOf(false) }
    val legacyNote by viewModel.legacyClearNote.collectAsState()
    // The open focused page's door id, or null for the hub.
    var openDoor by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(enabled = openDoor != null) { openDoor = null }
    val doorTitles = mapOf(
        "design" to "Design",
        // Patch B (gaps 56/57): Navigation gets its own door
        // in this hub — Start screen, tab labels (incl.
        // Icons only) and the nav-form knob live here, the
        // M3 counterparts of Nocturne's Navigation page.
        "navigation" to "Navigation",
        "library" to "Library",
        "reader" to "Reader",
        "manga" to "Manga reader",
        "downloads" to "Downloads",
        "explore" to "Explore",
        "performance" to "Performance",
        "accessibility" to "Accessibility & motion",
        "sources" to "Sources & repairs",
        "advanced" to "Advanced"
    )
    Column(Modifier.fillMaxWidth()) {
        TopAppBar(
            title = { Text(doorTitles[openDoor] ?: "Customise") },
            navigationIcon = {
                IconButton(onClick = {
                    if (openDoor != null) openDoor = null else onBack()
                }) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back"
                    )
                }
            }
        )
        // Code 124 (audit D16): the terminal padding repays
        // the shell's dock clearance — under the Material 3
        // design's floating pill every branch of this page
        // (the hub and all eleven focused pages share this one
        // scroll column) trapped its tail 16dp short of the
        // pill. One fix point, every branch.
        val dockClearance = app.xreader.ui.theme.LocalDockClearance.current
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 16.dp, end = 16.dp, top = 8.dp,
                    bottom = app.xreader.ui.theme
                        .effectiveBottomPadding(16.dp, dockClearance)
                ),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            when (openDoor) {
                null -> {
                    // ── THE HUB: eleven doors, zero controls ──
                    Text(
                        "One door per group. Each door says how " +
                            "things stand right now — nothing is " +
                            "set from this page.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(
                            horizontal = 4.dp, vertical = 4.dp
                        )
                    )
                    M3DoorCard(
                        groupIndex = 0,
                        groupCount = 11,
                        icon = Icons.Filled.Palette,
                        title = "Design",
                        summary = m3DoorSummary(
                            when (design.design) {
                                AppDesign.EDITORIAL -> "Material 3"
                                AppDesign.NOCTURNE -> "Nocturne"
                            } to true,
                            " · " to false,
                            when {
                                design.design == AppDesign.EDITORIAL ->
                                    "Paper & sage"
                                design.colourSource ==
                                    M3ColourSource.DYNAMIC ->
                                    "Dynamic colour"
                                else -> "Picked colour"
                            } to true,
                            " · Motion: " to false,
                            when (design.motionChoice) {
                                M3MotionChoice.EXPRESSIVE -> "Expressive"
                                M3MotionChoice.STANDARD -> "Standard"
                                M3MotionChoice.REDUCED -> "Reduced"
                            } to true
                        ),
                        onClick = { openDoor = "design" }
                    )
                    M3DoorCard(
                        groupIndex = 1,
                        groupCount = 11,
                        icon = Icons.Filled.Explore,
                        title = "Navigation",
                        summary = m3DoorSummary(
                            "Start screen: " to false,
                            when (library.startScreen) {
                                app.xreader.data.library.StartScreen
                                    .LIBRARY -> "Library"
                                app.xreader.data.library.StartScreen
                                    .CONTINUE_READING -> "Continue reading"
                                app.xreader.data.library.StartScreen
                                    .DOWNLOADS -> "Downloads"
                            } to true,
                            " · Labels: " to false,
                            when (design.tabLabels) {
                                M3TabLabels.ALWAYS -> "Always"
                                M3TabLabels.SELECTED_ONLY -> "Selected only"
                                M3TabLabels.ICONS_ONLY -> "Icons only"
                            } to true,
                            // Code 139 (B12): the shared
                            // indicator choice stands on the
                            // door too, as it does in the bar.
                            " · Indicator: " to false,
                            when (library.navIndicatorStyle) {
                                app.xreader.data.library
                                    .NavIndicatorStyle.GOOEY -> "Gooey"
                                app.xreader.data.library
                                    .NavIndicatorStyle.WORM -> "Worm"
                                app.xreader.data.library
                                    .NavIndicatorStyle.LENS ->
                                    "Liquid lens"
                                app.xreader.data.library
                                    .NavIndicatorStyle.SLIDE -> "Slide"
                                app.xreader.data.library
                                    .NavIndicatorStyle.BUBBLE -> "Bubble"
                                app.xreader.data.library
                                    .NavIndicatorStyle.NOTCH -> "Notch"
                                app.xreader.data.library
                                    .NavIndicatorStyle.EXPANDING ->
                                    "Expanding"
                                app.xreader.data.library
                                    .NavIndicatorStyle.SEGMENTED ->
                                    "Segmented"
                                app.xreader.data.library
                                    .NavIndicatorStyle.SQUIRCLE ->
                                    "Square"
                                app.xreader.data.library
                                    .NavIndicatorStyle.RING -> "Ring"
                                app.xreader.data.library
                                    .NavIndicatorStyle.DOT -> "Dot"
                                app.xreader.data.library
                                    .NavIndicatorStyle.TOPLINE ->
                                    "Top line"
                                app.xreader.data.library
                                    .NavIndicatorStyle.GLOW -> "Glow"
                                app.xreader.data.library
                                    .NavIndicatorStyle.MINIMAL ->
                                    "Minimal"
                                app.xreader.data.library
                                    .NavIndicatorStyle.FLASHY ->
                                    "Flashy"
                                app.xreader.data.library
                                    .NavIndicatorStyle.PLAIN -> "Plain"
                                app.xreader.data.library
                                    .NavIndicatorStyle.WAVE -> "Wave"
                            } to true
                        ),
                        onClick = { openDoor = "navigation" }
                    )
                    M3DoorCard(
                        groupIndex = 2,
                        groupCount = 11,
                        icon = Icons.Filled.LibraryBooks,
                        title = "Library",
                        summary = m3DoorSummary(
                            "Continue carousel " to false,
                            (if (design.libraryContinueRail) "on" else "off") to true,
                            " · Opens on " to false,
                            when (design.libraryDefaultTab) {
                                M3LibraryTab.ALL -> "All"
                                M3LibraryTab.READING -> "Reading"
                                M3LibraryTab.PLAN_TO_READ -> "Plan to read"
                                M3LibraryTab.COMPLETED -> "Completed"
                                M3LibraryTab.ON_HOLD -> "On hold"
                                M3LibraryTab.DROPPED -> "Dropped"
                            } to true
                        ),
                        onClick = { openDoor = "library" }
                    )
                    M3DoorCard(
                        groupIndex = 3,
                        groupCount = 11,
                        icon = Icons.AutoMirrored.Filled.MenuBook,
                        title = "Reader",
                        summary = m3DoorSummary(
                            "Position line " to false,
                            (if (design.readerPositionLine) "on" else "off") to true,
                            " · Contents opens on " to false,
                            when (design.contentsTab) {
                                M3ContentsTab.CHAPTERS -> "Chapters"
                                M3ContentsTab.BOOKMARKS -> "Bookmarks"
                                M3ContentsTab.HIGHLIGHTS -> "Highlights"
                            } to true
                        ),
                        onClick = { openDoor = "reader" }
                    )
                    M3DoorCard(
                        groupIndex = 4,
                        groupCount = 11,
                        icon = Icons.Filled.AutoStories,
                        title = "Manga reader",
                        summary = m3DoorSummary(
                            "CBZ opens in " to false,
                            (if (state.cbzOpensInKomikku) {
                                "Komikku reader"
                            } else {
                                "Book reader"
                            }) to true,
                            " · Image mode: " to false,
                            reader.imageMode.label to true
                        ),
                        onClick = { openDoor = "manga" }
                    )
                    M3DoorCard(
                        groupIndex = 5,
                        groupCount = 11,
                        icon = Icons.Filled.Download,
                        title = "Downloads",
                        summary = m3DoorSummary(
                            "Finished list: " to false,
                            when (design.downloadsSort) {
                                M3DownloadsSort.RECENT -> "Recent"
                                M3DownloadsSort.TITLE -> "Title"
                                M3DownloadsSort.SIZE -> "Size"
                            } to true,
                            " · Auto-download " to false,
                            (if (library.autoDownloadTracked) "on" else "off") to true
                        ),
                        onClick = { openDoor = "downloads" }
                    )
                    M3DoorCard(
                        groupIndex = 6,
                        groupCount = 11,
                        icon = Icons.Filled.Explore,
                        title = "Explore",
                        summary = m3DoorSummary(
                            "Opens on " to false,
                            when (design.exploreSide) {
                                M3ExploreSide.LAST_USED -> "Last used"
                                M3ExploreSide.NOVELS -> "Novels"
                                M3ExploreSide.MANGA -> "Manga"
                            } to true,
                            " · Group sources " to false,
                            (if (design.exploreGrouping) "on" else "off") to true
                        ),
                        onClick = { openDoor = "explore" }
                    )
                    M3DoorCard(
                        groupIndex = 7,
                        groupCount = 11,
                        icon = Icons.Filled.Speed,
                        title = "Performance",
                        summary = m3DoorSummary(
                            "Tier: " to false,
                            when (appearance.performanceMode) {
                                app.xreader.data.prefs.PerformanceMode.AUTOMATIC -> "Automatic"
                                app.xreader.data.prefs.PerformanceMode.SMOOTH -> "Smooth"
                                app.xreader.data.prefs.PerformanceMode.BEST_LOOKING -> "Best looking"
                            } to true
                        ),
                        onClick = { openDoor = "performance" }
                    )
                    M3DoorCard(
                        groupIndex = 8,
                        groupCount = 11,
                        icon = Icons.Filled.Accessibility,
                        title = "Accessibility & motion",
                        summary = m3DoorSummary(
                            "App size " to false,
                            AppearanceValidation.formatAppSize(appearance.appSize) to true,
                            " · Theme: " to false,
                            when (design.themeMode) {
                                M3ThemeMode.DARK -> "Dark"
                                M3ThemeMode.LIGHT -> "Light"
                                M3ThemeMode.FOLLOW_SYSTEM -> "System"
                            } to true
                        ),
                        onClick = { openDoor = "accessibility" }
                    )
                    M3DoorCard(
                        groupIndex = 9,
                        groupCount = 11,
                        icon = Icons.Filled.Healing,
                        title = "Sources & repairs",
                        summary = if (repairCount > 0) {
                            m3DoorSummary(
                                (if (repairCount == 1) {
                                    "1 source needs repair"
                                } else {
                                    "$repairCount sources need repair"
                                }) to true,
                                " · Health of every source, in one place" to false
                            )
                        } else {
                            m3DoorSummary(
                                "No repairs waiting" to true,
                                " · Content shown: " to false,
                                state.contentVisibility.label to true
                            )
                        },
                        warn = repairCount > 0,
                        onClick = { openDoor = "sources" }
                    )
                    M3DoorCard(
                        groupIndex = 10,
                        groupCount = 11,
                        icon = Icons.Filled.Science,
                        title = "Advanced",
                        summary = m3DoorSummary(
                            "Launch intro " to false,
                            (if (design.launchIntro) "on" else "off") to true,
                            " · Reset" to false
                        ),
                        onClick = { openDoor = "advanced" }
                    )
                    Spacer(Modifier.height(16.dp))
                }
                "design" -> {
                    // ── Design page (A-121 additions, exactly) ──
                    M3SettingsGroup("Design")
                    // Two selectable cards (radio behaviour) in
                    // the V2 language: picked = secondaryContainer
                    // fill + 2 dp primary border + stock radio;
                    // unpicked = tonal card, empty radio (code
                    // 136: the drawn radio and CURRENT pill are
                    // gone). The Nocturne card is TEXT
                    // ONLY — scheme colours, no violet drawn (T2).
                    M3DesignDoorCard(
                        name = "Material 3",
                        line = "Paper-warm and editorial — " +
                            "Fraunces serif. It wears your " +
                            "phone's colours, or any colour " +
                            "you pick." +
                            if (design.design == AppDesign.EDITORIAL) {
                                " This is the design you are " +
                                    "looking at now."
                            } else {
                                ""
                            },
                        selected = design.design == AppDesign.EDITORIAL,
                        onClick = { viewModel.setDesign(AppDesign.EDITORIAL) }
                    )
                    M3DesignDoorCard(
                        name = "Nocturne",
                        line = "A dark glass design with a violet " +
                            "accent, built around your library's " +
                            "covers. Its own settings live there, " +
                            "not here.",
                        selected = design.design == AppDesign.NOCTURNE,
                        onClick = { viewModel.setDesign(AppDesign.NOCTURNE) }
                    )
                    // Code 124: the colour bar is this
                    // design's own (the owner's colour ruling)
                    // — Dynamic, the wheel, the saved seeds,
                    // and the six preset colours below.
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor =
                                MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        shape = MaterialTheme.shapes.large,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                    ) {
                        Column(Modifier.padding(18.dp)) {
                            Text(
                                "Colour",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            ColourBar(
                                selection = when (design.colourSource) {
                                    M3ColourSource.DYNAMIC -> ColourBarSelection.Dynamic
                                    M3ColourSource.PICKED -> design.seedArgb?.let {
                                        ColourBarSelection.Seed(it)
                                    }
                                },
                                onSelect = { picked ->
                                    when (picked) {
                                        ColourBarSelection.Dynamic ->
                                            viewModel.setM3ColourSource(
                                                M3ColourSource.DYNAMIC
                                            )
                                        is ColourBarSelection.Seed -> {
                                            viewModel.setM3ColourSource(
                                                M3ColourSource.PICKED
                                            )
                                            viewModel.setM3Seed(picked.argb)
                                        }
                                        ColourBarSelection.ThemeColour -> Unit
                                    }
                                },
                                recentColours = design.savedSeeds,
                                modifier = Modifier.fillMaxWidth()
                            )
                            EditorialPresetRow(
                                state = design,
                                viewModel = viewModel
                            )
                            HorizontalDivider(
                                Modifier.padding(vertical = 10.dp),
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            // A-121-4: AMOLED dark — an option in
                            // the Design group, off by default; a
                            // colour treatment only.
                            M3SwitchRow(
                                label = "AMOLED dark",
                                description = "Pure black backgrounds in the dark theme, for AMOLED screens. Off by default.",
                                checked = design.m3AmoledDark,
                                onChange = viewModel::setM3AmoledDark
                            )
                        }
                    }
                    M3SegmentedRow(
                        label = "Motion",
                        options = listOf(
                            M3MotionChoice.EXPRESSIVE to "Expressive",
                            M3MotionChoice.STANDARD to "Standard",
                            M3MotionChoice.REDUCED to "Reduced"
                        ),
                        selected = design.motionChoice,
                        onPick = viewModel::setM3MotionChoice
                    )
                    Text(
                        "Reduced is lighter motion, for slower " +
                            "phones. It is your pick — never switched " +
                            "on automatically.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    // Patch B (gap 61): Book colours — the
                    // same AppearancePrefs controls Nocturne's
                    // Book colours page carries, over the same
                    // setters. The Editorial surfaces consume
                    // the scope (B-7 wiring): the book page
                    // takes a cover-seeded content scheme when
                    // the scope is not Off, the Library cards
                    // draw the cover glow, and at
                    // BOOK_PAGE_AND_READER the M3 reader
                    // chrome takes the book's tint; coverGlow
                    // also feeds PerformancePolicy in both
                    // faces.
                    Text(
                        "Book colours",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(
                            horizontal = 8.dp, vertical = 4.dp
                        )
                    )
                    M3GroupCard {
                        M3SegmentedRow(
                            label = "Book colours",
                            options = listOf(
                                app.xreader.data.prefs
                                    .BookColoursScope.BOOK_PAGE_ONLY to
                                    "Book page only",
                                app.xreader.data.prefs
                                    .BookColoursScope
                                    .BOOK_PAGE_AND_READER to
                                    "Book page + reader controls",
                                app.xreader.data.prefs
                                    .BookColoursScope.OFF to "Off"
                            ),
                            selected = appearance.bookColours,
                            onPick = viewModel::setBookColours
                        )
                        Text(
                            "Each book's cover can lend its " +
                                "colours to the book page. The " +
                                "reading page itself never " +
                                "changes colour this way.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        M3SwitchRow(
                            label = "Cover glow in Library",
                            description = "A soft bloom of each " +
                                "cover's colour behind its card. " +
                                "Off unless you turn it on; light " +
                                "devices may skip it.",
                            checked = appearance.coverGlow,
                            onChange = viewModel::setCoverGlow
                        )
                    }
                    // Patch B (gaps 56/57): the Navigation
                    // labels row moved to the new Navigation
                    // page below — one home per setting.
                    Spacer(Modifier.height(16.dp))
                }
                "navigation" -> {
                    // ── Navigation (Patch B, gaps 56/57) ──
                    // Nocturne's Navigation page carries Start
                    // screen + tab labels; this face's page
                    // carries the same two over the SAME prefs
                    // (LibraryPrefs.startScreen is honoured by
                    // both faces' shells; M3TabLabels is this
                    // face's own knob), plus the nav-form knob
                    // whose setter previously had no UI caller
                    // anywhere.
                    // Code 139 (B12(i) + B13): the shared
                    // bar-style / tab-label / indicator-style /
                    // indicator-colour choices Nocturne offers
                    // are ported below, wired to the SAME
                    // CustomiseViewModel setters over the SAME
                    // LibraryPrefs state — no new keys. On this
                    // face they render in Material 3 materials
                    // only (the bar is an M3 surface; no glass).
                    M3SettingsGroup("Navigation")
                    M3GroupCard {
                        M3SegmentedRow(
                            label = "Start screen",
                            options = listOf(
                                app.xreader.data.library.StartScreen
                                    .LIBRARY to "Library",
                                app.xreader.data.library.StartScreen
                                    .CONTINUE_READING to "Continue reading",
                                app.xreader.data.library.StartScreen
                                    .DOWNLOADS to "Downloads"
                            ),
                            selected = library.startScreen,
                            onPick = viewModel::setStartScreen
                        )
                        Text(
                            "Where the app opens. Continue reading " +
                                "goes straight into the book you " +
                                "read last.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        M3SegmentedRow(
                            label = "Navigation labels",
                            options = listOf(
                                M3TabLabels.ALWAYS to "Always",
                                M3TabLabels.SELECTED_ONLY to
                                    "Selected only",
                                M3TabLabels.ICONS_ONLY to "Icons only"
                            ),
                            selected = design.tabLabels,
                            onPick = viewModel::setM3TabLabels
                        )
                        M3SegmentedRow(
                            label = "Navigation form",
                            options = listOf(
                                M3NavForm.AUTO to "Auto",
                                M3NavForm.BAR to "Bar",
                                M3NavForm.RAIL to "Rail"
                            ),
                            selected = design.navForm,
                            onPick = viewModel::setM3NavForm
                        )
                        Text(
                            "On wide screens: Auto follows the " +
                                "width, Bar keeps the bottom bar, " +
                                "Rail pins the side rail. A phone " +
                                "always wears the floating pill.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                    // ── Bar style & indicator (code 139, B12) ──
                    // The shared nav-bar choices, in this
                    // face's own group idiom: the preview is
                    // the REAL indicator host over a plain M3
                    // surface (the same miniature Nocturne's
                    // Navigation page shows), and every
                    // control below writes through the shared
                    // view model's existing setters.
                    M3SettingsGroup("Bar style & indicator")
                    M3GroupCard {
                        val navContext = LocalContext.current
                        val navRamMb = remember(navContext) {
                            val manager = navContext.getSystemService(
                                android.content.Context.ACTIVITY_SERVICE
                            ) as android.app.ActivityManager
                            val info =
                                android.app.ActivityManager.MemoryInfo()
                            manager.getMemoryInfo(info)
                            info.totalMem / (1024L * 1024L)
                        }
                        val navPerfTier =
                            app.xreader.data.prefs.PerformancePolicy
                                .resolve(
                                    appearance.performanceMode,
                                    navRamMb, appearance.coverGlow
                                ).tier
                        val indicatorColour = if (
                            library.navIndicatorColourMode ==
                            app.xreader.data.library
                                .NavIndicatorColourMode.CUSTOM
                        ) {
                            Color(library.navIndicatorColourArgb.toInt())
                        } else {
                            MaterialTheme.colorScheme.primary
                        }
                        val onIndicatorColour = Color(
                            app.xreader.ui.shell.NavIndicatorLogic
                                .onIndicatorArgb(
                                    indicatorColour.toArgb().toLong() and
                                        0xFFFFFFFFL
                                ).toInt()
                        )
                        Column(
                            Modifier.padding(
                                horizontal = 8.dp, vertical = 4.dp
                            )
                        ) {
                            Text(
                                "Indicator preview",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            app.xreader.ui.shell.NavIndicatorPreview(
                                style = library.navIndicatorStyle,
                                colour = indicatorColour,
                                onColour = onIndicatorColour,
                                barStyle = library.navBarStyle,
                                perfTier = navPerfTier,
                                reduceMotion = appearance.reduceMotion ||
                                    design.motionChoice ==
                                    M3MotionChoice.REDUCED
                            )
                        }
                        M3SegmentedRow(
                            label = "Bar style",
                            options = listOf(
                                app.xreader.data.library.NavBarStyle
                                    .FLOATING_PILL to "Floating pill",
                                app.xreader.data.library.NavBarStyle
                                    .DOCKED_BAR to "Docked bar"
                            ),
                            selected = library.navBarStyle,
                            onPick = viewModel::setNavBarStyle
                        )
                        M3SegmentedRow(
                            label = "Bar tab labels",
                            options = listOf(
                                app.xreader.data.library.TabLabelStyle
                                    .ALWAYS to "Always",
                                app.xreader.data.library.TabLabelStyle
                                    .SELECTED_ONLY to "Selected only",
                                app.xreader.data.library.TabLabelStyle
                                    .ICONS_ONLY to "Icons only"
                            ),
                            selected = library.tabLabelStyle,
                            onPick = viewModel::setTabLabelStyle
                        )
                        Text(
                            "These drive the bottom bar. The " +
                                "rail keeps this face's own " +
                                "Navigation labels above.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        Column(
                            Modifier.padding(
                                horizontal = 8.dp, vertical = 4.dp
                            )
                        ) {
                            DesignChoice(
                                label = "Indicator style",
                                options = listOf(
                                    app.xreader.data.library
                                        .NavIndicatorStyle.GOOEY to "Gooey",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.WORM to "Worm",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.LENS to
                                        "Liquid lens",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.SLIDE to "Slide",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.BUBBLE to "Bubble",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.NOTCH to "Notch",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.EXPANDING to
                                        "Expanding",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.SEGMENTED to
                                        "Segmented",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.SQUIRCLE to
                                        "Square",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.RING to "Ring",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.DOT to "Dot",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.TOPLINE to
                                        "Top line",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.GLOW to "Glow",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.MINIMAL to
                                        "Minimal",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.FLASHY to
                                        "Flashy",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.PLAIN to "Plain",
                                    app.xreader.data.library
                                        .NavIndicatorStyle.WAVE to "Wave"
                                ),
                                selected = library.navIndicatorStyle,
                                onPick = viewModel::setNavIndicatorStyle
                            )
                        }
                        Column(
                            Modifier.padding(
                                horizontal = 8.dp, vertical = 4.dp
                            )
                        ) {
                            Text(
                                "Indicator colour",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            var indicatorWheelOpen by remember {
                                mutableStateOf(false)
                            }
                            FlowRow(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp),
                                verticalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected =
                                        library.navIndicatorColourMode ==
                                            app.xreader.data.library
                                                .NavIndicatorColourMode
                                                .THEME,
                                    onClick = {
                                        viewModel
                                            .setNavIndicatorColourTheme()
                                    },
                                    label = { Text("Theme") }
                                )
                                FilterChip(
                                    selected =
                                        library.navIndicatorColourMode ==
                                            app.xreader.data.library
                                                .NavIndicatorColourMode
                                                .CUSTOM,
                                    onClick = {
                                        indicatorWheelOpen = true
                                    },
                                    label = { Text("Custom…") }
                                )
                            }
                            if (indicatorWheelOpen) {
                                ColourWheelPickerDialog(
                                    title = "Indicator colour",
                                    initialArgb =
                                        library.navIndicatorColourArgb,
                                    onDismiss = {
                                        indicatorWheelOpen = false
                                    },
                                    onPick = { argb ->
                                        viewModel
                                            .setNavIndicatorColour(argb)
                                        indicatorWheelOpen = false
                                    }
                                )
                            }
                        }
                        Text(
                            "The marker that travels under the " +
                                "tabs, drawn here in Material 3 " +
                                "materials — this design's bar is " +
                                "a plain surface, never glass. " +
                                "With Reduce motion on, every " +
                                "style rests as Plain. Expanding " +
                                "and Flashy show the name only on " +
                                "the tab you are on.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
                "library" -> {
                    M3SettingsGroup("Library")
                    M3GroupCard {
                        M3SwitchRow(
                            label = "Continue carousel",
                            description = "The Continue Reading carousel at the top of the Library.",
                            checked = design.libraryContinueRail,
                            onChange = viewModel::setM3LibraryContinueRail
                        )
                        M3SwitchRow(
                            label = "Progress on covers",
                            description = "The reading-progress line on book covers.",
                            checked = design.libraryProgressOnCovers,
                            onChange = viewModel::setM3LibraryProgressOnCovers
                        )
                        M3SwitchRow(
                            label = "Filter row",
                            description = "The status filter row in the Library.",
                            checked = design.libraryFilterRow,
                            onChange = viewModel::setM3LibraryFilterRow
                        )
                        M3SegmentedRow(
                            label = "Shelf density",
                            options = listOf(
                                M3DensityChoice.COMFORTABLE to "Comfortable",
                                M3DensityChoice.COMPACT to "Compact"
                            ),
                            selected = design.libraryShelfDensity,
                            onPick = viewModel::setM3LibraryShelfDensity
                        )
                        M3SegmentedRow(
                            label = "Opens on",
                            options = listOf(
                                M3LibraryTab.ALL to "All",
                                M3LibraryTab.READING to "Reading",
                                M3LibraryTab.PLAN_TO_READ to "Plan to read",
                                M3LibraryTab.COMPLETED to "Completed",
                                M3LibraryTab.ON_HOLD to "On hold",
                                M3LibraryTab.DROPPED to "Dropped"
                            ),
                            selected = design.libraryDefaultTab,
                            onPick = viewModel::setM3LibraryDefaultTab
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
                "reader" -> {
                    // ── Reader (Patch B, gap 53) ─────────────
                    // The FULL text-Reader page Nocturne's
                    // Customise carries (CustomiseScreen.kt's
                    // Reader page), ported control for control
                    // over the same prefs — ReaderConfig via
                    // viewModel.updateReader, TXT rules via the
                    // TxtPrefs setters — rendered in this face's
                    // list-doors language (group cards,
                    // segmented rows, spec switches). Above the
                    // port, this page's own three M3 knobs keep
                    // their home at the top.
                    M3SettingsGroup("Reader")
                    M3GroupCard {
                        M3SegmentedRow(
                            label = "Contents opens on",
                            options = listOf(
                                M3ContentsTab.CHAPTERS to "Chapters",
                                M3ContentsTab.BOOKMARKS to "Bookmarks",
                                M3ContentsTab.HIGHLIGHTS to "Highlights"
                            ),
                            selected = design.contentsTab,
                            onPick = viewModel::setM3ContentsTab
                        )
                        M3SwitchRow(
                            label = "Selection colour row",
                            description = "The colour row on the selection bar.",
                            checked = design.selectionColourRow,
                            onChange = viewModel::setM3SelectionColourRow
                        )
                        M3SwitchRow(
                            label = "Position line",
                            description = "The chapter, progress and time-left line under the reader's seek bar.",
                            checked = design.readerPositionLine,
                            onChange = viewModel::setM3ReaderPositionLine
                        )
                    }
                    Text(
                        "Page themes",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(
                            horizontal = 8.dp, vertical = 4.dp
                        )
                    )
                    Text(
                        "The preview is a real page in those colours.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    // The palette picker in M3 form: tonal
                    // cards carrying a real page sample in the
                    // palette's own colours; the picked card
                    // takes the secondaryContainer fill + 2 dp
                    // primary border of this page's design
                    // cards. Same write as Nocturne:
                    // reader.paletteName.
                    Row(
                        Modifier
                            .horizontalScroll(rememberScrollState())
                            .padding(vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        ReaderPalettes.forEach { palette ->
                            val effective =
                                palette.maxContrast(reader.highContrastText)
                            val selected =
                                reader.paletteName == palette.name
                            Column(
                                horizontalAlignment =
                                    Alignment.CenterHorizontally,
                                verticalArrangement =
                                    Arrangement.spacedBy(4.dp)
                            ) {
                                Card(
                                    onClick = {
                                        viewModel.updateReader {
                                            it.copy(
                                                paletteName = palette.name
                                            )
                                        }
                                    },
                                    colors = CardDefaults.cardColors(
                                        containerColor = effective.background
                                    ),
                                    border = if (selected) {
                                        androidx.compose.foundation
                                            .BorderStroke(
                                                2.dp,
                                                MaterialTheme.colorScheme
                                                    .primary
                                            )
                                    } else {
                                        androidx.compose.foundation
                                            .BorderStroke(
                                                1.dp,
                                                MaterialTheme.colorScheme
                                                    .outline
                                            )
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.size(
                                        width = 76.dp, height = 96.dp
                                    )
                                ) {
                                    Column(
                                        Modifier.padding(7.dp),
                                        verticalArrangement =
                                            Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            "The gate opened at dawn.",
                                            color = effective.text,
                                            style = MaterialTheme
                                                .typography.labelSmall,
                                            maxLines = 3
                                        )
                                        Text(
                                            "Chapter 12",
                                            color = effective.muted,
                                            style = MaterialTheme
                                                .typography.labelSmall,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Text(
                                    palette.name,
                                    style = MaterialTheme
                                        .typography.labelSmall,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                    M3GroupCard {
                        M3SwitchRow(
                            label = "High contrast text",
                            description = "Makes the words as bright (or dark) as the page allows.",
                            checked = reader.highContrastText,
                            onChange = { value ->
                                viewModel.updateReader {
                                    it.copy(highContrastText = value)
                                }
                            }
                        )
                        M3SwitchRow(
                            label = "Auto-scroll / auto page-turn",
                            description = "Pages move on their own while you read. Any touch pauses it.",
                            checked = reader.autoScrollEnabled,
                            onChange = { value ->
                                viewModel.updateReader {
                                    it.copy(autoScrollEnabled = value)
                                }
                            }
                        )
                        M3SegmentedRow(
                            label = "Tap zones",
                            options = listOf(
                                app.xreader.domain.reader.TapZoneLayout
                                    .STANDARD to "Standard",
                                app.xreader.domain.reader.TapZoneLayout
                                    .REVERSED to "Reversed",
                                app.xreader.domain.reader.TapZoneLayout
                                    .NINE_ZONE to "Nine-zone",
                                app.xreader.domain.reader.TapZoneLayout
                                    .OFF to "Off"
                            ),
                            selected = reader.tapZoneLayout,
                            onPick = { value ->
                                viewModel.updateReader {
                                    it.copy(tapZoneLayout = value)
                                }
                            }
                        )
                        M3SegmentedRow(
                            label = "Page order",
                            options = listOf(
                                app.xreader.domain.reader.PagedDirection
                                    .LTR to "Left to right",
                                app.xreader.domain.reader.PagedDirection
                                    .RTL to "Right to left"
                            ),
                            selected = reader.pagedDirection,
                            onPick = { value ->
                                viewModel.updateReader {
                                    it.copy(pagedDirection = value)
                                }
                            }
                        )
                    }
                    Text(
                        "Footnotes",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(
                            horizontal = 8.dp, vertical = 4.dp
                        )
                    )
                    M3GroupCard {
                        M3SwitchRow(
                            label = "Show footnotes directly in chapter text",
                            description = "EPUB footnotes appear in a small box at the end of the paragraph that refers to them. Changing this re-prepares each EPUB book once, the next time it opens.",
                            checked = reader.footnotesInText,
                            onChange = { value ->
                                viewModel.updateReader {
                                    it.copy(footnotesInText = value)
                                }
                            }
                        )
                    }
                    Text(
                        "TXT chapters",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(
                            horizontal = 8.dp, vertical = 4.dp
                        )
                    )
                    M3GroupCard {
                        Text(
                            "How plain-text (.txt) books find their " +
                                "chapters. Changes apply the next " +
                                "time a TXT book is imported, or " +
                                "when you re-detect chapters from " +
                                "a book's Contents.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                        M3SwitchRow(
                            label = "Use chapter title rules",
                            description = "On: only the title rules below decide the chapters. Off: the app reads the book's shape instead — short heading lines, numbered lines and quoted titles.",
                            checked = state.txt.tocRegMode,
                            onChange = viewModel::setTxtTocRegMode
                        )
                        M3TxtRuleField(
                            label = "English title rule",
                            stored = state.txt.regexOverrides[
                                app.xreader.data.prefs.TxtLanguage.EN
                            ],
                            builtIn = app.xreader.data.parse
                                .TxtChapterRegex.DEFAULT_EN,
                            onSave = { rule ->
                                viewModel.setTxtRegexOverride(
                                    app.xreader.data.prefs
                                        .TxtLanguage.EN, rule
                                )
                            }
                        )
                        M3TxtRuleField(
                            label = "Chinese / Japanese title rule",
                            stored = state.txt.regexOverrides[
                                app.xreader.data.prefs.TxtLanguage.CN
                            ],
                            builtIn = app.xreader.data.parse
                                .TxtChapterRegex.DEFAULT_CN,
                            onSave = { rule ->
                                viewModel.setTxtRegexOverride(
                                    app.xreader.data.prefs
                                        .TxtLanguage.CN, rule
                                )
                            }
                        )
                        M3TxtRuleField(
                            label = "Russian title rule",
                            stored = state.txt.regexOverrides[
                                app.xreader.data.prefs.TxtLanguage.RU
                            ],
                            builtIn = app.xreader.data.parse
                                .TxtChapterRegex.DEFAULT_RU,
                            onSave = { rule ->
                                viewModel.setTxtRegexOverride(
                                    app.xreader.data.prefs
                                        .TxtLanguage.RU, rule
                                )
                            }
                        )
                        M3TxtRuleField(
                            label = "Longest chapter title (characters)",
                            stored = state.txt.maxTitleLength.toString(),
                            builtIn = app.xreader.data.prefs.TxtPrefs
                                .DEFAULT_MAX_TITLE_LENGTH.toString(),
                            onSave = { value ->
                                viewModel.setTxtMaxTitleLength(
                                    value?.toIntOrNull()
                                        ?: app.xreader.data.prefs
                                            .TxtPrefs
                                            .DEFAULT_MAX_TITLE_LENGTH
                                )
                            }
                        )
                        M3TxtRuleField(
                            label = "Titles never end with these characters",
                            stored = state.txt.titleBlacklist,
                            builtIn = app.xreader.data.prefs.TxtPrefs
                                .DEFAULT_TITLE_BLACKLIST,
                            onSave = { value ->
                                viewModel.setTxtTitleBlacklist(
                                    value ?: app.xreader.data.prefs
                                        .TxtPrefs.DEFAULT_TITLE_BLACKLIST
                                )
                            }
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
                "manga" -> {
                    // ── Manga reader (S32's three-group language) ──
                    M3SettingsGroup("Manga reader")
                    Text(
                        "Reading mode",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                    M3GroupCard {
                        M3SegmentedRow(
                            label = "Image mode",
                            options = app.xreader.domain.reader.ImageReaderMode
                                .entries.map { it to it.label },
                            selected = reader.imageMode,
                            onPick = { mode ->
                                viewModel.updateReader { it.copy(imageMode = mode) }
                            }
                        )
                        M3SegmentedRow(
                            label = "CBZ opens in",
                            options = listOf(
                                true to "Komikku reader",
                                false to "Book reader"
                            ),
                            selected = state.cbzOpensInKomikku,
                            onPick = viewModel::setCbzOpensInKomikku
                        )
                        Text(
                            "For CBZ and CBR files on this device. If a comic " +
                                "can't open in the manga reader, it opens in " +
                                "the book reader instead.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                    Text(
                        "General",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    M3GroupCard {
                        M3SwitchRow(
                            label = "Smaller tap zones",
                            description = "The turn areas shrink to the outer quarters of the screen.",
                            checked = reader.mangaSmallerTapZones,
                            onChange = { value ->
                                viewModel.updateReader {
                                    it.copy(mangaSmallerTapZones = value)
                                }
                            }
                        )
                        M3SwitchRow(
                            label = "Crop borders — paged",
                            description = "Trim the plain white/black margins off page-by-page pages.",
                            checked = reader.cropBordersPaged,
                            onChange = { value ->
                                viewModel.updateReader {
                                    it.copy(cropBordersPaged = value)
                                }
                            }
                        )
                        M3SwitchRow(
                            label = "Crop borders — webtoon",
                            description = "Trim the plain white/black margins off scrolling strips.",
                            checked = reader.cropBordersWebtoon,
                            onChange = { value ->
                                viewModel.updateReader {
                                    it.copy(cropBordersWebtoon = value)
                                }
                            }
                        )
                        M3SegmentedRow(
                            label = "Page chip",
                            options = listOf(
                                true to "Show",
                                false to "Hide"
                            ),
                            selected = design.mangaPageChip,
                            onPick = viewModel::setM3MangaPageChip
                        )
                    }
                    // Patch B (gap 55): the rest of
                    // Nocturne's Reader-page manga controls —
                    // webtoon zoom, side padding, page fit,
                    // screen direction, tap-zone layout and
                    // flip — over the same ReaderConfig prefs.
                    Text(
                        "Webtoon & pages",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    M3GroupCard {
                        M3SwitchRow(
                            label = "Webtoon double-tap zoom",
                            description = "In scrolling mode, double-tap a strip to zoom in; double-tap again to fit.",
                            checked = reader.webtoonDoubleTapZoom,
                            onChange = { value ->
                                viewModel.updateReader {
                                    it.copy(webtoonDoubleTapZoom = value)
                                }
                            }
                        )
                        M3SwitchRow(
                            label = "Webtoon pinch zoom",
                            description = "Two fingers spread or pinch to zoom the scrolling strip.",
                            checked = reader.webtoonPinchZoom,
                            onChange = { value ->
                                viewModel.updateReader {
                                    it.copy(webtoonPinchZoom = value)
                                }
                            }
                        )
                        M3SwitchRow(
                            label = "Keep webtoon at reading size or larger",
                            description = "Pinching can zoom in but never out past the fitted width.",
                            checked = reader.webtoonDisableZoomOut,
                            onChange = { value ->
                                viewModel.updateReader {
                                    it.copy(webtoonDisableZoomOut = value)
                                }
                            }
                        )
                        Column(
                            Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        ) {
                            Text(
                                "Webtoon side padding: " +
                                    "${reader.webtoonSidePadding}%",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Slider(
                                value = reader.webtoonSidePadding
                                    .toFloat(),
                                onValueChange = { value ->
                                    viewModel.updateReader {
                                        it.copy(
                                            webtoonSidePadding =
                                                value.toInt()
                                        )
                                    }
                                },
                                valueRange = 0f..25f,
                                steps = 24
                            )
                        }
                        M3SegmentedRow(
                            label = "Page fit",
                            options = app.xreader.domain.reader
                                .MangaScaleType.entries
                                .map { it to it.label },
                            selected = reader.mangaScaleType,
                            onPick = { value ->
                                viewModel.updateReader {
                                    it.copy(mangaScaleType = value)
                                }
                            }
                        )
                        M3SegmentedRow(
                            label = "Manga screen direction",
                            options = app.xreader.domain.reader
                                .MangaOrientation.entries
                                .map { it to it.label },
                            selected = reader.mangaOrientation,
                            onPick = { value ->
                                viewModel.updateReader {
                                    it.copy(mangaOrientation = value)
                                }
                            }
                        )
                        M3SegmentedRow(
                            label = "Manga tap zones",
                            options = app.xreader.domain.reader
                                .MangaTapLayout.entries
                                .map { it to it.label },
                            selected = reader.mangaTapLayout,
                            onPick = { value ->
                                viewModel.updateReader {
                                    it.copy(mangaTapLayout = value)
                                }
                            }
                        )
                        M3SegmentedRow(
                            label = "Flip tap zones",
                            options = app.xreader.domain.reader
                                .TapInvert.entries
                                .map { it to it.label },
                            selected = reader.mangaTapInvert,
                            onPick = { value ->
                                viewModel.updateReader {
                                    it.copy(mangaTapInvert = value)
                                }
                            }
                        )
                    }
                    Text(
                        "Colour filter",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                    M3GroupCard {
                        M3SwitchRow(
                            label = "Greyscale pages",
                            description = "Read every manga page in black and white.",
                            checked = reader.mangaGrayscale,
                            onChange = { value ->
                                viewModel.updateReader {
                                    it.copy(mangaGrayscale = value)
                                }
                            }
                        )
                        M3SwitchRow(
                            label = "Invert page colours",
                            description = "Black becomes white and white becomes black.",
                            checked = reader.mangaInvertColors,
                            onChange = { value ->
                                viewModel.updateReader {
                                    it.copy(mangaInvertColors = value)
                                }
                            }
                        )
                        M3SwitchRow(
                            label = "Colour tint over pages",
                            description = "A soft colour wash over every page (sepia by default).",
                            checked = reader.mangaColorFilter,
                            onChange = { value ->
                                viewModel.updateReader {
                                    it.copy(mangaColorFilter = value)
                                }
                            }
                        )
                        // Patch B (gap 55 completeness): the
                        // tint choice Nocturne shows while the
                        // tint is on — same four washes, same
                        // stored ARGB pref.
                        if (reader.mangaColorFilter) {
                            M3SegmentedRow(
                                label = "Tint",
                                options = listOf(
                                    0x33FFCC99L to "Sepia",
                                    0x26FFB37EL to "Warm",
                                    0x2699CCFFL to "Cool",
                                    0x40000000L to "Dim"
                                ),
                                selected = reader.mangaColorFilterArgb,
                                onPick = { value ->
                                    viewModel.updateReader {
                                        it.copy(
                                            mangaColorFilterArgb = value
                                        )
                                    }
                                }
                            )
                        }
                    }
                    // Patch B (gap 54): the Komikku manga
                    // reader's GLOBAL defaults — the full set
                    // Nocturne's Manga reader page embeds
                    // (default reading mode, rotation, volume
                    // keys + inverted, double-tap speed, skip
                    // read/filtered/duplicate, preserve
                    // position, continuous vertical tapping,
                    // smart long-strip scale, instant retry,
                    // aggressive loading, preload size, reader
                    // threads, cache size, auto-scroll
                    // interval, bottom-bar buttons). The shared
                    // section is design-neutral stock M3
                    // (Checkbox / FilterChip / Slider over
                    // MaterialTheme — ReaderSettingsDialog.kt),
                    // so it embeds as-is over the same
                    // Injekt ReaderPreferences store; a series'
                    // own in-reader choices still win for it.
                    Text(
                        "Defaults for all books",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(
                            horizontal = 8.dp, vertical = 4.dp
                        )
                    )
                    M3GroupCard {
                        app.xreader.komikku.presentation.settings
                            .KomikkuGlobalDefaultsSection(
                                prefs = viewModel.komikkuGlobalPrefs
                            )
                    }
                    Spacer(Modifier.height(16.dp))
                }
                "downloads" -> {
                    M3SettingsGroup("Downloads")
                    M3GroupCard {
                        M3SegmentedRow(
                            label = "Finished list sort",
                            options = listOf(
                                M3DownloadsSort.RECENT to "Recent",
                                M3DownloadsSort.TITLE to "Title",
                                M3DownloadsSort.SIZE to "Size"
                            ),
                            selected = design.downloadsSort,
                            onPick = viewModel::setM3DownloadsSort
                        )
                        M3SwitchRow(
                            label = "Chapter-size line",
                            description = "Show the downloaded size on finished books in Downloads.",
                            checked = design.downloadsChapterSize,
                            onChange = viewModel::setM3DownloadsChapterSize
                        )
                        M3SwitchRow(
                            label = "Auto-download tracked books",
                            description = "New chapters of tracked books download by themselves.",
                            checked = library.autoDownloadTracked,
                            onChange = viewModel::setAutoDownloadTracked
                        )
                        M3SwitchRow(
                            label = "Wi-Fi only for prefetch",
                            description = "Chapters fetched ahead wait for Wi-Fi; a download you tap is never blocked.",
                            checked = state.downloads.wifiOnlyPrefetch,
                            onChange = viewModel::setWifiOnlyPrefetch
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
                "explore" -> {
                    M3SettingsGroup("Explore")
                    M3GroupCard {
                        M3SegmentedRow(
                            label = "Explore opens on",
                            options = listOf(
                                M3ExploreSide.LAST_USED to "Last used",
                                M3ExploreSide.NOVELS to "Novels",
                                M3ExploreSide.MANGA to "Manga"
                            ),
                            selected = design.exploreSide,
                            onPick = viewModel::setM3ExploreSide
                        )
                        M3SwitchRow(
                            label = "Group sources",
                            description = "Built-in, repository and link-added sources in their own groups.",
                            checked = design.exploreGrouping,
                            onChange = viewModel::setM3ExploreGrouping
                        )
                        M3SegmentedRow(
                            label = "Source list density",
                            options = listOf(
                                M3DensityChoice.COMFORTABLE to "Comfortable",
                                M3DensityChoice.COMPACT to "Compact"
                            ),
                            selected = design.exploreDensity,
                            onPick = viewModel::setM3ExploreDensity
                        )
                        M3SegmentedRow(
                            label = "Catalogue posters",
                            options = listOf(
                                M3CatalogueColumns.TWO to "Two",
                                M3CatalogueColumns.THREE to "Three"
                            ),
                            selected = design.catalogueColumns,
                            onPick = viewModel::setM3CatalogueColumns
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
                "performance" -> {
                    M3SettingsGroup("Performance")
                    M3GroupCard {
                        M3SegmentedRow(
                            label = "Performance tier",
                            options = listOf(
                                app.xreader.data.prefs.PerformanceMode.AUTOMATIC to "Automatic",
                                app.xreader.data.prefs.PerformanceMode.SMOOTH to "Smooth",
                                app.xreader.data.prefs.PerformanceMode.BEST_LOOKING to "Best looking"
                            ),
                            selected = appearance.performanceMode,
                            onPick = viewModel::setPerformanceMode
                        )
                        Text(
                            "Automatic lets the phone decide; Smooth takes the " +
                                "cheap rendering paths; Best looking enables " +
                                "every effect the phone can run.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
                "accessibility" -> {
                    M3SettingsGroup("Accessibility & motion")
                    M3GroupCard {
                        Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                            Text(
                                "App size — ${AppearanceValidation.formatAppSize(appearance.appSize)}",
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                "How big everything is on this phone — the whole " +
                                    "screen, not just the words. This is the only " +
                                    "size control in the app.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Slider(
                                value = appearance.appSize,
                                onValueChange = { viewModel.setAppSize(it) },
                                valueRange = AppearanceValidation.APP_SIZE_RANGE,
                                steps = 11
                            )
                        }
                        M3SwitchRow(
                            label = "Reduce motion",
                            description = "Calms the app's animations down to simple fades; also selects the Standard motion scheme.",
                            checked = appearance.reduceMotion,
                            onChange = viewModel::setReduceMotion
                        )
                        M3SegmentedRow(
                            label = "Theme mode",
                            options = listOf(
                                M3ThemeMode.DARK to "Dark",
                                M3ThemeMode.LIGHT to "Light",
                                M3ThemeMode.FOLLOW_SYSTEM to "System"
                            ),
                            selected = design.themeMode,
                            onPick = viewModel::setM3ThemeMode
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
                "sources" -> {
                    M3SettingsGroup("Sources & repairs")
                    M3GroupCard {
                        M3SegmentedRow(
                            label = "Content shown",
                            options = app.xreader.data.extension.ContentVisibility
                                .entries.map { it to it.label },
                            selected = state.contentVisibility,
                            onPick = viewModel::setContentVisibility
                        )
                        M3SegmentedRow(
                            label = "Best source wins by",
                            options = listOf(
                                app.xreader.data.extension.BestSourcePriority
                                    .DOWNLOADED_FIRST to "Downloaded first",
                                app.xreader.data.extension.BestSourcePriority
                                    .MOST_CHAPTERS to "Most chapters",
                                app.xreader.data.extension.BestSourcePriority
                                    .NEWEST_CHAPTER to "Newest chapter",
                                app.xreader.data.extension.BestSourcePriority
                                    .FASTEST to "Fastest"
                            ),
                            selected = state.bestSourcePriority,
                            onPick = viewModel::setBestSourcePriority
                        )
                        M3SwitchRow(
                            label = "Browser view for site checks",
                            description = "Sources that ask for a site check or a sign-in can open the one-time browser screen.",
                            checked = state.browserViewEnabled,
                            onChange = viewModel::setBrowserViewEnabled
                        )
                        M3SwitchRow(
                            label = "Manga extension player",
                            description = "Off means no manga extension loads at all.",
                            checked = state.keiyoushiPlayerEnabled,
                            onChange = viewModel::setKeiyoushiPlayerEnabled
                        )
                        M3SwitchRow(
                            label = "DNS-over-HTTPS",
                            description = "Source lookups go through Cloudflare (1.1.1.1) instead of the device's resolver.",
                            checked = state.dohEnabled,
                            onChange = viewModel::setDohEnabled
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
                "advanced" -> {
                    M3SettingsGroup("Advanced")
                    M3GroupCard {
                        M3SwitchRow(
                            label = "Launch intro",
                            description = "The short intro when the app opens.",
                            checked = design.launchIntro,
                            onChange = viewModel::setLaunchIntro
                        )
                        // Code 124 (audit D11): Clear Legacy
                        // Data — the same manual door Nocturne's
                        // Advanced page carries, same words,
                        // same confirm, same action.
                        ListItem(
                            headlineContent = { Text("Clear Legacy Data") },
                            supportingContent = {
                                Text(
                                    "Removes the converted chapter " +
                                        "data left behind by older " +
                                        "imports for books that now " +
                                        "read straight from their " +
                                        "file. The books themselves, " +
                                        "your places in them and your " +
                                        "bookmarks are kept." +
                                        (legacyNote?.let { " $it" } ?: "")
                                )
                            },
                            trailingContent = {
                                TextButton(onClick = { confirmLegacy = true }) {
                                    Text(
                                        "Clear",
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            },
                            colors = ListItemDefaults.colors(
                                containerColor = Color.Transparent
                            )
                        )
                        ListItem(
                            headlineContent = { Text("Reset customisation") },
                            supportingContent = {
                                Text(
                                    "Colours, layout and reader defaults go " +
                                        "back to how they started. Books, " +
                                        "sources and progress are not touched."
                                )
                            },
                            trailingContent = {
                                TextButton(onClick = { confirmReset = true }) {
                                    Text(
                                        "Reset",
                                        color = MaterialTheme.colorScheme.error
                                    )
                                }
                            },
                            colors = ListItemDefaults.colors(
                                containerColor = Color.Transparent
                            )
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
    if (confirmLegacy) {
        AlertDialog(
            onDismissRequest = { confirmLegacy = false },
            title = { Text("Clear Legacy Data?") },
            text = {
                Text(
                    "Converted chapter data of books that now " +
                        "read from their file will be deleted. " +
                        "Books, reading places and bookmarks " +
                        "are kept."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmLegacy = false
                    viewModel.clearLegacyData()
                }) { Text("Clear Legacy Data") }
            },
            dismissButton = {
                TextButton(onClick = { confirmLegacy = false }) {
                    Text("Cancel")
                }
            }
        )
    }
    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            title = { Text("Reset customisation?") },
            text = {
                Text(
                    "Only how Xreader looks and feels. Nothing you " +
                        "are reading, and nothing you organised, " +
                        "is removed."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    viewModel.resetCustomisation()
                }) { Text("Reset") }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/**
 * Code 139 (B7): Storage under Material 3 is its OWN
 * destination — the "storage" route, opened from the Me
 * hub's Storage door — carrying the page body that stood
 * behind this hub's Storage door until the move, the
 * chapter-pictures sub-measure (1c/B6), and the maintenance
 * block Nocturne's Storage page has always carried (1d).
 * Its own [CustomiseViewModel] instance comes from the
 * NavHost, exactly like the Customise destination's.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun M3StorageScreen(
    state: CustomiseViewModel.UiState,
    viewModel: CustomiseViewModel,
    onBack: () -> Unit
) {
    val storage by viewModel.storage.collectAsState()
    val voiceBytes by viewModel.voiceCacheBytes.collectAsState()
    val clearNote by viewModel.cacheClearNote.collectAsState()
    var confirmClear by remember { mutableStateOf(false) }
    var confirmVoiceClear by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        TopAppBar(
            title = { Text("Storage") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back"
                    )
                }
            }
        )
        val dockClearance = app.xreader.ui.theme.LocalDockClearance.current
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(
                    start = 16.dp, end = 16.dp, top = 8.dp,
                    bottom = app.xreader.ui.theme
                        .effectiveBottomPadding(16.dp, dockClearance)
                ),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
        M3SettingsGroup("Storage")
        val sizes = storage
        val picturesBytes by viewModel.chapterPicturesBytes
            .collectAsState()
        if (sizes == null) {
            Text(
                "Working out sizes…",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            M3GroupCard {
                M3StorageRow(
                    "Downloaded chapters",
                    app.xreader.data.files.StorageMeter
                        .formatBytes(sizes.downloadedTextBytes)
                )
                M3StorageRow(
                    "Reading cache",
                    app.xreader.data.files.StorageMeter
                        .formatBytes(sizes.cacheBodyBytes)
                )
                // Code 139 (1c/B6): chapter pictures as a
                // SUB-MEASURE of Reading cache — an "of which"
                // line, measured by the index; never summed
                // into any total.
                M3StorageSubRow(
                    "of which: chapter pictures",
                    app.xreader.data.files.StorageMeter
                        .formatBytes(picturesBytes ?: 0L)
                )
                M3StorageRow(
                    "Book files",
                    app.xreader.data.files.StorageMeter
                        .formatBytes(sizes.bookFilesBytes)
                )
                M3StorageRow(
                    "Stored covers",
                    app.xreader.data.files.StorageMeter
                        .formatBytes(sizes.coverCacheBytes)
                )
                M3StorageRow(
                    "Temporary files",
                    app.xreader.data.files.StorageMeter
                        .formatBytes(sizes.tempBytes)
                )
                M3StorageRow(
                    "Listening cache",
                    app.xreader.data.files.StorageMeter
                        .formatBytes(voiceBytes ?: 0L)
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { confirmClear = true }) {
                    Text("Clear caches")
                }
                TextButton(onClick = { confirmVoiceClear = true }) {
                    Text("Clear listening cache")
                }
            }
            Text(
                "Clearing caches removes the reading cache, the " +
                    "image cache and temporary files. The " +
                    "listening cache has its own Clear and is " +
                    "never touched by Clear caches. Downloads " +
                    "and your places stay.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (clearNote != null) {
                Text(
                    clearNote!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            // Code 124 (audit D10): the Auto-clean
            // cache cap — Nocturne's Storage page has
            // always carried it; the family page
            // reaches the same pref now.
            Text(
                "Auto-clean cache",
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(top = 14.dp)
            )
            Text(
                "When the image cache grows past the " +
                    "limit, the oldest covers are " +
                    "removed first. Downloaded chapters " +
                    "are never touched. Applies from " +
                    "the next app start.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme
                    .onSurfaceVariant
            )
            // Code 136 (brief F8): a single-choice
            // SETTING wears the segmented row every
            // other choice in these pages wears —
            // the FilterChip row was a filter idiom
            // doing a setting's job. Same four
            // options, same setter.
            val capOptions = listOf(
                200 to "200 MB",
                500 to "500 MB",
                1024 to "1 GB",
                0 to "Off"
            )
            SingleChoiceSegmentedButtonRow(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            ) {
                capOptions.forEachIndexed { index, (capMb, label) ->
                    SegmentedButton(
                        selected = state.downloads
                            .autoCleanCapMb == capMb,
                        onClick = {
                            viewModel.setAutoCleanCapMb(capMb)
                        },
                        modifier = Modifier.weight(1f),
                        shape = SegmentedButtonDefaults
                            .itemShape(
                                index = index,
                                count = capOptions.size
                            ),
                        icon = {
                            SegmentedButtonDefaults.Icon(
                                active = state.downloads
                                    .autoCleanCapMb == capMb
                            )
                        },
                        label = {
                            Text(
                                label,
                                fontSize = 13.sp,
                                maxLines = 1,
                                overflow = androidx
                                    .compose.ui.text.style
                                    .TextOverflow.Ellipsis
                            )
                        }
                    )
                }
            }
        }
        // Code 139 (1d + N2): the maintenance block — the FULL
        // set Nocturne's Storage page carries, on the same
        // CustomiseViewModel maintenance state: the one-time
        // sweep's report line (the widened 139 sweep reports
        // through the same record), the Automatic maintenance
        // switch, the last-pass record (zero results included),
        // Run maintenance now with its result line, and the
        // notifications ask. Same information, M3 language.
        val maintenance by viewModel.maintenance.collectAsState()
        if (maintenance.sweepDone &&
            !maintenance.sweepNoteShown &&
            maintenance.sweepBytes > 0L
        ) {
            androidx.compose.runtime.LaunchedEffect(Unit) {
                viewModel.markSweepNoteShown()
            }
            Text(
                "This update cleaned up " +
                    "${maintenance.sweepFiles} old chapter " +
                    "pictures that were left behind — " +
                    app.xreader.data.files.StorageMeter
                        .formatBytes(maintenance.sweepBytes) +
                    " reclaimed.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
        if (!maintenance.resweepNoteShown &&
            maintenance.resweepBytes > 0L
        ) {
            androidx.compose.runtime.LaunchedEffect(Unit) {
                viewModel.markResweepNoteShown()
            }
            Text(
                "This update cleaned up " +
                    "${maintenance.resweepFiles} more chapter " +
                    "pictures that were left behind — " +
                    app.xreader.data.files.StorageMeter
                        .formatBytes(maintenance.resweepBytes) +
                    " reclaimed.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )
        }
        M3SettingsGroup("Maintenance")
        M3GroupCard {
            M3SwitchRow(
                label = "Automatic maintenance",
                description = "Once a day, Xreader tidies old " +
                    "chapter pictures and cache it no longer " +
                    "needs. Books, downloads and your places " +
                    "are never touched.",
                checked = maintenance.autoEnabled,
                onChange = viewModel::setMaintenanceEnabled
            )
            Text(
                if (maintenance.lastPassAtMillis > 0L) {
                    "Last cleanup: " +
                        java.text.SimpleDateFormat(
                            "d MMM, HH:mm", java.util.Locale.ROOT
                        ).format(
                            java.util.Date(maintenance.lastPassAtMillis)
                        ) +
                        if (maintenance.lastPassBytes > 0L) {
                            " — freed " +
                                app.xreader.data.files.StorageMeter
                                    .formatBytes(maintenance.lastPassBytes)
                        } else {
                            " — nothing needed cleaning"
                        }
                } else {
                    "No cleanup has run yet."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(
                    horizontal = 16.dp, vertical = 4.dp
                )
            )
            Row {
                TextButton(onClick = { viewModel.runMaintenanceNow() }) {
                    Text("Run maintenance now")
                }
            }
            val maintenanceNote by viewModel.maintenanceNote
                .collectAsState()
            if (maintenanceNote != null) {
                Text(
                    maintenanceNote!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
            // The notifications ask (Nocturne's C-26 row): on
            // Android 13+, if notifications are not allowed,
            // maintenance still runs — its telling is the
            // last-cleanup line above, and this row is the one
            // place that asks.
            val notifContext = LocalContext.current
            var notifGranted by remember { mutableStateOf(true) }
            androidx.compose.runtime.LaunchedEffect(Unit) {
                notifGranted = app.xreader.data.maintenance
                    .MaintenanceNotifier(notifContext).canNotify()
            }
            val notifLauncher =
                androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract
                        .ActivityResultContracts.RequestPermission()
                ) { granted -> notifGranted = granted }
            if (android.os.Build.VERSION.SDK_INT >=
                android.os.Build.VERSION_CODES.TIRAMISU &&
                !notifGranted
            ) {
                Row {
                    TextButton(onClick = {
                        notifLauncher.launch(
                            android.Manifest.permission.POST_NOTIFICATIONS
                        )
                    }) {
                        Text("Allow notifications")
                    }
                }
                Text(
                    "Maintenance can then tell you what it " +
                        "cleaned up. Without this, its results " +
                        "are shown here instead.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        }
    }
    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear caches?") },
            text = {
                Text(
                    "Reading cache, image cache and temporary " +
                        "files will be removed and fetched again " +
                        "when needed. Stored covers, downloads and " +
                        "the listening cache stay."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmClear = false
                    viewModel.clearCaches()
                }) { Text("Clear caches") }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) {
                    Text("Cancel")
                }
            }
        )
    }
    if (confirmVoiceClear) {
        AlertDialog(
            onDismissRequest = { confirmVoiceClear = false },
            title = { Text("Clear listening cache?") },
            text = {
                Text(
                    "Sentences the online voice fetched ahead " +
                        "will be removed. Books, downloads and " +
                        "your places stay."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmVoiceClear = false
                    viewModel.clearVoiceCache()
                }) { Text("Clear listening cache") }
            },
            dismissButton = {
                TextButton(onClick = { confirmVoiceClear = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/** Code 122: a door summary line — plain parts in the default
 * tone, live values (flagged true) in primary. Built from real
 * state only; a door never invents a value. */
@Composable
private fun m3DoorSummary(
    vararg parts: Pair<String, Boolean>
): androidx.compose.ui.text.AnnotatedString {
    val primary = MaterialTheme.colorScheme.primary
    return androidx.compose.ui.text.buildAnnotatedString {
        parts.forEach { (text, live) ->
            if (live) {
                withStyle(
                    androidx.compose.ui.text.SpanStyle(color = primary)
                ) { append(text) }
            } else {
                append(text)
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun M3DoorCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    summary: androidx.compose.ui.text.AnnotatedString,
    warn: Boolean = false,
    /** Code 124 (E3): the door's place in the hub's
     * segmented group — the official segmented ListItem
     * shapes, as the Me hub's doors already wear. */
    groupIndex: Int = 0,
    groupCount: Int = 1,
    onClick: () -> Unit
) {
    androidx.compose.material3.SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(
            index = groupIndex,
            count = groupCount
        ),
        colors = ListItemDefaults.colors(
            containerColor = MaterialTheme.colorScheme
                .surfaceContainerLow
        ),
        modifier = Modifier.fillMaxWidth(),
        leadingContent = {
            // Code 136: the hand-drawn 44dp rounded-square
            // tile was the Nocturne doors language; stock M3
            // settings lists lead with a plain icon. The
            // warn state the tertiary tile carried moves to
            // an error-tinted icon (brief F7).
            Icon(
                icon,
                contentDescription = null,
                tint = if (warn) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(24.dp)
            )
        },
        trailingContent = {
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        supportingContent = { Text(summary) }
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium
        )
    }
}

/** Code 122: one selectable design card on the Design page —
 * the V2 filled picked state: secondaryContainer fill + 2 dp
 * primary border; unpicked is a tonal card. Code 136: the
 * selection control is a stock RadioButton and the CURRENT
 * pill is gone — the radio, the picked fill and the border
 * carry the state (brief F6). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun M3DesignDoorCard(
    name: String,
    line: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(
            containerColor = if (selected) {
                MaterialTheme.colorScheme.secondaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
        border = if (selected) {
            androidx.compose.foundation.BorderStroke(
                2.dp, MaterialTheme.colorScheme.primary
            )
        } else {
            androidx.compose.foundation.BorderStroke(
                1.dp, MaterialTheme.colorScheme.outlineVariant
            )
        },
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
    ) {
        Row(
            Modifier.padding(18.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Code 136: stock radio — display-only; the
            // Card's own onClick keeps the tap (the Speech
            // radio-row discipline).
            RadioButton(
                selected = selected,
                onClick = null
            )
            Column(Modifier.weight(1f)) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    line,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

/** Code 122: one focused page's group as a filled tonal card —
 * rows inside ride transparent on the card's rung. */
@Composable
private fun M3GroupCard(content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ),
        shape = MaterialTheme.shapes.large,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
    ) {
        Column(Modifier.padding(8.dp)) {
            content()
        }
    }
}

@Composable
private fun M3SettingsGroup(title: String) {
    Column {
        Spacer(Modifier.height(16.dp))
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(horizontal = 8.dp)
        )
        HorizontalDivider(
            Modifier.padding(vertical = 8.dp),
            color = MaterialTheme.colorScheme.outlineVariant
        )
    }
}

@Composable
private fun M3SwitchRow(
    label: String,
    description: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    ListItem(
        headlineContent = { Text(label) },
        supportingContent = { Text(description) },
        trailingContent = {
            // Code 122 (Settings V2): the spec Switch — its
            // thumb carries the check when on.
            Switch(
                checked = checked,
                onCheckedChange = onChange,
                thumbContent = if (checked) {
                    {
                        Icon(
                            Icons.Filled.Check,
                            contentDescription = null,
                            modifier = Modifier.size(
                                SwitchDefaults.IconSize
                            )
                        )
                    }
                } else {
                    null
                }
            )
        },
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent
        ),
        modifier = Modifier.clickable { onChange(!checked) }
    )
}

@Composable
private fun <T> M3SegmentedRow(
    label: String,
    options: List<Pair<T, String>>,
    selected: T,
    onPick: (T) -> Unit
) {
    Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        // Code 133 (2026-12-01): the row used to scroll
        // sideways and let each segment size itself, so on
        // the phone the segments ran off the right edge
        // and long labels ("Continue reading", "Right and
        // left") wrapped and burst the pill's height — the
        // owner's one-word verdict on the new Settings was
        // "Ugly". Now the row fills the width, every
        // segment takes an equal share, and labels stay on
        // one line (13 sp, ellipsis as the last resort), so
        // the control is one unbroken pill on every page.
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            options.forEachIndexed { index, (value, text) ->
                // Code 136: the colourway is stock —
                // SegmentedButtonDefaults.colors() defaults;
                // the code-122 custom colours are gone. The
                // code-133 layout contract above is the
                // verified substance and stays byte-for-byte.
                SegmentedButton(
                    selected = value == selected,
                    onClick = { onPick(value) },
                    modifier = Modifier.weight(1f),
                    shape = SegmentedButtonDefaults.itemShape(
                        index = index,
                        count = options.size
                    ),
                    icon = {
                        SegmentedButtonDefaults.Icon(
                            active = value == selected
                        )
                    },
                    label = {
                        Text(
                            text,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = androidx.compose.ui.text
                                .style.TextOverflow.Ellipsis
                        )
                    }
                )
            }
        }
    }
}

/**
 * Code 124: the six preset colours of the Design page's
 * colour card (owner, 2026-11-24: "Just add 5 or 6 custom
 * colors also — to select easily and use them"). One tap
 * picks the preset as the face's colour (source = Picked,
 * seed = the preset); the face regenerates from it, light
 * and dark, in its own recipe (EditorialTheme).
 */
@Composable
private fun EditorialPresetRow(
    state: DesignState,
    viewModel: CustomiseViewModel
) {
    Text(
        "Preset colours",
        style = MaterialTheme.typography.bodyLarge,
        modifier = Modifier.padding(top = 14.dp, bottom = 8.dp)
    )
    Row(
        Modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        app.xreader.ui.theme.EditorialColourPresets.forEach { (name, argb) ->
            val seedLong = argb.toLong() and 0xFFFFFFFFL
            val isCurrent = state.colourSource == M3ColourSource.PICKED &&
                state.seedArgb == seedLong
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            if (isCurrent) 2.dp else 1.dp,
                            if (isCurrent) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.outline
                            },
                            CircleShape
                        )
                        .clickable {
                            viewModel.setM3ColourSource(
                                M3ColourSource.PICKED
                            )
                            viewModel.setM3Seed(seedLong)
                        }
                )
                Text(
                    name,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isCurrent) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

/**
 * Patch B (gap 53): one editable TXT chapter rule in M3 form —
 * the same contract as Nocturne's TxtRuleField (stored override
 * or the built-in, Save writes only on a change, "Use built-in
 * rule" clears the override, and a rule that can't be read
 * falls back to the built-in at import time), rendered with
 * this page's field + text buttons.
 */
@Composable
private fun M3TxtRuleField(
    label: String,
    stored: String?,
    builtIn: String,
    onSave: (String?) -> Unit
) {
    val effective = stored ?: builtIn
    var draft by remember(label, effective) { mutableStateOf(effective) }
    Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyLarge)
        OutlinedTextField(
            value = draft,
            onValueChange = { draft = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = false,
            maxLines = 3
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(
                onClick = { onSave(draft) },
                enabled = draft != effective
            ) { Text("Save") }
            TextButton(
                onClick = { onSave(null) },
                enabled = stored != null
            ) { Text("Use built-in rule") }
        }
        if (stored == null) {
            Text(
                "Using the built-in rule. If a saved rule can't " +
                    "be read, the built-in is used instead — an " +
                    "import never fails over a rule.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Code 139 (B6): a sub-measure row for the Storage page —
 * indented and quieter than [M3StorageRow], and NEVER part
 * of any total: it says what part of a row above is made of
 * one thing ("of which: chapter pictures" under Reading
 * cache). */
@Composable
private fun M3StorageSubRow(label: String, value: String) {
    ListItem(
        headlineContent = {
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Text(
                value,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent
        ),
        modifier = Modifier.padding(start = 16.dp)
    )
}

@Composable
private fun M3StorageRow(label: String, value: String) {
    ListItem(
        headlineContent = { Text(label) },
        trailingContent = {
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary
            )
        },
        colors = ListItemDefaults.colors(
            containerColor = Color.Transparent
        )
    )
}
