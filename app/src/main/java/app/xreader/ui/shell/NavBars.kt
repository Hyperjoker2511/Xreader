// Code map: Bottom navigation bars (split from MainScaffold.kt, verbatim move).
// Owns floating bar, rail, slots and indicator overlays. Labelled tabs stay visible.
// Behaviour-preserving cleanup only — see CODEMAP.md and CONSTRAINTS.md.
package app.xreader.ui.shell

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.glance.appwidget.updateAll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.xreader.core.motion.fadeTween
import app.xreader.core.motion.pressBounce
import app.xreader.core.motion.segmentColorSpec
import app.xreader.core.motion.stackEnter
import app.xreader.core.motion.stackExit
import app.xreader.core.motion.stackPopEnter
import app.xreader.core.motion.stackPopExit
import app.xreader.core.motion.tabEnter
import app.xreader.core.motion.tabExit
import app.xreader.core.motion.specFor
import app.xreader.core.motion.toSpec
import app.xreader.core.motion.SpringMotionEngine
import app.xreader.data.db.Book
import app.xreader.data.extension.player.PlayerChallengeBridge
import app.xreader.data.prefs.AppearanceState
import app.xreader.data.prefs.settingsDataStore
import app.xreader.di.AppContainer
import app.xreader.ui.book.BookDetailScreen
import app.xreader.ui.book.BookDetailViewModel
import app.xreader.ui.common.XreaderPrimaryButton
import app.xreader.ui.downloads.BookDownloads
import app.xreader.ui.downloads.DownloadsScreen
import app.xreader.ui.downloads.DownloadsViewModel
import app.xreader.ui.library.LibraryScreen
import app.xreader.ui.library.LibraryViewModel
import app.xreader.ui.more.AboutScreen
import app.xreader.ui.more.LabsScreen
import app.xreader.ui.more.MoreScreen
import app.xreader.ui.opds.BrowseScreen
import app.xreader.ui.opds.OpdsCatalogScreen
import app.xreader.ui.opds.OpdsViewModel
import app.xreader.ui.reader.ReaderScreen
import app.xreader.ui.reader.ReaderViewModel
import app.xreader.ui.sources.AddFromLinkScreen
import app.xreader.ui.sources.GlobalSearchViewModel
import app.xreader.ui.sources.ExtensionDetailScreen
import app.xreader.ui.sources.ExtensionDetailViewModel
import app.xreader.ui.sources.LinkAddViewModel
import app.xreader.ui.sources.LoginMode
import app.xreader.ui.sources.LoginScreen
import app.xreader.ui.sources.ProviderPackViewModel
import app.xreader.ui.sources.SourceCatalogScreen
import app.xreader.ui.sources.SourceCatalogViewModel
import app.xreader.ui.sources.SourcesScreen
import app.xreader.ui.sources.SourcesViewModel
import app.xreader.ui.common.frostedGlass
import app.xreader.ui.theme.DeepSpace
import app.xreader.ui.theme.ElectricPurple
import app.xreader.ui.theme.LiquidGlassSurface
import app.xreader.ui.theme.LocalDockClearance
import app.xreader.ui.theme.LocalGlassSettings
import app.xreader.ui.theme.LocalDesignState
import app.xreader.ui.theme.LocalHazeState
import app.xreader.ui.theme.NeonPurple
import app.xreader.ui.theme.SettingsM3Theme
import app.xreader.ui.theme.VibrantCyan
import app.xreader.ui.theme.dockOverlayClearance
import androidx.compose.foundation.background
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import dev.chrisbanes.haze.hazeSource
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlin.math.roundToInt


