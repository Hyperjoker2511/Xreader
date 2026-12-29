package app.xreader.ui.sources
import androidx.compose.foundation.background
import app.xreader.ui.theme.errorTextColor
import app.xreader.ui.theme.LocalUiMetrics
import app.xreader.ui.theme.bottomContentPadding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.xreader.data.db.TrustState
import app.xreader.data.extension.ExtensionKind
import app.xreader.data.extension.healthDot
import app.xreader.ui.common.EmptyState
// Code 121 (W4): the scratch-M3 (R22) branch's components.
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.Switch
import androidx.compose.material3.TopAppBar
import app.xreader.ui.common.GlassCard
import app.xreader.ui.common.GhostPill
import app.xreader.ui.common.NocturneChip
import app.xreader.ui.common.NocturneSwitch
import app.xreader.ui.common.PrimaryPill
import app.xreader.ui.common.SectionHeader
import app.xreader.ui.common.StatusPill

/**
 * A source's page (PLAN §5/§9.1): what it is, what changed (when it's
 * frozen), which sites it may open, its saved sign-in, its cleaner
 * rules — and the way to remove it. Every control here writes straight
 * to the trust engine's data; nothing is decorative.
 */
@Composable
fun ExtensionDetailScreen(
    viewModel: ExtensionDetailViewModel,
    onBack: () -> Unit,
    onLogin: () -> Unit,
    onOpenSource: (sourceId: String) -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val engineLabel by viewModel.engineLabel.collectAsStateWithLifecycle()
    var showDexConsent by remember { mutableStateOf(false) }
    var showUninstallConfirm by remember { mutableStateOf(false) }
    var repairConfirm by remember { mutableStateOf(false) }
    // v1.0.5 (E5): "Copy details" confirmation on the Health card.
    var detailsCopied by remember { mutableStateOf(false) }
    var newPattern by remember { mutableStateOf("") }
    var newReplacement by remember { mutableStateOf("") }
    var testSample by remember { mutableStateOf("") }
    // 1.9.5: Advanced starts collapsed on BOTH faces —
    // the simple page is header / open / enabled / health
    // one line + check / uninstall / alerts; fingerprint,
    // kind, repair, permissions, notifications, sign-in,
    // parser, search setup, bring-my-library and cleaners
    // live behind this one door.
    var advancedOpen by rememberSaveable { mutableStateOf(false) }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshSession() }
    LaunchedEffect(viewModel) {
        viewModel.gone.collect { onBack() }
    }

    val ext = state.extension

    // ── Code 121 (W4, scratch R22): extension details in ──
    // Material 3 — a small top app bar; a header list item
    // (avatar, name, version line); then list rows: Health
    // (state line + Check now), Permissions (a row per
    // permission), Sign in (the R23 door, only where the source
    // supports it), the source's own doors (open, instances,
    // parser rules, search setup), and Remove in the error
    // role. Code 122 (audit item #10): the deeper sections
    // ARE carried into this branch now — page shape (in
    // Health), Bring-my-library with its AI match proposals,
    // and the Text cleaners editor — on the same viewModel
    // (D-121-W4-6). Under Nocturne the shipped page below
    // renders byte-identically.
    if (isM3Design()) {
        if (ext != null && state.parserEditorOpen &&
            state.linkConfig != null
        ) {
            ParserRulesEditorScreen(
                config = state.linkConfig!!,
                saving = state.parserSaving,
                message = state.parserMessage,
                onSave = { viewModel.saveParserRules(it) },
                onBack = { viewModel.closeParserEditor() },
                editable = app.xreader.data.extension
                    .SourceRebuildability
                    .hasEditableRules(state.rebuildKind),
                readOnlyNote = app.xreader.data.extension
                    .SourceRebuildability
                    .parserRulesLine(state.rebuildKind)
            )
            return
        }
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        ) {
            TopAppBar(
                title = {
                    Text(
                        ext?.displayName ?: "Source",
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style
                            .TextOverflow.Ellipsis
                    )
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
            if (ext == null) {
                Column(
                    Modifier.padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        "Source not found",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        "It may have been uninstalled.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(onClick = onBack) { Text("Back") }
                }
                return
            }
            val permissions = state.permissions
            val kind = kindOf(ext.kind)
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout
                    .PaddingValues(bottom = 24.dp)
            ) {
                item(key = "m3ext-header") {
                    ListItem(
                        headlineContent = {
                            Text(
                                ext.displayName,
                                style = MaterialTheme
                                    .typography.titleMedium
                            )
                        },
                        supportingContent = {
                            Text(
                                listOfNotNull(
                                    "Version ${ext.versionName}",
                                    ext.languages.split(",")
                                        .firstOrNull()?.uppercase()
                                        ?.takeIf { it.isNotBlank() },
                                    app.xreader.data.extension
                                        .SourceProvenance.label(ext)
                                ).joinToString(" · "),
                                style = MaterialTheme
                                    .typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                        },
                        leadingContent = {
                            M3InitialAvatar(ext.displayName, size = 48)
                        }
                    )
                }
                // 1.9.3: Uninstall at the TOP, visible — manga
                // (Keiyoushi) and other installed sources; novel
                // built-ins stay (disable switch below).
                if (!ext.packageId.startsWith("bundled.")) {
                    item(key = "m3ext-uninstall-top") {
                        Column(
                            Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            androidx.compose.material3.OutlinedButton(
                                onClick = { showUninstallConfirm = true },
                                modifier = Modifier.fillMaxWidth(),
                                colors = androidx.compose.material3
                                    .ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme
                                            .colorScheme.error
                                    )
                            ) { Text("Uninstall") }
                            Text(
                                "Library books stay safe. Reinstall " +
                                    "any time from Install extensions.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                        }
                    }
                }
                item(key = "m3ext-enabled") {
                    ListItem(
                        headlineContent = { Text("Enabled") },
                        supportingContent = {
                            Text(
                                if (ext.enabled) {
                                    "Shown in Explore and search"
                                } else {
                                    "Hidden from Explore and search"
                                }
                            )
                        },
                        trailingContent = {
                            Switch(
                                checked = ext.enabled,
                                onCheckedChange = {
                                    viewModel.setEnabled(it)
                                }
                            )
                        }
                    )
                }
                if (!ext.enabled) {
                    item(key = "m3ext-off") {
                        Column(
                            Modifier.padding(horizontal = 16.dp),
                            verticalArrangement =
                                Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "This source is off. While it's off, " +
                                    "its books can't refresh and new " +
                                    "chapters can't load. Xreader " +
                                    "never switches a source off by " +
                                    "itself — if you didn't turn it " +
                                    "off, an older version's failure " +
                                    "breaker may have.",
                                style = MaterialTheme
                                    .typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                            Button(
                                onClick = { viewModel.setEnabled(true) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Turn back on") }
                        }
                    }
                }
                if (ext.trustState ==
                    TrustState.CHANGED_REQUIRES_RETRUST &&
                    state.pending == null
                ) {
                    item(key = "m3ext-retrust") {
                        Column(
                            Modifier.padding(horizontal = 16.dp),
                            verticalArrangement =
                                Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "This source changed — its file no " +
                                    "longer matches the fingerprint " +
                                    "from when you trusted it, so " +
                                    "Xreader froze it. If you didn't " +
                                    "expect a change, uninstall it " +
                                    "instead.",
                                style = MaterialTheme
                                    .typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { viewModel.retrust() }
                                ) { Text("Re-trust it") }
                                TextButton(
                                    onClick = {
                                        showUninstallConfirm = true
                                    }
                                ) { Text("Uninstall") }
                            }
                        }
                    }
                }
                state.pending?.let { pending ->
                    item(key = "m3ext-pending") {
                        Column(
                            Modifier.padding(horizontal = 16.dp),
                            verticalArrangement =
                                Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "Update waiting: v${pending.versionName}",
                                style = MaterialTheme
                                    .typography.bodyMedium
                            )
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = { viewModel.acceptPending() }
                                ) { Text("Accept update") }
                                TextButton(
                                    onClick = { viewModel.rejectPending() }
                                ) { Text("Reject") }
                            }
                        }
                    }
                }
                if (state.instances.size > 1) {
                    item(key = "m3ext-instances-head") {
                        M3GroupHeader(
                            "Sources in this package",
                            Modifier.padding(horizontal = 16.dp)
                        )
                    }
                    items(state.instances.size) { index ->
                        val instance = state.instances[index]
                        ListItem(
                            headlineContent = {
                                Text(instance.label)
                            },
                            supportingContent = {
                                if (instance.sourceId ==
                                    state.currentInstanceId
                                ) {
                                    Text("Opens from Explore")
                                }
                            },
                            trailingContent = {
                                TextButton(
                                    onClick = {
                                        viewModel.openInstance(
                                            instance.sourceId
                                        )
                                        onOpenSource(instance.sourceId)
                                    }
                                ) { Text("Open") }
                            }
                        )
                    }
                } else {
                    val onlyInstance = state.currentInstanceId
                        ?: ext.sourceIds.split(",")
                            .firstOrNull()?.trim()
                            ?.takeIf { it.isNotBlank() }
                    if (onlyInstance != null) {
                        item(key = "m3ext-open") {
                            ListItem(
                                headlineContent = { Text("Open source") },
                                trailingContent = {
                                    Icon(
                                        Icons.Filled.ChevronRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                                },
                                modifier = Modifier.clickable {
                                    onOpenSource(onlyInstance)
                                }
                            )
                        }
                    }
                }
                item(key = "m3ext-health-head") {
                    M3GroupHeader(
                        "Health",
                        Modifier.padding(horizontal = 16.dp)
                    )
                }
                item(key = "m3ext-health") {
                    ListItem(
                        headlineContent = {
                            Text(
                                state.health?.shortStateWord()
                                    ?: "Not checked yet"
                            )
                        },
                        supportingContent = {
                            if (!advancedOpen) {
                                // Simple page: health in one
                                // line; the evidence rides
                                // under Advanced below.
                                Text(
                                    state.health?.summaryLine()
                                        ?: "Not checked yet",
                                    style = MaterialTheme
                                        .typography.bodySmall,
                                    color = MaterialTheme.colorScheme
                                        .onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = androidx.compose.ui
                                        .text.style.TextOverflow
                                        .Ellipsis
                                )
                            } else Column {
                                if (advancedOpen) state.healthResults
                        .forEach { result ->
                                    Text(
                                        (when (result.capability) {
                                            app.xreader.data.extension
                                                .SourceCapability.LIST ->
                                                "Book list"
                                            app.xreader.data.extension
                                                .SourceCapability.SEARCH ->
                                                "Search"
                                            app.xreader.data.extension
                                                .SourceCapability.DETAILS ->
                                                "Book pages"
                                            app.xreader.data.extension
                                                .SourceCapability.CHAPTERS ->
                                                "Chapter lists"
                                            app.xreader.data.extension
                                                .SourceCapability.TEXT ->
                                                "Chapter text"
                                            app.xreader.data.extension
                                                .SourceCapability.REVIEWS ->
                                                "Reviews"
                                            app.xreader.data.extension
                                                .SourceCapability.COMMENTS ->
                                                "Comments"
                                            app.xreader.data.extension
                                                .SourceCapability.RELATED ->
                                                "More like this"
                                            else -> result.capability.name
                                        }) + ": " +
                                            if (result.notApplicable) {
                                                result.detail
                                            } else if (result.ok) {
                                                "Working"
                                            } else {
                                                result.detail
                                            },
                                        style = MaterialTheme
                                            .typography.bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                                }
                                if (state.browserViewNeeded) {
                                    Text(
                                        "This site started serving " +
                                            "app-built pages — Repair " +
                                            "can switch it to the " +
                                            "browser view.",
                                        style = MaterialTheme
                                            .typography.bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                                }
                                // Patch B (gap 40): the proof
                                // evidence + "Last checked" time
                                // Nocturne's Health card shows.
                                state.health?.let { health ->
                                    if (health.proofBookTitle
                                            .isNotBlank()
                                    ) {
                                        Text(
                                            "Proof: opened " +
                                                "“${health.proofBookTitle}”" +
                                                if (health
                                                        .proofChapterTitle
                                                        .isNotBlank()
                                                ) {
                                                    " · " +
                                                        health.proofChapterTitle
                                                } else {
                                                    ""
                                                },
                                            style = MaterialTheme
                                                .typography.bodySmall,
                                            color = MaterialTheme
                                                .colorScheme
                                                .onSurfaceVariant
                                        )
                                    }
                                    if (health.proofFirstLine
                                            .isNotBlank()
                                    ) {
                                        Text(
                                            "“${health.proofFirstLine}”",
                                            style = MaterialTheme
                                                .typography.bodySmall,
                                            color = MaterialTheme
                                                .colorScheme
                                                .onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        app.xreader.data.extension
                                            .lastCheckedLine(
                                                health.checkedAtMillis,
                                                System.currentTimeMillis()
                                            ),
                                        style = MaterialTheme
                                            .typography.bodySmall,
                                        color = MaterialTheme
                                            .colorScheme
                                            .onSurfaceVariant
                                    )
                                }
                            }
                        },
                        trailingContent = {
                            Button(
                                onClick = { viewModel.runTestDrive() },
                                enabled = !state.testing && ext.enabled
                            ) {
                                Text(
                                    if (state.testing) {
                                        "Testing…"
                                    } else {
                                        "Check now"
                                    }
                                )
                            }
                        }
                    )
                }
                // 1.9.9: Sign in / Unlock near the top,
                // never buried under Advanced — and shown
                // for every declarative source (bundled
                // included), with its plain session state.
                if (state.sessionConfig != null ||
                    state.sessionSaved
                ) {
                    state.originLabel?.let { origin ->
                        item(key = "m3ext-origin") {
                            Text(
                                origin,
                                style = MaterialTheme.typography
                                    .bodyMedium,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant,
                                modifier = Modifier.padding(
                                    horizontal = 16.dp
                                )
                            )
                        }
                    }
                    item(key = "m3ext-signin-head") {
                        M3GroupHeader(
                            "Sign in / Unlock",
                            Modifier.padding(horizontal = 16.dp)
                        )
                    }
                    item(key = "m3ext-signin") {
                        Column(
                            Modifier.padding(horizontal = 16.dp),
                            verticalArrangement =
                                Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                app.xreader.data.extension
                                    .SessionNeed.sessionStateWord(
                                        state.sessionConfig,
                                        state.sessionSaved,
                                        state.health?.state ==
                                            app.xreader.data
                                                .extension
                                                .SourceHealthState
                                                .NEEDS_SETUP ||
                                        state.health?.state ==
                                            app.xreader.data
                                                .extension
                                                .SourceHealthState
                                                .BROKEN
                                    ),
                                style = MaterialTheme.typography
                                    .bodyMedium,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                            Button(
                                onClick = onLogin,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (state.sessionSaved) {
                                        "Sign in / Unlock again"
                                    } else {
                                        "Sign in / Unlock"
                                    }
                                )
                            }
                            if (state.sessionSaved) {
                                TextButton(
                                    onClick = {
                                        viewModel.forgetSession()
                                    },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                ) {
                                    Text("Forget session / sign out")
                                }
                            }
                        }
                    }
                }
                item(key = "m3ext-advanced-toggle") {
                    ListItem(
                        headlineContent = { Text("Advanced") },
                        supportingContent = {
                            Text(
                                "Fingerprint, repair, permissions, " +
                                    "parser rules and more"
                            )
                        },
                        trailingContent = {
                            Text(
                                if (advancedOpen) "Hide" else "Show",
                                style = MaterialTheme
                                    .typography.labelLarge,
                                color = MaterialTheme.colorScheme
                                    .primary
                            )
                        },
                        modifier = Modifier.clickable {
                            advancedOpen = !advancedOpen
                        }
                    )
                }
                if (advancedOpen) {
                // Patch B (gap 42): the Kind + Fingerprint value
                // rows Nocturne's identity card carries.
                item(key = "m3ext-kind") {
                    ListItem(
                        headlineContent = { Text("Kind") },
                        supportingContent = {
                            Text(kind?.label ?: ext.kind.name)
                        }
                    )
                }
                item(key = "m3ext-fingerprint") {
                    ListItem(
                        headlineContent = { Text("Fingerprint") },
                        supportingContent = {
                            Text(
                                ext.sha256,
                                style = MaterialTheme
                                    .typography.bodySmall,
                                fontFamily = FontFamily.Monospace
                            )
                        }
                    )
                }
                // Patch B (gap 39): "Copy details" — the same
                // diagnostics payload, under the same condition
                // (a NEEDS_SETUP / BROKEN verdict), as Nocturne's
                // Health card button.
                val m3Health = state.health
                if (m3Health != null && (
                        m3Health.state ==
                            app.xreader.data.extension
                                .SourceHealthState.NEEDS_SETUP ||
                            m3Health.state ==
                            app.xreader.data.extension
                                .SourceHealthState.BROKEN
                        )
                ) {
                    item(key = "m3ext-copy-details") {
                        val clipboard = androidx.compose.ui.platform
                            .LocalClipboardManager.current
                        TextButton(
                            onClick = {
                                val failedResult =
                                    state.healthResults.firstOrNull {
                                        !it.ok && it.capability in
                                            app.xreader.data.extension
                                                .ContractVerdict
                                                .READING_CORE
                                    }
                                val failedCapability =
                                    failedResult?.capability
                                        ?: m3Health.failedCore
                                            .firstOrNull()?.let { raw ->
                                                runCatching {
                                                    app.xreader
                                                        .data.extension
                                                        .SourceCapability
                                                        .valueOf(raw)
                                                }.getOrNull()
                                            }
                                val failingStep =
                                    when (failedCapability) {
                                        app.xreader.data.extension
                                            .SourceCapability.LIST ->
                                            "Book list"
                                        app.xreader.data.extension
                                            .SourceCapability.SEARCH ->
                                            "Search"
                                        app.xreader.data.extension
                                            .SourceCapability.DETAILS ->
                                            "Book pages"
                                        app.xreader.data.extension
                                            .SourceCapability.CHAPTERS ->
                                            "Chapter lists"
                                        app.xreader.data.extension
                                            .SourceCapability.TEXT ->
                                            "Chapter text"
                                        else -> failedCapability?.name
                                    }
                                clipboard.setText(
                                    androidx.compose.ui.text
                                        .AnnotatedString(
                                            app.xreader.data.extension
                                                .ProblemDetails.format(
                                                    host = state
                                                        .linkConfig
                                                        ?.baseUrl?.let {
                                                            app.xreader
                                                                .data
                                                                .extension
                                                                .CookieParsing
                                                                .hostOf(it)
                                                        },
                                                    failingStep =
                                                        failingStep,
                                                    reason = failedResult
                                                        ?.detail
                                                        ?: m3Health
                                                            .summaryLine(),
                                                    appVersion = app
                                                        .xreader.BuildConfig
                                                        .VERSION_NAME,
                                                    repair = state
                                                        .lastRepair,
                                                    browserView = state
                                                        .linkConfig
                                                        ?.needsRendering ==
                                                        true,
                                                    recentProblems = app
                                                        .xreader.data
                                                        .extension
                                                        .DiagnosticLog
                                                        .entries()
                                                )
                                        )
                                )
                                detailsCopied = true
                            },
                            modifier = Modifier
                                .padding(horizontal = 16.dp)
                        ) {
                            Text(
                                if (detailsCopied) {
                                    "Copied ✓"
                                } else {
                                    "Copy details"
                                }
                            )
                        }
                    }
                }
                // Patch B (gap 41): the "Last repair" record —
                // the persisted section Nocturne shows, same
                // words and same derivation.
                state.lastRepair?.let { lastRepair ->
                    item(key = "m3ext-last-repair") {
                        Column(
                            Modifier.padding(horizontal = 16.dp),
                            verticalArrangement =
                                Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "Last repair",
                                style = MaterialTheme
                                    .typography.titleSmall
                            )
                            Text(
                                app.xreader.data.extension
                                    .lastCheckedLine(
                                        lastRepair.repairedAtMillis,
                                        System.currentTimeMillis()
                                    ).replace("Last checked", "Ran") +
                                    if (lastRepair.saved) {
                                        " — the rules were rebuilt " +
                                            "and saved."
                                    } else {
                                        " — the rules weren't changed."
                                    },
                                style = MaterialTheme
                                    .typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                            if (lastRepair.note.isNotBlank()) {
                                Text(
                                    lastRepair.note,
                                    style = MaterialTheme
                                        .typography.bodySmall
                                )
                            }
                            lastRepair.stageLines.forEach { line ->
                                Text(
                                    "· $line",
                                    style = MaterialTheme
                                        .typography.bodySmall,
                                    color = MaterialTheme
                                        .colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                state.pageShapeSummary?.let { summary ->
                    item(key = "m3ext-pageshape") {
                        Column(
                            Modifier.padding(horizontal = 16.dp),
                            verticalArrangement =
                                Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                "Page shape",
                                style = MaterialTheme
                                    .typography.titleSmall
                            )
                            Text(
                                summary,
                                style = MaterialTheme
                                    .typography.bodySmall,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                        }
                    }
                }
                item(key = "m3ext-repair") {
                    ListItem(
                        headlineContent = { Text("Repair") },
                        supportingContent = {
                            Text(
                                app.xreader.data.extension
                                    .SourceRebuildability
                                    .repairLine(state.rebuildKind)
                            )
                        },
                        trailingContent = {
                            TextButton(
                                onClick = { repairConfirm = true },
                                enabled = !state.repairing
                            ) {
                                Text(
                                    if (state.repairing) {
                                        "Repairing…"
                                    } else {
                                        "Repair"
                                    }
                                )
                            }
                        }
                    )
                }
                item(key = "m3ext-perms-head") {
                    M3GroupHeader(
                        "Permissions",
                        Modifier.padding(horizontal = 16.dp)
                    )
                }
                if (permissions.domains.isEmpty()) {
                    item(key = "m3ext-perms-none") {
                        ListItem(
                            headlineContent = {
                                Text("No sites declared")
                            }
                        )
                    }
                } else {
                    items(permissions.domains.size) { index ->
                        val domain = permissions.domains[index]
                        ListItem(
                            headlineContent = { Text(domain) },
                            trailingContent = {
                                Switch(
                                    checked = domain !in
                                        permissions.blockedDomains,
                                    onCheckedChange = {
                                        viewModel.toggleDomain(
                                            domain, it
                                        )
                                    }
                                )
                            }
                        )
                    }
                }
                item(key = "m3ext-notify") {
                    ListItem(
                        headlineContent = { Text("Notifications") },
                        supportingContent = {
                            Text(
                                "Declared by the source; off " +
                                    "unless you allow it."
                            )
                        },
                        trailingContent = {
                            Switch(
                                checked = permissions.canNotify,
                                onCheckedChange = {
                                    viewModel.setCanNotify(it)
                                }
                            )
                        }
                    )
                }
                if (kind == ExtensionKind.DEX) {
                    item(key = "m3ext-dex") {
                        ListItem(
                            headlineContent = { Text("Run app code") },
                            supportingContent = {
                                Text(
                                    "This source runs real program " +
                                        "code inside Xreader. It " +
                                        "still can't open sites you " +
                                        "haven't allowed, but only " +
                                        "enable this for sources you " +
                                        "fully trust.",
                                    color = MaterialTheme
                                        .colorScheme.error
                                )
                            },
                            trailingContent = {
                                Switch(
                                    checked = permissions.dexOptIn,
                                    onCheckedChange = { wanted ->
                                        if (wanted) {
                                            showDexConsent = true
                                        } else {
                                            viewModel.setDexOptIn(false)
                                        }
                                    }
                                )
                            }
                        )
                    }
                }
                if (state.linkConfig != null) {
                    item(key = "m3ext-rules") {
                        ListItem(
                            headlineContent = {
                                Text("Edit parser rules")
                            },
                            trailingContent = {
                                Icon(
                                    Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme
                                        .onSurfaceVariant
                                )
                            },
                            modifier = Modifier.clickable {
                                viewModel.openParserEditor()
                            }
                        )
                    }
                    item(key = "m3ext-search-setup") {
                        ListItem(
                            headlineContent = { Text("Set up search") },
                            trailingContent = {
                                Icon(
                                    Icons.Filled.ChevronRight,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme
                                        .onSurfaceVariant
                                )
                            },
                            modifier = Modifier.clickable {
                                viewModel.setupSearch()
                            }
                        )
                    }
                }
                // ── Code 122 (R22): Bring my library + AI match ──
                item(key = "m3ext-bring-head") {
                    M3GroupHeader(
                        "Bring my library",
                        Modifier.padding(horizontal = 16.dp)
                    )
                }
                item(key = "m3ext-bring") {
                    Column(
                        Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (!state.hasBookshelf) {
                            Text(
                                "This source doesn't know its account " +
                                    "bookshelf yet, so there's nothing " +
                                    "to bring over. When its rules learn " +
                                    "the bookshelf page, this section " +
                                    "will offer the import.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                        } else {
                            Text(
                                "Reads your bookshelf on this site (you " +
                                    "must be logged in) and adds the " +
                                    "books that aren't in your Library " +
                                    "yet. Nothing is downloaded — just " +
                                    "the books themselves.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                            val preview = state.bringPreview
                            if (preview == null) {
                                Button(
                                    onClick = { viewModel.scanBookshelf() },
                                    enabled = !state.bringBusy && ext.enabled,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        if (state.bringBusy) {
                                            "Looking…"
                                        } else {
                                            "Scan my bookshelf"
                                        }
                                    )
                                }
                            } else {
                                Text(
                                    preview.summaryLine(),
                                    style = MaterialTheme.typography.bodyLarge
                                )
                                if (preview.newBooks > 0) {
                                    Row(
                                        verticalAlignment =
                                            Alignment.CenterVertically,
                                        horizontalArrangement =
                                            Arrangement.spacedBy(8.dp)
                                    ) {
                                        TextButton(
                                            onClick = {
                                                viewModel.checkAiMatches()
                                            },
                                            enabled = !state.aiMatchBusy &&
                                                !state.bringBusy
                                        ) {
                                            Text(
                                                if (state.aiMatchBusy) {
                                                    "AI is checking…"
                                                } else {
                                                    "Ask AI to spot matches"
                                                }
                                            )
                                        }
                                        app.xreader.ui.ai.EngineChip(
                                            label = engineLabel
                                        )
                                    }
                                    Text(
                                        "Some \"new\" books may already be " +
                                            "in your Library under a " +
                                            "slightly different title. The " +
                                            "AI can propose matches — " +
                                            "nothing counts as a match " +
                                            "until you confirm it.",
                                        style = MaterialTheme
                                            .typography.bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                                }
                                state.aiMatchNote?.let { note ->
                                    Text(
                                        note,
                                        style = MaterialTheme
                                            .typography.bodyMedium,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                                }
                                state.aiProposals.forEach { (remoteKey, proposal) ->
                                    val confirmed =
                                        remoteKey in state.aiConfirmedMatches
                                    Column(
                                        verticalArrangement =
                                            Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            "AI thinks “${proposal.account.title}” " +
                                                "is your copy of " +
                                                "“${proposal.existing.title}”.",
                                            style = MaterialTheme
                                                .typography.bodyMedium
                                        )
                                        Row(
                                            horizontalArrangement =
                                                Arrangement.spacedBy(8.dp)
                                        ) {
                                            if (confirmed) {
                                                Text(
                                                    "✓ Confirmed — it won't " +
                                                        "be added again",
                                                    style = MaterialTheme
                                                        .typography.bodyMedium,
                                                    color = MaterialTheme
                                                        .colorScheme.secondary
                                                )
                                            } else {
                                                TextButton(
                                                    onClick = {
                                                        viewModel.confirmAiMatch(
                                                            remoteKey
                                                        )
                                                    },
                                                    enabled = !state.bringBusy
                                                ) { Text("Yes, same book") }
                                                TextButton(
                                                    onClick = {
                                                        viewModel.rejectAiMatch(
                                                            remoteKey
                                                        )
                                                    },
                                                    enabled = !state.bringBusy
                                                ) { Text("No, different book") }
                                            }
                                        }
                                    }
                                }
                                Row(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            viewModel.importBookshelf()
                                        },
                                        enabled = !state.bringBusy &&
                                            preview.newBooks > 0
                                    ) {
                                        Text(
                                            if (state.bringBusy) {
                                                "Bringing over…"
                                            } else {
                                                "Bring them over"
                                            }
                                        )
                                    }
                                    TextButton(
                                        onClick = {
                                            viewModel.dismissBringPreview()
                                        },
                                        enabled = !state.bringBusy
                                    ) { Text("Not now") }
                                }
                            }
                            state.bringMessage?.let { message ->
                                Text(
                                    message,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }
                }
                // ── Code 122 (R22): the Text cleaners editor ──
                item(key = "m3ext-cleaners-head") {
                    M3GroupHeader(
                        "Text cleaners",
                        Modifier.padding(horizontal = 16.dp)
                    )
                }
                item(key = "m3ext-cleaners") {
                    Column(
                        Modifier.padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Search-and-replace rules applied to this " +
                                "source's chapters as they download — " +
                                "for site footers, watermarks and " +
                                "repeated announcements. Rules that run " +
                                "too long are switched off automatically.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant
                        )
                        state.cleanerRules.forEachIndexed { index, rule ->
                            Row(
                                Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        rule.pattern,
                                        style = MaterialTheme
                                            .typography.bodyMedium,
                                        fontFamily = FontFamily.Monospace
                                    )
                                    Text(
                                        if (rule.replacement.isEmpty()) {
                                            "→ removed"
                                        } else {
                                            "→ ${rule.replacement}"
                                        },
                                        style = MaterialTheme
                                            .typography.bodySmall,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = rule.enabled,
                                    onCheckedChange = {
                                        viewModel.toggleRule(index, it)
                                    }
                                )
                                TextButton(
                                    onClick = { viewModel.deleteRule(index) }
                                ) { Text("Delete") }
                            }
                        }
                        OutlinedTextField(
                            value = newPattern,
                            onValueChange = { newPattern = it },
                            label = { Text("Find (pattern)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = newReplacement,
                            onValueChange = { newReplacement = it },
                            label = { Text("Replace with (blank removes)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            onClick = {
                                viewModel.addRule(newPattern, newReplacement)
                                newPattern = ""
                                newReplacement = ""
                            },
                            enabled = newPattern.isNotBlank()
                        ) { Text("Add rule") }
                        Text(
                            "Try your rules",
                            style = MaterialTheme.typography.titleSmall
                        )
                        OutlinedTextField(
                            value = testSample,
                            onValueChange = { testSample = it },
                            label = { Text("Sample chapter text") },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            onClick = { viewModel.testRules(testSample) },
                            enabled = testSample.isNotBlank()
                        ) { Text("Test rules") }
                        state.testOutput?.let { output ->
                            Text(
                                output,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        state.testNotes.forEach { note ->
                            Text(
                                note,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }
                }
            }
        }
        if (repairConfirm) {
            AlertDialog(
                onDismissRequest = { repairConfirm = false },
                title = { Text("Repair this source?") },
                text = {
                    Text(
                        app.xreader.data.extension.SourceRebuildability
                            .repairLine(state.rebuildKind)
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        repairConfirm = false
                        viewModel.repair()
                    }) { Text("Repair") }
                },
                dismissButton = {
                    TextButton(onClick = { repairConfirm = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
        if (showDexConsent) {
            AlertDialog(
                onDismissRequest = { showDexConsent = false },
                title = { Text("Allow app code?") },
                text = {
                    Text(
                        "This source will run real program code " +
                            "inside Xreader — the same trust as " +
                            "installing another app. Its network is " +
                            "still limited to the sites above, and " +
                            "its fingerprint is checked every time " +
                            "it starts. Only do this for a source " +
                            "you completely trust."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showDexConsent = false
                        viewModel.setDexOptIn(true)
                    }) { Text("I understand — allow it") }
                },
                dismissButton = {
                    TextButton(onClick = { showDexConsent = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
        if (showUninstallConfirm) {
            AlertDialog(
                onDismissRequest = { showUninstallConfirm = false },
                title = {
                    Text(
                        "Uninstall “${ext?.displayName ?: "this source"}”?"
                    )
                },
                text = {
                    Text(
                        "Books already in your library stay safe, " +
                            "but chapters that haven't downloaded " +
                            "yet won't load. You can reinstall " +
                            "from Install extensions."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showUninstallConfirm = false
                        viewModel.uninstall()
                    }) { Text("Uninstall") }
                },
                dismissButton = {
                    TextButton(
                        onClick = { showUninstallConfirm = false }
                    ) { Text("Cancel") }
                }
            )
        }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = LocalUiMetrics.current.topGap, bottom = 16.dp)
    ) {
        // ── v1.0.4 (D14): the parser-rules editor takes over the
        // page while it's open (a labelled destination from the
        // Parser rules card below, next to Health).
        if (ext != null && state.parserEditorOpen && state.linkConfig != null) {
            ParserRulesEditorScreen(
                config = state.linkConfig!!,
                saving = state.parserSaving,
                message = state.parserMessage,
                onSave = { viewModel.saveParserRules(it) },
                onBack = { viewModel.closeParserEditor() },
                // v1.1.0 (§5.10): read-only with the honest
                // line for kinds whose rules can't be rebuilt.
                editable = app.xreader.data.extension
                    .SourceRebuildability
                    .hasEditableRules(state.rebuildKind),
                readOnlyNote = app.xreader.data.extension
                    .SourceRebuildability
                    .parserRulesLine(state.rebuildKind)
            )
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                ext?.displayName ?: "Source",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.weight(1f)
            )
            if (ext != null) {
                NocturneSwitch(
                    checked = ext.enabled,
                    onCheckedChange = { viewModel.setEnabled(it) }
                )
            }
        }
        if (ext == null) {
            EmptyState(
                title = "Source not found",
                message = "It may have been uninstalled.",
                actionLabel = "Back",
                onAction = onBack
            )
            return@Column
        }
        val permissions = state.permissions
        val kind = kindOf(ext.kind)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1.9.3: Uninstall at the TOP, visible (manga /
            // installed sources; novel built-ins stay).
            if (!ext.packageId.startsWith("bundled.")) {
                GlassCard {
                    TextButton(
                        onClick = { showUninstallConfirm = true },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Uninstall", color = errorTextColor())
                    }
                    Text(
                        "Library books stay safe. Reinstall any " +
                            "time from Install extensions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            // ── v1.3.2 (items 77/84): an off source says so, and
            // why, with the way back on the same card. Xreader
            // never switches a source off by itself (the v1.3.1
            // failure breaker is gone); a source found off was
            // either turned off here or retired by that old
            // breaker, which stored no reason.
            if (!ext.enabled) {
                GlassCard {
                    Text(
                        "This source is off",
                        style = MaterialTheme.typography.titleMedium,
                        color = errorTextColor()
                    )
                    Text(
                        "While it's off, its books can't refresh " +
                            "and new chapters can't load. Xreader " +
                            "never switches a source off by itself — " +
                            "if you didn't turn it off, an older " +
                            "version's failure breaker may have.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    PrimaryPill(
                        text = "Turn back on",
                        onClick = { viewModel.setEnabled(true) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            // ── trust state ─────────────────────────────────────────
            if (ext.trustState == TrustState.CHANGED_REQUIRES_RETRUST &&
                state.pending == null
            ) {
                GlassCard {
                    Text(
                        "This source changed",
                        style = MaterialTheme.typography.titleMedium,
                        color = errorTextColor()
                    )
                    Text(
                        "Its file no longer matches the fingerprint from when you " +
                            "trusted it, so Xreader froze it. If you didn't expect a " +
                            "change, uninstall it instead.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryPill(
                            text = "Re-trust it",
                            onClick = { viewModel.retrust() }
                        )
                        TextButton(onClick = { showUninstallConfirm = true }) {
                            Text("Uninstall")
                        }
                    }
                }
            }
            state.pending?.let { pending ->
                GlassCard {
                    Text(
                        "Update waiting: v${pending.versionName}",
                        style = MaterialTheme.typography.titleMedium,
                        color = errorTextColor()
                    )
                    Text(
                        "This update is paused because " +
                            pending.reasons.joinToString("; ") +
                            ". The version you trusted keeps working once you decide — " +
                            "accepting pins the new fingerprint.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryPill(
                            text = "Accept update",
                            onClick = { viewModel.acceptPending() }
                        )
                        TextButton(onClick = { viewModel.rejectPending() }) {
                            Text("Discard update")
                        }
                    }
                }
            }

            // ── what it is ──────────────────────────────────────────
            GlassCard {
                if (advancedOpen) {
                    InfoRow("Kind", kind?.label ?: ext.kind.name)
                }
                InfoRow("Version", "v${ext.versionName}")
                InfoRow(
                    "Languages",
                    ext.languages.split(",").filter { it.isNotBlank() }
                        .joinToString(", ") { it.uppercase() }.ifBlank { "—" }
                )
                if (advancedOpen) {
                    Text(
                        "Fingerprint",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant
                    )
                    Text(
                        ext.sha256,
                        style = MaterialTheme.typography.bodySmall,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Spacer(Modifier.height(8.dp))
                val sourceIds = ext.sourceIds.split(",").map { it.trim() }.filter { it.isNotBlank() }
                if (sourceIds.size == 1 && ext.trustState == TrustState.TRUSTED) {
                    PrimaryPill(
                        text = "Open source",
                        onClick = { onOpenSource(sourceIds.first()) },
                        enabled = ext.enabled,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (sourceIds.size > 1) {
                    // v1.5.9 (Finding 6): the instances,
                    // LABELLED ("MangaFire (EN)") — never a
                    // raw id. The list is the switcher: a
                    // primary pill for the current instance
                    // heads it, and tapping any instance opens
                    // it AND remembers it as this package's
                    // instance (the Sources-list default then
                    // follows the pick). Until the ViewModel's
                    // join lands, a quiet loading line stands
                    // here — a raw id is never rendered as a
                    // stand-in.
                    val instances = state.instances
                    if (instances.isEmpty()) {
                        Text(
                            "Loading…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        val canOpenInstances =
                            ext.enabled && ext.trustState == TrustState.TRUSTED
                        val current = instances.firstOrNull {
                            it.sourceId == state.currentInstanceId
                        } ?: instances.first()
                        PrimaryPill(
                            text = "Open ${current.label}",
                            onClick = {
                                viewModel.openInstance(current.sourceId)
                                onOpenSource(current.sourceId)
                            },
                            enabled = canOpenInstances,
                            modifier = Modifier.fillMaxWidth()
                        )
                        // One shared host, named once — never
                        // repeated on every row.
                        InstanceLabels.sharedHostOf(instances)?.let { host ->
                            Text(
                                host,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        instances.forEach { instance ->
                            TextButton(
                                onClick = {
                                    viewModel.openInstance(instance.sourceId)
                                    onOpenSource(instance.sourceId)
                                },
                                enabled = canOpenInstances,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(Modifier.fillMaxWidth()) {
                                    Text(instance.label)
                                    // Per-instance host lines
                                    // exist only when the
                                    // instances differ by host.
                                    instance.hostLine?.let { hostLine ->
                                        Text(
                                            hostLine,
                                            style = MaterialTheme
                                                .typography.bodySmall,
                                            color = MaterialTheme.colorScheme
                                                .onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ── v1.0.2 (R10): health — the test-drive verdict with
            // its proof, and Repair. Visible right under identity:
            // a source's trustworthiness is a first-class fact.
            GlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader(title = "Health", eyebrow = "Test-drive")
                    // v1.5.2 (§8.2): the update pass's verdict —
                    // this source's saved rules no longer re-derive
                    // cleanly; the record is KEPT (books attached)
                    // and Repair is the way back.
                    if (ext?.needsRepair == true) {
                        // v1.5.2 (round-15, §2 UI truth): the state
                        // line names the state the source is
                        // ACTUALLY in. A source saved from an
                        // unproven probe carries "added, reading
                        // not proven" — it never went through an
                        // update, so the update wording below must
                        // not describe it. Any other needs-repair
                        // mark is the §8.2 update-pass verdict.
                        val notProven = ext.needsRepairReason
                            ?.startsWith("reading not proven") == true
                        Text(
                            if (notProven) {
                                "Added, reading not proven — Xreader " +
                                    "found rules for this site but " +
                                    "couldn't prove reading yet " +
                                    "(${ext.needsRepairReason}). " +
                                    "Tap Repair to try proving it again."
                            } else {
                                "Needs repair — an update couldn't rebuild " +
                                    "this source's rules, so the old ones " +
                                    "were kept. Your books stay attached. " +
                                    "Tap Repair to rebuild them." +
                                    (ext.needsRepairReason?.let { " ($it)" } ?: "")
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    val health = state.health
                    if (health == null) {
                        Text(
                            "Not checked yet. A test-drive opens a real book " +
                                "on this source and reads its first chapter — " +
                                "the proof is shown, not just claimed.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            health.summaryLine(),
                            style = MaterialTheme.typography.bodyLarge,
                            // Simple page: health in one line.
                            maxLines = if (advancedOpen) {
                                Int.MAX_VALUE
                            } else {
                                1
                            },
                            overflow = androidx.compose.ui.text
                                .style.TextOverflow.Ellipsis
                        )
                        if (advancedOpen) NocturneChip(
                            label = health.shortStateWord(),
                            dotColor = when (
                                health.state.healthDot()
                            ) {
                                app.xreader.data.extension.HealthDot.GREEN ->
                                    MaterialTheme.colorScheme.secondary
                                app.xreader.data.extension.HealthDot.AMBER ->
                                    MaterialTheme.colorScheme.tertiary
                                app.xreader.data.extension.HealthDot.RED ->
                                    MaterialTheme.colorScheme.error
                                app.xreader.data.extension.HealthDot.GREY ->
                                    MaterialTheme.colorScheme
                                        .onSurfaceVariant
                            }
                        )
                        if (advancedOpen &&
                            health.proofBookTitle.isNotBlank()) {
                            Text(
                                "Proof: opened “${health.proofBookTitle}”" +
                                    if (health.proofChapterTitle.isNotBlank()) {
                                        " · ${health.proofChapterTitle}"
                                    } else {
                                        ""
                                    },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (advancedOpen &&
                            health.proofFirstLine.isNotBlank()) {
                            Text(
                                "“${health.proofFirstLine}”",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // v1.0.5 (E2): "Last checked" in the
                        // reader's terms — the same record the
                        // Browse health dot reads.
                        if (advancedOpen) Text(
                            app.xreader.data.extension.lastCheckedLine(
                                health.checkedAtMillis,
                                System.currentTimeMillis()
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    state.healthResults.forEach { result ->
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                when (result.capability) {
                                    app.xreader.data.extension.SourceCapability.LIST ->
                                        "Book list"
                                    app.xreader.data.extension.SourceCapability.SEARCH ->
                                        "Search"
                                    app.xreader.data.extension.SourceCapability.DETAILS ->
                                        "Book pages"
                                    app.xreader.data.extension.SourceCapability.CHAPTERS ->
                                        "Chapter lists"
                                    app.xreader.data.extension.SourceCapability.TEXT ->
                                        "Chapter text"
                                    app.xreader.data.extension.SourceCapability.REVIEWS ->
                                        "Reviews"
                                    app.xreader.data.extension.SourceCapability.COMMENTS ->
                                        "Comments"
                                    app.xreader.data.extension.SourceCapability.RELATED ->
                                        "More like this"
                                    else -> result.capability.name
                                },
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                // v1.1.0 (§6.5b): a by-design
                                // absence reads as a neutral
                                // fact, never a failure.
                                if (result.notApplicable) {
                                    "— ${result.detail}"
                                } else if (result.ok) {
                                    "✓ ${result.detail}"
                                } else {
                                    "✗ ${result.detail}"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (result.ok || result.notApplicable) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    errorTextColor()
                                }
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PrimaryPill(
                            text = if (state.testing) "Testing…" else "Run test-drive",
                            onClick = { viewModel.runTestDrive() },
                            enabled = !state.testing && ext.enabled
                        )
                        if (advancedOpen) GhostPill(
                            text = if (state.repairing) "Repairing…" else "Repair",
                            onClick = { repairConfirm = true },
                            enabled = !state.repairing
                        )
                    }
                    if (advancedOpen) Text(
                        // v1.1.0 (Fix 5): the true per-kind
                        // Repair behaviour (§6.4), one helper.
                        app.xreader.data.extension.SourceRebuildability
                            .repairLine(state.rebuildKind),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // v1.0.5 (E5): one-tap problem details — a
                    // failing verdict becomes a compact plain-text
                    // summary on the clipboard (site, failing step,
                    // reason, app version), ready to paste anywhere.
                    if (advancedOpen && health != null && (
                            health.state ==
                                app.xreader.data.extension.SourceHealthState.NEEDS_SETUP ||
                                health.state ==
                                app.xreader.data.extension.SourceHealthState.BROKEN
                            )
                    ) {
                        // Non-null snapshot for the click lambda
                        // below: a smart cast on `health` does not
                        // carry into the lambda, a plain val does.
                        val healthNow = health
                        val clipboard = androidx.compose.ui.platform
                            .LocalClipboardManager.current
                        TextButton(onClick = {
                            val failedResult = state.healthResults.firstOrNull {
                                !it.ok && it.capability in
                                    app.xreader.data.extension.ContractVerdict.READING_CORE
                            }
                            val failedCapability = failedResult?.capability
                                ?: healthNow.failedCore.firstOrNull()?.let { raw ->
                                    runCatching {
                                        app.xreader.data.extension
                                            .SourceCapability.valueOf(raw)
                                    }.getOrNull()
                                }
                            val failingStep = when (failedCapability) {
                                app.xreader.data.extension.SourceCapability.LIST ->
                                    "Book list"
                                app.xreader.data.extension.SourceCapability.SEARCH ->
                                    "Search"
                                app.xreader.data.extension.SourceCapability.DETAILS ->
                                    "Book pages"
                                app.xreader.data.extension.SourceCapability.CHAPTERS ->
                                    "Chapter lists"
                                app.xreader.data.extension.SourceCapability.TEXT ->
                                    "Chapter text"
                                else -> failedCapability?.name
                            }
                            clipboard.setText(
                                androidx.compose.ui.text.AnnotatedString(
                                    app.xreader.data.extension.ProblemDetails.format(
                                        host = state.linkConfig?.baseUrl?.let {
                                            app.xreader.data.extension.CookieParsing
                                                .hostOf(it)
                                        },
                                        failingStep = failingStep,
                                        reason = failedResult?.detail
                                            ?: healthNow.summaryLine(),
                                        appVersion = app.xreader.BuildConfig.VERSION_NAME,
                                        // v1.0.6: the last
                                        // Repair's record rides
                                        // along when one exists.
                                        repair = state.lastRepair,
                                        // v1.0.6 (W3.5): the
                                        // payload says when this
                                        // source reads through
                                        // the browser view.
                                        browserView =
                                            state.linkConfig?.needsRendering == true,
                                        // v1.0.6.1 (P6): the
                                        // session's problem
                                        // history rides along.
                                        recentProblems =
                                            app.xreader.data.extension
                                                .DiagnosticLog.entries()
                                    )
                                )
                            )
                            detailsCopied = true
                        }) {
                            Text(if (detailsCopied) "Copied ✓" else "Copy details")
                        }
                    }
                    // v1.0.6: the last Repair, persisted — what
                    // it did and what each proposer did, in
                    // plain words. A Repair's outcome used to
                    // live only in a message that vanished; now
                    // it stays here and rides along in Copy
                    // details.
                    val lastRepair = state.lastRepair
                    if (advancedOpen && lastRepair != null) {
                        Text(
                            "Last repair",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            app.xreader.data.extension.lastCheckedLine(
                                lastRepair.repairedAtMillis,
                                System.currentTimeMillis()
                            ).replace("Last checked", "Ran") +
                                if (lastRepair.saved) {
                                    " — the rules were rebuilt and saved."
                                } else {
                                    " — the rules weren't changed."
                                },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (lastRepair.note.isNotBlank()) {
                            Text(
                                lastRepair.note,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        lastRepair.stageLines.forEach { line ->
                            Text(
                                "· $line",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme
                                    .colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    // v1.3.4 (U5): the last page this source
                    // actually received — its shape only
                    // (status/title/markers/rows/host), redacted
                    // by construction. This is the evidence a
                    // wall, a mirror answer or a DNS death
                    // leaves behind.
                    if (advancedOpen) state.pageShapeSummary
                        ?.let { summary ->
                        Text(
                            summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant
                        )
                    }
                }
            }

            // 1.9.9: Sign in / Unlock near the top, never
            // buried under Advanced, with its plain state.
            if (state.sessionConfig != null ||
                state.sessionSaved
            ) {
                GlassCard {
                    Column(
                        verticalArrangement =
                            Arrangement.spacedBy(6.dp)
                    ) {
                        state.originLabel?.let { origin ->
                            Text(
                                origin,
                                style = MaterialTheme.typography
                                    .bodyMedium,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                        }
                        SectionHeader(title = "Sign in / Unlock")
                        Text(
                            app.xreader.data.extension.SessionNeed
                                .sessionStateWord(
                                    state.sessionConfig,
                                    state.sessionSaved,
                                    state.health?.state ==
                                        app.xreader.data.extension
                                            .SourceHealthState
                                            .NEEDS_SETUP ||
                                    state.health?.state ==
                                        app.xreader.data.extension
                                            .SourceHealthState
                                            .BROKEN
                                ),
                            style = MaterialTheme.typography
                                .bodyMedium,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant
                        )
                        PrimaryPill(
                            text = if (state.sessionSaved) {
                                "Sign in / Unlock again"
                            } else {
                                "Sign in / Unlock"
                            },
                            onClick = onLogin,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (state.sessionSaved) {
                            TextButton(
                                onClick = {
                                    viewModel.forgetSession()
                                }
                            ) {
                                Text("Forget session / sign out")
                            }
                        }
                    }
                }
            }

            // 1.9.5: the Advanced door (both faces). The
            // sections below — parser, bring-my-library,
            // permissions/notifications, sign-in, cleaners,
            // search setup — show only once it is opened;
            // kind/fingerprint/health evidence above expand
            // in place with it.
            GlassCard {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Advanced",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            "Fingerprint, repair, permissions, " +
                                "parser rules and more",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = { advancedOpen = !advancedOpen }
                    ) {
                        Text(if (advancedOpen) "Hide" else "Show")
                    }
                }
            }
            if (advancedOpen) {
            // ── v1.0.4 (D14): parser rules — the escape hatch when
            // a site changes its layout. Editable for link/AI-built
            // sources (their rules live on this device); repo
            // sources say plainly why theirs can't be edited here —
            // the same distinction Repair already makes.
            if (
                kind == ExtensionKind.DECLARATIVE ||
                state.rebuildKind ==
                app.xreader.data.extension.RebuildKind.LIVE
            ) {
                GlassCard {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SectionHeader(title = "Parser rules")
                        if (
                            app.xreader.data.extension
                                .SourceRebuildability.hasEditableRules(
                                    state.rebuildKind
                                )
                        ) {
                            Text(
                                app.xreader.data.extension
                                    .SourceRebuildability.parserRulesLine(
                                        state.rebuildKind
                                    ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                            // v1.0.6 (W3.5/Q5): the reading mode,
                            // stated plainly on the page.
                            when {
                                state.linkConfig?.needsRendering == true ->
                                    Text(
                                        "This site builds its pages as you " +
                                            "look at them, so Xreader reads " +
                                            "them with its built-in browser " +
                                            "view. Everything looks the same — " +
                                            "pages may just take a few " +
                                            "seconds longer.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                                state.browserViewNeeded ->
                                    Text(
                                        "This site has started building its " +
                                            "pages with JavaScript — run " +
                                            "Repair above and Xreader will set " +
                                            "up the browser view for it.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme
                                            .onSurfaceVariant
                                    )
                            }
                            // v1.0.6.2 (RE): how this source's
                            // chapter lists are fetched, in plain
                            // words.
                            Text(
                                if (state.linkConfig?.details?.chapters
                                        ?.pagination != null
                                ) {
                                    "Chapter lists: full — Xreader fetches " +
                                        "the whole list page by page, not " +
                                        "just the chapters a book page shows."
                                } else {
                                    "Chapter lists: as the site shows " +
                                        "them — a book shows the chapters " +
                                        "its own page lists."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                            PrimaryPill(
                                text = "Edit parser rules",
                                onClick = { viewModel.openParserEditor() },
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Text(
                                // v1.1.0 (Fix 5): the honest
                                // per-kind line — read-only while
                                // LIVE, package-bound for code and
                                // multi-config rows (§6.4).
                                app.xreader.data.extension
                                    .SourceRebuildability.parserRulesLine(
                                        state.rebuildKind
                                    ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // ── v1.0.2 (R24): Bring my library ───────────────────
            GlassCard {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionHeader(title = "Bring my library")
                    if (!state.hasBookshelf) {
                        Text(
                            "This source doesn't know its account bookshelf " +
                                "yet, so there's nothing to bring over. When " +
                                "its rules learn the bookshelf page, this " +
                                "card will offer the import.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "Reads your bookshelf on this site (you must " +
                                "be logged in) and adds the books that " +
                                "aren't in your Library yet. Nothing is " +
                                "downloaded — just the books themselves.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        state.bringPreview?.let { preview ->
                            Text(
                                preview.summaryLine(),
                                style = MaterialTheme.typography.bodyLarge
                            )
                            // ── v1.0.3: AI match proposals ──────────
                            if (preview.newBooks > 0) {
                                Row(
                                    verticalAlignment =
                                        Alignment.CenterVertically,
                                    horizontalArrangement =
                                        Arrangement.spacedBy(8.dp)
                                ) {
                                    TextButton(
                                        onClick = { viewModel.checkAiMatches() },
                                        enabled = !state.aiMatchBusy &&
                                            !state.bringBusy
                                    ) {
                                        Text(
                                            if (state.aiMatchBusy) {
                                                "AI is checking…"
                                            } else {
                                                "Ask AI to spot matches"
                                            }
                                        )
                                    }
                                    app.xreader.ui.ai.EngineChip(
                                        label = engineLabel
                                    )
                                }
                                Text(
                                    "Some \"new\" books may already be in your " +
                                        "Library under a slightly different " +
                                        "title. The AI can propose matches — " +
                                        "nothing counts as a match until you " +
                                        "confirm it.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            state.aiMatchNote?.let { note ->
                                Text(
                                    note,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            state.aiProposals.forEach { (remoteKey, proposal) ->
                                val confirmed =
                                    remoteKey in state.aiConfirmedMatches
                                Column(
                                    verticalArrangement =
                                        Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        "AI thinks “${proposal.account.title}” " +
                                            "is your copy of " +
                                            "“${proposal.existing.title}”.",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Row(
                                        horizontalArrangement =
                                            Arrangement.spacedBy(8.dp)
                                    ) {
                                        if (confirmed) {
                                            Text(
                                                "✓ Confirmed — it won't be added again",
                                                style = MaterialTheme
                                                    .typography.bodyMedium,
                                                color = MaterialTheme
                                                    .colorScheme.secondary
                                            )
                                        } else {
                                            TextButton(
                                                onClick = {
                                                    viewModel.confirmAiMatch(remoteKey)
                                                },
                                                enabled = !state.bringBusy
                                            ) { Text("Yes, same book") }
                                            TextButton(
                                                onClick = {
                                                    viewModel.rejectAiMatch(remoteKey)
                                                },
                                                enabled = !state.bringBusy
                                            ) { Text("No, different book") }
                                        }
                                    }
                                }
                            }
                            Row(
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                PrimaryPill(
                                    text = if (state.bringBusy) {
                                        "Bringing over…"
                                    } else {
                                        "Bring them over"
                                    },
                                    onClick = { viewModel.importBookshelf() },
                                    enabled = !state.bringBusy &&
                                        preview.newBooks > 0
                                )
                                TextButton(
                                    onClick = { viewModel.dismissBringPreview() },
                                    enabled = !state.bringBusy
                                ) { Text("Not now") }
                            }
                        } ?: run {
                            PrimaryPill(
                                text = if (state.bringBusy) {
                                    "Looking…"
                                } else {
                                    "Scan my bookshelf"
                                },
                                onClick = { viewModel.scanBookshelf() },
                                enabled = !state.bringBusy && ext.enabled
                            )
                        }
                        state.bringMessage?.let { message ->
                            Text(
                                message,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                    }
                }
            }

            // ── permissions ─────────────────────────────────────────
            GlassCard {
                SectionHeader(title = "Sites it may open")
                Text(
                    "Requests to any other site are blocked inside Xreader — " +
                        "the source can't reach them at all.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                if (permissions.domains.isEmpty()) {
                    Text(
                        "No sites declared.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
                permissions.domains.forEach { domain ->
                    val allowed = domain !in permissions.blockedDomains
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(domain, Modifier.weight(1f))
                        NocturneSwitch(
                            checked = allowed,
                            onCheckedChange = { viewModel.toggleDomain(domain, it) }
                        )
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Notifications")
                        Text(
                            "Declared by the source; off unless you allow it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    NocturneSwitch(
                        checked = permissions.canNotify,
                        onCheckedChange = { viewModel.setCanNotify(it) }
                    )
                }
                if (kind == ExtensionKind.DEX) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("Run app code")
                            Text(
                                "This source runs real program code inside Xreader. " +
                                    "It still can't open sites you haven't allowed, " +
                                    "but only enable this for sources you fully trust.",
                                style = MaterialTheme.typography.bodySmall,
                                color = errorTextColor()
                            )
                        }
                        NocturneSwitch(
                            checked = permissions.dexOptIn,
                            onCheckedChange = { wanted ->
                                if (wanted) showDexConsent = true
                                else viewModel.setDexOptIn(false)
                            }
                        )
                    }
                }
            }

            // ── cleaner rules ───────────────────────────────────────
            GlassCard {
                SectionHeader(title = "Text cleaners")
                Text(
                    "Search-and-replace rules applied to this source's chapters " +
                        "as they download — for site footers, watermarks and " +
                        "repeated announcements. Rules that run too long are " +
                        "switched off automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                state.cleanerRules.forEachIndexed { index, rule ->
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                rule.pattern,
                                style = MaterialTheme.typography.bodyMedium,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                if (rule.replacement.isEmpty()) "→ removed"
                                else "→ ${rule.replacement}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        NocturneSwitch(
                            checked = rule.enabled,
                            onCheckedChange = { viewModel.toggleRule(index, it) }
                        )
                        TextButton(onClick = { viewModel.deleteRule(index) }) {
                            Text("Delete")
                        }
                    }
                }
                OutlinedTextField(
                    value = newPattern,
                    onValueChange = { newPattern = it },
                    label = { Text("Find (pattern)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = newReplacement,
                    onValueChange = { newReplacement = it },
                    label = { Text("Replace with (blank removes)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = {
                        viewModel.addRule(newPattern, newReplacement)
                        newPattern = ""
                        newReplacement = ""
                    },
                    enabled = newPattern.isNotBlank()
                ) { Text("Add rule") }
                Spacer(Modifier.height(10.dp))
                Text("Try your rules", style = MaterialTheme.typography.titleSmall)
                OutlinedTextField(
                    value = testSample,
                    onValueChange = { testSample = it },
                    label = { Text("Sample chapter text") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(6.dp))
                TextButton(
                    onClick = { viewModel.testRules(testSample) },
                    enabled = testSample.isNotBlank()
                ) { Text("Test rules") }
                state.testOutput?.let { output ->
                    Text(
                        output,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.fillMaxWidth()
                            .padding(top = 6.dp)
                    )
                }
                state.testNotes.forEach { note ->
                    Text(
                        note,
                        style = MaterialTheme.typography.bodySmall,
                        color = errorTextColor()
                    )
                }
            }

            // ── search setup (v1.0.1) ───────────────────────────────
            state.linkConfig?.let { config ->
                GlassCard {
                    SectionHeader(title = "Search")
                    Spacer(Modifier.height(4.dp))
                    if (config.search == null || config.searchNeedsSetup) {
                        Text(
                            "Search couldn't be set up for this site yet. " +
                                "Browsing and reading work — only searching this " +
                                "source from inside Xreader is missing.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        PrimaryPill(
                            text = "Set up search",
                            onClick = { viewModel.setupSearch() },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(
                            "Xreader tries the site again. If you have added a " +
                                "Gemini key, the AI detector can help too — open " +
                                "Add from link for this site.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        Text(
                            "Search is set up and was test-proven when this source was added.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
            }

            }
            // v1.1.0: 88dp bottom clearance — clears the
            // floating dock AND the phone's dead bottom strip.
            Spacer(Modifier.height(bottomContentPadding(LocalUiMetrics.current, dockVisible = false)))
        }
    }

    if (repairConfirm) {
        AlertDialog(
            onDismissRequest = { repairConfirm = false },
            title = { Text("Repair this source?") },
            text = {
                Text(
                    // v1.1.0 (Fix 5): the dialog promises
                    // exactly what Repair will do for THIS
                    // row's kind (§6.4) — no more, no less.
                    app.xreader.data.extension.SourceRebuildability
                        .repairLine(state.rebuildKind)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    repairConfirm = false
                    viewModel.repair()
                }) { Text("Repair") }
            },
            dismissButton = {
                TextButton(onClick = { repairConfirm = false }) { Text("Cancel") }
            }
        )
    }
    if (showDexConsent) {
        AlertDialog(
            onDismissRequest = { showDexConsent = false },
            title = { Text("Allow app code?") },
            text = {
                Text(
                    "This source will run real program code inside Xreader — the same " +
                        "trust as installing another app. Its network is still limited " +
                        "to the sites above, and its fingerprint is checked every time " +
                        "it starts. Only do this for a source you completely trust."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDexConsent = false
                    viewModel.setDexOptIn(true)
                }) { Text("I understand — allow it") }
            },
            dismissButton = {
                TextButton(onClick = { showDexConsent = false }) { Text("Cancel") }
            }
        )
    }
    if (showUninstallConfirm) {
        AlertDialog(
            onDismissRequest = { showUninstallConfirm = false },
            title = { Text("Uninstall “${ext?.displayName ?: "this source"}”?") },
            text = {
                Text("Books already in your library stay safe, but chapters that haven't downloaded yet won't load. You can reinstall from Install extensions.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showUninstallConfirm = false
                    viewModel.uninstall()
                }) { Text("Uninstall") }
            },
            dismissButton = {
                TextButton(onClick = { showUninstallConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f)
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

private fun kindOf(dbKind: app.xreader.data.db.ExtensionKind): ExtensionKind? =
    when (dbKind) {
        app.xreader.data.db.ExtensionKind.DECLARATIVE -> ExtensionKind.DECLARATIVE
        app.xreader.data.db.ExtensionKind.JS -> ExtensionKind.JS
        app.xreader.data.db.ExtensionKind.DEX -> ExtensionKind.DEX
        // v1.0.9: a Live Source has no package-API kind — the
        // detail screen shows its generic rows (the Kind row
        // falls back to the stored name, "LIVE") and none of
        // the kind-specific sections apply.
        app.xreader.data.db.ExtensionKind.LIVE -> null
        // Keiyoushi player (K3): likewise no package-API kind —
        // the row is the player's; the detail screen shows its
        // generic rows only.
        app.xreader.data.db.ExtensionKind.KEIYOUSHI -> null
    }
