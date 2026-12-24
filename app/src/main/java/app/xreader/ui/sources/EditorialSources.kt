// Code map: Editorial (Nocturne) sources (split from SourcesScreen.kt, verbatim move).
// Owns the Nocturne face of Sources; same sources and actions as Material 3.
// Behaviour-preserving cleanup only — see CODEMAP.md and CONSTRAINTS.md.
package app.xreader.ui.sources


import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.TextButton
// Code 121 (W4): the scratch-M3 Explore branch's components.
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.filled.AddLink
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.FilterChip
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExpandedFullScreenSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.SearchBar
import androidx.compose.material3.SearchBarDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSearchBarState
import kotlinx.coroutines.launch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.xreader.core.motion.listPlacementSpec
import app.xreader.core.motion.pressBounce
import app.xreader.data.db.InstalledExtension
import app.xreader.data.db.OpdsServer
import app.xreader.data.db.TrustState
import app.xreader.data.extension.ContentAccess
import app.xreader.data.extension.HealthDot
import app.xreader.data.extension.SourceHealthRecord
import app.xreader.data.extension.healthDot
import app.xreader.ui.common.GlassCard
import app.xreader.ui.common.KitEmptyState
import app.xreader.ui.common.NocturneChip
import app.xreader.ui.common.PrimaryPill
import app.xreader.ui.common.QuickActionTile
import app.xreader.ui.common.ScreenHeader
import app.xreader.ui.common.SectionHeader
import app.xreader.ui.theme.primaryTextColor
import app.xreader.ui.theme.LocalDockClearance
import app.xreader.ui.theme.LocalUiMetrics
import app.xreader.ui.theme.effectiveBottomPadding


// Paper & Sage copy, alive (DESIGN-M3-EXPLORE-V6-PAPER-COPY).
// Every literal the prototype hard-coded is the app's real
// value here: chip counts are the registry's side counts, the
// banner carries the refresh pipeline's own summary sentence
// and shows only when a pass produced one (its dismissal is
// the pipeline store's own — remembered), the grid holds ALL
// his sources grouped by provenance (K10), and each card's
// health line is the source's real health record.

@OptIn(
    ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)