@Composable
internal fun FloatingNavBar(
    selected: Tab,
    reduceMotion: Boolean,
    onSelect: (Tab) -> Unit,
    appearance: AppearanceState,
    container: AppContainer,
    barStyle: app.xreader.data.library.NavBarStyle =
        app.xreader.data.library.NavBarStyle.FLOATING_PILL,
    labelStyle: app.xreader.data.library.TabLabelStyle =
        app.xreader.data.library.TabLabelStyle.ALWAYS,
    /** Nav-bar styles (v1.6.2): the user's indicator style and
     * colour choice, from the same LibraryState the bar style
     * rides. Defaults are the shipped look (GOOEY, theme). */
    indicatorStyle: app.xreader.data.library.NavIndicatorStyle =
        app.xreader.data.library.NavIndicatorStyle.GOOEY,
    indicatorColourMode: app.xreader.data.library.NavIndicatorColourMode =
        app.xreader.data.library.NavIndicatorColourMode.THEME,
    indicatorColourArgb: Long =
        app.xreader.data.library.DEFAULT_NAV_INDICATOR_ARGB,
    /** v1.5.39 (item 4): pending manga-source updates,
     * badged numerically on the Explore tab (0 = no badge). */
    exploreBadgeCount: Int = 0,
    /** v1.7 Patch 1 (item 4): a newer release known — the
     * Profile tab's badge (see [tabBadgeCount]). */
    updateAvailable: Boolean = false
) {
    val density = LocalDensity.current
    var barWidthPx by remember { mutableIntStateOf(0) }
    val barHeightPx = with(density) { BarHeight.roundToPx() }
    val hInsetPx = with(density) { 6.dp.roundToPx() }
    val vInsetPx = with(density) { 6.dp.roundToPx() }
    val itemCount = Tab.entries.size
    val selectedIndex = Tab.entries.indexOf(selected)

    val pillWidth = NavGeometry.pillWidthPx(barWidthPx, itemCount, hInsetPx)
    val pillHeight = NavGeometry.pillHeightPx(barHeightPx, vInsetPx)
    val targetX = NavGeometry.pillTargetXPx(barWidthPx, itemCount, selectedIndex, hInsetPx)
    val pillY = NavGeometry.pillTargetYPx(barHeightPx, vInsetPx)

    val docked = barStyle == app.xreader.data.library.NavBarStyle.DOCKED_BAR
    // Liquid Glass, piece 3 (Dock Glass): the bar is a piece-2
    // LiquidGlassSurface in the tier piece 1 resolves for the
    // user's glass choice on THIS device — LIQUID only when the
    // API 33+ / FULL-tier gate is earned, otherwise the shipped
    // frosted rule, then tinted. The perf tier is the app's
    // existing mode-aware resolution (PerformancePolicy.resolve,
    // the same call AppContainer and the readers use), so a
    // SMOOTH performance choice never earns the shader leg.
    val ramMb = container.totalRamMb()
    // Piece 4 (Gooey Nav): the resolved tier is hoisted — the gooey
    // indicator below consumes the SAME value, so the melt's
    // MINIMAL-tier instant fallback can never disagree with the
    // glass tier the surface resolved.
    val perfTier = app.xreader.data.prefs.PerformancePolicy.resolve(
        appearance.performanceMode, ramMb, appearance.coverGlow
    ).tier
    val dockTier = app.xreader.data.prefs.resolveGlassTier(
        choice = appearance.glassStyle,
        sdkInt = android.os.Build.VERSION.SDK_INT,
        totalRamMb = ramMb,
        perfTier = perfTier
    )
    // Nav-bar styles (v1.6.2): the indicator's resolved form on
    // THIS device — the requested style after the tier /
    // reduced-motion degradation (NavIndicatorLogic), the
    // colour after the THEME / CUSTOM resolution, and the
    // on-indicator colour by luminance. The shared travel
    // Animatable is the centre-x the travelling styles, the
    // NOTCH shape and the BUBBLE overlay all read; the host
    // inside the bar drives it.
    val effectiveIndicator = NavIndicatorLogic.effectiveStyle(
        indicatorStyle, perfTier, reduceMotion
    )
    val indicatorColour = if (
        indicatorColourMode ==
        app.xreader.data.library.NavIndicatorColourMode.CUSTOM
    ) {
        Color(indicatorColourArgb.toInt())
    } else {
        MaterialTheme.colorScheme.primary
    }
    val onIndicatorColour = Color(
        NavIndicatorLogic.onIndicatorArgb(
            NavIndicatorLogic.resolveIndicatorArgb(
                indicatorColourMode,
                indicatorColourArgb,
                indicatorColour.toArgb().toLong() and 0xFFFFFFFFL
            )
        ).toInt()
    )
    val indicatorTravel = remember { Animatable(0f) }
    // The stretch engine's edges, hoisted beside the travel
    // (travel-choreography round, SPEC-NAV-TRAVEL-WAVE-
    // 2026-11-16 §B.1): the host drives them, and the slots'
    // label coverage below reads them — one travel system,
    // never a second Animatable shadowing it.
    val indicatorLeadEdge = remember { Animatable(0f) }
    val indicatorTrailEdge = remember { Animatable(0f) }
    val barShape: androidx.compose.ui.graphics.Shape =
        if (effectiveIndicator ==
            app.xreader.data.library.NavIndicatorStyle.NOTCH
        ) {
            NotchBarShape(
                centreX = { indicatorTravel.value },
                slotWidthPx = { pillWidth.toFloat() },
                docked = docked
            )
        } else if (effectiveIndicator ==
            app.xreader.data.library.NavIndicatorStyle.WAVE
        ) {
            // WAVE (§C): the bar's shape IS the waved outline —
            // one shape governs the fill, the glass and the
            // clip, the notch's lesson. The dip's centre reads
            // the same travel value the circle overlay reads.
            WaveBarShape(
                centreX = { indicatorTravel.value },
                pitchPx = {
                    NavGeometry.slotWidthPx(barWidthPx, itemCount)
                        .toFloat()
                },
                docked = docked
            )
        } else if (docked) {
            RoundedCornerShape(0.dp)
        } else {
            RoundedCornerShape(50)
        }
    Box(
        Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            // v1.0.6.2 (F7 lift): the floating pill floats the
            // shared extra amount above the navigation inset —
            // the same height language as the reader's bottom bar.
            .padding(
                start = if (docked) 0.dp else 16.dp,
                end = if (docked) 0.dp else 16.dp,
                top = if (docked) 0.dp else 10.dp,
                bottom = if (docked) {
                    0.dp
                } else {
                    10.dp + app.xreader.ui.theme.FloatingChromeLift
                }
            )
    ) {
        // The glass shape IS the pill: this outer Box stays
        // transparent and the surface draws nothing outside its
        // own bounds — no band or backing around the bar.
        LiquidGlassSurface(
            shape = barShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(BarHeight),
            tier = dockTier,
            // Glass blueprint: identity follows the user's CHOICE
            // (capability follows dockTier, as resolved above);
            // on the LIQUID tier the dock's fill is 0.48, not the
            // card plan's 0.62 — the covers scrolling under the
            // bar must visibly show through (the owner's dock
            // complaint), and the scrim below keeps icons readable
            // at that lighter fill. v1.7 Patch 1 (item 3d): the
            // plain TINTED tier gets the same 0.48 — its base is
            // a see-through tint now, not the opaque slab it
            // was. The dock keeps sampling the backdrop
            // (sampleBackdrop default): it floats over real
            // scrolling content, where blur is real.
            style = appearance.glassStyle,
            fillAlphaOverride = dockFillAlphaOverride(dockTier)
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .onSizeChanged { barWidthPx = it.width }
            ) {
                if (dockTier == app.xreader.data.prefs.GlassTier.LIQUID) {
                    // Scrim behind the icons (blueprint, LIQUID
                    // tier only): black 0.18 filling the pill,
                    // inside the surface's clip — no shape of its
                    // own, no band outside the pill.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.18f))
                    )
                }
                if (pillWidth > 0 && pillHeight > 0) {
                    // Liquid Glass, piece 4 (Gooey Nav) → nav-bar
                    // styles (v1.6.2) → the nav engine round: the
                    // IndicatorHost dispatches on the user's style
                    // where the direct GooeyIndicator call used to
                    // sit — GOOEY is still the default, now drawn
                    // as the host's two-edge stretched pill. Drawn
                    // first inside the bar's content box so the
                    // slots sit above it. The tint is the resolved
                    // indicator colour: the theme's primary under
                    // THEME (exactly what the old pill used), the
                    // user's exact colour under CUSTOM.
                    IndicatorHost(
                        style = indicatorStyle,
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
                    onSelect = onSelect,
                    labelStyle = labelStyle,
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
                    exploreBadgeCount = exploreBadgeCount,
                    updateAvailable = updateAvailable
                )
            }
        }
        NavIndicatorOverlays(
            selected = selected,
            effectiveIndicator = effectiveIndicator,
            pillWidth = pillWidth,
            barHeight = BarHeight,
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

/**
 * Code 139 (B12): the nav bar's slot row — the slots, their
 * EXPANDING weight trade, and each slot's label coverage read
 * off the ONE travel system — extracted verbatim from
 * [FloatingNavBar] so the Material 3 face's bar
 * (EditorialShell's M3IndicatorBar) renders through the SAME
 * slots, the SAME coverage math and the SAME [NavSlot] as
 * Nocturne's dock. One road: a fix here lands in both faces'
 * bars at once. The bar's SURFACE stays each caller's own —
 * Nocturne passes its glass dock's content box, M3 its
 * Material 3 surface (B13: no glass crosses into M3).
 */
@Composable
internal fun NavBarSlotRow(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    labelStyle: app.xreader.data.library.TabLabelStyle,
    effectiveIndicator: app.xreader.data.library.NavIndicatorStyle,
    indicatorColour: Color,
    onIndicatorColour: Color,
    reduceMotion: Boolean,
    perfTier: app.xreader.data.prefs.PerfTier,
    barWidthPx: Int,
    pillWidth: Int,
    indicatorTravel: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    indicatorLeadEdge: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    indicatorTrailEdge: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    exploreBadgeCount: Int,
    updateAvailable: Boolean
) {
    val itemCount = Tab.entries.size
    Row(Modifier.fillMaxSize()) {
        Tab.entries.forEachIndexed { index, tab ->
            // Nav engine round §2: under EXPANDING the
            // slots trade width — the selected slot
            // widens on the weight spring while the
            // bar itself keeps its size. The weight is
            // held as a State (travel-choreography
            // round, SPEC-NAV-TRAVEL-WAVE-2026-11-16
            // §B.1) so the slot's label coverage can
            // read the live value mid-flight.
            val weightState = if (effectiveIndicator ==
                app.xreader.data.library.NavIndicatorStyle.EXPANDING
            ) {
                expandingSlotWeightState(
                    selected = tab == selected,
                    perfTier = perfTier,
                    reduceMotion = reduceMotion
                )
            } else {
                null
            }
            val slotWeight = weightState?.value ?: 1f
            // §B.1 label coverage: how much of THIS
            // slot the marker currently covers, as a
            // pure function of the ONE travel system
            // — the stretch edges for GOOEY / WORM,
            // the shared centre for every other
            // travelling style, EXPANDING's own
            // weight for EXPANDING. The lambda reads
            // animation values only when invoked,
            // and NavSlot invokes it in the layout /
            // draw phases, so travel frames never
            // recompose the slots (§B.4). PLAIN has
            // no travelling marker: null — its label
            // follows `selected` directly, as it
            // always has (PLAIN is also reduced
            // motion's rest, whose behaviour §A
            // leaves unchanged).
            val slotCoverage: (() -> Float)? = when {
                weightState != null -> {
                    val ws = weightState
                    {
                        ((ws.value - 1f) /
                            (NavIndicatorLogic
                                .EXPANDING_SELECTED_WEIGHT - 1f))
                            .coerceIn(0f, 1f)
                    }
                }
                effectiveIndicator ==
                    app.xreader.data.library
                        .NavIndicatorStyle.PLAIN -> null
                effectiveIndicator ==
                    app.xreader.data.library
                        .NavIndicatorStyle.GOOEY ||
                    effectiveIndicator ==
                    app.xreader.data.library
                        .NavIndicatorStyle.WORM -> {
                    {
                        val pitch = NavGeometry
                            .slotWidthPx(barWidthPx, itemCount)
                            .toFloat()
                        // The lead edge is whichever
                        // side faces the target, so
                        // the span is ordered here.
                        NavIndicatorLogic.slotCoverage(
                            markerLeftPx = minOf(
                                indicatorLeadEdge.value,
                                indicatorTrailEdge.value
                            ),
                            markerRightPx = maxOf(
                                indicatorLeadEdge.value,
                                indicatorTrailEdge.value
                            ),
                            slotLeftPx = index * pitch,
                            slotRightPx = (index + 1) * pitch,
                            restWidthPx = pillWidth.toFloat()
                        )
                    }
                }
                else -> {
                    {
                        val pitch = NavGeometry
                            .slotWidthPx(barWidthPx, itemCount)
                            .toFloat()
                        NavIndicatorLogic.slotCoverage(
                            markerLeftPx =
                                indicatorTravel.value -
                                    pitch / 2f,
                            markerRightPx =
                                indicatorTravel.value +
                                    pitch / 2f,
                            slotLeftPx = index * pitch,
                            slotRightPx = (index + 1) * pitch,
                            restWidthPx = pitch
                        )
                    }
                }
            }
            NavSlot(
                tab = tab,
                selected = tab == selected,
                onClick = { onSelect(tab) },
                modifier = Modifier
                    .weight(slotWeight)
                    .fillMaxHeight(),
                labelStyle = labelStyle,
                indicatorStyle = effectiveIndicator,
                indicatorColour = indicatorColour,
                onIndicatorColour = onIndicatorColour,
                reduceMotion = reduceMotion,
                labelCoverage = slotCoverage,
                badgeCount = tabBadgeCount(
                    tab, exploreBadgeCount, updateAvailable
                )
            )
        }
    }
}

/**
 * Code 139 (B12): the two indicator overlays that must escape
 * the bar surface's clip — BUBBLE's proud disc and WAVE's
 * cradled circle — extracted verbatim from [FloatingNavBar]
 * so the Material 3 bar draws the same overlays over its own
 * surface. [barHeight] is the calling bar's height (the
 * overlay wrappers share the bar's exact bounds).
 */
@Composable
internal fun NavIndicatorOverlays(
    selected: Tab,
    effectiveIndicator: app.xreader.data.library.NavIndicatorStyle,
    pillWidth: Int,
    barHeight: androidx.compose.ui.unit.Dp,
    barHeightPx: Int,
    barWidthPx: Int,
    itemCount: Int,
    docked: Boolean,
    indicatorTravel: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    indicatorColour: Color,
    onIndicatorColour: Color,
    perfTier: app.xreader.data.prefs.PerfTier
) {
    // Nav-bar styles (v1.6.2): the BUBBLE rides proud of the
    // bar's top edge — outside the surface, whose clip would
    // cut it — in an overlay sharing the bar's exact bounds,
    // extended BubbleProud above it. Drawn after the surface
    // (above it); nothing in the overlay is interactive, so
    // touches fall through to the bar and the page.
    if (effectiveIndicator ==
        app.xreader.data.library.NavIndicatorStyle.BUBBLE &&
        pillWidth > 0
    ) {
        // The wrapper is exactly the bar's height, so the
        // overlay's proud part costs no layout — it simply
        // draws above the wrapper's bounds (unclipped).
        Box(
            Modifier
                .fillMaxWidth()
                .height(barHeight)
        ) {
            BubbleIndicatorOverlay(
                travel = indicatorTravel,
                icon = selected.icon,
                colour = indicatorColour,
                onColour = onIndicatorColour,
                showScrim = NavIndicatorLogic.bubbleShowsScrim(
                    effectiveIndicator, perfTier
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight + BubbleProud)
                    .offset(y = -BubbleProud)
            )
        }
    }
    // WAVE (travel-choreography round §C): the circle
    // rides in the dip OUTSIDE the surface, whose shape
    // clip would cut its crown — the bubble's split, with
    // no proud offset: the overlay shares the bar's exact
    // bounds, and the dip in the surface's own shape is
    // carved around the same travel value, so the circle
    // and the dip can never decouple.
    if (effectiveIndicator ==
        app.xreader.data.library.NavIndicatorStyle.WAVE &&
        pillWidth > 0
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(barHeight)
        ) {
            WaveIndicatorOverlay(
                travel = indicatorTravel,
                icon = selected.icon,
                colour = indicatorColour,
                onColour = onIndicatorColour,
                slotPitchPx = NavGeometry.slotWidthPx(
                    barWidthPx, itemCount
                ).toFloat(),
                barWidthPx = barWidthPx.toFloat(),
                barHeightPx = barHeightPx.toFloat(),
                docked = docked,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight)
            )
        }
    }
}

