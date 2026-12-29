package app.xreader.ui.sources

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.xreader.data.db.ExtensionKind
import app.xreader.data.db.ExtensionRepo
import app.xreader.data.db.InstalledExtension
import app.xreader.data.extension.ContentAccess
import app.xreader.data.extension.ContentRating
import app.xreader.data.extension.ContentVisibility
import app.xreader.data.extension.ForeignSite
import app.xreader.data.extension.IndexPackage
import app.xreader.data.extension.KeiyoushiIndex
import app.xreader.data.extension.ProviderPackManager
import app.xreader.data.extension.RepoManager
import app.xreader.data.extension.WorkMatcher
import app.xreader.ui.theme.LocalUiMetrics
import app.xreader.ui.theme.bottomContentPadding
import java.util.Locale

/**
 * Install extensions — redesign B (owner pick, 2026-12-24).
 *
 * ONE Material 3 layout for BOTH faces: the Material 3 face
 * and Nocturne render this same screen, coloured only by the
 * active app theme ([MaterialTheme.colorScheme] — dynamic
 * colour on the M3 face, Nocturne Violet on AMOLED black on
 * the other). No face branch, no hard-coded colours.
 *
 * Shape: a sticky header (title + 18+ control, search, the
 * All / Installed / Updates tabs and the language selector)
 * over one compact-row list. All sources show by default —
 * every repository's sources flattened into one catalogue,
 * partitioned Popular · Installed · All sources with no row
 * repeated. "Popular" is the built-in shelf (the sources the
 * app ships with — the only curated set the data actually
 * has; there is no popularity ranking in any index, so none
 * is invented). Repository management (open / pin / check /
 * remove, the provider pack, changed-list warnings) keeps
 * its doors at the foot of the All tab.
 *
 * Keiyoushi enters as PACKAGES (its install unit, one row
 * per extension with the shelf's own state/action), never
 * as its foreign site list: flattening sites flooded All
 * with per-language duplicates and routed Install into
 * the learner instead of the player consent sheet. The
 * Installed tab is built from installed truth, so
 * provider-pack, added-by-link and Keiyoushi rows appear
 * even though their delivery channels have no catalogue
 * row here, and every installed row whose existing doors
 * offer uninstall offers it here too (built-ins do not).
 *
 * Every action is the store's existing one: install
 * consent, uninstall, family-site install, update apply,
 * the Keiyoushi player install/review/update/remove with
 * its consent sheet, and the 18+ toggle driving the same
 * [ContentVisibility] preference as Customise. Adult-rated
 * rows that are not installed follow that preference;
 * installed rows are never hidden (the preference's own
 * promise).
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SourceStoreScreen(
    viewModel: SourcesViewModel,
    onBack: () -> Unit,
    onOpenRepo: (Long) -> Unit = {},
    onOpenBuiltIn: () -> Unit = {},
    onAddRepo: () -> Unit = {},
    packViewModel: ProviderPackViewModel? = null
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var query by remember { mutableStateOf("") }
    // null = All languages (the default: every source shows).
    var language by remember { mutableStateOf<String?>(null) }
    var mediaFilter by remember { mutableStateOf(StoreMediaFilter.ALL) }
    var tab by remember { mutableStateOf(StoreTab.ALL) }
    var pendingRepoRemoval by remember {
        mutableStateOf<ExtensionRepo?>(null)
    }
    var pendingInstall by remember {
        mutableStateOf<Pair<ExtensionRepo, IndexPackage>?>(null)
    }
    var pendingUninstall by remember {
        mutableStateOf<StoreEntry?>(null)
    }

    // Built-in and provider-pack rows are delivery channels,
    // not user repositories (v1.3.3 / v1.3.5): they never
    // appear as raw repository rows.
    val orderedRepos = remember(
        state.repos, state.pinnedRepoIds, state.recentRepoIds
    ) {
        state.repos
            .filter { it.indexUrl != RepoManager.BUNDLED_REPO_URL }
            .filter { it.indexUrl != ProviderPackManager.PACK_REPO_URL }
            .sortedWith(
                compareBy<ExtensionRepo>(
                    { if (it.id in state.pinnedRepoIds) 0 else 1 },
                    {
                        val idx = state.recentRepoIds.indexOf(it.id)
                        if (idx < 0) Int.MAX_VALUE else idx
                    },
                    { it.name.lowercase() }
                )
            )
    }
    val builtInCount = state.extensions.count {
        it.packageId.startsWith("bundled.")
    }
    fun sourceCount(repo: ExtensionRepo): Int =
        state.foreignRepos[repo.id]?.sites?.size
            ?: state.catalogues[repo.id]?.size
            ?: state.extensions.count { it.repoId == repo.id }

    // ── The flattened catalogue ─────────────────────────────
    val entries = remember(
        state.extensions, state.catalogues, state.foreignRepos,
        orderedRepos, state.updates, state.sourceRatings,
        state.keiyoushiRows, state.repos
    ) {
        buildStoreEntries(state, orderedRepos)
    }
    val updateEntries = remember(
        state.updates, state.keiyoushiRows, state.extensions
    ) {
        buildUpdateEntries(state)
    }
    // Language selector options, from the catalogue itself:
    // All first (the default), then English and Hindi when
    // present, then the rest by display name. A package
    // declaring "all" (multi-language) matches every choice
    // and is not itself a chip.
    val languages = remember(entries) {
        val present = entries.flatMap { it.langs }
            .map { it.lowercase() }
            .filter { it.isNotBlank() && it != "all" }
            .distinct()
        val head = listOf("en", "hi").filter { it in present }
        head + (present - head.toSet())
            .sortedBy { languageDisplayName(it) }
    }

    // Adult preference + language + media kind (Novels/Manga)
    // first, so searching never renumbers the tabs.
    val scoped = remember(entries, language, mediaFilter, state.contentVisibility) {
        entries.filter { entry ->
            (entry.installed || ContentAccess.allows(
                entry.rating, state.contentVisibility
            )) &&
                languageMatches(entry, language) &&
                mediaFilterMatches(entry, mediaFilter)
        }
    }
    // Updates are for sources already installed, so — like
    // installed rows — the 18+ preference never hides them.
    val scopedUpdates = remember(updateEntries, language, mediaFilter) {
        updateEntries.filter {
            languageMatches(it, language) &&
                mediaFilterMatches(it, mediaFilter)
        }
    }
    val visible = remember(scoped, query) {
        scoped.filter { searchMatches(it, query) }
    }
    val visibleUpdates = remember(scopedUpdates, query) {
        scopedUpdates.filter { searchMatches(it, query) }
    }
    // Keep inbuilt novel sources out of the Install (ALL) tab so
    // users never hit dead "Built-in" rows they can't install or
    // uninstall. They remain visible on the Installed tab.
    val popular = remember(visible) {
        emptyList<StoreEntry>()
    }
    val installedSection = remember(visible) {
        visible.filter { it.installed && !it.builtIn }
            .sortedBy { it.name.lowercase() }
    }
    val rest = remember(visible) {
        visible.filter { !it.installed && !it.builtIn }
            .sortedBy { it.name.lowercase() }
    }
    val installedAll = remember(visible) {
        visible.filter { it.installed }
            .sortedBy { it.name.lowercase() }
    }
    val installedCount = scoped.count { it.installed }

    fun onEntryAction(entry: StoreEntry) {
        when {
            entry.updateCandidate != null ->
                viewModel.applyUpdate(entry.updateCandidate)
            // Keiyoushi Install/Update always ride the
            // player road (download, verify, consent
            // sheet) — never the learner/family road a
            // foreign site row would take.
            entry.keiyoushiPackage != null &&
                (entry.keiyoushiAction ==
                    KeiyoushiIndex.RowAction.INSTALL ||
                    entry.keiyoushiAction ==
                    KeiyoushiIndex.RowAction.UPDATE) ->
                viewModel.installKeiyoushi(entry.keiyoushiPackage)
            entry.keiyoushiPackage != null &&
                entry.keiyoushiAction ==
                KeiyoushiIndex.RowAction.REVIEW ->
                viewModel.reviewKeiyoushiConsent(
                    entry.keiyoushiPackage
                )
            entry.pkg != null && entry.pkgRepo != null &&
                !entry.installed ->
                pendingInstall = entry.pkgRepo to entry.pkg
            entry.site != null && !entry.installed ->
                if (app.xreader.data.extension.FamilyTemplates
                        .hasTemplate(entry.site.family)
                ) {
                    viewModel.installFamilySource(entry.site)
                } else {
                    viewModel.createSourceFromSite(entry.site)
                }
            // Installed rows: the primary button is a label;
            // uninstall is its own visible door below.
            else -> Unit
        }
    }

    fun entryBusy(entry: StoreEntry): Boolean =
        state.busy ||
            (entry.keiyoushiPackage != null &&
                entry.keiyoushiPackage in
                state.keiyoushiBusyPackages)

    // Patch 1 (ghosting): opaque page root, both faces.
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        // ── Sticky header ───────────────────────────────────
        TopAppBar(
            title = { Text("Install extensions") },
            navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back"
                    )
                }
            },
            actions = {
                // The 18+ control: the same one-step toggle
                // (and the same preference) as the Keiyoushi
                // shelf and Customise — selected means
                // everything is shown.
                FilterChip(
                    selected = state.contentVisibility ==
                        ContentVisibility.SHOW_ALL,
                    onClick = { viewModel.toggleAdultVisibility() },
                    label = { Text("18+") }
                )
                IconButton(onClick = onAddRepo) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = "Add repository"
                    )
                }
            }
        )
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Search sources") },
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
            shape = MaterialTheme.shapes.extraLarge,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
        )
        PrimaryTabRow(
            selectedTabIndex = tab.ordinal,
            modifier = Modifier.padding(top = 8.dp)
        ) {
            Tab(
                selected = tab == StoreTab.ALL,
                onClick = { tab = StoreTab.ALL },
                text = { Text("All") }
            )
            Tab(
                selected = tab == StoreTab.INSTALLED,
                onClick = { tab = StoreTab.INSTALLED },
                text = { Text("Installed · $installedCount") }
            )
            Tab(
                selected = tab == StoreTab.UPDATES,
                onClick = { tab = StoreTab.UPDATES },
                text = { Text("Updates · ${scopedUpdates.size}") }
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            StoreMediaFilter.entries.forEach { filter ->
                FilterChip(
                    selected = mediaFilter == filter,
                    onClick = { mediaFilter = filter },
                    label = {
                        Text(
                            when (filter) {
                                StoreMediaFilter.ALL -> "All"
                                StoreMediaFilter.NOVELS -> "Novels"
                                StoreMediaFilter.MANGA -> "Manga"
                            }
                        )
                    }
                )
            }
        }
        if (languages.isNotEmpty()) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = language == null,
                    onClick = { language = null },
                    label = { Text("All languages") }
                )
                languages.forEach { code ->
                    FilterChip(
                        selected = language == code,
                        onClick = { language = code },
                        label = { Text(languageDisplayName(code)) }
                    )
                }
            }
        }
        if (state.busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        }

        // ── The list ────────────────────────────────────────
        LazyColumn(
            Modifier
                .fillMaxSize()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(
                bottom = app.xreader.ui.theme.effectiveBottomPadding(
                    88.dp,
                    app.xreader.ui.theme.LocalDockClearance.current
                )
            )
        ) {
            when (tab) {
                StoreTab.ALL -> {
                    // Changed-index warnings (§5.5 banner)
                    // stand above the catalogue.
                    items(
                        state.repos.filter {
                            it.id in state.changedRepos
                        },
                        key = { "changed-${it.id}" }
                    ) { repo ->
                        ChangedRepoCard(
                            repo = repo,
                            onAccept = {
                                viewModel.acceptChangedIndex(repo)
                            },
                            onDismiss = {
                                viewModel.dismissChangedIndex(repo)
                            },
                            modifier = Modifier.padding(
                                horizontal = 16.dp, vertical = 6.dp
                            )
                        )
                    }
                    if (packViewModel != null && query.isBlank() && mediaFilter != StoreMediaFilter.MANGA) {
                        item(key = "store-pack") {
                            BoxPad {
                                SourcePacksCardM3(packViewModel)
                            }
                        }
                    }
                    if (popular.isNotEmpty()) {
                        item(key = "head-popular") {
                            SectionHeader(
                                "Popular",
                                "Built into the app · " +
                                    "$builtInCount sources"
                            )
                        }
                        items(
                            popular,
                            key = { "popular-${it.key}" }
                        ) { entry ->
                            StoreRow(
                                entry = entry,
                                busy = entryBusy(entry),
                                onAction = { onEntryAction(entry) },
                                onUninstall = if (entry.canUninstall) {
                                    { pendingUninstall = entry }
                                } else {
                                    null
                                },
                                onCancel = if (
                                    entry.keiyoushiPackage != null &&
                                    entry.keiyoushiPackage in
                                    state.keiyoushiBusyPackages
                                ) {
                                    {
                                        viewModel.cancelKeiyoushiInstall(
                                            entry.keiyoushiPackage
                                        )
                                    }
                                } else {
                                    null
                                }
                            )
                        }
                    }
                    if (installedSection.isNotEmpty()) {
                        item(key = "head-installed") {
                            SectionHeader(
                                "Installed",
                                "${installedSection.size} sources"
                            )
                        }
                        items(
                            installedSection,
                            key = { "installed-${it.key}" }
                        ) { entry ->
                            StoreRow(
                                entry = entry,
                                busy = entryBusy(entry),
                                onAction = { onEntryAction(entry) },
                                onUninstall = if (entry.canUninstall) {
                                    { pendingUninstall = entry }
                                } else {
                                    null
                                },
                                onCancel = if (
                                    entry.keiyoushiPackage != null &&
                                    entry.keiyoushiPackage in
                                    state.keiyoushiBusyPackages
                                ) {
                                    {
                                        viewModel.cancelKeiyoushiInstall(
                                            entry.keiyoushiPackage
                                        )
                                    }
                                } else {
                                    null
                                }
                            )
                        }
                    }
                    if (rest.isNotEmpty()) {
                        item(key = "head-all") {
                            SectionHeader(
                                "All sources",
                                "${rest.size} sources"
                            )
                        }
                        items(
                            rest,
                            key = { "all-${it.key}" }
                        ) { entry ->
                            StoreRow(
                                entry = entry,
                                busy = entryBusy(entry),
                                onAction = { onEntryAction(entry) },
                                onUninstall = if (entry.canUninstall) {
                                    { pendingUninstall = entry }
                                } else {
                                    null
                                },
                                onCancel = if (
                                    entry.keiyoushiPackage != null &&
                                    entry.keiyoushiPackage in
                                    state.keiyoushiBusyPackages
                                ) {
                                    {
                                        viewModel.cancelKeiyoushiInstall(
                                            entry.keiyoushiPackage
                                        )
                                    }
                                } else {
                                    null
                                }
                            )
                        }
                    }
                    if (visible.isEmpty()) {
                        item(key = "store-empty") {
                            EmptyLine(
                                if (query.isNotBlank()) {
                                    "Nothing matches that search."
                                } else if (orderedRepos.isEmpty()) {
                                    "No repositories added yet. " +
                                        "Add one and its sources " +
                                        "will appear here."
                                } else {
                                    "No sources in this language " +
                                        "yet — try All."
                                }
                            )
                        }
                    }
                    if (query.isBlank()) {
                        item(key = "head-repos") {
                            SectionHeader(
                                "Repositories",
                                "Where these sources come from"
                            )
                        }
                        item(key = "repo-builtin") {
                            RepoRow(
                                name = "Built-in sources",
                                line = "$builtInCount sources · " +
                                    "Ships with the app — " +
                                    "always up to date",
                                onOpen = onOpenBuiltIn
                            )
                        }
                        items(
                            orderedRepos,
                            key = { "repo-${it.id}" }
                        ) { repo ->
                            val isLinkRepo = repo.indexUrl ==
                                RepoManager.LINK_REPO_URL
                            RepoRow(
                                name = repo.name,
                                line = listOfNotNull(
                                    "${sourceCount(repo)} sources",
                                    checkedLine(repo.lastFetchedAt)
                                        .takeIf { it.isNotBlank() },
                                    repo.indexUrl
                                        .takeIf { !isLinkRepo }
                                ).joinToString(" · "),
                                pinned = repo.id in
                                    state.pinnedRepoIds,
                                onOpen = { onOpenRepo(repo.id) },
                                onTogglePin = {
                                    viewModel.setRepoPinned(
                                        repo.id,
                                        repo.id !in
                                            state.pinnedRepoIds
                                    )
                                },
                                onRefresh = if (isLinkRepo) {
                                    null
                                } else {
                                    { viewModel.refreshRepo(repo) }
                                },
                                onRemove = if (isLinkRepo) {
                                    null
                                } else {
                                    { pendingRepoRemoval = repo }
                                },
                                busy = state.busy
                            )
                        }
                        item(key = "store-add-repo") {
                            Button(
                                onClick = onAddRepo,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = 16.dp,
                                        vertical = 12.dp
                                    )
                            ) { Text("Add repository") }
                        }
                    }
                }
                StoreTab.INSTALLED -> {
                    if (installedAll.isEmpty()) {
                        item(key = "installed-empty") {
                            EmptyLine(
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
                        installedAll,
                        key = { "tab-installed-${it.key}" }
                    ) { entry ->
                        StoreRow(
                            entry = entry,
                            busy = entryBusy(entry),
                            onAction = { onEntryAction(entry) },
                            onUninstall = if (entry.canUninstall) {
                                { pendingUninstall = entry }
                            } else {
                                null
                            },
                            onCancel = if (
                                entry.keiyoushiPackage != null &&
                                entry.keiyoushiPackage in
                                state.keiyoushiBusyPackages
                            ) {
                                {
                                    viewModel.cancelKeiyoushiInstall(
                                        entry.keiyoushiPackage
                                    )
                                }
                            } else {
                                null
                            }
                        )
                    }
                }
                StoreTab.UPDATES -> {
                    if (visibleUpdates.isEmpty()) {
                        item(key = "updates-empty") {
                            EmptyLine(
                                if (query.isNotBlank()) {
                                    "No update matches that search."
                                } else {
                                    "Everything is up to date."
                                }
                            )
                        }
                    }
                    items(
                        visibleUpdates,
                        key = { "tab-updates-${it.key}" }
                    ) { entry ->
                        StoreRow(
                            entry = entry,
                            busy = entryBusy(entry),
                            onAction = { onEntryAction(entry) },
                            onUninstall = if (entry.canUninstall) {
                                { pendingUninstall = entry }
                            } else {
                                null
                            },
                            onCancel = if (
                                entry.keiyoushiPackage != null &&
                                entry.keiyoushiPackage in
                                state.keiyoushiBusyPackages
                            ) {
                                {
                                    viewModel.cancelKeiyoushiInstall(
                                        entry.keiyoushiPackage
                                    )
                                }
                            } else {
                                null
                            }
                        )
                    }
                }
            }
            item(key = "store-safety") {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Filled.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        "Sources can only open the sites you allow.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant
                    )
                }
            }
        }
    }

    // Install consent for a native package — the shipped
    // words, unchanged.
    pendingInstall?.let { (repo, pkg) ->
        val permissions = pkg.installPermissions()
        AlertDialog(
            onDismissRequest = { pendingInstall = null },
            title = { Text("Add “${pkg.name}”?") },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        permissions.consentSummary(
                            pkg.kindEnum?.label ?: "source"
                        )
                    )
                    Text(
                        "Version ${pkg.versionName}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingInstall = null
                    viewModel.install(repo, pkg)
                }) { Text("Install") }
            },
            dismissButton = {
                TextButton(onClick = { pendingInstall = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Uninstall confirmation — the detail page's words.
    // A Keiyoushi package routes to the player's cascade
    // (record, file and live sources go with the row);
    // everything else rides the generic manager path,
    // which itself re-routes a Keiyoushi-kind row.
    pendingUninstall?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingUninstall = null },
            title = { Text("Uninstall “${entry.name}”?") },
            text = {
                Text(
                    "Library books stay safe. Reinstall " +
                        "any time from Install extensions."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingUninstall = null
                    val ext = entry.installedExtension
                    when {
                        entry.keiyoushiPackage != null &&
                            (entry.keiyoushiAction ==
                                KeiyoushiIndex.RowAction.REMOVE ||
                                ext?.kind ==
                                ExtensionKind.KEIYOUSHI) ->
                            viewModel.uninstallKeiyoushi(
                                entry.keiyoushiPackage
                            )
                        ext != null ->
                            viewModel.uninstallExtension(ext)
                    }
                }) { Text("Uninstall") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingUninstall = null }
                ) { Text("Cancel") }
            }
        )
    }

    // The Keiyoushi consent sheet — the same dialog the
    // Keiyoushi shelf shows, so an update tapped here can
    // finish here; nothing loads until it is confirmed.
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

    pendingRepoRemoval?.let { repo ->
        AlertDialog(
            onDismissRequest = { pendingRepoRemoval = null },
            title = { Text("Remove “${repo.name}”?") },
            text = {
                Text(
                    "Its sources will be uninstalled. Books you " +
                        "already downloaded stay in your library."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    pendingRepoRemoval = null
                    viewModel.removeRepo(repo)
                }) { Text("Remove") }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingRepoRemoval = null }
                ) { Text("Cancel") }
                }
        )
    }
}

private enum class StoreTab { ALL, INSTALLED, UPDATES }

internal enum class StoreMediaFilter { ALL, NOVELS, MANGA }

/** One catalogue row: a built-in source, a package from a
 * repository index, a site from a foreign repository, a
 * Keiyoushi package (the player's install unit, with the
 * shelf's state/action), an installed extension standing
 * in for its delivery channel, or an update waiting
 * (native candidate / Keiyoushi package). Internal so the
 * entry-building rules are unit-testable without Compose. */
