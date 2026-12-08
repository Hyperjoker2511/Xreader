package app.xreader.ui.shell

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import app.xreader.data.db.Book
import app.xreader.data.library.LibraryState
import app.xreader.data.library.NavBarStyle
import app.xreader.data.library.NavIndicatorColourMode
import app.xreader.data.library.NavIndicatorStyle
import app.xreader.data.prefs.AppearanceState
import app.xreader.data.prefs.DesignState
import app.xreader.data.prefs.M3MotionChoice
import app.xreader.data.prefs.PerformancePolicy
import app.xreader.di.AppContainer
import app.xreader.ui.downloads.DownloadsViewModel
import app.xreader.ui.library.LibraryViewModel
import app.xreader.ui.opds.OpdsViewModel
import app.xreader.ui.sources.LinkAddViewModel
import app.xreader.ui.sources.SourcesViewModel
import app.xreader.ui.theme.LocalDockClearance

/**
 * Code 123 (S1, the Editorial shell): the floating pill nav
 * the Paper & Sage design draws on its Library and Explore
 * pages, carried into the app as the Editorial face's shell.
 *
 * Code 139 (B12 + B13 — transitions / nav-bar parity): the
 * bar now carries the SHARED nav-bar system, the same one
 * Nocturne's dock runs — the shared LibraryPrefs state
 * (bar style, tab labels, the 17-style travelling indicator
 * and its colour) read through the same setters, the same
 * [IndicatorHost], the same [NavBarSlotRow] / [NavSlot],
 * the same BUBBLE / WAVE overlays and NOTCH / WAVE bar
 * shapes. What stays this face's own is the MATERIAL
 * (B13's glass line): the bar is a Material 3 [Surface] —
 * surfaceContainerHigh floating, surfaceContainer docked —
 * with the Editorial form (12dp side margins, 16dp foot,
 * 68dp high, 28dp radius). No LiquidGlassSurface, no Haze
 * backdrop sampling, no Nocturne glass or dock styling
 * enters this shell. The one form that could not keep its
 * Nocturne surface is the bar itself: its glass IS the
 * banned part, so its form + motion ride an M3 surface
 * instead — every style, including the shape-carved NOTCH
 * and WAVE, renders whole in M3 materials.
 *
 * The bar OVERLAYS the content (the design's pages run
 * beneath it), so the shell provides [LocalDockClearance]
 * and scroll ends repay it. The snackbar rests directly
 * above the bar. Immersive routes hide the bar behind the
 * same shellImmersive/dockShown gates every shell obeys.
 *
 * At rail widths (600dp+) the Editorial face takes the M3
 * family's rail shell (M3Shell.kt) dressed by the Editorial
 * theme — the design draws no rail, and the family's rail
 * is its honest wide form. (When the Navigation form knob
 * pins Bar, this shell serves every width; the bar's slots
 * simply widen with the screen.)
 */

/** The clearance the floating bar needs at a scroll end:
 * 68dp bar + 16dp foot margin + breathing room. */
private val EditorialDockClearance = 100.dp

/** This face's bar height: the Editorial pill's own 68dp,
 * kept — the shared indicator geometry is computed from
 * whatever height the bar measures, exactly as Nocturne's
 * 64dp dock computes its own. */
private val M3BarHeight = 68.dp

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
    // Code 139 (B12(i)): this shell reads the EXISTING
    // shared nav-style state — the same LibraryPrefs flow
    // Nocturne's shell reads, no new keys, no parallel
    // state.
    val libraryState by container.libraryPrefs.state
        .collectAsStateWithLifecycle(initialValue = LibraryState())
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
            M3IndicatorBar(
                navController = navController,
                appearance = appearance,
                container = container,
                libraryState = libraryState,
                designState = designState,
                sourcesViewModel = sourcesViewModel,
                appUpdateViewModel = appUpdateViewModel,
                modifier = Modifier.align(Alignment.BottomCenter)
            )
        }
    }
}

/**
 * Code 139 (B12/B13): the Material 3 face's bottom bar —
 * FloatingNavBar's structure and the shared indicator
 * system, on a Material 3 surface. The geometry is
 * [NavGeometry]'s (the same pure, clamped math as the
 * dock's), the indicator is [IndicatorHost] driven by the
 * same three hoisted Animatables, the slots are
 * [NavBarSlotRow] (the dock's own row, shared verbatim),
 * and the BUBBLE / WAVE overlays are [NavIndicatorOverlays].
 * The shared state it reads: [LibraryState.navBarStyle]
 * (Floating pill / Docked bar — the docked form is full
 * width, square, surfaceContainer), [LibraryState.tabLabelStyle],
 * [LibraryState.navIndicatorStyle] and the indicator
 * colour pair. Motion governance is this face's own: the
 * Appearance reduce-motion switch ORs with the M3 motion
 * choice's REDUCED pick — the same join the NavHost makes
 * — and the perf tier resolves through the same
 * PerformancePolicy call the dock makes, so a style
 * degrades identically in both faces.
 */
