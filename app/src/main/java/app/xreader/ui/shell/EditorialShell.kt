package app.xreader.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RectangleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.xreader.data.db.Book
import app.xreader.data.prefs.AppearanceState
import app.xreader.data.prefs.DesignState
import app.xreader.data.prefs.M3BarStyle
import app.xreader.data.prefs.M3PillColourMode
import app.xreader.data.prefs.M3TabLabels
import app.xreader.di.AppContainer
import app.xreader.ui.downloads.DownloadsViewModel
import app.xreader.ui.library.LibraryViewModel
import app.xreader.ui.opds.OpdsViewModel
import app.xreader.ui.sources.LinkAddViewModel
import app.xreader.ui.sources.SourcesViewModel
import app.xreader.ui.theme.Contrast
import app.xreader.ui.theme.LocalDockClearance

/**
 * Code 123 (S1, the Editorial shell): the floating pill nav
 * the Paper & Sage design draws on its Library and Explore
 * pages, carried into the app as the Editorial face's shell.
 *
 * Code 141 (Item 1): the code-138 form of this shell is
 * RESTORED (it was replaced by a stock M3 bar in code
 * 140), amended for the six-tab line-up and given its own
 * knobs ([DesignState.m3BarStyle], [DesignState.m3PillColourMode],
 * [DesignState.m3PillColourArgb] — this face's own DesignPrefs
 * store, read only here):
 *
 *  - FLOATING_PILL (default, the 138 form): a pill floating
 *    with margins on all sides (12dp sides, 16dp foot), 68dp
 *    high, 28dp radius, surface-container-high ground, a
 *    small shadow. It OVERLAYS the content, so the shell
 *    provides [LocalDockClearance] of 100dp while the dock
 *    shows and scroll ends repay it. The snackbar rests
 *    directly above the pill (bottom 92dp while shown). The
 *    pill's modifier chain carries the navigation-bar inset
 *    (navigationBarsPadding, as 138) — exactly one inset
 *    application in this form.
 *  - DOCKED_BAR: the same pill-row content on a full-width
 *    Surface (radius 0, surfaceContainerHigh) pinned in the
 *    layout flow — a Column shell like code 140's structure:
 *    content Box weight 1f, bar below, [LocalDockClearance]
 *    0. The bar Surface itself carries the single
 *    navigation-bar inset (padding inside the Surface's
 *    bottom); the snackbar rests at bottom 8dp inside the
 *    content Box.
 *  - The picked item expands into a coloured pill carrying
 *    icon AND label; unpicked items are icon-only circles.
 *    Picked-pill colours: THEME → the scheme's
 *    primary/onPrimary; CUSTOM → [DesignState.m3PillColourArgb]
 *    as the ground, its on-colour black or white by
 *    [Contrast.ratio] against the ground with
 *    [Contrast.ensureContrast] as the nudge.
 *  - Six-tab geometry (plan §1b as corrected by C1): the bar
 *    is built with BoxWithConstraints; inner = maxWidth,
 *    already net of the side margins and the row's 8dp×2
 *    padding. The picked pill's natural width is derived
 *    from the label text metrics — horizontal padding
 *    12dp×2 + icon 20dp + gap 6dp + the widest tab label
 *    measured with the theme's labelMedium style via a
 *    TextMeasurer (no hardcoded total). Unpicked circle =
 *    ((inner − pillNatural) / 5) coerced to [34dp, 40dp];
 *    the picked label is single-line, ellipsised, and capped
 *    at widthIn(max = inner − 5×34dp), so the row can
 *    ellipse a label at the extreme but never overflow.
 *    Checked: 360dp/1.0 → pill ≈116dp, circles 40dp, total
 *    ≈316 ≤ 320; 360dp/1.30 → pill ≈136dp, circles 36.8dp,
 *    total 320 ≤ 320; 411dp/1.30 → total ≈336 ≤ 371.
 *  - Tab labels (honoured as 138): ICONS_ONLY makes the
 *    picked item an icon-only coloured circle. In this pill
 *    form ALWAYS and SELECTED_ONLY render identically —
 *    unpicked items are icon-only by construction, so only
 *    ICONS_ONLY changes the picked item (C4).
 *  - The Profile item carries the design's 8dp tertiary dot
 *    while Profile is not the active tab and a newer release
 *    is known (the appUpdateViewModel signal), exactly as 138.
 *  - Immersive routes hide the bar behind the same
 *    shellImmersive/dockShown gates every shell obeys.
 *
 * At rail widths (600dp+) the Editorial face takes the M3
 * family's rail shell (M3Shell.kt) dressed by the Editorial
 * theme — unchanged by this restore.
 */