internal data class StoreEntry(
    val key: String,
    val name: String,
    val langs: List<String>,
    val meta: String,
    val installed: Boolean,
    val builtIn: Boolean = false,
    val rating: ContentRating = ContentRating.SAFE,
    val pkg: IndexPackage? = null,
    val pkgRepo: ExtensionRepo? = null,
    val site: ForeignSite? = null,
    val updateCandidate: RepoManager.UpdateCandidate? = null,
    val keiyoushiPackage: String? = null,
    val keiyoushiAction: KeiyoushiIndex.RowAction? = null,
    val keiyoushiStateLabel: String? = null,
    /** The installed row this entry represents, when one
     * exists — the uninstall identity. Null for a merely
     * available row and for a Keiyoushi package whose
     * player record has no extension row (yet). */
    val installedExtension: InstalledExtension? = null
) {
    /** True for manga/Keiyoushi extensions; false for novel sources. */
    val isManga: Boolean
        get() = keiyoushiPackage != null ||
            installedExtension?.kind == ExtensionKind.KEIYOUSHI
    val hasUpdate: Boolean
        get() = updateCandidate != null ||
            keiyoushiAction == KeiyoushiIndex.RowAction.UPDATE

    /** Uninstall is offered exactly where the existing
     * doors offer it: every installed non-built-in source
     * (detail page / long-press menu), plus a Ready
     * Keiyoushi package (the shelf's Remove). Built-ins
     * have no uninstall door anywhere, so none here. */
    val canUninstall: Boolean
        get() = keiyoushiAction ==
            KeiyoushiIndex.RowAction.REMOVE ||
            (installedExtension != null && !builtIn &&
                !installedExtension.packageId
                    .startsWith("bundled."))
}

