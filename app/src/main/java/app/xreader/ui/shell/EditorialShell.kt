package app.xreader.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import app.xreader.data.db.Book
import app.xreader.data.prefs.AppearanceState
import app.xreader.data.prefs.DesignState
import app.xreader.data.prefs.M3TabLabels
import app.xreader.di.AppContainer
import app.xreader.ui.downloads.DownloadsViewModel
import app.xreader.ui.library.LibraryViewModel
import app.xreader.ui.opds.OpdsViewModel
import app.xreader.ui.sources.LinkAddViewModel
import app.xreader.ui.sources.SourcesViewModel
import app.xreader.ui.theme.LocalDockClearance

/**
 * Code 123 (S1, the Editorial shell): the Material 3 face's
 * phone shell.
 *
 * Code 140 (Item 1a): the bottom bar is the stock Material 3
 * [NavigationBar] with [NavigationBarItem]s — the component's
 * own defaults from [MaterialTheme.colorScheme], no custom
 * colours, and no shared LibraryPrefs nav state read here.
 * The bar sits in the layout flow at the bottom of a
 * [Column]: the content fills the weighted [Box] above it,
 * so content never runs under the bar and this shell
 * provides [LocalDockClearance] of 0.dp in all cases. The
 * snackbar aligns BottomCenter inside the content Box,
 * 8.dp above its bottom edge. Labels follow this face's own
 * knob, [DesignState.tabLabels]; badges are this face's own
 * signals via [M3TabIcon]. Immersive routes hide the bar
 * behind the same shellImmersive/dockShown gates every
 * shell obeys.
 *
 * At rail widths (600dp+) the Editorial face takes the M3
 * family's rail shell (M3Shell.kt) dressed by the Editorial
 * theme. (When the Navigation form knob pins Bar, this
 * shell serves every width; the stock bar simply stretches
 * with the screen.)
 */
@Composable
internal fun EditorialPhoneShell(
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
    val selected = selectedTab(navController)
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
    ) {
        Box(Modifier.weight(1f)) {
            CompositionLocalProvider(
                LocalDockClearance provides 0.dp
            ) {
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
            SnackbarHost(
                snackbar,
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp)
            )
        }
        if (dockVisible) {
            NavigationBar {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = tab == selected,
                        onClick = { navigateToTab(navController, tab) },
                        icon = {
                            M3TabIcon(
                                tab, sourcesViewModel, downloadsViewModel
                            )
                        },
                        label = if (
                            designState.tabLabels == M3TabLabels.ICONS_ONLY
                        ) {
                            null
                        } else {
                            { Text(tab.label) }
                        },
                        alwaysShowLabel =
                            designState.tabLabels == M3TabLabels.ALWAYS
                    )
                }
            }
        }
    }
}
