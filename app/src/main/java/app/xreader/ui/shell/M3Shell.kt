package app.xreader.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.xreader.data.db.Book
import app.xreader.data.prefs.AppearanceState
import app.xreader.data.prefs.DesignState
import app.xreader.data.prefs.M3NavForm
import app.xreader.data.prefs.M3TabLabels
import app.xreader.di.AppContainer
import app.xreader.ui.downloads.DownloadsViewModel
import app.xreader.ui.library.LibraryViewModel
import app.xreader.ui.opds.OpdsViewModel
import app.xreader.ui.sources.LinkAddViewModel
import app.xreader.ui.sources.SourcesViewModel
import app.xreader.ui.theme.LocalDockClearance

/**
 * Code 120, breakpoint-corrected in code 121 (scratch design
 * §3.1 S1 + §2.6): the Material 3 design's shell. Where
 * Nocturne's shell overlays a floating dock over a
 * mesh backdrop, this shell is the spec's own arrangement:
 *
 *  - The window background is the scheme's `surface`; there is
 *    no backdrop layer and no grain (those are Nocturne's).
 *  - Phone: a Column — content, then the FLEXIBLE navigation
 *    bar (the official current form; the baseline bar is
 *    deprecated) docked at the bottom edge. Content never runs
 *    under the bar, so [LocalDockClearance] is zero here.
 *  - The snackbar — the design's one transient — rests directly
 *    above the bar.
 *  - Width classes (scratch §2.6): Compact <600dp the bar;
 *    Medium 600–839dp the navigation rail; Expanded 840dp+ the
 *    wide rail. The Bar/Rail knob can pin bar or rail form;
 *    Auto follows the classes (code 121 corrected the split:
 *    code 120 only railed at 840dp and wide-railed at 1200dp).
 *  - Immersive routes (the reader owns its screen) hide the
 *    bar/rail exactly as the Nocturne shell hides its dock —
 *    the same shellImmersive/dockShown gates decide.
 *
 * Tab order, routes, labels and navigation behaviour are the
 * shared [Tab] system's — pinned by ShellNavTest, unchanged.
 *
 * Code 139 (B8) six-tab fit: this shell's forms are VERTICAL
 * rails (NavigationRail at 600–839dp, WideNavigationRail at
 * 840dp+) — the six tabs stack, so width is never the
 * constraint: a rail item is the rail's own 80dp+ width with
 * the label under (or beside, wide rail) the icon, and
 * "Recommend" / "Downloads" at labelSmall (≈50dp) fit that
 * width with room. Six items × ≈64dp of rail height ≈ 384dp
 * also fits the shortest rail height these widths imply.
 *
 * Code 139 (B12) put the shared travelling-indicator
 * system in the Editorial phone bar; code 140 (Item 1a)
 * took it out again on the owner's word — at phone widths
 * EditorialShell now hosts the stock Material 3
 * NavigationBar, and this file's rail forms are unchanged:
 * stock M3 rail items (a vertical rail has no horizontal
 * travelling marker), their selection animating on the
 * aligned component MotionScheme (SharedMotionScheme,
 * built from the shared MotionSpecs), the rail's form /
 * labels governed by this face's own M3NavForm /
 * M3TabLabels knobs, as before.
 */
@Composable
internal fun M3RailShell(
    navController: NavHostController,
    snackbar: SnackbarHostState,
    appearance: AppearanceState,
    container: AppContainer,
    onPhaseNote: (String) -> Unit,
    libraryViewModel: LibraryViewModel,
    downloadsViewModel: DownloadsViewModel,
    opdsViewModel: OpdsViewModel,
    sourcesViewModel: SourcesViewModel,
    linkAddViewModel: LinkAddViewModel,
    onAddBook: () -> Unit,
    onExport: (Book, String) -> Unit,
    designState: DesignState,
    appUpdateViewModel: app.xreader.ui.update.AppUpdateViewModel,
    packViewModel: app.xreader.ui.sources.ProviderPackViewModel
) {
    val dockVisible = !shellImmersive(navController) && dockShown(navController)
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        // §2.6: the wide rail starts at Expanded (840dp), not at
        // the Large class — code 120 waited until 1200dp.
        val wideRail = maxWidth >= 840.dp
        Row(Modifier.fillMaxSize()) {
            if (dockVisible) {
                M3TabRail(
                    navController = navController,
                    sourcesViewModel = sourcesViewModel,
                    downloadsViewModel = downloadsViewModel,
                    // Patch B (gap 57): the full tri-state —
                    // ALWAYS / SELECTED_ONLY / ICONS_ONLY —
                    // reaches the rail now, not just Always.
                    tabLabels = designState.tabLabels,
                    wideRail = wideRail
                )
            }
            Box(Modifier.weight(1f)) {
                M3NavHostContent(
                    navController, container, appearance, onPhaseNote,
                    libraryViewModel, downloadsViewModel, opdsViewModel,
                    sourcesViewModel, linkAddViewModel, onAddBook, onExport,
                    appUpdateViewModel, packViewModel
                )
                SnackbarHost(
                    snackbar,
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                )
            }
        }
    }
}