internal fun buildStoreEntries(
    state: SourcesUiState,
    orderedRepos: List<ExtensionRepo>
): List<StoreEntry> {
    val installedByPkg = state.extensions.associateBy { it.packageId }
    val installedNames = state.extensions.map {
        WorkMatcher.normaliseTitle(it.displayName)
    }.toSet()
    val reposById = state.repos.associateBy { it.id }
    // Installed packages already represented by a catalogue
    // / Keiyoushi row below; the fallback pass adds every
    // other installed row exactly once.
    val representedPackages = mutableSetOf<String>()

    fun ratingOf(ext: InstalledExtension): ContentRating =
        state.sourceRatings.entries
            .filter { it.key.startsWith("${ext.id}:") }
            .maxByOrNull { it.value.severity }?.value
            ?: ContentRating.SAFE

    fun extEntry(
        ext: InstalledExtension,
        builtIn: Boolean,
        provenance: String? = null
    ) = StoreEntry(
        key = "ext-${ext.id}",
        name = ext.displayName,
        langs = ext.languages.split(",")
            .map { it.trim().lowercase() }
            .filter { it.isNotBlank() }
            .distinct(),
        meta = listOfNotNull(
            if (builtIn) "Built-in" else provenance,
            ratingOf(ext).badge
        ).joinToString(" · "),
        installed = true,
        builtIn = builtIn,
        rating = ratingOf(ext),
        installedExtension = ext
    )

    val out = mutableListOf<StoreEntry>()
    // Popular: the built-in shelf.
    state.extensions
        .filter { it.packageId.startsWith("bundled.") }
        .forEach { ext ->
            representedPackages += ext.packageId
            out += extEntry(ext, builtIn = true)
        }

    for (repo in orderedRepos) {
        // Keiyoushi never flattens as foreign sites: its
        // packages ride below, once, with the shelf's
        // state/action. Site rows here flooded All with
        // per-language duplicates and sent Install into
        // the learner instead of the player consent.
        if (KeiyoushiIndex.isKeiyoushiRepo(repo.name, repo.indexUrl)) {
            continue
        }
        val foreign = state.foreignRepos[repo.id]
        val catalogue = state.catalogues[repo.id]
        when {
            foreign != null -> foreign.sites
                // A site already installed (family/learner
                // created it under this name) is represented
                // by its installed row in the fallback pass,
                // with its uninstall door — not by a second
                // catalogue row wearing a disabled label.
                .filter { site ->
                    WorkMatcher.normaliseTitle(site.name) !in
                        installedNames
                }
                .forEach { site ->
                    out += StoreEntry(
                        key = "site-${repo.id}-" +
                            (site.pluginId ?: site.baseUrl) +
                            "-${site.lang}-${site.name}",
                        name = site.name,
                        langs = listOf(site.lang.lowercase())
                            .filter { it.isNotBlank() },
                        meta = listOfNotNull(
                            repo.name,
                            RepoSourceFilter.hostOf(site.baseUrl)
                                .takeIf { it.isNotBlank() },
                            site.contentRating.badge
                        ).joinToString(" · "),
                        installed = false,
                        rating = site.contentRating,
                        site = site
                    )
                }
            catalogue != null -> catalogue.forEach { pkg ->
                val ext = installedByPkg[pkg.pkg]
                // A Keiyoushi-kind row is represented by its
                // Keiyoushi package row (or the fallback),
                // never by a native catalogue twin.
                if (ext?.kind == ExtensionKind.KEIYOUSHI) {
                    return@forEach
                }
                if (ext != null) representedPackages += pkg.pkg
                val rating = pkg.sources
                    .maxByOrNull { it.contentRating.severity }
                    ?.contentRating ?: ContentRating.SAFE
                out += StoreEntry(
                    key = "pkg-${repo.id}-${pkg.pkg}",
                    name = pkg.name,
                    langs = (pkg.languages +
                        pkg.sources.map { it.lang } +
                        pkg.sourcesMeta.map { it.lang })
                        .map { it.lowercase() }
                        .filter { it.isNotBlank() }
                        .distinct(),
                    meta = listOfNotNull(
                        repo.name,
                        (pkg.sources.firstOrNull()?.baseUrl
                            ?: pkg.sourcesMeta.firstOrNull()
                                ?.baseUrl)
                            ?.let { RepoSourceFilter.hostOf(it) }
                            ?.takeIf { it.isNotBlank() },
                        rating.badge
                    ).joinToString(" · "),
                    installed = ext != null,
                    rating = rating,
                    pkg = pkg,
                    pkgRepo = repo,
                    updateCandidate = state.updates[pkg.pkg]
                        ?.takeIf { ext != null },
                    installedExtension = ext
                )
            }
            // No list loaded for this repo (link sources,
            // a native repo not yet checked): its installed
            // rows ride the fallback pass below.
            else -> Unit
        }
    }

    // Keiyoushi packages, once, in the shelf's own terms.
    state.keiyoushiRows.forEach { row ->
        // Ready with no action = a native conversion
        // already covers this host; that native row is
        // already in the catalogue, so a second Ready
        // row here would only duplicate it.
        if (row.state == KeiyoushiIndex.State.READY &&
            row.action == KeiyoushiIndex.RowAction.NONE
        ) {
            return@forEach
        }
        val ext = installedByPkg[row.packageName]
        if (ext != null) representedPackages += row.packageName
        out += StoreEntry(
            key = "keiyoushi-${row.packageName}",
            name = row.name,
            langs = row.langs
                .map { it.lowercase() }
                .filter { it.isNotBlank() }
                .distinct(),
            meta = listOfNotNull(
                "Keiyoushi",
                row.domains.firstOrNull()
                    ?.takeIf { it.isNotBlank() },
                if (row.sourceCount > 1) {
                    "${row.sourceCount} sources"
                } else {
                    null
                },
                row.badge,
                row.detail
            ).joinToString(" · "),
            // Installed truth: an extension row, or the
            // player's Ready/Update states. Downloading /
            // awaiting-consent / failed packages are not
            // installed yet, whatever shelf group they
            // file under.
            installed = ext != null ||
                row.action == KeiyoushiIndex.RowAction.REMOVE ||
                row.action == KeiyoushiIndex.RowAction.UPDATE,
            rating = row.rating,
            keiyoushiPackage = row.packageName,
            keiyoushiAction = row.action,
            keiyoushiStateLabel = row.state.label,
            installedExtension = ext
        )
    }

    // Installed truth for every channel with no catalogue
    // row above: provider-pack, added-by-link, Keiyoushi
    // packages the preference-filtered shelf rows omit
    // (installed rows are never hidden), foreign-created
    // sources, and installed rows whose repository list
    // no longer names them. This is what puts pack / link
    // / Keiyoushi in the Installed tab.
    state.extensions
        .filter { ext ->
            !ext.packageId.startsWith("bundled.") &&
                ext.packageId !in representedPackages
        }
        .forEach { ext ->
            val repo = reposById[ext.repoId]
            val provenance = when {
                ext.packageId.startsWith("packs.") ||
                    repo?.indexUrl ==
                    ProviderPackManager.PACK_REPO_URL ->
                    "Provider pack"
                ext.packageId.startsWith("link.") ||
                    repo?.indexUrl == RepoManager.LINK_REPO_URL ->
                    "Added by link"
                ext.kind == ExtensionKind.KEIYOUSHI -> "Keiyoushi"
                else -> repo?.name
            }
            out += extEntry(
                ext, builtIn = false, provenance = provenance
            )
        }

    // Duplicate-key safety: exact catalogue duplicates
    // (same site/package listed twice) collapse to one
    // row, and an installed extension represented twice
    // (same package in two repositories) shows once.
    // Available rows from different repositories keep
    // their repository-scoped keys and both show.
    return out
        .distinctBy { it.key }
        .distinctBy { entry ->
            entry.installedExtension
                ?.takeIf { entry.installed }
                ?.let { "installed-ext-${it.id}" }
                ?: entry.key
        }
}

