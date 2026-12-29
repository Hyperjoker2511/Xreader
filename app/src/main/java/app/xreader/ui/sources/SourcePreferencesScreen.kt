package app.xreader.ui.sources

import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.selectable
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.xreader.ui.theme.LocalUiMetrics
import app.xreader.ui.theme.bottomContentPadding
import app.xreader.data.extension.player.SourcePrefKind
import app.xreader.data.extension.player.SourcePrefRow
import app.xreader.ui.common.EmptyState
import app.xreader.ui.common.NocturneSwitch
import app.xreader.ui.common.SectionHeader
// Code 121 (W4): the scratch-M3 (R21) row language.
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.TopAppBar
import androidx.compose.ui.graphics.Color

/**
 * K5: a player source's own settings, in the app's
 * source-page shape (back arrow, headline, scrolling cards'
 * rhythm). The rows are the source's OWN preferences,
 * hosted headlessly by SourcePreferenceHost — every control
 * writes into the extension's store, so the source reads the
 * new values on its next call.
 *
 * A source with no settings of its own gets the honest line,
 * never an empty form. Editors open as dialogs (a choice
 * list, a text field, a multi-choice list) — the shapes the
 * donor's preference dialogs use, in Compose.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun SourcePreferencesScreen(
    viewModel: SourcePreferencesViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Code 121 (W4, scratch R21): under Material 3 the rows
    // below render in the native settings-list language (M3
    // switches, labelLarge section headers, list items with
    // chevrons); under Nocturne every row is byte-identical.
    val m3 = isM3Design()
    var choiceRow by remember { mutableStateOf<SourcePrefRow?>(null) }
    var textRow by remember { mutableStateOf<SourcePrefRow?>(null) }
    var multiRow by remember { mutableStateOf<SourcePrefRow?>(null) }

    // Code 136 (§3.11, flag F9): under Material 3 the page
    // chrome is a Scaffold + TopAppBar, the explainer rides
    // at the top of the content column and the rows are the
    // stock ListItems of SourcePrefRowView; the Nocturne
    // Column chrome in the else branch below is the exact
    // pre-136 code, unindented on purpose so its lines stay
    // byte-identical.
    if (m3) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {
                        Text(state.sourceName.ifBlank { "Source" })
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
            }
        ) { innerPadding ->
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
            ) {
                Text(
                    "Source settings — these are this source's own, " +
                        "and apply to it only.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                when {
                    state.loading -> {
                        LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    }
                    state.unavailableMessage != null -> {
                        EmptyState(
                            title = "Settings unavailable",
                            message = state.unavailableMessage!!,
                            actionLabel = "Back",
                            onAction = onBack
                        )
                    }
                    state.noSettings -> {
                        EmptyState(
                            title = "Source settings",
                            message = "This source has no settings of its own.",
                            actionLabel = "Back",
                            onAction = onBack
                        )
                    }
                    state.errorMessage != null && state.rows.isEmpty() -> {
                        EmptyState(
                            title = "Source settings",
                            message = state.errorMessage!!,
                            actionLabel = "Back",
                            onAction = onBack
                        )
                    }
                    else -> {
                        Column(
                            Modifier
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(
                                    bottom = app.xreader.ui.theme.effectiveBottomPadding(
                                        88.dp,
                                        app.xreader.ui.theme.LocalDockClearance.current
                                    )
                                ),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            app.xreader.ui.common.M3AdaptiveContainer {
                                app.xreader.ui.common.M3SettingsGroupCard {
                                    state.rows.forEachIndexed { idx, row ->
                                        if (idx > 0) {
                                            app.xreader.ui.common.M3SettingsGroupDivider()
                                        }
                                        SourcePrefRowView(
                                            row = row,
                                            m3 = m3,
                                            onCheckedChange = { value ->
                                                viewModel.setChecked(row, value)
                                            },
                                            onOpenChoice = { choiceRow = row },
                                            onOpenText = { textRow = row },
                                            onOpenMulti = { multiRow = row },
                                            onClick = { viewModel.click(row) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    } else {
    Column(
        Modifier
            .fillMaxSize()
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
            Column(Modifier.weight(1f)) {
                Text(
                    state.sourceName.ifBlank { "Source" },
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    "Source settings — these are this source's own, " +
                        "and apply to it only.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        when {
            state.loading -> {
                if (m3) {
                    LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                } else {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                }
            }
            state.unavailableMessage != null -> {
                EmptyState(
                    title = "Settings unavailable",
                    message = state.unavailableMessage!!,
                    actionLabel = "Back",
                    onAction = onBack
                )
            }
            state.noSettings -> {
                EmptyState(
                    title = "Source settings",
                    message = "This source has no settings of its own.",
                    actionLabel = "Back",
                    onAction = onBack
                )
            }
            state.errorMessage != null && state.rows.isEmpty() -> {
                EmptyState(
                    title = "Source settings",
                    message = state.errorMessage!!,
                    actionLabel = "Back",
                    onAction = onBack
                )
            }
            else -> {
                Column(
                    Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(bottom = bottomContentPadding(LocalUiMetrics.current, dockVisible = false)),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    state.rows.forEach { row ->
                        SourcePrefRowView(
                            row = row,
                            m3 = m3,
                            onCheckedChange = { value ->
                                viewModel.setChecked(row, value)
                            },
                            onOpenChoice = { choiceRow = row },
                            onOpenText = { textRow = row },
                            onOpenMulti = { multiRow = row },
                            onClick = { viewModel.click(row) }
                        )
                    }
                }
            }
        }
    }
    }

    // ── editors ─────────────────────────────────────────────
    // Each dialog reads its row FRESH from the state (by id),
    // so a host snapshot landing mid-dialog (a listener
    // changing other rows) never leaves the dialog acting on
    // stale values.

    choiceRow?.let { opened ->
        val row = state.rows.firstOrNull { it.id == opened.id }
            ?: opened
        AlertDialog(
            onDismissRequest = { choiceRow = null },
            title = { Text(row.title) },
            text = {
                // Code 127 (audit C6): the choice editor wears
                // the face, like the rows that open it — M3
                // radio rows in the Material 3 face; glass
                // kit rows in Nocturne. (The text editor below
                // holds no face-specific control — stock field
                // + actions are both faces' editor dress.)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    row.options.forEachIndexed { index, label ->
                        val pick: () -> Unit = {
                            viewModel.setChoice(
                                row,
                                row.optionValues
                                    .getOrNull(index) ?: label
                            )
                            choiceRow = null
                        }
                        if (m3) {
                            // Code 136 (§3.11): the Speech M3
                            // radio-row shape — the row itself
                            // is the tap target (selectable),
                            // the stock RadioButton rides
                            // trailing and purely shows state.
                            ListItem(
                                headlineContent = { Text(label) },
                                trailingContent = {
                                    RadioButton(
                                        selected =
                                            index == row.selectedIndex,
                                        onClick = null
                                    )
                                },
                                colors = ListItemDefaults.colors(
                                    containerColor = Color.Transparent
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .selectable(
                                        selected =
                                            index == row.selectedIndex,
                                        onClick = pick
                                    )
                            )
                        } else {
                            app.xreader.ui.common.GlassCard(
                                modifier = Modifier.fillMaxWidth(),
                                onClick = pick,
                                contentPadding =
                                    androidx.compose.foundation.layout
                                        .PaddingValues(
                                            horizontal = 16.dp,
                                            vertical = 12.dp
                                        )
                            ) {
                                Row(
                                    verticalAlignment =
                                        Alignment.CenterVertically
                                ) {
                                    Text(
                                        label,
                                        style = MaterialTheme
                                            .typography.titleSmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (index == row.selectedIndex) {
                                        Text(
                                            "Chosen",
                                            style = MaterialTheme
                                                .typography.labelMedium,
                                            color = MaterialTheme
                                                .colorScheme.primary
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { choiceRow = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    textRow?.let { opened ->
        val row = state.rows.firstOrNull { it.id == opened.id }
            ?: opened
        var draft by remember(opened.id) { mutableStateOf(row.text) }
        AlertDialog(
            onDismissRequest = { textRow = null },
            title = { Text(row.title) },
            text = {
                OutlinedTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.setText(row, draft)
                    textRow = null
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { textRow = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    multiRow?.let { opened ->
        val row = state.rows.firstOrNull { it.id == opened.id }
            ?: opened
        AlertDialog(
            onDismissRequest = { multiRow = null },
            title = { Text(row.title) },
            text = {
                Column(
                    Modifier.verticalScroll(rememberScrollState())
                ) {
                    row.options.forEachIndexed { index, label ->
                        val value = row.optionValues
                            .getOrNull(index) ?: label
                        val chosen = value in row.selectedValues
                        // Code 136 (§3.11): under Material 3
                        // the row is a stock ListItem with the
                        // Checkbox trailing; the Nocturne Row
                        // in the else branch is unchanged.
                        if (m3) {
                            ListItem(
                                headlineContent = {
                                    Text(
                                        label,
                                        style = MaterialTheme
                                            .typography.bodyLarge
                                    )
                                },
                                trailingContent = {
                                    Checkbox(
                                        checked = chosen,
                                        onCheckedChange = {
                                            viewModel.toggleMultiValue(
                                                row, value
                                            )
                                        }
                                    )
                                },
                                colors = ListItemDefaults.colors(
                                    containerColor = Color.Transparent
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.toggleMultiValue(
                                            row, value
                                        )
                                    }
                            )
                        } else {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    viewModel.toggleMultiValue(row, value)
                                }
                                .padding(vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Code 127 (audit C6): in
                            // Nocturne the checkbox takes the
                            // kit's accent colours (the reader
                            // chrome's checkbox pattern); the
                            // stock checkbox is the Material 3
                            // face's own dress and stays there.
                            Checkbox(
                                checked = chosen,
                                onCheckedChange = {
                                    viewModel.toggleMultiValue(row, value)
                                },
                                colors = if (m3) {
                                    androidx.compose.material3
                                        .CheckboxDefaults.colors()
                                } else {
                                    androidx.compose.material3
                                        .CheckboxDefaults.colors(
                                            checkedColor =
                                                MaterialTheme.colorScheme
                                                    .primary,
                                            uncheckedColor =
                                                MaterialTheme.colorScheme
                                                    .onSurfaceVariant
                                        )
                                }
                            )
                            Text(
                                label,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { multiRow = null }) {
                    Text("Done")
                }
            }
        )
    }
}

@Composable
private fun SourcePrefRowView(
    row: SourcePrefRow,
    onCheckedChange: (Boolean) -> Unit,
    onOpenChoice: () -> Unit,
    onOpenText: () -> Unit,
    onOpenMulti: () -> Unit,
    onClick: () -> Unit,
    /** Code 121 (W4, R21): render in the M3 settings-list
     * language. False (Nocturne) renders exactly as shipped. */
    m3: Boolean = false
) {
    when (row.kind) {
        SourcePrefKind.SECTION -> {
            Spacer(Modifier.height(10.dp))
            if (m3) {
                Text(
                    row.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                SectionHeader(title = row.title)
            }
            row.summary?.takeIf { it.isNotBlank() }?.let { summary ->
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        SourcePrefKind.SWITCH -> {
            // Code 136 (§3.11): under Material 3 a stock
            // ListItem carries the row — headline + summary,
            // the same stock Switch trailing, the row
            // clickable with the same toggle call. The
            // Nocturne Row in the else branch is unchanged.
            if (m3) {
                ListItem(
                    headlineContent = {
                        Text(
                            row.title,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    },
                    supportingContent = if (row.summary.isNullOrBlank()) {
                        null
                    } else {
                        { Text(row.summary.orEmpty()) }
                    },
                    trailingContent = {
                        Switch(
                            checked = row.checked,
                            onCheckedChange = onCheckedChange,
                            enabled = row.enabled
                        )
                    },
                    modifier = Modifier.clickable(enabled = row.enabled) {
                        onCheckedChange(!row.checked)
                    }
                )
            } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = row.enabled) {
                        onCheckedChange(!row.checked)
                    }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PrefTitleSummary(row, Modifier.weight(1f))
                if (m3) {
                    Switch(
                        checked = row.checked,
                        onCheckedChange = onCheckedChange,
                        enabled = row.enabled
                    )
                } else {
                    NocturneSwitch(
                        checked = row.checked,
                        onCheckedChange = onCheckedChange,
                        enabled = row.enabled
                    )
                }
            }
            }
        }
        SourcePrefKind.CHECKBOX -> {
            // Code 136 (§3.11): the stock ListItem form
            // under Material 3, the same Checkbox trailing;
            // the Nocturne Row in the else branch is
            // unchanged.
            if (m3) {
                ListItem(
                    headlineContent = {
                        Text(
                            row.title,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    },
                    supportingContent = if (row.summary.isNullOrBlank()) {
                        null
                    } else {
                        { Text(row.summary.orEmpty()) }
                    },
                    trailingContent = {
                        Checkbox(
                            checked = row.checked,
                            onCheckedChange = { onCheckedChange(it) },
                            enabled = row.enabled
                        )
                    },
                    modifier = Modifier.clickable(enabled = row.enabled) {
                        onCheckedChange(!row.checked)
                    }
                )
            } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = row.enabled) {
                        onCheckedChange(!row.checked)
                    }
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PrefTitleSummary(row, Modifier.weight(1f))
                Checkbox(
                    checked = row.checked,
                    onCheckedChange = { onCheckedChange(it) },
                    enabled = row.enabled
                )
            }
            }
        }
        SourcePrefKind.CHOICE -> {
            EditorRow(
                row = row,
                currentValue = row.options
                    .getOrNull(row.selectedIndex),
                onOpen = onOpenChoice,
                m3 = m3
            )
        }
        SourcePrefKind.TEXT -> {
            EditorRow(
                row = row,
                currentValue = row.text.takeIf { it.isNotBlank() },
                onOpen = onOpenText,
                m3 = m3
            )
        }
        SourcePrefKind.MULTI_CHOICE -> {
            EditorRow(
                row = row,
                currentValue = when (row.selectedValues.size) {
                    0 -> "None chosen"
                    1 -> row.options.getOrNull(
                        row.optionValues.indexOf(
                            row.selectedValues.first()
                        )
                    ) ?: "1 chosen"
                    else -> "${row.selectedValues.size} chosen"
                },
                onOpen = onOpenMulti,
                m3 = m3
            )
        }
        SourcePrefKind.ACTION -> {
            // Code 136 (§3.11): the stock ListItem form
            // under Material 3, clickable with the same
            // onClick; the Nocturne Row in the else branch
            // is unchanged.
            if (m3) {
                ListItem(
                    headlineContent = {
                        Text(
                            row.title,
                            style = MaterialTheme.typography.bodyLarge
                        )
                    },
                    supportingContent = if (row.summary.isNullOrBlank()) {
                        null
                    } else {
                        { Text(row.summary.orEmpty()) }
                    },
                    modifier = Modifier.clickable(
                        enabled = row.enabled, onClick = onClick
                    )
                )
            } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable(enabled = row.enabled, onClick = onClick)
                    .padding(vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                PrefTitleSummary(row, Modifier.weight(1f))
            }
            }
        }
    }
}