/** The clearance the floating pill needs at a scroll end:
 * 68dp pill + 16dp foot margin + breathing room. */
private val EditorialDockClearance = 100.dp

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
    // Code 141 (Item 1c, C4): "Icons only" reaches the pill —
    // the picked item renders as an icon-only coloured
    // circle. The pill's native form IS Selected only
    // (picked carries the label, the rest are icon circles),
    // so Always / Selected only keep that form.
    val iconsOnly = designState.tabLabels == M3TabLabels.ICONS_ONLY
    if (designState.m3BarStyle == M3BarStyle.DOCKED_BAR) {
        // C3: in-flow form — content Box weight 1f, bar below,
        // clearance 0, snackbar bottom 8dp in the content Box.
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
                EditorialTabBar(
                    navController = navController,
                    appUpdateViewModel = appUpdateViewModel,
                    designState = designState,
                    iconsOnly = iconsOnly,
                    docked = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    } else {
        // C3: the 138 overlay form — clearance 100dp while the
        // dock shows, snackbar bottom 92dp above the pill.
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.surface)
        ) {
            CompositionLocalProvider(
                LocalDockClearance provides
                    if (dockVisible) EditorialDockClearance else 0.dp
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
                    .navigationBarsPadding()
                    .padding(bottom = if (dockVisible) 92.dp else 8.dp)
            )
            if (dockVisible) {
                EditorialTabBar(
                    navController = navController,
                    appUpdateViewModel = appUpdateViewModel,
                    designState = designState,
                    iconsOnly = iconsOnly,
                    docked = false,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 16.dp)
                )
            }
        }
    }
}

