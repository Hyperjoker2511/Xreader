// Code map: Storage destination (split from CustomiseScreen.kt, verbatim move).
// Owns the Storage page in both faces; state comes from CustomiseViewModel.
// Behaviour-preserving cleanup only — see CODEMAP.md and CONSTRAINTS.md.
package app.xreader.ui.more

import kotlin.math.roundToInt
import android.content.Context
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DesignServices
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatSize
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.xreader.core.motion.stackEnter
import app.xreader.core.motion.stackExit
import app.xreader.core.motion.stackPopEnter
import app.xreader.core.motion.stackPopExit
import app.xreader.data.library.CoverSize
import app.xreader.data.library.LibraryLayout
import app.xreader.data.library.LibraryState
import app.xreader.data.library.NavBarStyle
import app.xreader.data.library.StartScreen
import app.xreader.data.library.TabLabelStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import app.xreader.data.prefs.AppearanceState
import app.xreader.data.prefs.AppearanceValidation
import app.xreader.data.prefs.CUSTOM_SCHEME_PREFIX
import app.xreader.data.prefs.CustomSchemeSpec
import app.xreader.data.prefs.GlassStyle
import app.xreader.ui.theme.CustomSchemeGenerator
import app.xreader.di.AppContainer
import app.xreader.domain.reader.ImageReaderMode
import app.xreader.domain.reader.PagedDirection
import app.xreader.domain.reader.ReaderConfig
import app.xreader.domain.reader.TapZoneLayout
import app.xreader.ui.common.GlassCard
import app.xreader.ui.common.NocturneSwitch
import app.xreader.ui.common.ProgressPillBar
import app.xreader.ui.common.SectionHeader
import app.xreader.ui.common.StatusPill
import app.xreader.ui.theme.LocalAppSize
import app.xreader.ui.theme.LocalDockClearance
import app.xreader.ui.theme.LocalUiMetrics
import app.xreader.ui.theme.effectiveBottomPadding
import app.xreader.ui.theme.ReaderPalettes
import app.xreader.ui.theme.UiTier
import app.xreader.ui.theme.maxContrast
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uy.kohesive.injekt.api.get


/**
 * Code 139 (B7): Storage is its OWN destination now — the
 * "storage" route, opened from the Me hub's Storage door in
 * both faces (the owner moved it out of Customise into
 * Settings). It carries its own [CustomiseViewModel] instance
 * from the NavHost, so all storage state (sizes, maintenance,
 * clear notes) is the same surface the hub pages used — only
 * the door moved. Under Material 3 the page is
 * [M3StorageScreen] (DesignSection.kt); under Nocturne it is
 * the shipped page body below, in this face's own chrome.
 */
@Composable
fun StorageScreen(viewModel: CustomiseViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    // Same first-emission guard as CustomiseScreen: until the
    // persisted design is known, neither face composes.
    if (!state.loaded) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
        )
        return
    }
    if (state.design.design !=
        app.xreader.data.prefs.AppDesign.NOCTURNE
    ) {
        M3StorageScreen(
            state = state,
            viewModel = viewModel,
            onBack = onBack
        )
        return
    }
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(
                start = 24.dp, end = 24.dp,
                top = LocalUiMetrics.current.topGap, bottom = 16.dp
            )
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back"
                )
            }
            Text(
                "Storage",
                style = MaterialTheme.typography.headlineSmall
            )
        }
        // The page body at the rhythm the Customise page gave
        // it (10.dp), one surface, no card around the rows.
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NocturneStoragePageContent(viewModel)
        }
        Spacer(
            Modifier.height(
                effectiveBottomPadding(72.dp, LocalDockClearance.current)
            )
        )
    }
}

/**
 * The Storage page's body in Nocturne's language (R07/G16) —
 * verbatim the section that stood behind the Customise hub's
 * Storage door until code 139 moved the door to the Me hub:
 * the measured breakdown, the maintenance block, Clear
 * caches, the listening cache's own clear, Clear Legacy Data.
 */