/** A row that opens an editor: title + summary, with the
 * current value said plainly under it when the source's own
 * summary doesn't already carry it. */
@Composable
private fun EditorRow(
    row: SourcePrefRow,
    currentValue: String?,
    onOpen: () -> Unit,
    /** Code 121 (W4, R21): the M3 list-item form. */
    m3: Boolean = false
) {
    if (m3) {
        ListItem(
            headlineContent = {
                Text(
                    row.title,
                    style = MaterialTheme.typography.bodyLarge
                )
            },
            supportingContent = {
                val summary = row.summary?.takeIf { it.isNotBlank() }
                when {
                    summary != null -> Text(summary)
                    currentValue != null -> Text(currentValue)
                }
            },
            trailingContent = {
                Icon(
                    Icons.Filled.ChevronRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            modifier = Modifier.clickable(
                enabled = row.enabled, onClick = onOpen
            )
        )
        return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = row.enabled, onClick = onOpen)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                row.title,
                style = MaterialTheme.typography.bodyLarge
            )
            val summary = row.summary?.takeIf { it.isNotBlank() }
            if (summary != null) {
                Text(
                    summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (currentValue != null) {
                Text(
                    currentValue,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
        Text(
            "Change",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun PrefTitleSummary(row: SourcePrefRow, modifier: Modifier) {
    Column(modifier) {
        Text(
            row.title,
            style = MaterialTheme.typography.bodyLarge
        )
        row.summary?.takeIf { it.isNotBlank() }?.let { summary ->
            Text(
                summary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