@Composable
private fun EditorialTabBar(
    navController: NavHostController,
    appUpdateViewModel: app.xreader.ui.update.AppUpdateViewModel,
    designState: DesignState,
    iconsOnly: Boolean = false,
    docked: Boolean = false,
    modifier: Modifier = Modifier
) {
    val selected = selectedTab(navController)
    val updateState by appUpdateViewModel.state.collectAsStateWithLifecycle()
    val updateAvailable = updateState.release != null

    // Picked-pill colours (Item 1c): THEME → the scheme's
    // primary pair; CUSTOM → the picked argb ground with a
    // black/white on-colour chosen by Contrast.ratio and
    // nudged by Contrast.ensureContrast. A CUSTOM mode with
    // no colour ever picked (argb 0) falls back to THEME.
    val scheme = MaterialTheme.colorScheme
    val customArgb = designState.m3PillColourArgb
    val pillGround: Color
    val pillOnGround: Color
    if (designState.m3PillColourMode == M3PillColourMode.CUSTOM &&
        customArgb != 0L
    ) {
        pillGround = Color(customArgb.toInt())
        val blackRatio = Contrast.ratio(Color.Black, pillGround)
        val whiteRatio = Contrast.ratio(Color.White, pillGround)
        val picked =
            if (blackRatio >= whiteRatio) Color.Black else Color.White
        pillOnGround = Contrast.ensureContrast(
            foreground = picked,
            background = pillGround,
            toward = picked
        )
    } else {
        pillGround = scheme.primary
        pillOnGround = scheme.onPrimary
    }

    // C1 geometry, derived honestly from the label text
    // metrics: pillNatural = horizontal padding (12dp × 2)
    // + icon (20dp) + gap (6dp) + the widest tab label,
    // measured at the theme's labelMedium style (12sp — the
    // style the pill's label is set in below) with a real
    // TextMeasurer, so the app-size fontScale is already in
    // the measured width. No hardcoded total.
    val labelStyle = MaterialTheme.typography.labelMedium
    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val widestLabel = with(density) {
        Tab.entries.maxOf { tab ->
            textMeasurer.measure(
                AnnotatedString(tab.label), labelStyle
            ).size.width.toDp()
        }
    }
    val pillNatural = 12.dp * 2 + 20.dp + 6.dp + widestLabel

    if (docked) {
        Surface(
            modifier = modifier.fillMaxWidth(),
            shape = RectangleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh
        ) {
            // C3: the Surface itself carries the single
            // navigation-bar inset — padding inside the
            // Surface's bottom, under the 68dp row.
            BoxWithConstraints(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .height(68.dp)
                    .padding(horizontal = 8.dp)
            ) {
                EditorialTabRow(
                    inner = maxWidth,
                    pillNatural = pillNatural,
                    selected = selected,
                    iconsOnly = iconsOnly,
                    pillGround = pillGround,
                    pillOnGround = pillOnGround,
                    updateAvailable = updateAvailable,
                    onTab = { navigateToTab(navController, it) }
                )
            }
        }
    } else {
        Surface(
            modifier = modifier
                .fillMaxWidth()
                .height(68.dp),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp
        ) {
            BoxWithConstraints(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp)
            ) {
                EditorialTabRow(
                    inner = maxWidth,
                    pillNatural = pillNatural,
                    selected = selected,
                    iconsOnly = iconsOnly,
                    pillGround = pillGround,
                    pillOnGround = pillOnGround,
                    updateAvailable = updateAvailable,
                    onTab = { navigateToTab(navController, it) }
                )
            }
        }
    }
}

@Composable
private fun EditorialTabRow(
    inner: Dp,
    pillNatural: Dp,
    selected: Tab,
    iconsOnly: Boolean,
    pillGround: Color,
    pillOnGround: Color,
    updateAvailable: Boolean,
    onTab: (Tab) -> Unit
) {
    // C1: unpicked circle = ((inner − pillNatural) / 5),
    // coerced to [34dp, 40dp]; the picked label is capped at
    // inner − 5×34dp so it ellipses rather than overflowing.
    val circle = ((inner - pillNatural) / 5).coerceIn(34.dp, 40.dp)
    val labelMax = inner - 34.dp * 5
    Row(
        Modifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Tab.entries.forEach { tab ->
            val isSelected = tab == selected
            if (isSelected && iconsOnly) {
                // Icons only — the picked item keeps its
                // coloured ground but drops the label,
                // matching the unpicked items' circle form.
                Box(
                    Modifier
                        .size(circle)
                        .clip(CircleShape)
                        .background(pillGround)
                        .clickable { onTab(tab) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        tab.icon, tab.label,
                        tint = pillOnGround,
                        modifier = Modifier.size(22.dp)
                    )
                }
            } else if (isSelected) {
                Row(
                    Modifier
                        .clip(CircleShape)
                        .background(pillGround)
                        .clickable { onTab(tab) }
                        .height(44.dp)
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        tab.icon, tab.label,
                        tint = pillOnGround,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        tab.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = pillOnGround,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = labelMax)
                    )
                }
            } else {
                Box(
                    Modifier
                        .size(circle)
                        .clip(CircleShape)
                        .clickable { onTab(tab) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        tab.icon, tab.label,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(22.dp)
                    )
                    // The design's Profile dot: tertiary,
                    // 8dp, at the icon's top-right — drawn
                    // while a newer release is known and
                    // Profile is not the active tab.
                    if (tab == Tab.Me && updateAvailable) {
                        Box(
                            Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 6.dp, end = 6.dp)
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    MaterialTheme.colorScheme.tertiary
                                )
                        )
                    }
                }
            }
        }
    }
}