/** The NavHost as both M3 shells host it: full-size, the same
 * status-bar inset the Nocturne Scaffold applied, and zero dock
 * clearance (nothing overlays the content in this design). */
@Composable
private fun M3NavHostContent(
    navController: NavHostController,
    container: AppContainer,
    appearance: AppearanceState,
    onPhaseNote: (String) -> Unit,
    libraryViewModel: LibraryViewModel,
    downloadsViewModel: DownloadsViewModel,
    opdsViewModel: OpdsViewModel,
    sourcesViewModel: SourcesViewModel,
    linkAddViewModel: LinkAddViewModel,
    onAddBook: () -> Unit,
    onExport: (Book, String) -> Unit,
    appUpdateViewModel: app.xreader.ui.update.AppUpdateViewModel,
    packViewModel: app.xreader.ui.sources.ProviderPackViewModel
) {
    CompositionLocalProvider(LocalDockClearance provides 0.dp) {
        XreaderNavHost(
            navController, container,
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.statusBars),
            appearance.reduceMotion, onPhaseNote,
            libraryViewModel, downloadsViewModel, opdsViewModel,
            sourcesViewModel, linkAddViewModel, onAddBook, onExport,
            appUpdateViewModel = appUpdateViewModel,
            packViewModel = packViewModel
        )
    }
}

/** The tab badges, shared by bar and rail — code 122 (S1,
 * audit item #1): rebound to the scratch spec's own signals.
 * Downloads carries the count of downloads in flight (queued,
 * running or paused queue items across the active groups);
 * Explore carries a plain dot while source updates are
 * pending. The Nocturne signals (the source-update COUNT on
 * Explore, the app-update dot on Profile) are NOT drawn on
 * this design's bar. */
@Composable
internal fun M3TabIcon(
    tab: Tab,
    sourcesViewModel: SourcesViewModel,
    downloadsViewModel: DownloadsViewModel
) {
    val sourcesState by sourcesViewModel.state.collectAsStateWithLifecycle()
    val downloadsState by downloadsViewModel.state.collectAsStateWithLifecycle()
    val count = if (tab == Tab.Downloads) {
        downloadsState.active.sumOf { it.activeItems.size }
    } else {
        0
    }
    val dot = tab == Tab.Browse &&
        sourcesState.keiyoushiPendingUpdateCount > 0
    BadgedBox(
        badge = {
            when {
                count > 0 -> Badge { Text(count.toString()) }
                dot -> Badge()
            }
        }
    ) {
        Icon(tab.icon, tab.label)
    }
}

/** The flexible navigation bar (A1): equal-weight items, the
 * component's own colours (indicator = secondaryContainer,
 * active label = secondary role — the library's mapping, not a
 * house one). The labels knob passes a label only where it
 * should show: always, or on the selected item only. */
@Composable
private fun M3TabRail(
    navController: NavHostController,
    sourcesViewModel: SourcesViewModel,
    downloadsViewModel: DownloadsViewModel,
    tabLabels: M3TabLabels,
    wideRail: Boolean
) {
    val selected = selectedTab(navController)
    val labelsAlways = tabLabels == M3TabLabels.ALWAYS
    // Patch B (gap 57): Icons only — no item carries a
    // label at all, picked or not.
    val iconsOnly = tabLabels == M3TabLabels.ICONS_ONLY
    if (wideRail) {
        val railState = rememberWideNavigationRailState(
            initialValue = WideNavigationRailValue.Expanded
        )
        WideNavigationRail(state = railState) {
            Tab.entries.forEach { tab ->
                val isSelected = tab == selected
                WideNavigationRailItem(
                    selected = isSelected,
                    onClick = { navigateToTab(navController, tab) },
                    icon = {
                        M3TabIcon(tab, sourcesViewModel, downloadsViewModel)
                    },
                    label = if (!iconsOnly &&
                        (labelsAlways || isSelected)
                    ) {
                        { Text(tab.label) }
                    } else {
                        null
                    },
                    railExpanded = railState.targetValue ==
                        WideNavigationRailValue.Expanded
                )
            }
        }
    } else {
        NavigationRail {
            Tab.entries.forEach { tab ->
                NavigationRailItem(
                    selected = tab == selected,
                    onClick = { navigateToTab(navController, tab) },
                    icon = {
                        M3TabIcon(tab, sourcesViewModel, downloadsViewModel)
                    },
                    label = if (iconsOnly) {
                        null
                    } else {
                        { Text(tab.label) }
                    },
                    alwaysShowLabel = labelsAlways
                )
            }
        }
    }
}

/** The shell form decision (§2.11 Navigation): the knob pins a
 * form, or Auto follows the width split the caller already made. */
internal fun m3UseRail(designState: DesignState, wideLayout: Boolean): Boolean =
    when (designState.navForm) {
        M3NavForm.RAIL -> true
        M3NavForm.BAR -> false
        M3NavForm.AUTO -> wideLayout
    }