/** v1.7 Patch 1 (item 4): the dock badge per tab — the
 * EXISTING badge system, extended, not a new channel. The
 * Explore tab keeps its pending manga-source update count;
 * the Profile tab (where Updates & about lives) shows 1
 * while a newer release is known, 0 once it is installed
 * or dismissed. Pure so the mapping is pinned by test
 * (Patch1UpdateBadgeTest). */
internal fun tabBadgeCount(
    tab: Tab,
    exploreBadgeCount: Int,
    updateAvailable: Boolean
): Int = when (tab) {
    Tab.Browse -> exploreBadgeCount
    Tab.Me -> if (updateAvailable) 1 else 0
    else -> 0
}

/** The tablet left rail: fixed width, fixed-height slots stacked from the
 * top, "+ Add a book" pinned at the base (DESIGN.md). The pill's rect is
 * [NavGeometry] rail math over the deterministic slots region. */
@Composable
internal fun NavRail(
    selected: Tab,
    reduceMotion: Boolean,
    onSelect: (Tab) -> Unit,
    onAddBook: () -> Unit,
    labelStyle: app.xreader.data.library.TabLabelStyle =
        app.xreader.data.library.TabLabelStyle.ALWAYS,
    /** v1.5.39 (item 4): see [FloatingNavBar]. */
    exploreBadgeCount: Int = 0,
    /** v1.7 Patch 1 (item 4): a newer release known — the
     * Profile tab's badge (see [tabBadgeCount]). */
    updateAvailable: Boolean = false
) {
    val glass = LocalGlassSettings.current
    val density = LocalDensity.current
    val itemCount = Tab.entries.size
    val slotPx = with(density) { RailSlotHeight.roundToPx() }
    val railWidthPx = with(density) { RailWidth.roundToPx() }
    val slotsHeightPx = slotPx * itemCount
    val hInsetPx = with(density) { 10.dp.roundToPx() }
    val vInsetPx = with(density) { 8.dp.roundToPx() }
    val selectedIndex = Tab.entries.indexOf(selected)

    val pillWidth = NavGeometry.pillWidthRailPx(railWidthPx, hInsetPx)
    val pillHeight = NavGeometry.pillHeightRailPx(slotsHeightPx, itemCount, vInsetPx)
    val targetY = NavGeometry.pillTargetYRailPx(slotsHeightPx, itemCount, selectedIndex, vInsetPx)
    val animatedY by animateFloatAsState(
        targetValue = targetY.toFloat(),
        animationSpec = if (reduceMotion) {
            androidx.compose.animation.core.snap()
        } else {
            specFor(SpringMotionEngine.Spatial, SpringMotionEngine.MassClass.Light)
        },
        label = "railPillY"
    )
    val pillY = NavGeometry.clampPillYPx(animatedY, slotsHeightPx, pillHeight)
    val pillX = NavGeometry.pillTargetXRailPx(railWidthPx, hInsetPx)

    Surface(
        color = glass.glassSurface(MaterialTheme.colorScheme.surface),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        shadowElevation = glass.cardElevation,
        modifier = Modifier
            .width(RailWidth)
            .fillMaxHeight()
            .frostedGlass(glass, MaterialTheme.colorScheme.surface)
    ) {
        Column(
            Modifier
                .fillMaxHeight()
                .statusBarsPadding()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(Modifier.width(RailWidth).height(RailSlotHeight * itemCount)) {
                if (pillWidth > 0 && pillHeight > 0) {
                    Box(
                        Modifier
                            .offset { IntOffset(pillX, pillY.roundToInt()) }
                            .size(
                                width = with(density) { pillWidth.toDp() },
                                height = with(density) { pillHeight.toDp() }
                            )
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.fillMaxSize()
                        ) {}
                    }
                }
                Column {
                    Tab.entries.forEach { tab ->
                        NavSlot(
                            tab = tab,
                            selected = tab == selected,
                            onClick = { onSelect(tab) },
                            modifier = Modifier
                                .width(RailWidth)
                                .height(RailSlotHeight),
                            labelStyle = labelStyle,
                            reduceMotion = reduceMotion,
                            badgeCount = tabBadgeCount(
                                tab, exploreBadgeCount, updateAvailable
                            )
                        )
                    }
                }
            }
            Spacer(Modifier.weight(1f))
            XreaderPrimaryButton(
                text = "+ Add a book",
                onClick = onAddBook,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
        }
    }
}