@Composable
private fun M3IndicatorBar(
    navController: NavHostController,
    appearance: AppearanceState,
    container: AppContainer,
    libraryState: LibraryState,
    designState: DesignState,
    sourcesViewModel: SourcesViewModel,
    appUpdateViewModel: app.xreader.ui.update.AppUpdateViewModel,
    modifier: Modifier = Modifier
) {
    val selected = selectedTab(navController)
    val sourcesState by sourcesViewModel.state
        .collectAsStateWithLifecycle()
    val updateState by appUpdateViewModel.state
        .collectAsStateWithLifecycle()

    val density = LocalDensity.current
    var barWidthPx by remember { mutableIntStateOf(0) }
    val barHeightPx = with(density) { M3BarHeight.roundToPx() }
    val hInsetPx = with(density) { 6.dp.roundToPx() }
    val vInsetPx = with(density) { 6.dp.roundToPx() }
    val itemCount = Tab.entries.size
    val selectedIndex = Tab.entries.indexOf(selected)

    val pillWidth = NavGeometry.pillWidthPx(barWidthPx, itemCount, hInsetPx)
    val pillHeight = NavGeometry.pillHeightPx(barHeightPx, vInsetPx)
    val targetX = NavGeometry.pillTargetXPx(
        barWidthPx, itemCount, selectedIndex, hInsetPx
    )
    val pillY = NavGeometry.pillTargetYPx(barHeightPx, vInsetPx)

    val docked = libraryState.navBarStyle == NavBarStyle.DOCKED_BAR
    val perfTier = PerformancePolicy.resolve(
        appearance.performanceMode, container.totalRamMb(),
        appearance.coverGlow
    ).tier
    val reduceMotion = appearance.reduceMotion ||
        designState.motionChoice == M3MotionChoice.REDUCED
    val effectiveIndicator = NavIndicatorLogic.effectiveStyle(
        libraryState.navIndicatorStyle, perfTier, reduceMotion
    )
    val indicatorColour = if (
        libraryState.navIndicatorColourMode ==
        NavIndicatorColourMode.CUSTOM
    ) {
        Color(libraryState.navIndicatorColourArgb.toInt())
    } else {
        MaterialTheme.colorScheme.primary
    }
    val onIndicatorColour = Color(
        NavIndicatorLogic.onIndicatorArgb(
            NavIndicatorLogic.resolveIndicatorArgb(
                libraryState.navIndicatorColourMode,
                libraryState.navIndicatorColourArgb,
                indicatorColour.toArgb().toLong() and 0xFFFFFFFFL
            )
        ).toInt()
    )
    val indicatorTravel = remember { Animatable(0f) }
    val indicatorLeadEdge = remember { Animatable(0f) }
    val indicatorTrailEdge = remember { Animatable(0f) }
    // NOTCH and WAVE carve the bar's own top edge — the
    // shape governs the M3 surface's fill and clip exactly
    // as it governs the dock's glass (one shape, one travel
    // value; the material under it is this face's own).
    val barShape: Shape = when {
        effectiveIndicator == NavIndicatorStyle.NOTCH ->
            NotchBarShape(
                centreX = { indicatorTravel.value },
                slotWidthPx = { pillWidth.toFloat() },
                docked = docked
            )
        effectiveIndicator == NavIndicatorStyle.WAVE ->
            WaveBarShape(
                centreX = { indicatorTravel.value },
                pitchPx = {
                    NavGeometry.slotWidthPx(barWidthPx, itemCount)
                        .toFloat()
                },
                docked = docked
            )
        docked -> RoundedCornerShape(0.dp)
        else -> RoundedCornerShape(28.dp)
    }
    Box(
        modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(
                start = if (docked) 0.dp else 12.dp,
                end = if (docked) 0.dp else 12.dp,
                bottom = if (docked) 0.dp else 16.dp
            )
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(M3BarHeight),
            shape = barShape,
            color = if (docked) {
                MaterialTheme.colorScheme.surfaceContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
            shadowElevation = if (docked) 0.dp else 6.dp
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { barWidthPx = it.width }
            ) {
                if (pillWidth > 0 && pillHeight > 0) {
                    IndicatorHost(
                        style = libraryState.navIndicatorStyle,
                        colour = indicatorColour,
                        targetCentreX = targetX + pillWidth / 2f,
                        slotWidthPx = pillWidth.toFloat(),
                        topPx = pillY.toFloat(),
                        heightPx = pillHeight.toFloat(),
                        travel = indicatorTravel,
                        leadEdge = indicatorLeadEdge,
                        trailEdge = indicatorTrailEdge,
                        perfTier = perfTier,
                        reduceMotion = reduceMotion,
                        slotCount = itemCount,
                        slotPitchPx = NavGeometry.slotWidthPx(
                            barWidthPx, itemCount
                        ).toFloat(),
                        firstSlotCentreX = NavGeometry.slotWidthPx(
                            barWidthPx, itemCount
                        ) / 2f,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                NavBarSlotRow(
                    selected = selected,
                    onSelect = { tab ->
                        navigateToTab(navController, tab)
                    },
                    labelStyle = libraryState.tabLabelStyle,
                    effectiveIndicator = effectiveIndicator,
                    indicatorColour = indicatorColour,
                    onIndicatorColour = onIndicatorColour,
                    reduceMotion = reduceMotion,
                    perfTier = perfTier,
                    barWidthPx = barWidthPx,
                    pillWidth = pillWidth,
                    indicatorTravel = indicatorTravel,
                    indicatorLeadEdge = indicatorLeadEdge,
                    indicatorTrailEdge = indicatorTrailEdge,
                    exploreBadgeCount =
                        sourcesState.keiyoushiPendingUpdateCount,
                    updateAvailable = updateState.release != null
                )
            }
        }
        NavIndicatorOverlays(
            selected = selected,
            effectiveIndicator = effectiveIndicator,
            pillWidth = pillWidth,
            barHeight = M3BarHeight,
            barHeightPx = barHeightPx,
            barWidthPx = barWidthPx,
            itemCount = itemCount,
            docked = docked,
            indicatorTravel = indicatorTravel,
            indicatorColour = indicatorColour,
            onIndicatorColour = onIndicatorColour,
            perfTier = perfTier
        )
    }
}
