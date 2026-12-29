package app.xreader.ui.sources

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.xreader.ui.theme.LocalUiMetrics
import app.xreader.ui.theme.bottomContentPadding
import app.xreader.ui.common.GlassCard
import app.xreader.ui.common.KitEmptyState
import app.xreader.ui.common.NocturneChip
import app.xreader.ui.common.NocturneSwitch
// Code 121 (W4): the scratch-M3 (R15) branch's components.
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState

/**
 * v1.5.2 (FIX-15): Manage sources — the dedicated source-
 * management screen (owner directive, 2026-11-03). Every
 * installed source is listed here, shown AND hidden, with
 * its provenance, language and kind, a show/hide switch
 * wired to the existing §8.1 enabled flag, and visible
 * labelled filters (name / kind / language / origin /
 * showing). Explore stays the clean browse view of shown
 * sources; this screen is reached in one tap from Explore's
 * add door ("Manage sources"), never through a menu.
 *
 * Slop-check (design gate): built only from the established
 * kit — GlassCard rows, NocturneChip filter groups with
 * plain text labels above each group, NocturneSwitch, and
 * the kit empty state. No new visual devices.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManageSourcesScreen(
    viewModel: ManageSourcesViewModel,
    onBack: () -> Unit,
    /** Code 122 (R15, audit item #7): the per-row overflow's
     * route callbacks. Details → the extension's page (R22);
     * Preferences → its source preferences (R21); Remove →
     * the shell uninstalls the extension after the screen's
     * own confirm dialog. The shell wires all three on the
     * manageSources route. */
    onOpenDetails: (extensionId: Long) -> Unit = {},
    onOpenPreferences: (extensionId: Long) -> Unit = {},
    onRemoveSource: (extensionId: Long) -> Unit = {}
) {
    val rows by viewModel.rows.collectAsState()
    val allRows by viewModel.allRows.collectAsState()
    val filters by viewModel.filters.collectAsState()

    // ── Code 121 (W4, scratch R15): the Material 3 Manage ──
    // sources — a small top app bar over the same rows as list
    // items: avatar, name, provenance line, the enabled switch,
    // and the "Needs repair" assist chip in error tones where a
    // source is broken. Filters are official filter chips.
    // Code 122 (audit item #7): the per-row overflow
    // (Preferences →R21 · Details →R22 · Remove dialog) IS
    // drawn now, on the route callbacks above (D-121-W4-5).
    // Under Nocturne the shipped screen renders byte-identically.
    if (isM3Design()) {
        var menuForId by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf<Long?>(null)
        }
        var removeTarget by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf<ManagedSourceRow?>(null)
        }
        var filtersOpen by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf(false)
        }
        // Patch 1 (ghosting): opaque page root, both faces.
        val colors = MaterialTheme.colorScheme
        val shownCount = allRows.count { it.shown }
        Column(
            Modifier
                .fillMaxSize()
                .background(colors.background)
        ) {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            "Manage sources",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "$shownCount shown · ${allRows.size} total",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1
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
                }
            )
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp)
            ) {
                // Filled tonal pill search bar
                TextField(
                    value = filters.name,
                    onValueChange = viewModel::setName,
                    placeholder = { Text("Search installed sources…") },
                    leadingIcon = {
                        Icon(Icons.Filled.Search, contentDescription = null)
                    },
                    trailingIcon = if (filters.name.isNotEmpty()) {
                        {
                            IconButton(onClick = { viewModel.setName("") }) {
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
                    modifier = Modifier.fillMaxWidth()
                )

                // Segmented pill switcher: All | Novels | Manga
                Surface(
                    shape = RoundedCornerShape(50),
                    color = colors.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                ) {
                    Row(
                        Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        listOf(
                            KindFilter.ALL to "All",
                            KindFilter.NOVELS to "Novels",
                            KindFilter.MANGA to "Manga"
                        ).forEach { (kind, label) ->
                            val selected = filters.kind == kind
                            Surface(
                                onClick = { viewModel.setKind(kind) },
                                shape = RoundedCornerShape(50),
                                color = if (selected) {
                                    colors.primaryContainer
                                } else {
                                    Color.Transparent
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                    color = if (selected) {
                                        colors.onPrimaryContainer
                                    } else {
                                        colors.onSurfaceVariant
                                    },
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = filters.showing == ShowingFilter.SHOWN,
                        onClick = {
                            viewModel.setShowing(
                                if (filters.showing == ShowingFilter.SHOWN) {
                                    ShowingFilter.ALL
                                } else {
                                    ShowingFilter.SHOWN
                                }
                            )
                        },
                        shape = RoundedCornerShape(50),
                        label = { Text("Shown") }
                    )
                    FilterChip(
                        selected = filters.showing == ShowingFilter.HIDDEN,
                        onClick = {
                            viewModel.setShowing(
                                if (filters.showing == ShowingFilter.HIDDEN) {
                                    ShowingFilter.ALL
                                } else {
                                    ShowingFilter.HIDDEN
                                }
                            )
                        },
                        shape = RoundedCornerShape(50),
                        label = { Text("Hidden") }
                    )
                    FilterChip(
                        selected = ManageFilterSummary.activeSecondary(filters) > 0,
                        onClick = { filtersOpen = true },
                        shape = RoundedCornerShape(50),
                        label = { Text(ManageFilterSummary.filtersLabel(filters)) }
                    )
                    if (!ManageFilterSummary.isAllPrimary(filters) ||
                        ManageFilterSummary.activeSecondary(filters) > 0
                    ) {
                        TextButton(onClick = { viewModel.clearPrimary() }) {
                            Text("Reset")
                        }
                    }
                }

                Text(
                    "${rows.size} of ${allRows.size} sources",
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 6.dp)
                )
                if (rows.isEmpty()) {
                    Text(
                        if (allRows.isEmpty()) {
                            "No sources installed yet."
                        } else {
                            "No sources match these filters."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(top = 16.dp)
                    )
                } else {
                    LazyColumn(
                        Modifier
                            .fillMaxSize()
                            .navigationBarsPadding(),
                        contentPadding = PaddingValues(bottom = 88.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(rows, key = { it.extension.id }) { row ->
                            val isBuiltIn = row.extension.packageId.startsWith("bundled.")
                            val isManga = row.extension.kind == app.xreader.data.db.ExtensionKind.KEIYOUSHI ||
                                row.subtitle.contains("Manga", ignoreCase = true)
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = colors.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    M3InitialAvatar(row.extension.displayName, size = 44)
                                    Column(
                                        Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            row.extension.displayName,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            color = colors.onSurface
                                        )
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = if (isManga) {
                                                    colors.secondaryContainer
                                                } else {
                                                    colors.primaryContainer
                                                }
                                            ) {
                                                Text(
                                                    if (isManga) "Manga" else "Novel",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.Medium,
                                                    color = if (isManga) {
                                                        colors.onSecondaryContainer
                                                    } else {
                                                        colors.onPrimaryContainer
                                                    },
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            if (isBuiltIn) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = colors.surfaceContainerHighest
                                                ) {
                                                    Text(
                                                        "Built-in",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = colors.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                            if (row.extension.needsRepair) {
                                                Surface(
                                                    shape = RoundedCornerShape(6.dp),
                                                    color = colors.errorContainer
                                                ) {
                                                    Text(
                                                        if (row.extension.needsRepairReason
                                                                ?.startsWith("reading not proven") == true
                                                        ) {
                                                            "Not proven"
                                                        } else {
                                                            "Needs repair"
                                                        },
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.Medium,
                                                        color = colors.onErrorContainer,
                                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            row.subtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Switch(
                                            checked = row.shown,
                                            onCheckedChange = { enabled ->
                                                viewModel.setEnabled(row, enabled)
                                            }
                                        )
                                        Box {
                                            IconButton(
                                                onClick = { menuForId = row.extension.id },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    Icons.Filled.MoreVert,
                                                    contentDescription = "More for ${row.extension.displayName}",
                                                    tint = colors.onSurfaceVariant
                                                )
                                            }
                                            androidx.compose.material3.DropdownMenu(
                                                expanded = menuForId == row.extension.id,
                                                onDismissRequest = { menuForId = null }
                                            ) {
                                                androidx.compose.material3.DropdownMenuItem(
                                                    leadingIcon = {
                                                        Icon(Icons.Filled.Settings, contentDescription = null)
                                                    },
                                                    text = { Text("Preferences") },
                                                    onClick = {
                                                        menuForId = null
                                                        onOpenPreferences(row.extension.id)
                                                    }
                                                )
                                                androidx.compose.material3.DropdownMenuItem(
                                                    leadingIcon = {
                                                        Icon(Icons.Filled.Info, contentDescription = null)
                                                    },
                                                    text = { Text("Details") },
                                                    onClick = {
                                                        menuForId = null
                                                        onOpenDetails(row.extension.id)
                                                    }
                                                )
                                                if (!isBuiltIn) {
                                                    androidx.compose.material3.DropdownMenuItem(
                                                        leadingIcon = {
                                                            Icon(
                                                                Icons.Filled.Delete,
                                                                contentDescription = null,
                                                                tint = colors.error
                                                            )
                                                        },
                                                        text = {
                                                            Text("Remove", color = colors.error)
                                                        },
                                                        onClick = {
                                                            menuForId = null
                                                            removeTarget = row
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (filtersOpen) {
            ModalBottomSheet(
                onDismissRequest = { filtersOpen = false },
                sheetState = rememberModalBottomSheetState(
                    skipPartiallyExpanded = true
                )
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp)
                ) {
                    Text(
                        "Filters",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(Modifier.height(12.dp))
                M3ManageFilterGroup(label = "Language") {
                    FilterChip(
                        selected = filters.language == LanguageFilter.ALL,
                        onClick = {
                            viewModel.setLanguage(LanguageFilter.ALL)
                        },
                        label = { Text("All") }
                    )
                    FilterChip(
                        selected = filters.language == LanguageFilter.EN,
                        onClick = {
                            viewModel.setLanguage(LanguageFilter.EN)
                        },
                        label = { Text("English") }
                    )
                    FilterChip(
                        selected = filters.language == LanguageFilter.JP,
                        onClick = {
                            viewModel.setLanguage(LanguageFilter.JP)
                        },
                        label = { Text("Japanese") }
                    )
                    FilterChip(
                        selected = filters.language == LanguageFilter.CN,
                        onClick = {
                            viewModel.setLanguage(LanguageFilter.CN)
                        },
                        label = { Text("Chinese") }
                    )
                    FilterChip(
                        selected = filters.language == LanguageFilter.KR,
                        onClick = {
                            viewModel.setLanguage(LanguageFilter.KR)
                        },
                        label = { Text("Korean") }
                    )
                    FilterChip(
                        selected = filters.language ==
                            LanguageFilter.UNKNOWN,
                        onClick = {
                            viewModel.setLanguage(LanguageFilter.UNKNOWN)
                        },
                        label = { Text("Unknown") }
                    )
                }
                M3ManageFilterGroup(label = "From") {
                    FilterChip(
                        selected = filters.origin == OriginFilter.ALL,
                        onClick = {
                            viewModel.setOrigin(OriginFilter.ALL)
                        },
                        label = { Text("All") }
                    )
                    FilterChip(
                        selected = filters.origin == OriginFilter.SHIPPED,
                        onClick = {
                            viewModel.setOrigin(OriginFilter.SHIPPED)
                        },
                        label = { Text("Shipped with Xreader") }
                    )
                    FilterChip(
                        selected = filters.origin == OriginFilter.PACK,
                        onClick = {
                            viewModel.setOrigin(OriginFilter.PACK)
                        },
                        label = { Text("Provider pack") }
                    )
                    FilterChip(
                        selected = filters.origin == OriginFilter.LINK,
                        onClick = {
                            viewModel.setOrigin(OriginFilter.LINK)
                        },
                        label = { Text("Added by link") }
                    )
                    FilterChip(
                        selected = filters.origin == OriginFilter.REPO,
                        onClick = {
                            viewModel.setOrigin(OriginFilter.REPO)
                        },
                        label = { Text("Repo") }
                    )
                }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = { viewModel.clearSecondary() }
                        ) { Text("Clear filters") }
                        TextButton(
                            onClick = { filtersOpen = false }
                        ) { Text("Done") }
                    }
                }
            }
        }
        removeTarget?.let { target ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { removeTarget = null },
                title = {
                    Text(
                        "Uninstall “${target.extension.displayName}”?"
                    )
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
                    androidx.compose.material3.TextButton(
                        onClick = {
                            removeTarget = null
                            onRemoveSource(target.extension.id)
                        }
                    ) {
                        Text(
                            "Remove",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(
                        onClick = { removeTarget = null }
                    ) { Text("Cancel") }
                }
            )
        }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = LocalUiMetrics.current.topGap, bottom = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back"
                )
            }
            Text(
                "Manage sources",
                style = MaterialTheme.typography.headlineSmall
            )
        }
        // Patch 1: search, ONE chip row, list immediately
        // (same law as the Material 3 face).
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = filters.name,
            onValueChange = viewModel::setName,
            label = { Text("Search by name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        var filtersOpen by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf(false)
        }
        var removeTarget by androidx.compose.runtime.remember {
            androidx.compose.runtime.mutableStateOf<ManagedSourceRow?>(null)
        }
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NocturneChip(
                label = "All",
                selected = ManageFilterSummary
                    .isAllPrimary(filters),
                onClick = { viewModel.clearPrimary() }
            )
            NocturneChip(
                label = "Novels",
                selected = filters.kind == KindFilter.NOVELS,
                onClick = {
                    viewModel.setKind(
                        if (filters.kind == KindFilter.NOVELS) {
                            KindFilter.ALL
                        } else {
                            KindFilter.NOVELS
                        }
                    )
                }
            )
            NocturneChip(
                label = "Manga",
                selected = filters.kind == KindFilter.MANGA,
                onClick = {
                    viewModel.setKind(
                        if (filters.kind == KindFilter.MANGA) {
                            KindFilter.ALL
                        } else {
                            KindFilter.MANGA
                        }
                    )
                }
            )
            NocturneChip(
                label = "Shown",
                selected = filters.showing ==
                    ShowingFilter.SHOWN,
                onClick = {
                    viewModel.setShowing(
                        if (filters.showing ==
                            ShowingFilter.SHOWN
                        ) {
                            ShowingFilter.ALL
                        } else {
                            ShowingFilter.SHOWN
                        }
                    )
                }
            )
            NocturneChip(
                label = "Hidden",
                selected = filters.showing ==
                    ShowingFilter.HIDDEN,
                onClick = {
                    viewModel.setShowing(
                        if (filters.showing ==
                            ShowingFilter.HIDDEN
                        ) {
                            ShowingFilter.ALL
                        } else {
                            ShowingFilter.HIDDEN
                        }
                    )
                }
            )
            NocturneChip(
                label = ManageFilterSummary.filtersLabel(filters),
                selected = ManageFilterSummary
                    .activeSecondary(filters) > 0,
                onClick = { filtersOpen = true }
            )
        }
        if (filtersOpen) {
            ModalBottomSheet(
                onDismissRequest = { filtersOpen = false },
                sheetState = rememberModalBottomSheetState(
                    skipPartiallyExpanded = true
                )
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 24.dp)
                ) {
                    Text(
                        "Filters",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Spacer(Modifier.height(12.dp))
        FilterGroup(label = "Language") {
            NocturneChip(
                label = "All",
                selected = filters.language == LanguageFilter.ALL,
                onClick = { viewModel.setLanguage(LanguageFilter.ALL) }
            )
            NocturneChip(
                label = "English",
                selected = filters.language == LanguageFilter.EN,
                onClick = { viewModel.setLanguage(LanguageFilter.EN) }
            )
            NocturneChip(
                label = "Japanese",
                selected = filters.language == LanguageFilter.JP,
                onClick = { viewModel.setLanguage(LanguageFilter.JP) }
            )
            NocturneChip(
                label = "Chinese",
                selected = filters.language == LanguageFilter.CN,
                onClick = { viewModel.setLanguage(LanguageFilter.CN) }
            )
            NocturneChip(
                label = "Korean",
                selected = filters.language == LanguageFilter.KR,
                onClick = { viewModel.setLanguage(LanguageFilter.KR) }
            )
            NocturneChip(
                label = "Unknown",
                selected = filters.language == LanguageFilter.UNKNOWN,
                onClick = { viewModel.setLanguage(LanguageFilter.UNKNOWN) }
            )
        }
        FilterGroup(label = "From") {
            NocturneChip(
                label = "All",
                selected = filters.origin == OriginFilter.ALL,
                onClick = { viewModel.setOrigin(OriginFilter.ALL) }
            )
            NocturneChip(
                label = "Shipped with Xreader",
                selected = filters.origin == OriginFilter.SHIPPED,
                onClick = { viewModel.setOrigin(OriginFilter.SHIPPED) }
            )
            NocturneChip(
                label = "Provider pack",
                selected = filters.origin == OriginFilter.PACK,
                onClick = { viewModel.setOrigin(OriginFilter.PACK) }
            )
            NocturneChip(
                label = "Added by link",
                selected = filters.origin == OriginFilter.LINK,
                onClick = { viewModel.setOrigin(OriginFilter.LINK) }
            )
            NocturneChip(
                label = "Repo",
                selected = filters.origin == OriginFilter.REPO,
                onClick = { viewModel.setOrigin(OriginFilter.REPO) }
            )
        }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(
                            onClick = { viewModel.clearSecondary() }
                        ) { Text("Clear filters") }
                        TextButton(
                            onClick = { filtersOpen = false }
                        ) { Text("Done") }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "${rows.size} of ${allRows.size} sources",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))

        if (rows.isEmpty()) {
            KitEmptyState(
                icon = Icons.Filled.Extension,
                message = if (allRows.isEmpty()) {
                    "No sources installed yet."
                } else {
                    "No sources match these filters."
                }
            )
        } else {
            LazyColumn(
                Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = PaddingValues(bottom = bottomContentPadding(LocalUiMetrics.current, dockVisible = false))
            ) {
                items(rows, key = { it.extension.id }) { row ->
                    GlassCard(Modifier.fillMaxWidth()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    row.extension.displayName,
                                    style =
                                        MaterialTheme.typography.titleMedium
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    row.subtitle,
                                    style =
                                        MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant
                                )
                                if (!row.extension.packageId
                                        .startsWith("bundled.")
                                ) {
                                    TextButton(
                                        onClick = { removeTarget = row }
                                    ) {
                                        Text(
                                            "Uninstall",
                                            color = MaterialTheme
                                                .colorScheme.error
                                        )
                                    }
                                }
                                if (row.extension.needsRepair) {
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        // v1.5.2 (round-15, §2): a
                                        // source saved from an
                                        // unproven probe shows its
                                        // own state here, not the
                                        // generic repair mark.
                                        if (row.extension.needsRepairReason
                                                ?.startsWith(
                                                    "reading not proven"
                                                ) == true
                                        ) {
                                            "Added, reading not proven"
                                        } else {
                                            "Needs repair"
                                        },
                                        style = MaterialTheme.typography
                                            .bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .error
                                    )
                                }
                            }
                            NocturneSwitch(
                                checked = row.shown,
                                onCheckedChange = { enabled ->
                                    viewModel.setEnabled(row, enabled)
                                }
                            )
                        }
                    }
                }
            }
        }
        removeTarget?.let { target ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { removeTarget = null },
                title = {
                    Text(
                        "Uninstall \u201c${target.extension.displayName}\u201d?"
                    )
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
                        removeTarget = null
                        onRemoveSource(target.extension.id)
                    }) {
                        Text(
                            "Uninstall",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                },
                dismissButton = {
                    TextButton(onClick = { removeTarget = null }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

/** Code 121 (W4): one labelled filter-chip group in the M3
 * Manage sources branch — the shipped [FilterGroup]'s shape
 * with official filter chips. */
@Composable
private fun M3ManageFilterGroup(
    label: String,
    chips: @Composable () -> Unit
) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(6.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        chips()
    }
    Spacer(Modifier.height(10.dp))
}

/** One labelled filter group: a plain text label above a
 * horizontally scrollable row of kit chips. */
@Composable
private fun FilterGroup(
    label: String,
    chips: @Composable () -> Unit
) {
    Text(
        label,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(6.dp))
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        chips()
    }
    Spacer(Modifier.height(10.dp))
}