@Composable
internal fun NavSlot(
    tab: Tab,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    labelStyle: app.xreader.data.library.TabLabelStyle =
        app.xreader.data.library.TabLabelStyle.ALWAYS,
    /** Nav-bar styles (v1.6.2): the EFFECTIVE indicator style
     * and its resolved colours, passed by the dock. Null (the
     * tablet rail, which keeps its own pill) = the legacy
     * behaviour: the selected slot takes onPrimary. */
    indicatorStyle: app.xreader.data.library.NavIndicatorStyle? = null,
    indicatorColour: Color = Color.Unspecified,
    onIndicatorColour: Color = Color.Unspecified,
    reduceMotion: Boolean = false,
    /** Travel-choreography round (SPEC-NAV-TRAVEL-WAVE-
     * 2026-11-16 §B.1): the marker's CURRENT coverage of this
     * slot, 0..1 — the label's opacity (and FLASHY's swap,
     * EXPANDING's pill) are pure functions of it, read in the
     * layout / draw phases so travel frames never recompose
     * the slot (§B.4). Null = no travelling marker (PLAIN —
     * also reduced motion's rest — and the tablet rail): the
     * label follows [selected] directly, as it always has. */
    labelCoverage: (() -> Float)? = null,
    /** v1.5.39 (item 4): a numeric badge over the icon
     * (the Explore tab's pending source updates; 0 = none). */
    badgeCount: Int = 0
) {
    val interaction = remember { MutableInteractionSource() }
    // Nav-bar styles (v1.6.2): icon and label colours are
    // COUPLED to the indicator — they ease to the style's
    // accent as the indicator arrives (the segmentColorSpec
    // 200 ms ease) instead of snapping at the tap. Which accent
    // each takes is NavIndicatorLogic's pure decision (filled
    // styles put the icon ON the indicator; NOTCH / GLOW tint
    // it with the indicator colour; the label always sits on
    // the bar). Under reduced motion the colours snap with
    // everything else.
    val styled = indicatorStyle != null
    val inactive = MaterialTheme.colorScheme.onSurfaceVariant
    val indicatorArgb = indicatorColour.toArgb().toLong() and 0xFFFFFFFFL
    val onIndicatorArgb = onIndicatorColour.toArgb().toLong() and 0xFFFFFFFFL
    val iconTarget = when {
        !selected -> inactive
        !styled -> MaterialTheme.colorScheme.onPrimary
        else -> Color(
            NavIndicatorLogic.navIconArgb(
                indicatorStyle!!, indicatorArgb, onIndicatorArgb
            ).toInt()
        )
    }
    val labelTarget = when {
        !selected -> inactive
        !styled -> MaterialTheme.colorScheme.onPrimary
        else -> Color(
            NavIndicatorLogic.navLabelArgb(
                indicatorStyle!!, indicatorArgb, onIndicatorArgb
            ).toInt()
        )
    }
    val colourSpec = if (reduceMotion) {
        androidx.compose.animation.core.snap<Color>()
    } else {
        segmentColorSpec()
    }
    val iconTint by animateColorAsState(
        targetValue = iconTarget,
        animationSpec = colourSpec,
        label = "navSlotIconTint"
    )
    val labelColour by animateColorAsState(
        targetValue = labelTarget,
        animationSpec = colourSpec,
        label = "navSlotLabelColour"
    )
    // The rise (BUBBLE / NOTCH): the selected icon lifts
    // toward the bubble / into the scoop as the indicator
    // arrives, on the Spatial spring; every other style keeps
    // the icon on the baseline.
    val rise by animateDpAsState(
        targetValue = when {
            !selected || !styled -> 0.dp
            indicatorStyle ==
                app.xreader.data.library.NavIndicatorStyle.BUBBLE -> (-4).dp
            indicatorStyle ==
                app.xreader.data.library.NavIndicatorStyle.NOTCH -> (-6).dp
            else -> 0.dp
        },
        animationSpec = if (reduceMotion) {
            androidx.compose.animation.core.snap()
        } else {
            SpringMotionEngine.Spatial.toSpec()
        },
        label = "navSlotRise"
    )
    // LENS (nav engine round §2): the selected icon is
    // magnified 1.12× under the lens — the magnification the
    // lens's name promises, drawn here because the lens shape
    // itself is only translucent.
    val lensScale by animateFloatAsState(
        targetValue = if (styled && selected && indicatorStyle ==
            app.xreader.data.library.NavIndicatorStyle.LENS
        ) {
            1.12f
        } else {
            1f
        },
        animationSpec = if (reduceMotion) {
            androidx.compose.animation.core.snap()
        } else {
            SpringMotionEngine.Spatial.toSpec()
        },
        label = "navSlotLensScale"
    )
    // FLASHY (nav engine round §2; travel-choreography round,
    // SPEC-NAV-TRAVEL-WAVE-2026-11-16 §B.1): the icon/label
    // swap's progress IS this slot's label coverage — the
    // label slides into the icon's place exactly as the marker
    // comes to cover the slot and slides back as it leaves, on
    // the marker's own clock, not an independent tween (the
    // 260 ms flashySwapSpec is retired with this change). The
    // value is read in the offset lambda below (layout phase),
    // so the swap never recomposes the slot per travel frame.
    // Without a coverage source it rests on `selected` — the
    // dock always passes one (under reduced motion the host
    // degrades FLASHY to PLAIN before the slot ever sees it).
    val flashyProgress: () -> Float =
        labelCoverage ?: { if (selected) 1f else 0f }
    // Under BUBBLE the selected icon rides in the disc, under
    // WAVE in the circle cradled in the dip (travel-
    // choreography round §C) — the slot's own copy hides under
    // both so the two never double. A badged slot keeps its
    // icon: the badge must stay readable where it has always
    // lived.
    val hideIcon = styled && selected &&
        (indicatorStyle ==
            app.xreader.data.library.NavIndicatorStyle.BUBBLE ||
            indicatorStyle ==
            app.xreader.data.library.NavIndicatorStyle.WAVE) &&
        badgeCount == 0
    val drawnIconTint = if (hideIcon) Color.Transparent else iconTint
    val isExpanding = styled && indicatorStyle ==
        app.xreader.data.library.NavIndicatorStyle.EXPANDING
    val isFlashy = styled && indicatorStyle ==
        app.xreader.data.library.NavIndicatorStyle.FLASHY
    // WAVE (travel-choreography round, SPEC-NAV-TRAVEL-WAVE-
    // 2026-11-16 §C): the slot's content rides in the bar's
    // LOWER band. The dip and its cradled circle own the top
    // of the bar (the circle's bottom reaches ≈ 45 dp into
    // the 64 dp bar); a centre-arranged label would pass
    // behind the opaque circle — wearing the circle's own
    // colour, it would read as cut stumps. Bottom-arranged,
    // every slot's label shares one band below the circle's
    // reach (glyphs ≈ 44–56 dp), selected and unselected
    // alike, and the label sits under the icon in the dipped
    // slot exactly as the style's reference draws it.
    val slotArrangement = if (styled && indicatorStyle ==
        app.xreader.data.library.NavIndicatorStyle.WAVE
    ) {
        androidx.compose.foundation.layout.Arrangement.Bottom
    } else {
        androidx.compose.foundation.layout.Arrangement.Center
    }
    Column(
        modifier
            .pressBounce(interaction, haptics = false)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = slotArrangement
    ) {
        when {
            // EXPANDING (nav engine round §2): the selected
            // slot IS the pill — icon + label inside the filled
            // shape, wearing the on-indicator colours the logic
            // resolved. The widening itself is the row's weight,
            // animated in the dock.
            // Travel-choreography round (SPEC-NAV-TRAVEL-WAVE-
            // 2026-11-16 §B.1): the pill is the label's surface,
            // so it stands while this slot's coverage — its own
            // widened weight — says the marker is here, and
            // fades with the coverage: the departing slot's
            // label no longer vanishes at the tap. The gate
            // read below is a composition read (the pill's
            // presence is structural; EXPANDING's weight was
            // already a composition-read animation — the one
            // deliberate exception to §B.4's draw-phase rule);
            // the alpha still reads the coverage in the draw
            // phase. Without a coverage source the gate is the
            // old `selected` test, unchanged.
            isExpanding &&
                (labelCoverage?.invoke()
                    ?: if (selected) 1f else 0f) > 0.001f -> Row(
                Modifier
                    .background(indicatorColour, RoundedCornerShape(50))
                    .graphicsLayer {
                        alpha = NavIndicatorLogic
                            .labelAlphaForCoverage(
                                labelCoverage?.invoke() ?: 1f
                            )
                    }
                    // Code 139 (inherited six-tab fix): the
                    // horizontal padding is 10 dp, not 12 —
                    // at 360 dp with SIX tabs the selected
                    // slot is 328 dp × 2.3 / 7.3 ≈ 103.3 dp
                    // wide (bar 360 − 2×16 dp margins; weights
                    // 2.3 + 5×1.0), and the pill at 12 dp
                    // padding measured ≈ 104 dp (24 icon +
                    // 6 gap + ≈50 label at labelSmall + 24
                    // padding) — ~1 dp too wide, so it clipped
                    // against its neighbours. At 10 dp the
                    // pill is ≈ 100 dp, inside the slot with
                    // ≈ 3 dp to spare; 2 dp of padding is
                    // below perception, so the style's look
                    // is unchanged.
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NavSlotIcon(tab, badgeCount, iconTint)
                Spacer(Modifier.width(6.dp))
                Text(
                    tab.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = labelColour,
                    maxLines = 1,
                    softWrap = false
                )
            }
            // EXPANDING unselected: icon only — the style's
            // rule, stated in plain words in Customise.
            isExpanding -> NavSlotIcon(tab, badgeCount, iconTint)
            // FLASHY (nav engine round §2): a clipped window
            // one cell tall; inside it a two-cell column (icon
            // over label + dot) slides up as the tab is
            // selected — the icon leaves through the top while
            // the label takes its place. Unselected tabs show
            // the icon alone.
            isFlashy -> {
                val cellHeight = 26.dp
                Box(
                    Modifier.height(cellHeight).clipToBounds(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        Modifier.offset {
                            IntOffset(
                                0,
                                (-flashyProgress() * cellHeight.toPx())
                                    .roundToInt()
                            )
                        },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            Modifier.height(cellHeight),
                            contentAlignment = Alignment.Center
                        ) {
                            NavSlotIcon(tab, badgeCount, iconTint)
                        }
                        Column(
                            Modifier.height(cellHeight),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement =
                                androidx.compose.foundation.layout.Arrangement.Center
                        ) {
                            Text(
                                tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = labelColour,
                                maxLines = 1,
                                softWrap = false
                            )
                            Box(
                                Modifier
                                    .padding(top = 2.dp)
                                    .size(6.dp)
                                    .background(indicatorColour, CircleShape)
                            )
                        }
                    }
                }
            }
            else -> {
                // Under WAVE the hidden icon leaves no space
                // behind: the slot is bottom-arranged (above),
                // so the label alone lands in the same bottom
                // band as every other slot's label. (BUBBLE
                // keeps its transparent icon and its centred
                // group — shipped behaviour, untouched.)
                if (!hideIcon || indicatorStyle !=
                    app.xreader.data.library.NavIndicatorStyle.WAVE
                ) {
                    Box(
                        Modifier
                            .offset { IntOffset(0, rise.roundToPx()) }
                            .graphicsLayer {
                                scaleX = lensScale
                                scaleY = lensScale
                            }
                    ) {
                        NavSlotIcon(tab, badgeCount, drawnIconTint)
                    }
                }
                // v1.0.1 tab-label choice: always / selected only / icons only.
                // The contentDescription always carries the label either way.
                // Travel-choreography round (SPEC-NAV-TRAVEL-WAVE-
                // 2026-11-16 §B.1): under "selected only" WITH a
                // coverage source the label is always composed,
                // and its height + alpha are pure functions of
                // the marker's live coverage of this slot — the
                // departing label fades as the marker leaves
                // instead of vanishing at the tap, and the
                // arriving one reaches full only as the marker
                // settles over it. Coverage is read in the
                // layout phase (height) and the draw phase
                // (alpha), so travel frames never recompose the
                // slot (§B.4). At rest the coverage is exactly 1
                // on the selected slot and 0 on the rest, so the
                // settled bar is unchanged: one full label, the
                // others truly absent (zero height, clipped).
                val coverageDrivenLabel =
                    labelStyle ==
                        app.xreader.data.library.TabLabelStyle.SELECTED_ONLY &&
                        labelCoverage != null
                val showLabel = when (labelStyle) {
                    app.xreader.data.library.TabLabelStyle.ALWAYS -> true
                    app.xreader.data.library.TabLabelStyle.SELECTED_ONLY ->
                        selected || coverageDrivenLabel
                    app.xreader.data.library.TabLabelStyle.ICONS_ONLY -> false
                }
                if (showLabel) {
                    // Liquid Glass, piece 3 (Dock Glass): one line, always.
                    // The label steps its size down (labelSmall's 11.sp →
                    // a 9.sp floor) until it fits the slot instead of
                    // wrapping — "Downloads" wrapped to two lines on
                    // narrow phones and pushed its slot out of line.
                    val labelBase = MaterialTheme.typography.labelSmall.fontSize
                    var labelSize by remember(tab) { mutableStateOf(labelBase) }
                    Text(
                        tab.label,
                        modifier = if (coverageDrivenLabel) {
                            val cov = labelCoverage!!
                            Modifier
                                .layout { measurable, constraints ->
                                    val placeable =
                                        measurable.measure(constraints)
                                    val coveredHeight =
                                        (placeable.height * cov())
                                            .roundToInt()
                                    layout(placeable.width, coveredHeight) {
                                        placeable.placeRelative(0, 0)
                                    }
                                }
                                .clipToBounds()
                                .graphicsLayer {
                                    alpha = NavIndicatorLogic
                                        .labelAlphaForCoverage(cov())
                                }
                        } else {
                            Modifier
                        },
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = labelSize
                        ),
                        color = labelColour,
                        maxLines = 1,
                        softWrap = false,
                        onTextLayout = { layout ->
                            if (layout.didOverflowWidth && labelSize > 9.sp) {
                                labelSize = (labelSize.value - 1f).sp
                            }
                        }
                    )
                }
            }
        }
    }
}

/** One dock slot's icon, badged when the tab carries a count —
 * shared by NavSlot's style branches so the badge lives in
 * exactly one place. */
@Composable
private fun NavSlotIcon(tab: Tab, badgeCount: Int, tint: Color) {
    if (badgeCount > 0) {
        androidx.compose.material3.BadgedBox(
            badge = {
                androidx.compose.material3.Badge {
                    Text(badgeCount.toString())
                }
            }
        ) {
            Icon(tab.icon, contentDescription = tab.label, tint = tint)
        }
    } else {
        Icon(tab.icon, contentDescription = tab.label, tint = tint)
    }
}
