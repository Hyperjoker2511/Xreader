package app.xreader.ui.sources

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.xreader.data.db.ExtensionRepo
import app.xreader.data.extension.ContentVisibility
import app.xreader.data.extension.KeiyoushiIndex
import app.xreader.ui.theme.LocalUiMetrics
import app.xreader.ui.theme.bottomContentPadding

/**
 * The Keiyoushi shelf — 1.9.5 compact layout B, mirroring
 * [SourceStoreScreen]: ONE Material 3 layout for BOTH faces
 * (coloured only by the active theme), a sticky header
 * (title + visible 18+ chip + refresh, search, the
 * All / Installed / Updates tabs and the language selector
 * with All languages the default and display names, never
 * raw codes) over compact rows — the store's own
 * [StoreRow], so Install / Review / Update / Installed /
 * Uninstall / busy-spinner + Cancel read identically here
 * and in Install extensions. The All tab partitions
 * Installed · All sources with no row repeated; search is
 * still name-first over the whole shelf
 * ([KeiyoushiIndex.searchShelf]).
 *
 * States and actions are the player's truth, unchanged:
 * installing runs the consent sheet first (the honest DEX
 * wording, the fingerprint, the signer) and nothing loads
 * before the user agrees to the exact bytes; progress is
 * per row (spinner + Cancel on the busy row only); opening
 * the shelf runs update detection; the 18+ chip drives the
 * same ContentVisibility preference as Customise.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun KeiyoushiRepoScreen(
    viewModel: SourcesViewModel,
    repo: ExtensionRepo,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var query by remember(repo.id) { mutableStateOf("") }
    // null = All languages (the default: every source shows).
    var language by remember(repo.id) { mutableStateOf<String?>(null) }
    var tab by remember(repo.id) { mutableStateOf(ShelfTab.ALL) }
    var languageSheetOpen by remember(repo.id) { mutableStateOf(false) }

    // Update detection on shelf open (by repo identity —
    // this screen only ever renders for the Keiyoushi repo).
    LaunchedEffect(repo.id) {
        if (state.keiyoushiRows.isEmpty() && !state.busy) {
            viewModel.refreshRepo(repo)
        } else {
            viewModel.checkKeiyoushiUpdates()
        }
    }

    val rows = state.keiyoushiRows
    // Language selector options, from the shelf itself:
    // All languages first (the default), then English and
    // Hindi when present, then the rest by display name. A
    // package declaring "all" (multi-language) matches
    // every choice and is not itself a chip.
    val languages = remember(rows) {
        val present = rows.flatMap { it.langs }
            .map { it.lowercase() }
            .filter { it.isNotBlank() && it != "all" }
            .distinct()
        val head = listOf("en", "hi").filter { it in present }
        head + (present - head.toSet())
            .sortedBy { languageDisplayName(it) }
    }
    val languageFiltered = remember(rows, language) {
        if (language == null) {
            rows
        } else {
            rows.filter { row ->
                row.langs.any {
                    it.equals(language, ignoreCase = true) ||
                        it.equals("all", ignoreCase = true)
                }
            }
        }
    }
    // Search stays name-first over the whole (language-
    // scoped) shelf; the tab then partitions its results
    // without reordering them.
    val searched = remember(languageFiltered, query) {
        if (query.isBlank()) {
            languageFiltered
        } else {
            KeiyoushiIndex.searchShelf(languageFiltered, query)
        }
    }
    fun groupOf(row: KeiyoushiIndex.PackageRow) =
        KeiyoushiIndex.shelfGroupOf(row)
    val installedRows = remember(searched) {
        searched.filter {
            groupOf(it) == KeiyoushiIndex.ShelfGroup.INSTALLED
        }
    }
    val updateRows = remember(searched) {
        searched.filter {
            groupOf(it) == KeiyoushiIndex.ShelfGroup.UPDATES
        }
    }
    val availableRows = remember(searched) {
        searched.filter {
            groupOf(it) == KeiyoushiIndex.ShelfGroup.AVAILABLE
        }
    }
    // Tab counts read the language scope, so searching
    // never renumbers the tabs (the store's rule).
    val installedCount = remember(languageFiltered) {
        languageFiltered.count {
            groupOf(it) != KeiyoushiIndex.ShelfGroup.AVAILABLE
        }
    }
    val updatesCount = remember(languageFiltered) {
        languageFiltered.count {
            groupOf(it) == KeiyoushiIndex.ShelfGroup.UPDATES
        }
    }
    val readyCount = remember(rows) {
        rows.count { it.state == KeiyoushiIndex.State.READY }
    }

    fun entryOf(row: KeiyoushiIndex.PackageRow): StoreEntry {
        val signer = state.keiyoushiInstalledSigners[row.packageName]
        return StoreEntry(
            key = "keiyoushi-${row.packageName}",
            name = row.name,
            langs = row.langs
                .map { it.lowercase() }
                .filter { it.isNotBlank() }
                .distinct(),
            meta = listOfNotNull(
                // The failure's plain-words reason leads —
                // it is the one meta fact that must not be
                // truncated away behind host/count noise.
                row.detail,
                row.domains.firstOrNull()
                    ?.takeIf { it.isNotBlank() },
                if (row.sourceCount > 1) {
                    "${row.sourceCount} sources"
                } else {
                    null
                },
                row.badge,
                if (row.state ==
                    KeiyoushiIndex.State.UPDATE_AVAILABLE
                ) {
                    if (signer != null) {
                        "Signed by the Keiyoushi key " +
                            signer.take(16) + "…"
                    } else {
                        "Signed by the Keiyoushi key"
                    }
                } else {
                    null
                }
            ).joinToString(" · "),
            // Installed truth: the player's Ready/Update
            // states (shelf groups Installed/Updates).
            // Downloading / awaiting-consent / failed rows
            // file under Installed too (the donor grouping)
            // but are not installed yet, so their state
            // words — not an "Installed" label — show.
            installed = row.action ==
                KeiyoushiIndex.RowAction.REMOVE ||
                row.action == KeiyoushiIndex.RowAction.UPDATE,
            rating = row.rating,
            keiyoushiPackage = row.packageName,
            keiyoushiAction = row.action,
            keiyoushiStateLabel = row.state.label
        )
    }

    @Composable
    fun ShelfRow(row: KeiyoushiIndex.PackageRow) {
        val busy = row.packageName in state.keiyoushiBusyPackages
        StoreRow(
            entry = entryOf(row),
            busy = busy,
            onAction = {
                when (row.action) {
                    KeiyoushiIndex.RowAction.INSTALL,
                    KeiyoushiIndex.RowAction.UPDATE ->
                        viewModel.installKeiyoushi(row.packageName)
                    KeiyoushiIndex.RowAction.REVIEW ->
                        viewModel.reviewKeiyoushiConsent(
                            row.packageName
                        )
                    else -> Unit
                }
            },
            onUninstall = if (
                row.action == KeiyoushiIndex.RowAction.REMOVE
            ) {
                { viewModel.uninstallKeiyoushi(row.packageName) }
            } else {
                null
            },
            onCancel = if (busy) {
                { viewModel.cancelKeiyoushiInstall(row.packageName) }
            } else {
                null
            }
        )
    }

    // Patch 1 (ghosting): opaque page root, both faces.
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        // ── Sticky header ───────────────────────────────────
        TopAppBar(
            title = {
                Column {
                    Text(
                        repo.name,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        if (rows.isEmpty()) {
                            "The manga catalogue"
                        } else {
                            "${rows.size} manga sources · " +
                                "$readyCount ready"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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
                FilterChip(
                    selected = state.contentVisibility ==
                        ContentVisibility.SHOW_ALL,
                    onClick = { viewModel.toggleAdultVisibility() },
                    shape = RoundedCornerShape(50),
                    label = { Text("18+") }
                )
                Spacer(Modifier.width(6.dp))
                FilledTonalIconButton(
                    onClick = { viewModel.refreshRepo(repo) },
                    enabled = !state.busy,
                    modifier = Modifier.padding(end = 8.dp)
                ) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = "Refresh"
                    )
                }
            }
        )
        // Filled tonal pill search bar matching Install extensions
        TextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search sources…") },
            leadingIcon = {
                Icon(Icons.Filled.Search, contentDescription = null)
            },
            trailingIcon = if (query.isNotEmpty()) {
                {
                    IconButton(onClick = { query = "" }) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Clear search"
                        )
                    }
                }
            } else {
                null
            },
            singleLine = true,
            shape = RoundedCornerShape(50),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = colors.surfaceContainerHigh,
                unfocusedContainerColor = colors.surfaceContainerHigh,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )
        PrimaryTabRow(
            selectedTabIndex = tab.ordinal,
            modifier = Modifier.padding(top = 10.dp)
        ) {
            Tab(
                selected = tab == ShelfTab.ALL,
                onClick = { tab = ShelfTab.ALL },
                text = { Text("All") }
            )
            Tab(
                selected = tab == ShelfTab.INSTALLED,
                onClick = { tab = ShelfTab.INSTALLED },
                text = { Text("Installed · $installedCount") }
            )
            Tab(
                selected = tab == ShelfTab.UPDATES,
                onClick = { tab = ShelfTab.UPDATES },
                text = { Text("Updates · $updatesCount") }
            )
        }
        if (languages.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = language != null,
                    onClick = { languageSheetOpen = true },
                    shape = RoundedCornerShape(50),
                    label = {
                        Text(
                            language?.let { languageDisplayName(it) }
                                ?: "All languages"
                        )
                    },
                    trailingIcon = {
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = "Choose language",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                )
                if (language != null) {
                    TextButton(onClick = { language = null }) {
                        Text("Clear")
                    }
                }
            }
        }
        if (state.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        // ── The list ────────────────────────────────────────
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                bottom = app.xreader.ui.theme.effectiveBottomPadding(
                    88.dp,
                    app.xreader.ui.theme.LocalDockClearance.current
                )
            )
        ) {
            if (rows.isEmpty()) {
                item(key = "shelf-empty") {
                    Column(
                        Modifier.padding(
                            horizontal = 16.dp, vertical = 24.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            "No source list is loaded for this " +
                                "repository yet — check for " +
                                "updates and its sources will " +
                                "appear here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant
                        )
                        Button(
                            onClick = { viewModel.refreshRepo(repo) },
                            enabled = !state.busy
                        ) { Text("Check for updates") }
                    }
                }
            } else when (tab) {
                ShelfTab.ALL -> {
                    // Installed first (updates ride with
                    // them, wearing their Update button),
                    // then everything else — no row twice.
                    val installedSection = installedRows + updateRows
                    if (installedSection.isNotEmpty()) {
                        item(key = "head-installed") {
                            ShelfSectionHeader(
                                "Installed",
                                "${installedSection.size} sources"
                            )
                        }
                        items(
                            installedSection,
                            key = { "all-installed-${it.packageName}" }
                        ) { row -> ShelfRow(row) }
                    }
                    if (availableRows.isNotEmpty()) {
                        item(key = "head-all") {
                            ShelfSectionHeader(
                                "All sources",
                                "${availableRows.size} sources"
                            )
                        }
                        items(
                            availableRows,
                            key = { "all-${it.packageName}" }
                        ) { row -> ShelfRow(row) }
                    }
                    if (searched.isEmpty()) {
                        item(key = "all-empty") {
                            ShelfEmptyLine(
                                if (query.isNotBlank()) {
                                    "Nothing in this catalogue " +
                                        "matches that search."
                                } else {
                                    "No sources in this language " +
                                        "yet — try All languages."
                                }
                            )
                        }
                    }
                }
                ShelfTab.INSTALLED -> {
                    val all = installedRows + updateRows
                    if (all.isEmpty()) {
                        item(key = "installed-empty") {
                            ShelfEmptyLine(
                                if (query.isNotBlank()) {
                                    "No installed source matches " +
                                        "that search."
                                } else {
                                    "Nothing installed yet — " +
                                        "the All tab has every " +
                                        "source."
                                }
                            )
                        }
                    }
                    items(
                        all,
                        key = { "tab-installed-${it.packageName}" }
                    ) { row -> ShelfRow(row) }
                    if (query.isNotBlank() && availableRows.isNotEmpty()) {
                        item(key = "installed-cross-head") {
                            ShelfSectionHeader(
                                "Matches in All sources",
                                "${availableRows.size} sources"
                            )
                        }
                        items(
                            availableRows,
                            key = { "tab-installed-all-${it.packageName}" }
                        ) { row -> ShelfRow(row) }
                    }
                }
                ShelfTab.UPDATES -> {
                    if (updateRows.isEmpty()) {
                        item(key = "updates-empty") {
                            ShelfEmptyLine(
                                if (query.isNotBlank()) {
                                    "No update matches that search."
                                } else {
                                    "Everything is up to date."
                                }
                            )
                        }
                    } else {
                        item(key = "updates-head") {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        start = 16.dp, end = 16.dp,
                                        top = 12.dp
                                    ),
                                verticalAlignment =
                                    Alignment.CenterVertically
                            ) {
                                Text(
                                    "${updateRows.size} update(s) " +
                                        "waiting",
                                    style = MaterialTheme.typography
                                        .titleMedium,
                                    modifier = Modifier.weight(1f)
                                )
                                TextButton(
                                    onClick = {
                                        viewModel.updateAllKeiyoushi()
                                    }
                                ) { Text("Update all") }
                            }
                        }
                        items(
                            updateRows,
                            key = { "tab-updates-${it.packageName}" }
                        ) { row -> ShelfRow(row) }
                    }
                    if (query.isNotBlank() && availableRows.isNotEmpty()) {
                        item(key = "updates-cross-head") {
                            ShelfSectionHeader(
                                "Matches in All sources",
                                "${availableRows.size} sources"
                            )
                        }
                        items(
                            availableRows,
                            key = { "tab-updates-all-${it.packageName}" }
                        ) { row -> ShelfRow(row) }
                    }
                }
            }
        }
    }

    if (languageSheetOpen) {
        LanguagePickerSheet(
            languages = languages,
            selected = language,
            onSelect = {
                language = it
                languageSheetOpen = false
            },
            onDismiss = { languageSheetOpen = false }
        )
    }

    // ── K3: the install consent sheet ─────────────────────
    // The file has been downloaded and verified (signer ==
    // the catalogue's published Keiyoushi key); this sheet
    // is the user's agreement to run THOSE bytes, shown
    // once per install/update — never silently, and the
    // manager loads nothing until it is confirmed.
    state.keiyoushiConsent?.let { prompt ->
        AlertDialog(
            onDismissRequest = { viewModel.dismissKeiyoushiConsent() },
            title = { Text("Install “${prompt.displayName}”?") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(prompt.summary)
                    Text(
                        "Version ${prompt.versionName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant
                    )
                    Text(
                        "Signed by the Keiyoushi key " +
                            (prompt.signerSha256?.take(16) ?: "") +
                            "…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant
                    )
                    Text(
                        "File fingerprint: " +
                            prompt.fingerprint.take(16) + "…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.confirmKeiyoushiConsent() }
                ) { Text("Install") }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.dismissKeiyoushiConsent() }
                ) { Text("Cancel") }
            }
        )
    }
}

private enum class ShelfTab { ALL, INSTALLED, UPDATES }

@Composable
private fun ShelfSectionHeader(title: String, line: String) {
    Column(
        Modifier.padding(
            start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp
        )
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            line,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ShelfEmptyLine(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp)
    )
}