/** The Updates tab's rows, from the data that already
 * exists: native update candidates ([SourcesUiState.updates])
 * and Keiyoushi packages whose shelf state is
 * UPDATE_AVAILABLE. Nothing is inferred beyond those. */
internal fun buildUpdateEntries(
    state: SourcesUiState
): List<StoreEntry> {
    val installedByPkg = state.extensions.associateBy { it.packageId }
    val out = mutableListOf<StoreEntry>()
    state.updates.values.forEach { candidate ->
        val pkg = candidate.pkg
        val rating = pkg.sources
            .maxByOrNull { it.contentRating.severity }
            ?.contentRating ?: ContentRating.SAFE
        out += StoreEntry(
            key = "update-${pkg.pkg}",
            name = pkg.name,
            langs = (pkg.languages + pkg.sources.map { it.lang })
                .map { it.lowercase() }
                .filter { it.isNotBlank() }
                .distinct(),
            meta = listOfNotNull(
                "Update to ${pkg.versionName}",
                rating.badge
            ).joinToString(" · "),
            installed = true,
            rating = rating,
            pkg = pkg,
            updateCandidate = candidate,
            installedExtension = candidate.installed
        )
    }
    state.keiyoushiRows
        .filter {
            KeiyoushiIndex.shelfGroupOf(it) ==
                KeiyoushiIndex.ShelfGroup.UPDATES
        }
        .forEach { row ->
            out += StoreEntry(
                key = "update-keiyoushi-${row.packageName}",
                name = row.name,
                langs = row.langs
                    .map { it.lowercase() }
                    .filter { it.isNotBlank() }
                    .distinct(),
                meta = listOfNotNull(
                    "Keiyoushi",
                    row.badge,
                    row.detail
                ).joinToString(" · "),
                installed = true,
                rating = row.rating,
                keiyoushiPackage = row.packageName,
                keiyoushiAction = KeiyoushiIndex.RowAction.UPDATE,
                keiyoushiStateLabel = row.state.label,
                installedExtension =
                    installedByPkg[row.packageName]
            )
        }
    return out
        .distinctBy { it.key }
        .sortedBy { it.name.lowercase() }
}