@Composable
internal fun EditorialExploreContent(
    state: SourcesUiState,
    searchState: GlobalSearchUiState,
    searchViewModel: GlobalSearchViewModel,
    viewModel: SourcesViewModel,
    designState: app.xreader.data.prefs.DesignState,
    sideExtensions: List<InstalledExtension>,
    novelsSideCount: Int,
    mangaSideCount: Int,
    offExtensions: List<InstalledExtension>,
    passSummary: String?,
    opdsServers: List<app.xreader.data.db.OpdsServer>,
    ratingBadgeOf: (InstalledExtension) -> String?,
    coverFile: (String?) -> java.io.File?,
    onOpenSource: (extensionId: Long, sourceId: String) -> Unit,
    onOpenExtension: (extensionId: Long) -> Unit,
    onOpenOpdsServer: (app.xreader.data.db.OpdsServer) -> Unit,
    onOpenOpdsServers: () -> Unit,
    onAddSource: () -> Unit,
    onAddFromLink: () -> Unit,
    onOpenStore: () -> Unit,
    onOpenManageSources: () -> Unit,
    onOpenMangaSources: () -> Unit,
    /** 1.9.6: source pack from storage (Explore top). */
    onInstallSourcePack: () -> Unit = {},
    packMessage: String? = null,
    packBusy: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    var query by remember { mutableStateOf(searchState.query) }
    // Patch 1: the field follows the view model too — a
    // preset query ("Find this title") and Clear both land
    // in the bar, not just in the state behind it.
    androidx.compose.runtime.LaunchedEffect(searchState.query) {
        if (query != searchState.query) query = searchState.query
    }
    val searchFocus = remember { FocusRequester() }
    val exploreRefreshing by viewModel.exploreRefreshing
        .collectAsStateWithLifecycle()
    fun runSearch() {
        searchViewModel.setQuery(query)
        searchViewModel.search()
    }
    // Patch B (gap 29): Recent searches show only while the
    // search field has focus — the Nocturne flow's rule.
    var searchFocused by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(query) {
        if (query != searchState.query) searchViewModel.setQuery(query)
    }
    val dockClearance = LocalDockClearance.current
    val isNovels = state.librarySide ==
        app.xreader.data.extension.MediaKind.TEXT

    // Patch 1 (ghosting): opaque page root, as Nocturne's.
    Column(
        Modifier
            .fillMaxSize()
            .background(scheme.background)
    ) {
        // ── 1–4: the search pill ────────────────────────────
        Surface(
            color = scheme.surfaceContainer,
            shape = CircleShape,
            shadowElevation = 2.dp,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 4.dp)
                .height(56.dp)
        ) {
            Row(
                Modifier
                    .fillMaxSize()
                    // Patch 1: the WHOLE bar is tappable — any
                    // tap on the pill (icon, placeholder, empty
                    // space) puts the cursor in the field.
                    .clickable(
                        interactionSource = remember {
                            MutableInteractionSource()
                        },
                        indication = null
                    ) {
                        runCatching { searchFocus.requestFocus() }
                    }
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Spacer(Modifier.size(12.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge
                        .copy(color = scheme.onSurface),
                    cursorBrush = SolidColor(scheme.primary),
                    // Patch 1: the keyboard's Search key runs
                    // the search (it was unwired — searching
                    // from the keyboard did nothing), and the
                    // field fills the bar so its whole width
                    // takes the tap.
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Search
                    ),
                    keyboardActions = KeyboardActions(
                        onSearch = { runSearch() }
                    ),
                    modifier = Modifier.weight(1f)
                        .focusRequester(searchFocus)
                        .onFocusChanged { searchFocused = it.isFocused },
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxWidth()) {
                            if (query.isEmpty()) {
                                Text(
                                    "Search every source",
                                    style = MaterialTheme.typography
                                        .bodyLarge,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                            inner()
                        }
                    }
                )
                if (query.isNotEmpty() || searchState.searched) {
                    IconButton(onClick = {
                        query = ""
                        searchViewModel.clearSearch()
                    }) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Clear search",
                            tint = scheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(onClick = {
                    // Patch 1: the icon is never dead — with
                    // text it searches; empty, it answers
                    // plainly and focuses the field.
                    if (query.isBlank()) {
                        runSearch()
                        runCatching { searchFocus.requestFocus() }
                    } else {
                        runSearch()
                    }
                }) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = "Search",
                        tint = scheme.onSurfaceVariant
                    )
                }
            }
        }
        // Patch 1: Add / Install extensions / Manage are
        // visible at the TOP in one compact row — they were
        // door rows at the very bottom of the list, buried
        // under every source. Same M3 surfaces, just first.
        // (The 18+ toggle moved beside the Novels/Manga
        // chips below; Manage is no longer only the search
        // bar's menu icon.)
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            EditorialTopDoor("Add a source", onAddSource)
            EditorialTopDoor(
                "Install extensions", onOpenStore
            )
            EditorialTopDoor(
                if (packBusy) {
                    "Installing source pack…"
                } else {
                    "Install source pack"
                },
                onInstallSourcePack
            )
            EditorialTopDoor(
                "Manage sources", onOpenManageSources
            )
            EditorialTopDoor("Add from link", onAddFromLink)
        }
        packMessage?.let { message ->
            Text(
                message,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp)
            )
        }
        // Patch 1: a blank search's plain answer, right
        // under the bar that was tapped.
        if (!searchState.searched && searchState.notice != null) {
            Text(
                searchState.notice!!,
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp)
            )
        }
        // ── Patch B (gap 29): Recent searches — last 5, tap ──
        // to re-run, hold to remove, Clear all; only while the
        // field is focused and no search is on screen (the
        // Nocturne flow's rules, SourcesScreen's shipped list).
        if (!searchState.searched && searchFocused &&
            searchState.recents.isNotEmpty()
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Recent searches",
                        style = MaterialTheme.typography.titleSmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(
                        onClick = { searchViewModel.clearRecents() }
                    ) { Text("Clear all") }
                }
                searchState.recents.take(5).forEach { recent ->
                    Surface(
                        color = scheme.surfaceContainerLow,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .combinedClickable(
                                onClick = {
                                    query = recent
                                    searchViewModel.setQuery(recent)
                                    searchViewModel.search()
                                },
                                onLongClick = {
                                    searchViewModel.removeRecent(recent)
                                }
                            )
                    ) {
                        Text(
                            recent,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(
                                horizontal = 12.dp, vertical = 10.dp
                            )
                        )
                    }
                }
                Text(
                    "Tap one to search again — hold one to " +
                        "remove it.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
        // ── S8: live results replace the page ───────────────
        if (searchState.searched) {
            M3SearchResults(
                state = searchState,
                coverFile = coverFile,
                onOpenLibraryBook = { searchViewModel.openLibraryBook(it) },
                onOpenGroupBook = { group, book ->
                    searchViewModel.openBook(group, book)
                },
                onOpenSource = onOpenSource,
                onRetry = { searchViewModel.search() },
                onCancel = { searchViewModel.cancelSearch() }
            )
            return@Column
        }
        // Patch 1: pull down to check for source updates
        // (the Check-for-updates door below stays too).
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = exploreRefreshing,
            onRefresh = { viewModel.refreshAll() },
            modifier = Modifier.fillMaxSize()
        ) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp, end = 16.dp, top = 12.dp,
                bottom = dockClearance + 16.dp
            )
        ) {
            // ── 5–10: kicker, headline, type chips ──────────
            // Patch 1: no DISCOVER/Explore headline block —
            // it pushed the sources far down the page behind
            // a big empty gap. The Novels/Manga chips (same
            // M3 form) lead, the 18+ toggle sits beside
            // them, and the sources start immediately.
            item(key = "paper-explore-head") {
                Column {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement =
                            Arrangement.spacedBy(8.dp),
                        verticalAlignment =
                            Alignment.CenterVertically
                    ) {
                        listOf(
                            app.xreader.data.extension.MediaKind.TEXT
                                to ("Novels" to novelsSideCount),
                            app.xreader.data.extension.MediaKind.MANGA
                                to ("Manga" to mangaSideCount)
                        ).forEach { (kind, labelCount) ->
                            val (label, count) = labelCount
                            val picked = state.librarySide == kind
                            Surface(
                                color = if (picked) {
                                    scheme.secondaryContainer
                                } else {
                                    Color.Transparent
                                },
                                shape = RoundedCornerShape(12.dp),
                                border = androidx.compose.foundation
                                    .BorderStroke(
                                        1.dp,
                                        if (picked) {
                                            Color.Transparent
                                        } else {
                                            scheme.outline
                                        }
                                    ),
                                modifier = Modifier
                                    .height(40.dp)
                                    .clickable {
                                        viewModel.setLibrarySide(kind)
                                    }
                            ) {
                                Row(
                                    Modifier.padding(horizontal = 12.dp),
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                    horizontalArrangement =
                                        Arrangement.spacedBy(8.dp)
                                ) {
                                    if (picked) {
                                        Icon(
                                            Icons.Filled.Check,
                                            contentDescription = null,
                                            tint = scheme
                                                .onSecondaryContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    Text(
                                        label,
                                        style = MaterialTheme.typography
                                            .labelLarge,
                                        color = if (picked) {
                                            scheme.onSecondaryContainer
                                        } else {
                                            scheme.onSurfaceVariant
                                        }
                                    )
                                    Box(
                                        Modifier
                                            .height(20.dp)
                                            .clip(CircleShape)
                                            .background(
                                                if (picked) {
                                                    scheme.primary
                                                } else {
                                                    scheme
                                                        .surfaceContainerHigh
                                                }
                                            )
                                            .padding(horizontal = 7.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            count.toString(),
                                            style = MaterialTheme
                                                .typography.labelSmall.copy(
                                                    fontWeight =
                                                        FontWeight.Bold,
                                                    fontSize = 11.sp
                                                ),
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
                        Spacer(Modifier.weight(1f))
                        // 1.9.1: ONE 18+ control — the chip
                        // carries the label; the duplicate
                        // plain "18+" text beside it is gone.
                        M3AdultVisibilityToggle(
                            visibility = state.contentVisibility,
                            onToggle = {
                                viewModel.toggleAdultVisibility()
                            }
                        )
                    }
                }
            }
            // ── 11–15: the receipt banner (real pass summary) ──
            if (passSummary != null) {
                item(key = "paper-explore-banner") {
                    Surface(
                        color = scheme.surfaceContainerLow,
                        shape = RoundedCornerShape(20.dp),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp, scheme.outlineVariant
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp)
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.Top,
                                horizontalArrangement =
                                    Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(
                                            scheme.primaryContainer
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Filled.CheckCircle,
                                        contentDescription = null,
                                        tint = scheme.onPrimaryContainer
                                    )
                                }
                                Text(
                                    passSummary,
                                    style = MaterialTheme.typography
                                        .bodyMedium,
                                    color = scheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = {
                                        viewModel
                                            .dismissUpdatePassSummary()
                                    },
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Filled.Close,
                                        contentDescription = "Dismiss",
                                        tint = scheme.onSurfaceVariant
                                    )
                                }
                            }
                            Box(
                                Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                TextButton(
                                    onClick = {
                                        viewModel
                                            .dismissUpdatePassSummary()
                                    }
                                ) {
                                    Text(
                                        "Got it",
                                        color = scheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }
            // Keiyoushi updates waiting (the M3 form's banner,
            // in the language).
            if (state.keiyoushiPendingUpdateCount > 0) {
                item(key = "paper-explore-keiyoushi") {
                    Surface(
                        color = scheme.secondaryContainer,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp)
                    ) {
                        Row(
                            Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (state.keiyoushiPendingUpdateCount == 1) {
                                    "Source update available"
                                } else {
                                    "${state.keiyoushiPendingUpdateCount} " +
                                        "source updates available"
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSecondaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            Button(onClick = onOpenMangaSources) {
                                Text("Update")
                            }
                        }
                    }
                }
            }
            // The restore card (sources switched off by an old
            // version) — real content, the M3 form's own card.
            val offExts = offExtensions
            if (app.xreader.data.extension.SourceRestore.shouldShowCard(
                    cardDone = state.restoreCardDone,
                    rows = offExts.map {
                        app.xreader.data.extension.SourceRestore.Row(
                            it.id, it.displayName, it.enabled
                        )
                    }
                )
            ) {
                item(key = "paper-explore-restore") {
                    Surface(
                        color = scheme.surfaceContainerLow,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp)
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text(
                                "Some sources are switched off",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                "Older Xreader versions could switch " +
                                    "a source off after failed loads — " +
                                    "without asking you. These are off " +
                                    "right now: " +
                                    offExts.take(6).joinToString(", ") {
                                        it.displayName
                                    } +
                                    if (offExts.size > 6) {
                                        " and ${offExts.size - 6} more"
                                    } else {
                                        ""
                                    } +
                                    ". Turn them back on, or leave " +
                                    "them off — either way, this card " +
                                    "won't come back.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant
                            )
                            Button(
                                onClick = {
                                    viewModel.restoreAllOffSources(offExts)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 10.dp)
                            ) { Text("Turn them all back on") }
                            TextButton(
                                onClick = { viewModel.dismissRestoreCard() },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Leave them off") }
                        }
                    }
                }
            }
            // ── 16–28: the source sections ──────────────────
            val groups: List<Pair<String, List<InstalledExtension>>> =
                if (designState.exploreGrouping) {
                    listOf(
                        "Built-in sources" to sideExtensions.filter {
                            it.packageId.startsWith("bundled.")
                        },
                        "From repositories" to sideExtensions.filter {
                            !it.packageId.startsWith("bundled.") &&
                                !it.packageId.startsWith("link.")
                        },
                        "Added by link" to sideExtensions.filter {
                            it.packageId.startsWith("link.")
                        }
                    ).filter { it.second.isNotEmpty() }
                } else if (sideExtensions.isNotEmpty()) {
                    listOf("Your sources" to sideExtensions)
                } else {
                    emptyList()
                }
            if (groups.isEmpty() && !(isNovels && opdsServers.isNotEmpty())) {
                item(key = "paper-explore-empty") {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "No sources here yet",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            if (isNovels) {
                                "Add a source and it will live here."
                            } else {
                                "Manga comes from the Keiyoushi " +
                                    "catalogue — open Install " +
                                    "extensions " +
                                    "and install the ones you want."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurfaceVariant
                        )
                        Button(
                            onClick = if (isNovels) {
                                onAddSource
                            } else {
                                onOpenStore
                            },
                            modifier = Modifier.padding(top = 8.dp)
                        ) {
                            Text(
                                if (isNovels) {
                                    "Add a source"
                                } else {
                                    "Install extensions"
                                }
                            )
                        }
                    }
                }
            }
            groups.forEach { (groupTitle, groupExts) ->
                item(key = "paper-explore-group-$groupTitle") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            groupTitle,
                            style = MaterialTheme.typography.titleLarge
                                .copy(fontSize = 19.sp)
                        )
                        Text(
                            "${groupExts.size} shown",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
                items(
                    groupExts.chunked(2),
                    key = { "paper-explore-row-$groupTitle-${it.first().id}" }
                ) { pair ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        pair.forEachIndexed { indexInPair, ext ->
                            val indexInGroup = groupExts.indexOf(ext)
                            EditorialSourceCard(
                                ext = ext,
                                state = state,
                                rotationIndex = indexInGroup,
                                ratingBadge = ratingBadgeOf(ext),
                                onDetails = { onOpenExtension(ext.id) },
                                onToggleEnabled = {
                                    viewModel.setSourceEnabled(
                                        ext, !ext.enabled
                                    )
                                },
                                onUninstall = if (
                                    ext.packageId.startsWith("bundled.")
                                ) {
                                    null
                                } else {
                                    {
                                        viewModel
                                            .uninstallExtension(ext)
                                    }
                                },
                                onCheckUpdates = {
                                    viewModel.checkSourceUpdates(ext)
                                },
                                onUpdate = {
                                    state.updates[ext.packageId]?.let {
                                        viewModel.applyUpdate(it)
                                    }
                                },
                                onClick = {
                                    val ids = ext.sourceIds.split(",")
                                        .map { it.trim() }
                                        .filter { it.isNotBlank() }
                                    val canOpen = ext.enabled &&
                                        ext.trustState ==
                                            app.xreader.data.db
                                                .TrustState.TRUSTED
                                    if (!canOpen) {
                                        onOpenExtension(ext.id)
                                    } else {
                                        val decision =
                                            SourcesRowRouting.decide(
                                                sourceIds = ids,
                                                defaultSourceId =
                                                    state.defaultSourceIds[
                                                        ext.id
                                                    ]
                                            )
                                        when (decision.destination) {
                                            SourcesRowRouting
                                                .Destination.CATALOGUE ->
                                                decision.sourceId?.let {
                                                    onOpenSource(ext.id, it)
                                                } ?: onOpenExtension(ext.id)
                                            SourcesRowRouting
                                                .Destination.DETAILS ->
                                                onOpenExtension(ext.id)
                                        }
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                        if (pair.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
            // OPDS library servers (Novels side, as shipped).
            if (isNovels && opdsServers.isNotEmpty()) {
                item(key = "paper-explore-opds-head") {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 14.dp, bottom = 10.dp),
                        verticalAlignment = Alignment.Bottom,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            "Library servers",
                            style = MaterialTheme.typography.titleLarge
                                .copy(fontSize = 19.sp)
                        )
                        Text(
                            "${opdsServers.size} shown",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
                items(opdsServers, key = { "paper-opds-${it.id}" }) { server ->
                    Surface(
                        color = scheme.surfaceContainerLow,
                        shape = RoundedCornerShape(24.dp),
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                            .clickable { onOpenOpdsServer(server) }
                    ) {
                        Row(
                            Modifier.padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(12.dp)
                        ) {
                            EditorialAvatar(
                                letter = server.name.trim()
                                    .firstOrNull()?.uppercase() ?: "O",
                                rotationIndex = 1
                            )
                            Column(Modifier.weight(1f)) {
                                Text(
                                    server.name,
                                    style = MaterialTheme.typography
                                        .titleSmall.copy(
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 15.sp
                                        ),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    server.baseUrl,
                                    style = MaterialTheme.typography
                                        .bodySmall,
                                    color = scheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            // ── The doors (K10): add / store / manage ───────
            item(key = "paper-explore-doors") {
                Column(
                    Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    // Patch 1: Add / Install extensions /
                    // Add from link live at the top now —
                    // no duplicate doors at the bottom.
                    if (!isNovels) {
                        EditorialDoorRow(
                            title = "Manga sources",
                            line = "The Keiyoushi shelf — install " +
                                "and update manga sources.",
                            onClick = onOpenMangaSources
                        )
                    }
                    // Code 124 (D8): OPDS server management —
                    // the family Explore and Nocturne both
                    // carry this door; this face lacked it.
                    EditorialDoorRow(
                        title = "Manage OPDS servers",
                        line = "Add, edit or remove your OPDS " +
                            "library servers.",
                        onClick = onOpenOpdsServers
                    )
                    // Code 124 (D9): extension updates — a
                    // visible door on the same refreshAll the
                    // family Explore's menu calls, under the
                    // family's own condition (a checkable
                    // repo exists).
                    if (RepoCheckPolicy
                            .checkable(state.repos).isNotEmpty()
                    ) {
                        EditorialDoorRow(
                            title = "Check for updates",
                            line = if (state.busy) {
                                "Checking source repositories…"
                            } else {
                                "Check every source repository " +
                                    "for newer packages."
                            },
                            onClick = { viewModel.refreshAll() }
                        )
                    }
                }
            }
        }
        }
    }
}

/** Patch 1: one compact top door on Explore — Add /
 * Install extensions / Manage / Add from link, visible
 * before the first source instead of buried below them. */
@Composable
private fun EditorialTopDoor(title: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.secondaryContainer,
        shape = CircleShape,
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            color = scheme.onSecondaryContainer,
            maxLines = 1,
            modifier = Modifier.padding(
                horizontal = 14.dp, vertical = 9.dp
            )
        )
    }
}

/** The copy's source card: 48dp serif-initial avatar on the
 * three-container rotation, chevron, name, provenance line,
 * and the meta row (language chip + real health word). */
@Composable
private fun EditorialSourceCard(
    ext: InstalledExtension,
    state: SourcesUiState,
    rotationIndex: Int,
    ratingBadge: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Patch B (gap 33): the visible Details door — separate
     * from the card's catalogue tap, wired like Nocturne's
     * per-row Details button. */
    onDetails: () -> Unit = {},
    onToggleEnabled: () -> Unit = {},
    onUninstall: (() -> Unit)? = null,
    onCheckUpdates: () -> Unit = {},
    /** Patch B (gap 34): applies the pending extension update
     * (the caller resolves state.updates, as Nocturne's row
     * caller does). Rendered only when an update is pending. */
    onUpdate: () -> Unit = {}
) {
    val scheme = MaterialTheme.colorScheme
    val ids = ext.sourceIds.split(",")
        .map { it.trim() }.filter { it.isNotBlank() }
    val firstSource = ids.firstOrNull()
    val record = firstSource?.let {
        state.health[
            app.xreader.data.extension.SourceHealthRecord.key(ext.id, it)
        ]
    }
    val healthWord = record?.shortStateWord()
    val broken = ext.needsRepair || record?.state ==
        app.xreader.data.extension.SourceHealthState.BROKEN
    val languageLabel = ext.languages.split(",")
        .firstOrNull()?.uppercase()?.takeIf { it.isNotBlank() }
    // Patch B (gaps 34/35): the same pending/session facts
    // Nocturne's SourceRow reads — an off or re-trust source
    // must not look healthy on this face either.
    val hasUpdate = state.updates[ext.packageId] != null
    val hasPending = state.pendings.containsKey(ext.packageId)
    val sessionWord = firstSource?.let {
        state.sessionWords[
            app.xreader.data.extension.SourceHealthRecord.key(ext.id, it)
        ]
    }
    val alert: Pair<String, androidx.compose.ui.graphics.Color>? =
        when {
            ext.trustState == TrustState.CHANGED_REQUIRES_RETRUST ->
                "Needs re-trust" to scheme.error
            hasPending -> "Update waiting" to scheme.error
            !ext.enabled -> "Off" to scheme.onSurfaceVariant
            else -> null
        }
    var menuOpen by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(false)
    }
    var confirmUninstall by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf(false)
    }
    Box(modifier) {
    Surface(
        color = scheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        shadowElevation = 2.dp,
        modifier = Modifier.fillMaxWidth().combinedClickable(
            onClick = onClick,
            onLongClick = { menuOpen = true }
        )
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                EditorialAvatar(
                    letter = ext.displayName.trim()
                        .firstOrNull()?.uppercase() ?: "?",
                    rotationIndex = rotationIndex
                )
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Text(
                ext.displayName,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 12.dp)
            )
            Text(
                app.xreader.data.extension.SourceProvenance.label(ext),
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 11.sp
                ),
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                Modifier.padding(top = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (languageLabel != null) {
                    Row(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(scheme.surfaceContainerHigh)
                            .padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Filled.Language,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            languageLabel,
                            style = MaterialTheme.typography.labelSmall
                                .copy(
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 11.sp
                                ),
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    // Gap 35: the session word rides the same
                    // line when it adds information the health
                    // word doesn't carry (Nocturne's rule).
                    listOfNotNull(
                        healthWord,
                        sessionWord?.takeIf { it != healthWord }
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 11.sp
                    ),
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (alert != null) {
                Text(
                    alert.first,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = alert.second,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (broken) {
                Text(
                    "Needs repair",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.error,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (ratingBadge != null) {
                Text(
                    ratingBadge,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            // Patch B (gaps 33/34): the row's own doors —
            // Update only while an extension update is pending,
            // Details always, both separate from the card tap.
            if (hasUpdate) {
                TextButton(onClick = onUpdate) { Text("Update") }
            }
        }
    }
    androidx.compose.material3.DropdownMenu(
        expanded = menuOpen,
        onDismissRequest = { menuOpen = false }
    ) {
        androidx.compose.material3.DropdownMenuItem(
            text = { Text("Source details") },
            onClick = { menuOpen = false; onDetails() }
        )
        androidx.compose.material3.DropdownMenuItem(
            text = { Text(if (ext.enabled) "Disable" else "Enable") },
            onClick = { menuOpen = false; onToggleEnabled() }
        )
        if (onUninstall != null) {
            androidx.compose.material3.DropdownMenuItem(
                text = { Text("Check updates") },
                onClick = { menuOpen = false; onCheckUpdates() }
            )
            androidx.compose.material3.DropdownMenuItem(
                text = {
                    Text("Uninstall", color = scheme.error)
                },
                onClick = {
                    menuOpen = false
                    confirmUninstall = true
                }
            )
        }
    }
    if (confirmUninstall) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmUninstall = false },
            title = {
                Text("Uninstall \u201c${ext.displayName}\u201d?")
            },
            text = {
                Text(
                    "Books already in your library stay safe, " +
                        "but chapters that haven't downloaded " +
                        "yet won't load. Reinstall any time " +
                        "from Install extensions."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmUninstall = false
                    onUninstall?.invoke()
                }) { Text("Uninstall", color = scheme.error) }
            },
            dismissButton = {
                TextButton(
                    onClick = { confirmUninstall = false }
                ) { Text("Cancel") }
            }
        )
    }
    }
}

/** The 48dp avatar: serif initial on the design's
 * three-container rotation (primary → tertiary → secondary). */
@Composable
private fun EditorialAvatar(letter: String, rotationIndex: Int) {
    val scheme = MaterialTheme.colorScheme
    val (bg, fg) = when (rotationIndex % 3) {
        0 -> scheme.primaryContainer to scheme.onPrimaryContainer
        1 -> scheme.tertiaryContainer to scheme.onTertiaryContainer
        else -> scheme.secondaryContainer to scheme.onSecondaryContainer
    }
    Box(
        Modifier
            .size(48.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(bg),
        contentAlignment = Alignment.Center
    ) {
        Text(
            letter,
            style = MaterialTheme.typography.titleLarge.copy(
                fontFamily = app.xreader.ui.theme.FrauncesSerif,
                fontWeight = FontWeight.SemiBold,
                fontSize = 22.sp
            ),
            color = fg
        )
    }
}

/** A full-width door row in the language (the Explore foot
 * doors; the same form the Settings doors take). */
@Composable
private fun EditorialDoorRow(
    title: String,
    line: String,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        color = scheme.surfaceContainerLow,
        shape = RoundedCornerShape(24.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp
                    )
                )
                Text(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.Filled.ChevronRight,
                contentDescription = null,
                tint = scheme.onSurfaceVariant
            )
        }
    }
}