@Composable
private fun NocturneStoragePageContent(viewModel: CustomiseViewModel) {
    val storage by viewModel.storage.collectAsStateWithLifecycle()
    val sizes = storage
    if (sizes == null) {
        Text(
            "Working out sizes…",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    } else {
        StorageRow(
            "Downloaded chapters",
            app.xreader.data.files.StorageMeter.formatBytes(sizes.downloadedTextBytes)
        )
        StorageRow(
            "Reading cache (safe to clear)",
            app.xreader.data.files.StorageMeter.formatBytes(sizes.cacheBodyBytes)
        )
        // Code 139 (1c/B6): chapter pictures as a SUB-MEASURE
        // of the rows above — these bytes already sit inside
        // Reading cache (orphans ride its unowned remainder),
        // so this is an "of which" line only: measured from
        // disk by the index, never added into the Total row.
        val picturesBytes by viewModel.chapterPicturesBytes
            .collectAsStateWithLifecycle()
        StorageSubRow(
            "of which: chapter pictures",
            app.xreader.data.files.StorageMeter.formatBytes(picturesBytes ?: 0L)
        )
        StorageRow(
            "Book files",
            app.xreader.data.files.StorageMeter.formatBytes(sizes.bookFilesBytes)
        )
        StorageRow(
            // §12.1: stored covers are per-book assets —
            // they SURVIVE Clean cache; never label them
            // as clearable cache.
            "Stored covers",
            app.xreader.data.files.StorageMeter.formatBytes(sizes.coverCacheBytes)
        )
        StorageRow(
            "Temporary files (safe to clear)",
            app.xreader.data.files.StorageMeter.formatBytes(sizes.tempBytes)
        )
        StorageRow(
            "Other app data",
            app.xreader.data.files.StorageMeter.formatBytes(sizes.otherBytes)
        )
        StorageRow(
            "Total",
            app.xreader.data.files.StorageMeter.formatBytes(sizes.totalBytes)
        )
        // Patch 12 (§C.4): the listening cache lives in
        // cacheDir, outside the meter's filesDir walk —
        // its own row, measured through the cache object.
        val voiceBytes by viewModel.voiceCacheBytes
            .collectAsStateWithLifecycle()
        StorageRow(
            "Listening cache",
            app.xreader.data.files.StorageMeter.formatBytes(voiceBytes ?: 0L)
        )
        // Dec7 update (§A4 + Amendment 1): automatic
        // maintenance — the one-time sweep's report
        // (shown once, in plain words), the switch
        // (default ON), the last pass's record, the
        // run-now door, and the notifications ask
        // (C-26: maintenance runs regardless; without
        // the permission its telling lives HERE).
        val maintenance by viewModel.maintenance
            .collectAsStateWithLifecycle()
        if (maintenance.sweepDone &&
            !maintenance.sweepNoteShown &&
            maintenance.sweepBytes > 0L
        ) {
            LaunchedEffect(Unit) {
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
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (!maintenance.resweepNoteShown &&
            maintenance.resweepBytes > 0L
        ) {
            LaunchedEffect(Unit) {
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
                color = MaterialTheme.colorScheme.primary
            )
        }
        CustomiseSwitch(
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
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        TextButton(onClick = { viewModel.runMaintenanceNow() }) {
            Text("Run maintenance now")
        }
        val maintenanceNote by viewModel.maintenanceNote
            .collectAsStateWithLifecycle()
        if (maintenanceNote != null) {
            Text(
                maintenanceNote!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        // C-26: on Android 13+, if notifications are
        // not allowed, maintenance still runs — its
        // telling is the last-cleanup line above, and
        // this row is the one place that asks.
        val notifContext = LocalContext.current
        var notifGranted by remember { mutableStateOf(true) }
        LaunchedEffect(Unit) {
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
            TextButton(onClick = {
                notifLauncher.launch(
                    android.Manifest.permission.POST_NOTIFICATIONS
                )
            }) {
                Text("Allow notifications")
            }
            Text(
                "Maintenance can then tell you what it " +
                    "cleaned up. Without this, its results " +
                    "are shown here instead.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        var confirmClear by remember { mutableStateOf(false) }
        var confirmVoiceClear by remember { mutableStateOf(false) }
        TextButton(onClick = { confirmClear = true }) {
            Text("Clear caches")
        }
        Text(
            "Clearing caches removes read-chapter cache, the image " +
                "cache and temporary files. Stored covers, downloaded " +
                "chapters and your place in them stay.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val clearNote by viewModel.cacheClearNote.collectAsStateWithLifecycle()
        if (clearNote != null) {
            Text(
                clearNote!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        // Patch 12 (§C.4): the listening cache's own
        // clear — separate words, separate confirmation;
        // Clear caches above never touches it.
        TextButton(onClick = { confirmVoiceClear = true }) {
            Text("Clear listening cache")
        }
        Text(
            "Removes sentences the online voice fetched ahead. " +
                "Books, downloads and your places stay.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (confirmVoiceClear) {
            androidx.compose.material3.AlertDialog(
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
        // v1.5.6 (§3.5 R3): Clear Legacy Data — manual
        // only, never automatic. Converted chapter data of
        // books that now read from their file goes; the
        // books, places and bookmarks are kept.
        var confirmLegacy by remember { mutableStateOf(false) }
        TextButton(onClick = { confirmLegacy = true }) {
            Text("Clear Legacy Data")
        }
        Text(
            "Removes the converted chapter data left behind by " +
                "older imports for books that now read straight " +
                "from their file. The books themselves, your " +
                "places in them and your bookmarks are kept.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val legacyNote by viewModel.legacyClearNote
            .collectAsStateWithLifecycle()
        if (legacyNote != null) {
            Text(
                legacyNote!!,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
        if (confirmLegacy) {
            androidx.compose.material3.AlertDialog(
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
        if (confirmClear) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { confirmClear = false },
                title = { Text("Clear caches?") },
                text = {
                    Text(
                        "Read-chapter cache, image cache and temporary files " +
                            "will be removed and fetched again when needed. " +
                            "Stored covers and downloads stay."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        confirmClear = false
                        viewModel.clearCaches()
                    }) { Text("Clear caches") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmClear = false }) { Text("Cancel") }
                }
            )
        }
    }
}

/** Code 139 (B6): a sub-measure row — indented, quieter than
 * a [StorageRow], and NEVER part of the breakdown's total:
 * it says what part of a row above is made of one thing. */
@Composable
private fun StorageSubRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun StorageRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** The full editor row for one make-your-own theme (R04/R07):
 * preview in its real generated colours, rename, re-pick seed and