private fun languageMatches(
    entry: StoreEntry,
    language: String?
): Boolean =
    language == null ||
        entry.langs.any {
            it.equals(language, ignoreCase = true) ||
                it.equals("all", ignoreCase = true)
        }

internal fun mediaFilterMatches(
    entry: StoreEntry,
    filter: StoreMediaFilter
): Boolean = when (filter) {
    StoreMediaFilter.ALL -> true
    StoreMediaFilter.NOVELS -> !entry.isManga
    StoreMediaFilter.MANGA -> entry.isManga
}

private fun searchMatches(entry: StoreEntry, query: String): Boolean {
    val q = query.trim()
    return q.isBlank() ||
        entry.name.contains(q, ignoreCase = true) ||
        entry.meta.contains(q, ignoreCase = true)
}

/** "en" → "English", "hi" → "Hindi"; anything else reads
 * through the platform locale names, falling back to the
 * code itself — never a blank chip. */
internal fun languageDisplayName(code: String): String {
    val clean = code.trim().lowercase()
    if (clean == "all") return "All languages"
    val display = Locale.forLanguageTag(clean)
        .getDisplayLanguage(Locale.ENGLISH)
    return if (display.isBlank() ||
        display.equals(clean, ignoreCase = true)
    ) {
        clean.uppercase()
    } else {
        display.replaceFirstChar { it.uppercase() }
    }
}

@Composable
private fun SectionHeader(title: String, line: String) {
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
private fun EmptyLine(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 24.dp)
    )
}

@Composable
private fun BoxPad(content: @Composable () -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        content()
    }
}

/** One compact catalogue row: initial avatar, name, one meta
 * line (languages · repository · host · rating), the action
 * that belongs to its state, and — where a door exists —
 * Cancel or Uninstall under it. */
@Composable
internal fun StoreRow(
    entry: StoreEntry,
    busy: Boolean,
    onAction: () -> Unit,
    onUninstall: (() -> Unit)? = null,
    onCancel: (() -> Unit)? = null
) {
    val langLine = entry.langs
        .filter { it != "all" }
        .joinToString(", ") { languageDisplayName(it) }
        .ifBlank {
            if (entry.langs.any { it == "all" }) {
                "All languages"
            } else {
                ""
            }
        }
    val meta = listOf(langLine, entry.meta)
        .filter { it.isNotBlank() }
        .joinToString(" · ")
    androidx.compose.material3.Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        M3InitialAvatar(entry.name, size = 36)
        Column(
            Modifier
                .weight(1f)
                .padding(start = 12.dp, end = 8.dp)
        ) {
            Text(
                entry.name,
                style = MaterialTheme.typography.titleSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (meta.isNotBlank()) {
                Text(
                    meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        val buttonPadding = PaddingValues(
            horizontal = 14.dp, vertical = 6.dp
        )
        Column(
            Modifier.widthIn(max = 144.dp),
            horizontalAlignment = Alignment.End
        ) {
            when {
                entry.hasUpdate -> Button(
                    onClick = onAction,
                    enabled = !busy,
                    contentPadding = buttonPadding,
                    modifier = Modifier.heightIn(min = 36.dp)
                ) { Text("Update") }
                entry.keiyoushiAction ==
                    KeiyoushiIndex.RowAction.INSTALL -> Button(
                    onClick = onAction,
                    enabled = !busy,
                    contentPadding = buttonPadding,
                    modifier = Modifier.heightIn(min = 36.dp)
                ) { Text("Install") }
                entry.keiyoushiAction ==
                    KeiyoushiIndex.RowAction.REVIEW -> Button(
                    onClick = onAction,
                    enabled = !busy,
                    contentPadding = buttonPadding,
                    modifier = Modifier.heightIn(min = 36.dp)
                ) { Text("Review") }
                entry.installed -> FilledTonalButton(
                    onClick = {},
                    enabled = false,
                    contentPadding = buttonPadding,
                    modifier = Modifier.heightIn(min = 36.dp)
                ) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        "Installed",
                        modifier = Modifier.padding(start = 4.dp)
                    )
                }
                // A Keiyoushi package with no action on
                // offer (downloading, needs conversion,
                // too-new library, incompatible) shows the
                // shelf's state words, never a dead Install.
                entry.keiyoushiStateLabel != null -> Text(
                    entry.keiyoushiStateLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant,
                    textAlign = TextAlign.End,
                    maxLines = 2
                )
                else -> Button(
                    onClick = onAction,
                    enabled = !busy,
                    contentPadding = buttonPadding,
                    modifier = Modifier.heightIn(min = 36.dp)
                ) { Text("Install") }
            }
            // The second door, where one exists: Cancel a
            // running Keiyoushi install (the shelf's door),
            // else Uninstall an installed source. Visible
            // words, never a hidden tap on "Installed".
            if (onCancel != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (busy) {
                        androidx.compose.material3
                            .CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp
                            )
                    }
                    TextButton(onClick = onCancel) {
                        Text("Cancel")
                    }
                }
            } else if (onUninstall != null) {
                TextButton(
                    onClick = onUninstall,
                    enabled = !busy
                ) {
                    Text(
                        "Uninstall",
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
    }
}

/** One repository at the foot of the All tab — its doors
 * (open / pin / check for updates / remove) unchanged. */
@Composable
private fun RepoRow(
    name: String,
    line: String,
    onOpen: () -> Unit,
    pinned: Boolean = false,
    onTogglePin: (() -> Unit)? = null,
    onRefresh: (() -> Unit)? = null,
    onRemove: (() -> Unit)? = null,
    busy: Boolean = false
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            M3InitialAvatar(name, size = 36)
            Column(
                Modifier
                    .weight(1f)
                    .padding(start = 12.dp)
            ) {
                Text(
                    name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    line,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(onClick = onOpen) { Text("Open") }
        }
        if (onTogglePin != null || onRefresh != null ||
            onRemove != null
        ) {
            Row(
                Modifier.padding(start = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (onTogglePin != null) {
                    TextButton(onClick = onTogglePin) {
                        Text(if (pinned) "Pinned" else "Pin")
                    }
                }
                if (onRefresh != null) {
                    TextButton(
                        onClick = onRefresh,
                        enabled = !busy
                    ) { Text("Check for updates") }
                }
                if (onRemove != null) {
                    TextButton(onClick = onRemove) {
                        Text(
                            "Remove",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
    HorizontalDivider(
        Modifier.padding(start = 64.dp, end = 16.dp),
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

/** The changed-index warning card (§5.5 banner) — same
 * words and same two doors as before, in theme colours. */
@Composable
private fun ChangedRepoCard(
    repo: ExtensionRepo,
    onAccept: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer
        ),
        shape = MaterialTheme.shapes.medium,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "“${repo.name}” changed its list",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                "The repository's list no longer matches " +
                    "the fingerprint from when you added " +
                    "it. That can be a normal update — or " +
                    "a sign the repository was taken over. " +
                    "Only accept if you trust it.",
                style = MaterialTheme.typography.bodyMedium
            )
            Button(
                onClick = onAccept,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Accept the new list") }
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Not now") }
        }
    }
}

/** "Checked 3 days ago" for a repository row — quiet, human,
 * and never a fabricated time. A repo never refreshed shows
 * nothing here. */
private fun checkedLine(lastFetchedAt: Long?): String {
    if (lastFetchedAt == null) return ""
    val ageMs = System.currentTimeMillis() - lastFetchedAt
    val minutes = ageMs / 60_000
    val hours = minutes / 60
    val days = hours / 24
    return "Checked " + when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes minute(s) ago"
        hours < 24 -> "$hours hour(s) ago"
        days < 30 -> "$days day(s) ago"
        days < 365 -> "${days / 30} month(s) ago"
        else -> "over a year ago"
    }
}
