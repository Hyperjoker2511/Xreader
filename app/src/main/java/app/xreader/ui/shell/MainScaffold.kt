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

/**
 * The app shell (PLAN §3): four LABELLED tabs opening on Library.
 *
 * Phone: a floating frosted bar of FIXED height (64 dp) in the Scaffold
 * bottomBar slot. Tablet (≥ 840 dp wide): the bar becomes the left rail
 * (DESIGN.md large-screen rules). In both, the selection pill's rect
 * comes ONLY from [NavGeometry] — a pure, clamped function — and the
 * animated position is re-clamped every frame (the ReTranslate v1.1.1
 * invariant; nothing here sizes from raw layout constraints).
 */
/**
 * The five labelled tabs (v1.0.2, R08 — Line-up 2, locked by the user):
 * Library · Browse · History · Downloads · Me. "More" dissolved into
 * Me; History is a first-class tab. Order, routes and labels are
 * pinned by ShellNavTest.
 *
 * v1.1.0 (2026-10-31): the user renamed two LABELS to match the
 * Nocturne Violet design (design Q4) — Browse is now labelled
 * "Explore" and Me is now labelled "Profile". Labels only: the
 * routes ("browse", "me"), icons, enum entries and slot order are
 * unchanged, and ShellNavTest's pin was updated in the same change.
 *
 * Code 139 (Item 2): SIX labelled tabs — Library · Recommend ·
 * Explore · History · Downloads · Profile. Recommend is a new
 * enum entry in second position (route "recommend"); every
 * other entry keeps its route, label and icon. ShellNavTest's
 * pin and DockVisibilityPolicyTest's tab-route list need the
 * deliberate update for the new line-up (owner-ordered change,
 * the B7 precedent — the pins change because the line-up
 * changed by ruling, not to make a failure pass).
 */
enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Library("library", "Library", Icons.Filled.MenuBook),
    // Code 139 (Item 2): Recommend joins as the SECOND tab —
    // Library · Recommend · Explore · History · Downloads ·
    // Profile. Its route is its own word ("recommend"), not
    // a repurposed one. Icon: the filled star — the bar's
    // "picked for you" mark, distinct from Explore's compass.
    Recommend("recommend", "Recommend", Icons.Filled.Star),
    Browse("browse", "Explore", Icons.Filled.Explore),
    History("history", "History", Icons.Filled.History),
    Downloads("downloads", "Downloads", Icons.Filled.Download),
    Me("me", "Profile", Icons.Filled.Person)
}

internal val BarHeight = 64.dp
private val RailWidth = 104.dp
private val RailSlotHeight = 76.dp

@Composable
fun MainScaffold(
    container: AppContainer,
    appearance: AppearanceState,
    // v1.2.0 (WS6): the launch intro's ready signal — fired once,
    // the first time the Library's state leaves `loading` (its
    // first real content). Default no-op keeps other callers as-is.
    onLibraryReady: () -> Unit = {},
    // Code 136: true when this launch started with an unseen
    // crash note (MainActivity's launch-time read, captured
    // before the note was acknowledged). The updater still
    // checks and caches on such a launch, but its card is
    // never presented — a card must not be the first thing a
    // recovering launch has to compose.
    suppressUpdateCard: Boolean = false
) {
    val navController = rememberNavController()
    // v1.5.1 (item 7): the content-navigation guard. Book and
    // reader routes were navigated bare — a double-tap (or a
    // tap landing while the enter transition still ran) could
    // push the same destination twice and stack/wedge the
    // transition (the Asura catalogue freeze: catalogue and
    // Book Details composited, input dead). Content routes
    // now go through this one door: singleTop, and an
    // identical route re-issued inside the debounce window
    // is ignored. Bottom tabs keep their own navigateToTab.
    var lastContentNavRoute by remember {
        androidx.compose.runtime.mutableStateOf<String?>(null)
    }
    var lastContentNavAt by remember {
        androidx.compose.runtime.mutableStateOf(0L)
    }
    val navigateContent: (String) -> Unit = { route ->
        val now = android.os.SystemClock.uptimeMillis()
        val duplicate = route == lastContentNavRoute &&
            now - lastContentNavAt < 900L
        if (!duplicate) {
            lastContentNavRoute = route
            lastContentNavAt = now
            navController.navigate(route) { launchSingleTop = true }
        }
    }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val onPhaseNote: (String) -> Unit = { msg -> scope.launch { snackbar.showSnackbar(msg) } }
    val context = androidx.compose.ui.platform.LocalContext.current
    // v1.5.6 (§2): the ONE reader-route resolver every
    // chapter-open entry point in this shell consults.
    val routeResolver = remember(container) { readerRouteResolverFor(container) }

    // Phase 2 view models live at host level so their message flows
    // can feed the one snackbar.
    val libraryViewModel = androidx.lifecycle.viewmodel.compose.viewModel<LibraryViewModel>(
        factory = LibraryViewModel.factory(container)
    )
    val downloadsViewModel = androidx.lifecycle.viewmodel.compose.viewModel<DownloadsViewModel>(
        factory = DownloadsViewModel.factory(container)
    )
    val opdsViewModel = androidx.lifecycle.viewmodel.compose.viewModel<OpdsViewModel>(
        factory = OpdsViewModel.factory(container)
    )
    // Phase 3: sources live at host level too (the login handoff and
    // its session-saved events are shared across destinations).
    val sourcesViewModel = androidx.lifecycle.viewmodel.compose.viewModel<SourcesViewModel>(
        factory = SourcesViewModel.factory(container)
    )
    // K2 (Keiyoushi player): a Cloudflare prompt from extension
    // traffic opens the sanctioned screen on the existing login
    // route (SITE_CHECK — a check to finish, not an account
    // sign-in), at the challenged URL itself. Each prompt is
    // handled once; when the login request clears (saved or
    // dismissed) the bridge releases its waiter, which takes the
    // verdict from the session store.
    val playerPrompt by container.playerChallengeBridge.prompts
        .collectAsStateWithLifecycle()
    var handledPlayerPrompt by androidx.compose.runtime.remember {
        androidx.compose.runtime.mutableStateOf<PlayerChallengeBridge.Prompt?>(null)
    }
    androidx.compose.runtime.LaunchedEffect(playerPrompt) {
        val prompt = playerPrompt
        if (prompt == null) {
            handledPlayerPrompt = null
        } else if (prompt != handledPlayerPrompt) {
            handledPlayerPrompt = prompt
            sourcesViewModel.startLogin(
                sessionKey = prompt.sessionKey,
                url = "https://${prompt.host}",
                title = prompt.host,
                mode = LoginMode.SITE_CHECK,
                targetUrl = prompt.url
            )
            navController.navigate("login")
        }
    }
    val shellLoginRequest by sourcesViewModel.loginRequest
        .collectAsStateWithLifecycle()
    androidx.compose.runtime.LaunchedEffect(shellLoginRequest) {
        if (shellLoginRequest == null) {
            container.playerChallengeBridge.dismissCurrent()
        }
    }
    // v1.3.5 (Cycle 1): the provider-pack card's view model
    // (Repositories screen).
    val packViewModel = androidx.lifecycle.viewmodel.compose.viewModel<ProviderPackViewModel>(
        factory = ProviderPackViewModel.factory(container)
    )
    val linkAddViewModel = androidx.lifecycle.viewmodel.compose.viewModel<LinkAddViewModel>(
        factory = LinkAddViewModel.factory(container)
    )
    // v1.3.5 (Cycle 1): the in-app updater — one VM for the
    // floating card and the Updates & about section, so a
    // download's progress shows everywhere.
    val appUpdateViewModel = androidx.lifecycle.viewmodel.compose
        .viewModel<app.xreader.ui.update.AppUpdateViewModel>(
            factory = app.xreader.ui.update.AppUpdateViewModel.factory(container)
        )
    androidx.compose.runtime.LaunchedEffect(appUpdateViewModel) {
        appUpdateViewModel.onAppOpen(suppressCard = suppressUpdateCard)
    }
    // The updater's intents (system installer, the install-
    // permission setting) are fired here — the VM never
    // starts activities itself.
    androidx.compose.runtime.LaunchedEffect(appUpdateViewModel) {
        appUpdateViewModel.intents.collect { intent ->
            runCatching { context.startActivity(intent) }
        }
    }
    // v1.3.2: the all-sources search VM and the session hand-off
    // live in XreaderNavHost below, with the destinations that
    // use them.
    androidx.compose.runtime.LaunchedEffect(libraryViewModel) {
        libraryViewModel.messages.collect { msg -> snackbar.showSnackbar(msg) }
    }
    // v1.2.0 (WS6): the Library-ready signal for the launch intro —
    // the existing LibraryViewModel `loading` flag is the shell's
    // first-real-content marker (it clears when the shelf combine
    // first emits, books or honest empty state alike). Suspends
    // until then, fires once, and the effect ends.
    androidx.compose.runtime.LaunchedEffect(libraryViewModel) {
        libraryViewModel.state.first { !it.loading }
        onLibraryReady()
    }
    androidx.compose.runtime.LaunchedEffect(opdsViewModel) {
        opdsViewModel.messages.collect { msg -> snackbar.showSnackbar(msg) }
    }
    androidx.compose.runtime.LaunchedEffect(sourcesViewModel) {
        sourcesViewModel.messages.collect { msg -> snackbar.showSnackbar(msg) }
    }
    androidx.compose.runtime.LaunchedEffect(linkAddViewModel) {
        linkAddViewModel.messages.collect { msg -> snackbar.showSnackbar(msg) }
    }
    // v1.5.2 fix (FIX-2, §1): promotion is reconciled on app
    // foreground / surface resume — a solve that completed with
    // zero collectors still promotes at this evaluation point.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                scope.launch {
                    runCatching { container.evaluatePendingOperations() }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Code 122 (source regression fix): the one-time startup
    // sequence (bundled defaults → Keiyoushi repo registration
    // → restoreInstalled() → the update passes) no longer
    // rides this composition scope — it runs on the container's
    // app scope (AppContainer.startStartupSequence, triggered
    // from MainActivity.onCreate), so a design switch or shell
    // recomposition can never cancel it mid-restore. The
    // MINIMAL-tier deferred legs below read the container's
    // startupIsMinimalTier / startupPhase0 instead of the local
    // signals that used to live here.

    // v1.5.34 (item 1d): the per-version startup sweeps,
    // deferred until after the first frame plus a settle beat
    // (the Library is up and idle before any sweep network work
    // starts). Discipline unchanged from where they lived in
    // the startup chain: heal + stored-book repair run under
    // asBackgroundWork (their book-sync paths take the
    // details-only gate — no foreground chapter walks, the
    // v1.5.26 toast lever); the source migration keeps its
    // documented exception (its re-derivation is owed the
    // learner's full escalation).
    androidx.compose.runtime.LaunchedEffect(Unit) {
        androidx.compose.runtime.withFrameNanos { }
        kotlinx.coroutines.delay(2_500)
        // 2 GB perf pass (F3): on MINIMAL, the cold-start chain's
        // deferrable legs run HERE — after first frame, in their
        // chain order, with no logic changed inside any leg. The
        // phase-0 signal await guarantees runDeferred's summary
        // is built from the chain's phase-0 result exactly as
        // when the leg lived in the chain.
        if (container.startupIsMinimalTier) {
            val phase0 = container.startupPhase0.await()
            runCatching {
                val deferred = container.updatePass152.runDeferred()
                if (deferred.completed && !deferred.skippedOffline) {
                    container.updatePassSummary.value = deferred.summaryLine(
                        refreshedTotal = deferred.rederived +
                            (phase0?.refreshed ?: 0),
                        renamedTotal = phase0?.renamed ?: 0
                    )
                }
            }
            // v1.5.2 (§8.4): rating backfill for pre-stamp records.
            runCatching {
                container.keiyoushiPlayerManager.backfillRatings()
            }
            // v1.3.1 (item 52): source dedupe — removals are
            // audit-logged, never silent.
            runCatching { container.sourceDedupe.runOnce() }
                .getOrNull()?.forEach { removed ->
                    android.util.Log.i("XreaderDedupe", removed.logLine())
                }
            // Phase 6: keep the home-screen widget honest.
            runCatching {
                app.xreader.widget.XreaderWidget()
                    .updateAll(context)
            }
        }
        // v1.0.5 (E1): the heal-my-library sweep — once per
        // app version, link sources are re-driven with the
        // honest engine and the failures repaired quietly in
        // the background. It gates itself on network, metering
        // and battery; a skipped run retries on a later launch.
        runCatching {
            val installedCode = runCatching {
                @Suppress("DEPRECATION")
                container.applicationContext.packageManager.getPackageInfo(
                    container.applicationContext.packageName, 0
                ).versionCode
            }.getOrDefault(0)
            if (installedCode > 0) {
                // v1.0.6 (W5.2): the sweep is background work —
                // its probes never render.
                container.renderRuntime.asBackgroundWork {
                    container.healSweep.runIfNeeded(installedCode)
                }
                // v1.3.3 (scope S6): the stored-book repair
                // sweep — once per version, Library books
                // whose stored chapter lists/covers predate
                // the canonical merge are re-synced against
                // their sources (the 3,253-row store heals
                // to the source's own 3,229). Background
                // work likewise: its fetches never render.
                container.renderRuntime.asBackgroundWork {
                    container.storedBookRepair
                        .runUpgradeSweep(installedCode)
                }
                // v1.5.1 (item 1): the update-time source
                // migration — learned sources re-derived
                // with the current learner, duplicates of
                // shipped sites merged away (the user's
                // no-duplicates rule). NOT background work:
                // the re-derivation is owed the learner's
                // full escalation (the API road renders and
                // records), and it runs once per version,
                // never blocking first paint (now deferred past
                // it entirely). Failure-isolated per source
                // inside; a failure here changes nothing.
                runCatching {
                    container.sourceUpdateMigration
                        .runIfNeeded(installedCode)
                }.getOrNull()?.forEach { line ->
                    android.util.Log.i("XreaderMigrate", line)
                }
            }
        }
    }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        container.pendingOpenBook.collect { bookId ->
            if (bookId != null) {
                container.pendingOpenBook.value = null
                val progress = runCatching {
                    container.database.readingProgressDao().getForBook(bookId)
                }.getOrNull()
                // v1.5.6 (§2.2 entry point 5): the programmatic
                // open bypasses every screen, so it consults the
                // resolver like everything else — a manga book
                // deep-linked here opens Komikku directly.
                openReaderViaResolver(
                    routeResolver, bookId,
                    progress?.chapterIndex ?: 0, context, navigateContent
                )
            }
        }
    }
    // v1.7 OE-4: the automatic CBZ fallback — the manga reader
    // (Komikku) couldn't open this local comic (error state /
    // zero readable pages), so it opens in the book reader's
    // page world instead, with the one plain switch line. The
    // open is DIRECT (no resolver): the resolver's verdict for
    // this book is the reader that just failed.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        container.pendingCbzFallback.collect { bookId ->
            if (bookId != null) {
                container.pendingCbzFallback.value = null
                container.cbzSwitchNote.value = bookId
                val progress = runCatching {
                    container.database.readingProgressDao().getForBook(bookId)
                }.getOrNull()
                navigateContent(
                    "reader/$bookId/${progress?.chapterIndex ?: 0}"
                )
            }
        }
    }
    // v1.0.9: a pinned Live Source shortcut opens that source's
    // catalogue in this window.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        container.pendingOpenSource.collect { target ->
            if (target != null) {
                container.pendingOpenSource.value = null
                navigateContent("source/${target.first}/${target.second}")
            }
        }
    }
    // v1.5.39 (item 4): a source-update notification tap
    // opens the manga shelf (the Keiyoushi repo's own route)
    // — the same shelf Explore's banner and Manga sources
    // door lead to.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        container.pendingOpenSourceShelf.collect { open ->
            if (open) {
                container.pendingOpenSourceShelf.value = false
                val shelfRepo = sourcesViewModel.state.value.repos
                    .firstOrNull { repo ->
                        app.xreader.data.extension.KeiyoushiIndex
                            .isKeiyoushiRepo(repo.name, repo.indexUrl)
                    }
                if (shelfRepo != null) {
                    navController.navigate("repo/${shelfRepo.id}")
                }
            }
        }
    }

    // Import picker (SAF): multiple documents, any type — the sniffer
    // decides what each file really is.
    val importLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        val names = uris.map { uri -> displayName(context, uri) }
        libraryViewModel.stagePickedUris(uris, names) { uri ->
            runCatching { context.contentResolver.openInputStream(uri) }.getOrNull()
        }
    }
    val onAddBook: () -> Unit = {
        importLauncher.launch(arrayOf("*/*"))
    }

    // Export: "Make EPUB"/"Export" create a document via SAF, then the
    // exporter writes into the chosen stream.
    var pendingExport by remember { mutableStateOf<Pair<Book, String>?>(null) }
    val exportLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/epub+zip")
    ) { uri ->
        val pending = pendingExport
        pendingExport = null
        if (uri != null && pending != null) {
            scope.launch {
                val (book, kind) = pending
                val stream = runCatching {
                    context.contentResolver.openOutputStream(uri)
                }.getOrNull()
                if (stream == null) {
                    snackbar.showSnackbar("That place couldn't be written to.")
                    return@launch
                }
                val result = stream.use {
                    if (kind == "cbz") {
                        container.bookExporter.exportCbz(book, it)
                    } else {
                        container.bookExporter.exportEpub(book, it)
                    }
                }
                snackbar.showSnackbar(
                    when (result) {
                        is app.xreader.core.error.AppResult.Ok ->
                            "Saved “${book.title}” as ${kind.uppercase()}"
                        is app.xreader.core.error.AppResult.Err ->
                            app.xreader.core.error.ErrorText.displayText(result.error)
                    }
                )
            }
        }
    }

    // v1.0.1 customisation: library/navigation preferences drive
    // the shell (bar style, tab labels) and the start screen.
    val libraryState by container.libraryPrefs.state.collectAsStateWithLifecycle(
        initialValue = app.xreader.data.library.LibraryState()
    )
    // Code 120: the design switch picks the shell — Nocturne's
    // overlay-dock shells below, or the Material 3 shells
    // (M3Shell.kt: flexible bar / stock rails, no backdrop).
    val designState by container.designPrefs.state.collectAsStateWithLifecycle(
        initialValue = app.xreader.data.prefs.DesignState()
    )
    var startHandled by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(libraryState.startScreen) {
        if (startHandled) return@LaunchedEffect
        startHandled = true
        when (libraryState.startScreen) {
            app.xreader.data.library.StartScreen.DOWNLOADS ->
                navigateToTab(navController, Tab.Downloads)
            app.xreader.data.library.StartScreen.CONTINUE_READING -> {
                val recent = runCatching {
                    container.database.readingProgressDao().allProgress()
                        .maxByOrNull { it.updatedAt }
                }.getOrNull()
                if (recent != null) {
                    // v1.5.6 (§2.2 entry point 4): app-start
                    // Continue Reading goes through the resolver.
                    openReaderViaResolver(
                        routeResolver, recent.bookId, recent.chapterIndex,
                        context, navigateContent
                    )
                }
            }
            app.xreader.data.library.StartScreen.LIBRARY -> Unit
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Read at this scope: inside the nested Box the constraints
        // receiver is no longer implicit under Kotlin 2.2.
        val isWideLayout = maxWidth >= 840.dp
        val isM3RailLayout = maxWidth >= 600.dp
        Box(Modifier.fillMaxSize()) {
        if (designState.design == app.xreader.data.prefs.AppDesign.EDITORIAL) {
            // Code 123 (S1): the Editorial shell — the floating
            // pill nav of the approved copies at phone widths;
            // the family rail (Editorial-dressed) from 600dp,
            // the design drawing no rail of its own.
            if (m3UseRail(designState, isM3RailLayout)) {
                M3RailShell(
                    navController, snackbar, appearance, container, onPhaseNote,
                    libraryViewModel, downloadsViewModel, opdsViewModel,
                    sourcesViewModel, linkAddViewModel, onAddBook,
                    onExport = { book, kind -> pendingExport = book to kind },
                    designState = designState,
                    appUpdateViewModel = appUpdateViewModel,
                    packViewModel = packViewModel
                )
            } else {
                EditorialPhoneShell(
                    navController, snackbar, appearance, container, onPhaseNote,
                    libraryViewModel, downloadsViewModel, opdsViewModel,
                    sourcesViewModel, linkAddViewModel, onAddBook,
                    onExport = { book, kind -> pendingExport = book to kind },
                    designState = designState,
                    appUpdateViewModel = appUpdateViewModel,
                    packViewModel = packViewModel
                )
            }
        } else if (isWideLayout) {
            RailShell(
                navController, snackbar, appearance, container, onPhaseNote,
                libraryViewModel, downloadsViewModel, opdsViewModel,
                sourcesViewModel, linkAddViewModel, onAddBook,
                onExport = { book, kind -> pendingExport = book to kind },
                libraryState = libraryState,
                appUpdateViewModel = appUpdateViewModel,
                packViewModel = packViewModel
            )
        } else {
            PhoneShell(
                navController, snackbar, appearance, container, onPhaseNote,
                libraryViewModel, downloadsViewModel, opdsViewModel,
                sourcesViewModel, linkAddViewModel, onAddBook,
                onExport = { book, kind -> pendingExport = book to kind },
                libraryState = libraryState,
                appUpdateViewModel = appUpdateViewModel,
                packViewModel = packViewModel
            )
        }
        // v1.3.5: the update card — v1.5.42 makes it a
        // centred modal over a dimmed scrim (see
        // UpdateCardOverlay), presented over the Library
        // only, at most once a day.
        // Code 122 (S36): under Material 3 the update card is
        // hosted in the Library flow instead — this overlay
        // host is Nocturne-only now. Nocturne's behaviour is
        // exactly as before. Code 123: Editorial hosts the
        // card in its Library flow the same way (the copied
        // composition has no slot for it — K12 — so the
        // Editorial Library gives it the slot under its
        // greeting, in the language).
        if (designState.design ==
            app.xreader.data.prefs.AppDesign.NOCTURNE
        ) {
            UpdateCardOverlay(
                navController = navController,
                viewModel = appUpdateViewModel
            )
        }
        }
    }
}

/**
 * v1.3.5: the update card's host — v1.5.42 redesign: a
 * CENTRED modal over a dimmed scrim, springing in on the
 * app's Dialog profile, presented over the Library (the
 * app's home) only while the updater has a card to present
 * — the ViewModel enforces the once-a-day rule. Every exit
 * that is not Cancel (scrim tap, the card's own doors,
 * Android Back) routes to the ViewModel's dismiss, which
 * only closes the card: during a download the download
 * continues in the background.
 */
@Composable
private fun UpdateCardOverlay(
    navController: NavHostController,
    viewModel: app.xreader.ui.update.AppUpdateViewModel
) {
    val backStack by navController.currentBackStackEntryAsState()
    val onLibrary = backStack?.destination?.route == Tab.Library.route
    val state by viewModel.state.collectAsStateWithLifecycle()
    val visible = onLibrary && state.cardRelease != null
    // Keep the last presented state through the exit
    // animation — dismissing clears cardRelease at once,
    // and the card must not vanish a frame before the
    // scrim fades.
    var lastState by remember {
        mutableStateOf<app.xreader.ui.update.AppUpdateViewModel.UiState?>(null)
    }
    androidx.compose.runtime.LaunchedEffect(state) {
        if (state.cardRelease != null) lastState = state
    }
    val shownState = if (visible) state else lastState
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(fadeTween<Float>()) + scaleIn(
            initialScale = 0.86f,
            animationSpec = SpringMotionEngine.Dialog.toSpec()
        ),
        exit = fadeOut(fadeTween<Float>()) + scaleOut(
            targetScale = 0.94f,
            animationSpec = SpringMotionEngine.Dialog.toSpec()
        ),
        modifier = Modifier.fillMaxSize()
    ) {
        val cardState = shownState ?: return@AnimatedVisibility
        Box(Modifier.fillMaxSize()) {
            // The scrim: a tap outside the card dismisses
            // (during a download: hides — it keeps going).
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.38f))
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { viewModel.dismissCard() }
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .padding(horizontal = 22.dp),
                contentAlignment = Alignment.Center
            ) {
                // The card swallows its own taps so they
                // never fall through to the scrim.
                Box(
                    Modifier.clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { }
                ) {
                    app.xreader.ui.update.UpdateCard(
                        state = cardState,
                        onUpdateNow = { viewModel.startDownload() },
                        onDismiss = { viewModel.dismissCard() },
                        onInstall = { viewModel.install() },
                        onCancelDownload = { viewModel.cancelDownload() },
                        onOpenInstallSettings = {
                            viewModel.openInstallPermissionSettings()
                        },
                        modifier = Modifier.widthIn(max = 410.dp)
                    )
                }
            }
        }
        androidx.activity.compose.BackHandler(enabled = true) {
            viewModel.dismissCard()
        }
    }
}

/** SAF display name for a picked document (falls back to the URI tail). */
private fun displayName(context: android.content.Context, uri: android.net.Uri): String {
    var name: String? = null
    runCatching {
        context.contentResolver.query(
            uri,
            arrayOf(android.provider.OpenableColumns.DISPLAY_NAME),
            null, null, null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                name = cursor.getString(0)
            }
        }
    }
    return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "book"
}

/** True while an immersive route (reader, login) is showing: the
 * shell chrome animates away and the destination owns the screen. */
@Composable
internal fun shellImmersive(navController: NavHostController): Boolean {
    val entry by navController.currentBackStackEntryAsState()
    return ShellChrome.isImmersiveRoutePattern(entry?.destination?.route)
}

/** Patch 6 (Dock Visibility + Space): whether the floating dock
 * belongs on the current destination at all — [DockVisibilityPolicy]
 * over the current destination PATTERN and the origin the back
 * stack proves (a settings page keeps its dock only when it was
 * reached from the Me tab). Separate from the immersive law and
 * subordinate to it at the call site: a destination the policy
 * would show the dock on still loses it while immersive,
 * exactly as before. */
@Composable
internal fun dockShown(navController: NavHostController): Boolean {
    val backStack by navController.currentBackStack
        .collectAsStateWithLifecycle()
    val patterns = backStack.map { it.destination.route }
    val current = patterns.lastOrNull()
    return DockVisibilityPolicy.dockVisible(
        current,
        DockVisibilityPolicy.computeDockOrigin(patterns, current)
    )
}

/**
 * v1.0.4 (D1/D7/D9): the shell's backdrop stage — and the BASE
 * haze source of the shell's two layered sources (zIndex 0f;
 * Patch 3 added the second). A full-size layer behind the
 * content: under FROSTED
 * it is the user's mesh (NeonPurple glow over DeepSpace in dark
 * mode, a faint violet glow over the light surface), and every
 * glass surface — cards, nav bar, rail — is a haze EFFECT sampling
 * it. It stays a sibling behind the NavHost; since Patch 3 the
 * NavHost carries the second source — the page layer at
 * zIndex 1f — so surfaces like the dock can sample the real
 * scrolling content, not just this mesh. Both sources are gated
 * on glass.blurLive (the resolved tier's blur liveness — the
 * visible-layer fix round migrated the gates off the FROSTED
 * style check), and their layering is the contract the
 * shell's structural test pins (an effect node inside a
 * source's subtree was Haze's second R01 IAE under the old
 * single-source topology; Haze 1.5.1's zIndex-aware sources are
 * what make the two-layer form legal). Under TINTED/SOLID
 * nothing changes visually: the base is the plain scheme
 * background and no effect nodes exist. Pure black (true black /
 * AMOLED schemes) keeps its promise — no glow, black base.
 */
@Composable
private fun MeshBackdrop(
    modifier: Modifier = Modifier,
    bloom: Boolean = false,
    backgroundFile: File? = null
) {
    val glass = LocalGlassSettings.current
    val haze = LocalHazeState.current
    val scheme = MaterialTheme.colorScheme
    val dark = scheme.background.luminance() < 0.5f
    val pureBlack = dark && scheme.background == Color.Black
    val base = if (dark && glass.blurLive && !pureBlack) {
        DeepSpace
    } else {
        scheme.background
    }
    Box(
        modifier
            .background(base)
            .drawBehind {
                // v1.0.7 (AnymeX port): BLOOM — with bloom on, the
                // glows burn in the ACTIVE SCHEME's own primary /
                // tertiary and also appear under tinted/solid
                // glass (weaker). With bloom off this block is the
                // original v1.0.4 mesh, byte for byte in effect.
                if ((glass.blurLive || bloom) && !pureBlack) {
                    val glow = when {
                        bloom && dark -> scheme.primary.copy(alpha = 0.40f)
                        dark -> NeonPurple.copy(alpha = 0.40f)
                        bloom -> scheme.primary.copy(alpha = 0.14f)
                        else -> ElectricPurple.copy(alpha = 0.10f)
                    }
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(glow, Color.Transparent),
                            center = Offset(size.width * 0.5f, size.height * 0.28f),
                            radius = size.maxDimension * 0.95f
                        )
                    )
                    val glow2 = when {
                        bloom && dark -> scheme.tertiary.copy(alpha = 0.12f)
                        dark -> VibrantCyan.copy(alpha = 0.10f)
                        bloom -> scheme.tertiary.copy(alpha = 0.07f)
                        else -> ElectricPurple.copy(alpha = 0.05f)
                    }
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(glow2, Color.Transparent),
                            center = Offset(size.width, size.height),
                            radius = size.maxDimension * 0.7f
                        )
                    )
                }
            }
            // FIX-23: the haze source is applied ONLY when a
            // blur tier is actually live. On both plain paths —
            // the automatic below-API-31 resolution and the
            // user's safe-appearance (TINTED) mode — no Haze
            // node enters the composition at all (glass-free by
            // construction); the effect sites in frostedGlass
            // are gated on the same flag. (Fix round: the flag
            // is glass.blurLive — LIQUID or FROSTED tier.)
            .let { if (haze != null && glass.blurLive) it.hazeSource(haze, zIndex = 0f) else it }
    ) {
        // v1.0.7 Liquid background: the user's own picture fills
        // the stage (the glass above still samples it through
        // the haze source — it lives in the same subtree), under
        // a scheme-coloured scrim that keeps text honest.
        if (backgroundFile != null && !pureBlack) {
            coil.compose.AsyncImage(
                model = backgroundFile,
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                Modifier
                    .fillMaxSize()
                    .background(base.copy(alpha = 0.62f))
            )
        }
    }
}

/**
 * v1.0.7 (AnymeX port): the film-grain overlay — one fixed-seed
 * noise tile, drawn tiled at the user's strength. Deliberately
 * dumb: a static Canvas, no animation, no pointer input; the
 * shells only mount it when the grain is on, the performance
 * tier allows it, and the route is not immersive (reading
 * pages never get grain).
 */
@Composable
private fun GrainOverlay(intensity: Float, modifier: Modifier = Modifier) {
    val tile = remember {
        val size = 144
        val bitmap = android.graphics.Bitmap.createBitmap(
            size, size, android.graphics.Bitmap.Config.ARGB_8888
        )
        val pixels = IntArray(size * size)
        val random = kotlin.random.Random(20261030)
        for (i in pixels.indices) {
            val v = random.nextInt(256)
            pixels[i] = android.graphics.Color.rgb(v, v, v)
        }
        bitmap.setPixels(pixels, 0, size, 0, 0, size, size)
        bitmap.asImageBitmap()
    }
    androidx.compose.foundation.Canvas(modifier.fillMaxSize()) {
        val step = 144f
        var x = 0f
        while (x < size.width) {
            var y = 0f
            while (y < size.height) {
                drawImage(tile, topLeft = Offset(x, y), alpha = intensity)
                y += step
            }
            x += step
        }
    }
}

@Composable
private fun PhoneShell(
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
    libraryState: app.xreader.data.library.LibraryState =
        app.xreader.data.library.LibraryState(),
    appUpdateViewModel: app.xreader.ui.update.AppUpdateViewModel,
    packViewModel: app.xreader.ui.sources.ProviderPackViewModel
) {
    // Visible-layer fix round (§A): the Scaffold's bottomBar
    // slot is GONE, and with it the Scaffold's snackbar host.
    // The dock is an overlay in the content Box below, so the
    // page runs the full height of the window and the bar's
    // glass samples the actual scrolling content through the
    // shell's two haze sources — the geometry Patch 3's comment
    // always claimed, which the slot made impossible: the page
    // drew nothing in the slot's strip, and the Scaffold painted
    // the strip with its opaque container colour — the black
    // band the owner rejected ("see the nav bar around it
    // blackness same as before"). The bar's own modifiers are
    // untouched — same navigationBarsPadding, same 16/10/24.dp
    // pads — so its position on screen is pixel-identical; only
    // its parent changed. The Scaffold stays for its insets and
    // structure; it just no longer reserves a slot.
    Scaffold { padding ->
        // v1.0.4 (D1): the mesh backdrop fills the whole scaffold;
        // the NavHost sits above it, full-height now (below).
        // v1.0.7: the backdrop also carries bloom + the liquid
        // background; grain floats over the content (never over
        // immersive routes, never on the MINIMAL tier / SMOOTH).
        val backdropFile = appearance.backgroundImage?.let { name ->
            File(container.bookStorage.filesDir, "backgrounds/$name")
        }
        val grainOn = appearance.grain && !shellImmersive(navController) &&
            appearance.performanceMode !=
                app.xreader.data.prefs.PerformanceMode.SMOOTH &&
            app.xreader.data.prefs.PerformancePolicy.tierForRam(
                container.totalRamMb()
            ) != app.xreader.data.prefs.PerfTier.MINIMAL
        // The dock's visibility — the same expression the slot
        // evaluated (v1.0.1: immersive routes hide the bar;
        // Patch 6: the dock policy hides it on destinations that
        // own their screen) — drives BOTH the overlay bar below
        // and the clearance the scroll ends repay, so the bar
        // and the clearance can never disagree.
        val dockVisible = !shellImmersive(navController) &&
            dockShown(navController)
        val density = LocalDensity.current
        val navInset = with(density) {
            WindowInsets.navigationBars.getBottom(density).toDp()
        }
        val clearance = if (dockVisible) {
            dockOverlayClearance(
                docked = libraryState.navBarStyle ==
                    app.xreader.data.library.NavBarStyle.DOCKED_BAR
            ) + navInset + 12.dp
        } else {
            0.dp
        }
        Box(Modifier.fillMaxSize()) {
            MeshBackdrop(
                Modifier.fillMaxSize(),
                bloom = appearance.bloom,
                backgroundFile = backdropFile
            )
            // The NavHost keeps the Scaffold's top/start/end
            // padding byte-identical and loses ONLY the bottom:
            // the page now runs under the overlay dock, and the
            // scroll ends repay the dock's zone through
            // LocalDockClearance (effectiveBottomPadding).
            CompositionLocalProvider(LocalDockClearance provides clearance) {
                XreaderNavHost(
                    navController, container,
                    Modifier.fillMaxSize().padding(
                        PaddingValues(
                            start = padding.calculateStartPadding(
                                LocalLayoutDirection.current
                            ),
                            end = padding.calculateEndPadding(
                                LocalLayoutDirection.current
                            ),
                            top = padding.calculateTopPadding(),
                            bottom = 0.dp
                        )
                    ),
                    appearance.reduceMotion, onPhaseNote,
                    libraryViewModel, downloadsViewModel, opdsViewModel,
                    sourcesViewModel, linkAddViewModel, onAddBook, onExport,
                    appUpdateViewModel = appUpdateViewModel,
                    packViewModel = packViewModel
                )
            }
            if (grainOn) {
                GrainOverlay(appearance.grainIntensity, Modifier.fillMaxSize())
            }
            // §A.4: the snackbar rides the overlay stack — above
            // the page, below the dock — resting on the bar's
            // top edge via the same clearance, so it can never
            // slide under the bar the way the Scaffold's host
            // sat behind the old slot.
            // Code 127 (audit D1): the toast itself is the
            // settled capsule (DesignSnackbar) in this
            // Nocturne shell, not the rectangular stock
            // Snackbar.
            SnackbarHost(
                snackbar,
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = clearance),
                snackbar = { data ->
                    app.xreader.ui.common.DesignSnackbar(data)
                }
            )
            // The dock overlay: composed after the grain so the
            // bar floats over everything. The wrapper wraps only
            // the bar's own bounds (no fillMaxSize), so touches
            // outside the bar fall through to the page beneath.
            AnimatedVisibility(
                visible = dockVisible,
                enter = fadeIn(fadeTween<Float>()),
                exit = fadeOut(fadeTween<Float>()),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                // v1.5.39 (item 4): the Explore tab carries
                // the pending manga-source update count as a
                // numeric badge (donor pattern).
                val sourcesState by sourcesViewModel.state
                    .collectAsStateWithLifecycle()
                // v1.7 Patch 1 (item 4): a newer release known
                // raises the Profile tab's badge (same system).
                val updateState by appUpdateViewModel.state
                    .collectAsStateWithLifecycle()
                FloatingNavBar(
                    selected = selectedTab(navController),
                    reduceMotion = appearance.reduceMotion,
                    onSelect = { tab -> navigateToTab(navController, tab) },
                    appearance = appearance,
                    container = container,
                    barStyle = libraryState.navBarStyle,
                    labelStyle = libraryState.tabLabelStyle,
                    indicatorStyle = libraryState.navIndicatorStyle,
                    indicatorColourMode =
                        libraryState.navIndicatorColourMode,
                    indicatorColourArgb =
                        libraryState.navIndicatorColourArgb,
                    exploreBadgeCount =
                        sourcesState.keiyoushiPendingUpdateCount,
                    updateAvailable = updateState.release != null
                )
            }
        }
    }
}

@Composable
private fun RailShell(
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
    libraryState: app.xreader.data.library.LibraryState =
        app.xreader.data.library.LibraryState(),
    appUpdateViewModel: app.xreader.ui.update.AppUpdateViewModel,
    packViewModel: app.xreader.ui.sources.ProviderPackViewModel
) {
    Scaffold(
        snackbarHost = {
            // Code 127 (audit D1): the capsule toast, as in
            // the phone shell.
            SnackbarHost(
                snackbar,
                snackbar = { data ->
                    app.xreader.ui.common.DesignSnackbar(data)
                }
            )
        }
    ) { padding ->
        // v1.0.4 (D1): same backdrop stage as the phone shell.
        // v1.0.7: same bloom / background / grain treatment.
        val backdropFile = appearance.backgroundImage?.let { name ->
            File(container.bookStorage.filesDir, "backgrounds/$name")
        }
        val grainOn = appearance.grain && !shellImmersive(navController) &&
            appearance.performanceMode !=
                app.xreader.data.prefs.PerformanceMode.SMOOTH &&
            app.xreader.data.prefs.PerformancePolicy.tierForRam(
                container.totalRamMb()
            ) != app.xreader.data.prefs.PerfTier.MINIMAL
        Box(Modifier.fillMaxSize()) {
            MeshBackdrop(
                Modifier.fillMaxSize(),
                bloom = appearance.bloom,
                backgroundFile = backdropFile
            )
            Row(Modifier.fillMaxSize().padding(padding)) {
                AnimatedVisibility(
                    visible = !shellImmersive(navController),
                    enter = fadeIn(fadeTween<Float>()),
                    exit = fadeOut(fadeTween<Float>())
                ) {
                val railSourcesState by sourcesViewModel.state
                    .collectAsStateWithLifecycle()
                // v1.7 Patch 1 (item 4): a newer release known
                // raises the Profile tab's badge (same system).
                val railUpdateState by appUpdateViewModel.state
                    .collectAsStateWithLifecycle()
                NavRail(
                    selected = selectedTab(navController),
                    reduceMotion = appearance.reduceMotion,
                    onSelect = { tab -> navigateToTab(navController, tab) },
                    onAddBook = onAddBook,
                    labelStyle = libraryState.tabLabelStyle,
                    exploreBadgeCount =
                        railSourcesState.keiyoushiPendingUpdateCount,
                    updateAvailable = railUpdateState.release != null
                )
                }
                XreaderNavHost(
                    navController, container,
                    Modifier.weight(1f),
                    appearance.reduceMotion, onPhaseNote,
                    libraryViewModel, downloadsViewModel, opdsViewModel,
                    sourcesViewModel, linkAddViewModel, onAddBook, onExport,
                    appUpdateViewModel = appUpdateViewModel,
                    packViewModel = packViewModel
                )
            }
            if (grainOn) {
                GrainOverlay(appearance.grainIntensity, Modifier.fillMaxSize())
            }
        }
    }
}

/**
 * Patch 8: the tab-travel direction for the NavHost transitions'
 * directional nudge — +1 when [toRoute] is a LATER tab than
 * [fromRoute] in the Tab enum's declared order, −1 when earlier,
 * 0 when either endpoint is not a tab or both are the same tab.
 * Direction comes from Tab.entries ordinals: the shell's tabRoutes
 * set carries membership only, never order, so it cannot be read
 * for this.
 */
private fun tabTravelDirection(fromRoute: String?, toRoute: String?): Int {
    val from = Tab.entries.firstOrNull { it.route == fromRoute } ?: return 0
    val to = Tab.entries.firstOrNull { it.route == toRoute } ?: return 0
    return when {
        to.ordinal > from.ordinal -> 1
        to.ordinal < from.ordinal -> -1
        else -> 0
    }
}

@Composable
internal fun XreaderNavHost(
    navController: NavHostController,
    container: AppContainer,
    modifier: Modifier,
    reduceMotion: Boolean,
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
    // Code-129 motion pass: the host's one motion decision.
    // The shells pass the Appearance reduce-motion preference;
    // under the Material 3 family the user's three-way Motion
    // choice joins it here — a REDUCED pick reduces every
    // transition and every hosted surface that takes this
    // flag, exactly as EditorialThemeRoot already maps it
    // onto the face's MotionScheme. (STANDARD keeps the
    // spring travel; only its M3 component specs soften, via
    // that same theme mapping.) The choice is M3-scoped
    // state, so it joins only while an M3-family design is
    // active — Nocturne's decision stays the Appearance
    // preference alone, exactly as before.
    val hostDesign = app.xreader.ui.theme.LocalDesignState.current
    val effectiveReduceMotion = reduceMotion ||
        (hostDesign.design != app.xreader.data.prefs.AppDesign.NOCTURNE &&
            hostDesign.motionChoice ==
                app.xreader.data.prefs.M3MotionChoice.REDUCED)
    val scope = rememberCoroutineScope()
    // v1.5.1 (item 7): the same content-navigation guard as in
    // MainScaffold, scoped to this host (destinations live here):
    // singleTop + identical-route debounce, so a double-tap can
    // never stack a book/reader destination mid-transition.
    var lastContentNavRoute by remember {
        androidx.compose.runtime.mutableStateOf<String?>(null)
    }
    var lastContentNavAt by remember {
        androidx.compose.runtime.mutableStateOf(0L)
    }
    val navigateContent: (String) -> Unit = { route ->
        val now = android.os.SystemClock.uptimeMillis()
        val duplicate = route == lastContentNavRoute &&
            now - lastContentNavAt < 900L
        if (!duplicate) {
            lastContentNavRoute = route
            lastContentNavAt = now
            navController.navigate(route) { launchSingleTop = true }
        }
    }
    // v1.5.6 (§2): the ONE chapter-open door for every destination
    // in this host — book page, Library Continue Reading and
    // History all resolve through ReaderRouteResolver before any
    // reader opens (Komikku verdicts launch the Activity directly;
    // Downloads/Explore reach the reader only through the book
    // page, §2.2 entry points 6/7, so they inherit this door).
    val routeResolver = remember(container) { readerRouteResolverFor(container) }
    val hostContext = androidx.compose.ui.platform.LocalContext.current
    val openReader: (Long, Int) -> Unit = { bookId, chapterIndex ->
        scope.launch {
            openReaderViaResolver(
                routeResolver, bookId, chapterIndex, hostContext, navigateContent
            )
        }
    }
    // v1.3.2 (scope D): the all-sources search VM, created at
    // nav-host level (the destinations that use it live here).
    val globalSearchViewModel = androidx.lifecycle.viewmodel.compose
        .viewModel<GlobalSearchViewModel>(
            factory = GlobalSearchViewModel.factory(container)
        )
    androidx.compose.runtime.LaunchedEffect(globalSearchViewModel) {
        globalSearchViewModel.openedBook.collect { bookId ->
            navigateContent("book/$bookId")
        }
    }
    // v1.3.2 (scope A2): THE session hand-off, shared by every
    // surface (catalogue, book page, reader): open the sanctioned
    // one-time screen for a source — solve its check or sign in
    // on the site's own page — in the mode the failure itself
    // called for. The screen keeps only the session's cookies;
    // the app never sees a password.
    val openSessionHandoff: (
        Long, app.xreader.data.extension.SessionNeed.Kind, String?
    ) -> Unit = { extId, kind, targetUrl ->
        scope.launch {
            val ext = container.database
                .installedExtensionDao().getById(extId)
            val firstHost = ext?.let {
                app.xreader.data.extension.ExtensionPermissions
                    .parse(it.permissionsJson)
                    .domains.firstOrNull()
            }
            if (ext != null && firstHost != null) {
                sourcesViewModel.startLogin(
                    sessionKey = sourcesViewModel.sessionKeyFor(extId),
                    url = "https://$firstHost",
                    title = ext.displayName,
                    mode = when (kind) {
                        app.xreader.data.extension
                            .SessionNeed.Kind.SITE_CHECK ->
                            app.xreader.ui.sources.LoginMode.SITE_CHECK
                        app.xreader.data.extension
                            .SessionNeed.Kind.SIGN_IN ->
                            app.xreader.ui.sources.LoginMode.SIGN_IN
                    },
                    // v1.3.4 (U3): the failure's own page (e.g.
                    // the reader page where the check widget
                    // lives) when the caller named one.
                    targetUrl = targetUrl
                )
                navController.navigate("login")
            } else {
                onPhaseNote(
                    "This source doesn't declare a site to sign in to"
                )
            }
        }
    }
    val coverFile: (String?) -> File? = { path ->
        path?.let { container.bookStorage.resolve(it) }
    }
    val assetFile: (Long, String) -> File = { bookId, name ->
        // v1.5.7 (scope F smoothness): contentDir() mkdirs on
        // every call — a filesystem write on the composition
        // thread for a read-side path. contentFile resolves
        // the same path without creating anything.
        container.bookStorage.contentFile(bookId, "img-$name")
    }
    // Phase 5: one sync brain for the whole shell — the Sync screen
    // uses it, and opening the app gives auto-sync its chance (it is
    // quiet, off by default, and never blocks reading).
    val syncViewModel = androidx.lifecycle.viewmodel.compose
        .viewModel<app.xreader.ui.sync.SyncViewModel>(
            factory = app.xreader.ui.sync.SyncViewModel.factory(container)
        )
    androidx.compose.runtime.LaunchedEffect(syncViewModel) {
        syncViewModel.autoSyncIfDue()
    }
    // v1.0.4 (D8) + Patch 8 (Orion transitions retune): PUSHED
    // routes use the user's Apple stack geometry, shortened by
    // Patch 8 — slide in over 1/6 of the width, parallax drift
    // scaled to match (width/24, in the engine). Tab-to-tab
    // switches: the visible-layer fix round (§D) replaced Patch
    // 8's 12.dp nudge on the 240 ms crossfade — invisible on the
    // owner's phone — with a real directional travel (width/5
    // on the 320 ms TAB_SWITCH_MS token, slide + fade
    // phase-locked; the adapters take the reduce-motion fact
    // and yield the plain crossfade under it). The stack
    // geometry is NOT touched. The branch is the engine's pure
    // isTabSwitch over the two endpoint routes.
    // Travel-choreography round (2026-11-16,
    // SPEC-NAV-TRAVEL-WAVE-2026-11-16 §A): tab-to-tab was
    // INSTANT — the tabEnter / tabExit adapters yielded None
    // off the reduced-motion path, so the incoming tab was
    // simply there at the tap and the dock marker's travel was
    // the only motion (the fade-through survives only in the
    // Novels ↔ Manga side switch and the reduced-motion
    // crossfade). Micro-build M (2026-11-21): the adapters ran
    // SlideFade — the owner's picked ColorOS 17 default
    // (direction-aware slide + fade + scale; see MotionSpecs)
    // — while the reduced-motion crossfade is unchanged.
    // Code-129 motion pass (2026-11-25): SlideFade's travel
    // and scale moved from timed tweens onto the Spatial
    // spring inside the adapters (geometry and fades kept) —
    // the spring switch is the tab default now.
    // The stack geometry is still NOT touched.
    val tabRoutes = remember { Tab.entries.map { it.route }.toSet() }
    // Liquid Glass, piece 3 (Dock Glass): the destination content
    // itself is a haze source (zIndex 1, above the MeshBackdrop
    // base at zIndex 0), so the dock's glass samples the ACTUAL
    // page scrolling beneath it, not only the static mesh. Since
    // the fix round (§A) the dock overlays the page, so the
    // claim is geometrically true: the page draws under the bar
    // and this source carries it. Gated on the same
    // glass.blurLive flag as the MeshBackdrop source (the fix
    // round migrated both gates off the FROSTED style check):
    // on the plain paths (TINTED/SOLID, or a blur choice this
    // device resolves down to tinted) no source node exists at
    // all — glass-free by construction, as before. The gate and
    // the tier resolver agree by construction: the theme
    // resolves the tier through the same resolveGlassTier the
    // dock uses, and blurLive is exactly "a blur tier is live".
    val glass = LocalGlassSettings.current
    val haze = LocalHazeState.current
    NavHost(
        navController = navController,
        startDestination = Tab.Library.route,
        modifier = modifier.let {
            if (haze != null && glass.blurLive) it.hazeSource(haze, zIndex = 1f) else it
        },
        enterTransition = {
            if (SpringMotionEngine.isTabSwitch(
                    initialState.destination.route,
                    targetState.destination.route, tabRoutes
                )
            ) tabEnter(
                tabTravelDirection(
                    initialState.destination.route, targetState.destination.route
                ),
                effectiveReduceMotion
            ) else stackEnter(effectiveReduceMotion)
        },
        exitTransition = {
            if (SpringMotionEngine.isTabSwitch(
                    initialState.destination.route,
                    targetState.destination.route, tabRoutes
                )
            ) tabExit(
                tabTravelDirection(
                    initialState.destination.route, targetState.destination.route
                ),
                effectiveReduceMotion
            ) else stackExit(effectiveReduceMotion)
        },
        popEnterTransition = {
            if (SpringMotionEngine.isTabSwitch(
                    initialState.destination.route,
                    targetState.destination.route, tabRoutes
                )
            ) tabEnter(
                tabTravelDirection(
                    initialState.destination.route, targetState.destination.route
                ),
                effectiveReduceMotion
            ) else stackPopEnter(effectiveReduceMotion)
        },
        popExitTransition = {
            if (SpringMotionEngine.isTabSwitch(
                    initialState.destination.route,
                    targetState.destination.route, tabRoutes
                )
            ) tabExit(
                tabTravelDirection(
                    initialState.destination.route, targetState.destination.route
                ),
                effectiveReduceMotion
            ) else stackPopExit(effectiveReduceMotion)
        }
    ) {
        composable(Tab.Library.route) {
            val appearance by container.appearancePrefs.state
                .collectAsStateWithLifecycle(
                    initialValue = app.xreader.data.prefs.AppearanceState()
                )
            // Code 122 (S36): the update card's real state for
            // the M3 Library's in-flow host — the same
            // AppUpdateViewModel the Nocturne overlay reads,
            // with the overlay's own callback wiring.
            val libraryUpdateState by appUpdateViewModel.state
                .collectAsStateWithLifecycle()
            LibraryScreen(
                viewModel = libraryViewModel,
                coverFile = coverFile,
                reduceMotion = effectiveReduceMotion,
                onAddBook = onAddBook,
                onOpenBook = { bookId -> navigateContent("book/$bookId") },
                // v1.5.6 (§2.2 entry point 2): Library Continue
                // Reading resolves through the routing law.
                onContinueReading = { bookId, chapterIndex ->
                    openReader(bookId, chapterIndex)
                },
                onProfile = { navController.navigate("profile") },
                onOpenAddList = { navController.navigate("addList") },
                // Visible-layer fix round (§E): the Library filter
                // sheet's "New chapters" row opens the updates
                // page — a plain navigate like the add-list door
                // (NOT navigateContent: no reader-routing needed).
                onOpenUpdates = { navController.navigate("updates") },
                // Code 122 (S36): the in-flow update card's
                // doors — the UpdateCardOverlay's wiring,
                // verbatim (UpdateCard's own callback set).
                updateState = libraryUpdateState,
                onUpdateNow = { appUpdateViewModel.startDownload() },
                onDismissUpdate = { appUpdateViewModel.dismissCard() },
                onInstallUpdate = { appUpdateViewModel.install() },
                onCancelUpdateDownload = {
                    appUpdateViewModel.cancelDownload()
                },
                onOpenUpdateInstallSettings = {
                    appUpdateViewModel.openInstallPermissionSettings()
                },
                coverGlow = appearance.coverGlow &&
                    appearance.bookColours !=
                    app.xreader.data.prefs.BookColoursScope.BOOK_PAGE_ONLY,
                // Nav-bar styles (v1.6.2): the side switch rides
                // the same indicator language as the dock — its
                // travel shortens on the tier this device resolves.
                indicatorPerfTier =
                    app.xreader.data.prefs.PerformancePolicy.resolve(
                        appearance.performanceMode,
                        container.totalRamMb(),
                        appearance.coverGlow
                    ).tier
            )
        }
        composable(Tab.Recommend.route) {
            // Code 139 (Item 2 / B9): the Recommend page — one
            // shared destination in the shared NavHost, so
            // BOTH faces reach the same page (the "storage"
            // pattern from wave 1). It rides the shell's
            // SourcesViewModel (the pool state + its doors)
            // and the host's all-sources search VM — the same
            // instances Explore uses, so a search started here
            // and one started there are the same search.
            app.xreader.ui.sources.RecommendScreen(
                viewModel = sourcesViewModel,
                searchViewModel = globalSearchViewModel,
                onOpenBook = { bookId -> navigateContent("book/$bookId") },
                coverFile = coverFile
            )
        }
        composable("updates") {
            app.xreader.ui.library.UpdatesScreen(
                viewModel = libraryViewModel,
                coverFile = coverFile,
                onBack = { navController.popBackStack() },
                onOpenBook = { bookId -> navigateContent("book/$bookId") },
                // Code 122 (R6): the M3 empty state's door
                // lands on the Explore tab.
                onOpenExplore = { navigateToTab(navController, Tab.Browse) }
            )
        }
        composable("addList") {
            val addListViewModel: app.xreader.ui.library.AddListViewModel =
                androidx.lifecycle.viewmodel.compose.viewModel(
                    factory = app.xreader.ui.library.AddListViewModel
                        .factory(container)
                )
            app.xreader.ui.library.AddListScreen(
                viewModel = addListViewModel,
                onBack = { navController.popBackStack() }
            )
        }
        composable(Tab.Browse.route) { entry ->
            // v1.0.5 (C3): Browse is the neat list; OPDS servers
            // fold into it, adding and the store are pushed screens.
            val opdsServers by opdsViewModel.servers
                .collectAsStateWithLifecycle()
            // Nav-bar styles (v1.6.2): Explore's side switch gets
            // the same indicator wiring as the Library's — the
            // nav prefs and the resolved tier, collected here
            // where the container is in scope.
            val browseLibrary by container.libraryPrefs.state
                .collectAsStateWithLifecycle(
                    initialValue = app.xreader.data.library.LibraryState()
                )
            val browseAppearance by container.appearancePrefs.state
                .collectAsStateWithLifecycle(
                    initialValue = app.xreader.data.prefs.AppearanceState()
                )
            // v1.3.2 (scope D): a "Find this title" from a book
            // page arrives as a preset on THIS entry — run it in
            // Explore's own search field, then clear it.
            androidx.compose.runtime.LaunchedEffect(entry) {
                entry.savedStateHandle
                    .getStateFlow<String?>("presetQuery", null)
                    .collect { preset ->
                        if (!preset.isNullOrBlank()) {
                            entry.savedStateHandle["presetQuery"] = null
                            globalSearchViewModel.setQuery(preset)
                            globalSearchViewModel.search()
                        }
                    }
            }
            SourcesScreen(
                viewModel = sourcesViewModel,
                searchViewModel = globalSearchViewModel,
                onOpenSource = { extId, sourceId ->
                    navigateContent("source/$extId/${android.net.Uri.encode(sourceId)}")
                },
                onOpenExtension = { extId -> navController.navigate("extensions/$extId") },
                onOpenOpdsServers = { navController.navigate("opdsServers") },
                onAddSource = { navController.navigate("addSource") },
                // Code 122 (R2): the M3 foot door goes DIRECTLY
                // to Add from link — the addSource route's own
                // link-door wiring, verbatim (the section
                // showing is authoritative for the saved
                // source's kind).
                onAddFromLink = {
                    linkAddViewModel.setIntendedKind(
                        sourcesViewModel.state.value.librarySide
                    )
                    navController.navigate("addFromLink")
                },
                onOpenStore = { navController.navigate("sourceStore") },
                onOpenManageSources = { navController.navigate("manageSources") },
                // v1.5.39 (item 4): straight to the manga
                // shelf — the Keiyoushi repo's own route,
                // resolved by the same identity test the
                // store uses; the store is the fallback if
                // the row somehow isn't there yet.
                onOpenMangaSources = {
                    val shelfRepo = sourcesViewModel.state.value
                        .repos.firstOrNull { repo ->
                            app.xreader.data.extension
                                .KeiyoushiIndex.isKeiyoushiRepo(
                                    repo.name, repo.indexUrl
                                )
                        }
                    if (shelfRepo != null) {
                        navController.navigate("repo/${shelfRepo.id}")
                    } else {
                        navController.navigate("sourceStore")
                    }
                },
                opdsServers = opdsServers,
                onOpenOpdsServer = { server ->
                    opdsViewModel.openServer(server)
                    navController.navigate("opds/${server.id}")
                },
                onOpenBook = { bookId ->
                    navigateContent("book/$bookId")
                },
                coverFile = coverFile,
                // Nav-bar styles (v1.6.2): see the collects above.
                indicatorStyle = browseLibrary.navIndicatorStyle,
                indicatorColour = if (
                    browseLibrary.navIndicatorColourMode ==
                    app.xreader.data.library.NavIndicatorColourMode.CUSTOM
                ) {
                    Color(browseLibrary.navIndicatorColourArgb.toInt())
                } else {
                    Color.Unspecified
                },
                indicatorPerfTier =
                    app.xreader.data.prefs.PerformancePolicy.resolve(
                        browseAppearance.performanceMode,
                        container.totalRamMb(),
                        browseAppearance.coverGlow
                    ).tier,
                reduceMotion = effectiveReduceMotion
            )
        }
        composable("manageSources") {
            // v1.5.2 (FIX-15, round-8 placement rule): no
            // consumer outside this route, so the model is
            // created HERE, localised — not threaded through
            // the shells from the host.
            val manageSourcesViewModel =
                androidx.lifecycle.viewmodel.compose.viewModel<app.xreader.ui.sources.ManageSourcesViewModel>(
                    factory = app.xreader.ui.sources.ManageSourcesViewModel.factory(container)
                )
            SettingsM3Theme(
                design = LocalDesignState.current,
                reduceMotion = effectiveReduceMotion
            ) {
            app.xreader.ui.sources.ManageSourcesScreen(
                viewModel = manageSourcesViewModel,
                onBack = { navController.popBackStack() },
                // Code 122 (R15): the per-row overflow's doors.
                onOpenDetails = { extId ->
                    navController.navigate("extensions/$extId")
                },
                onOpenPreferences = { extId ->
                    // The extension's FIRST source's preferences
                    // — resolved through the extension service,
                    // the shape the catalogue's own settings door
                    // navigates (sourcePrefs/{extId}/{sourceId}).
                    scope.launch {
                        val firstSourceId = container.extensionService
                            .sourcesOf(extId).getOrNull()
                            ?.firstOrNull()?.source?.id
                        if (firstSourceId != null) {
                            navController.navigate(
                                "sourcePrefs/$extId/" +
                                    android.net.Uri.encode(firstSourceId)
                            )
                        }
                    }
                },
                onRemoveSource = { extId ->
                    // The detail page's uninstall, verbatim:
                    // resolve the row, then repoManager.
                    scope.launch {
                        val ext = container.database
                            .installedExtensionDao().getById(extId)
                        if (ext != null) {
                            container.repoManager.uninstall(ext)
                        }
                    }
                }
            )
            }
        }
        composable("addSource") {
            app.xreader.ui.sources.AddSourceScreen(
                viewModel = sourcesViewModel,
                onBack = { navController.popBackStack() },
                onAddFromLink = {
                    // v1.4.3: file by ENTRY SECTION — the
                    // section showing when "Add a link" was
                    // tapped is authoritative for the saved
                    // source's kind (Manga → manga source,
                    // Novels → novel source).
                    linkAddViewModel.setIntendedKind(
                        sourcesViewModel.state.value.librarySide
                    )
                    navController.navigate("addFromLink")
                },
                onOpenStore = { navController.navigate("sourceStore") },
                onOpenRepo = { repoId ->
                    navController.navigate("repo/$repoId")
                },
                // Code 122 (R16): the Built-in sources door —
                // the same route the Source store's own
                // onOpenBuiltIn navigates to.
                onOpenBuiltIn = { navController.navigate("repoBuiltIn") }
            )
        }
        composable("sourceStore") {
            app.xreader.ui.sources.SourceStoreScreen(
                viewModel = sourcesViewModel,
                packViewModel = packViewModel,
                onBack = { navController.popBackStack() },
                onOpenRepo = { repoId ->
                    navController.navigate("repo/$repoId")
                },
                onOpenBuiltIn = { navController.navigate("repoBuiltIn") },
                onAddRepo = { navController.navigate("addSource") }
            )
        }
        // v1.3.2 (scope E): one repository's own screen — its
        // full source list, searchable, novels-led.
        composable(
            "repo/{repoId}",
            arguments = listOf(
                androidx.navigation.navArgument("repoId") {
                    type = androidx.navigation.NavType.LongType
                }
            )
        ) { entry ->
            val repoId = entry.arguments?.getLong("repoId") ?: 0L
            val repoState by sourcesViewModel.state
                .collectAsStateWithLifecycle()
            val repo = repoState.repos.firstOrNull { it.id == repoId }
            app.xreader.ui.sources.RepoSourcesScreen(
                viewModel = sourcesViewModel,
                repo = repo,
                onBack = { navController.popBackStack() },
                onOpenExtension = { extId ->
                    navController.navigate("extensions/$extId")
                }
            )
        }
        composable("repoBuiltIn") {
            app.xreader.ui.sources.RepoSourcesScreen(
                viewModel = sourcesViewModel,
                repo = null,
                onBack = { navController.popBackStack() },
                onOpenExtension = { extId ->
                    navController.navigate("extensions/$extId")
                },
                builtIn = true
            )
        }
        composable("opdsServers") {
            BrowseScreen(
                viewModel = opdsViewModel,
                onOpenServer = { server ->
                    opdsViewModel.openServer(server)
                    navController.navigate("opds/${server.id}")
                }
            )
        }
        composable(
            "source/{extId}/{sourceId}",
            arguments = listOf(
                androidx.navigation.navArgument("extId") {
                    type = androidx.navigation.NavType.LongType
                },
                androidx.navigation.navArgument("sourceId") {
                    type = androidx.navigation.NavType.StringType
                }
            )
        ) { entry ->
            val extId = entry.arguments?.getLong("extId") ?: 0L
            val sourceId = entry.arguments?.getString("sourceId") ?: ""
            val viewModel = androidx.lifecycle.viewmodel.compose.viewModel<SourceCatalogViewModel>(
                key = "source-$extId-$sourceId",
                factory = SourceCatalogViewModel.factory(container, extId, sourceId)
            )
            androidx.compose.runtime.LaunchedEffect(viewModel) {
                viewModel.messages.collect { msg -> onPhaseNote(msg) }
            }
            SourceCatalogScreen(
                viewModel = viewModel,
                extensionId = extId,
                onBack = { navController.popBackStack() },
                onOpenBook = { bookId -> navigateContent("book/$bookId") },
                // v1.3.2 (scope A2): the catalogue's hand-off.
                onSessionHandoff = { kind ->
                    openSessionHandoff(extId, kind, null)
                },
                // Keiyoushi player (K5): the source's own
                // settings (its extension preferences).
                onOpenSourceSettings = {
                    navController.navigate(
                        "sourcePrefs/$extId/${android.net.Uri.encode(sourceId)}"
                    )
                }
            )
        }
        // Keiyoushi player (K5): one player source's own
        // settings — the extension's preference screen, hosted
        // headlessly and rendered natively.
        composable(
            "sourcePrefs/{extId}/{sourceId}",
            arguments = listOf(
                androidx.navigation.navArgument("extId") {
                    type = androidx.navigation.NavType.LongType
                },
                androidx.navigation.navArgument("sourceId") {
                    type = androidx.navigation.NavType.StringType
                }
            )
        ) { entry ->
            val extId = entry.arguments?.getLong("extId") ?: 0L
            val sourceId = entry.arguments?.getString("sourceId") ?: ""
            val viewModel = androidx.lifecycle.viewmodel.compose.viewModel<app.xreader.ui.sources.SourcePreferencesViewModel>(
                key = "source-prefs-$extId-$sourceId",
                factory = app.xreader.ui.sources.SourcePreferencesViewModel.factory(container, extId, sourceId)
            )
            androidx.compose.runtime.LaunchedEffect(viewModel) {
                viewModel.messages.collect { msg -> onPhaseNote(msg) }
            }
            SettingsM3Theme(
                design = LocalDesignState.current,
                reduceMotion = effectiveReduceMotion
            ) {
            app.xreader.ui.sources.SourcePreferencesScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
            }
        }
        composable(
            "extensions/{extId}",
            arguments = listOf(
                androidx.navigation.navArgument("extId") {
                    type = androidx.navigation.NavType.LongType
                }
            )
        ) { entry ->
            val extId = entry.arguments?.getLong("extId") ?: 0L
            val viewModel = androidx.lifecycle.viewmodel.compose.viewModel<ExtensionDetailViewModel>(
                key = "ext-detail-$extId",
                factory = ExtensionDetailViewModel.factory(container, extId)
            )
            androidx.compose.runtime.LaunchedEffect(viewModel) {
                viewModel.messages.collect { msg -> onPhaseNote(msg) }
            }
            SettingsM3Theme(
                design = LocalDesignState.current,
                reduceMotion = effectiveReduceMotion
            ) {
            ExtensionDetailScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onLogin = {
                    val ext = viewModel.state.value.extension
                    if (ext != null) {
                        val firstHost = app.xreader.data.extension.ExtensionPermissions
                            .parse(ext.permissionsJson).domains.firstOrNull()
                        if (firstHost != null) {
                            // v1.0.6 (W4.3): a browser-view source
                            // whose health says NEEDS_SETUP almost
                            // always wants the site's human check,
                            // not a password — open in that mode.
                            val detailState = viewModel.state.value
                            sourcesViewModel.startLogin(
                                sessionKey = sourcesViewModel.sessionKeyFor(extId),
                                url = "https://$firstHost",
                                title = ext.displayName,
                                mode = if (
                                    detailState.linkConfig?.needsRendering == true &&
                                    detailState.health?.state ==
                                    app.xreader.data.extension.SourceHealthState.NEEDS_SETUP
                                ) {
                                    app.xreader.ui.sources.LoginMode.SITE_CHECK
                                } else {
                                    app.xreader.ui.sources.LoginMode.SIGN_IN
                                }
                            )
                            navController.navigate("login")
                        } else {
                            onPhaseNote("This source doesn't declare a site to sign in to")
                        }
                    }
                },
                onOpenSource = { sourceId ->
                    navigateContent("source/$extId/${android.net.Uri.encode(sourceId)}")
                }
            )
            }
        }
        composable("login") {
            val request by sourcesViewModel.loginRequest
                .collectAsStateWithLifecycle()
            val current = request
            // v1.3.3 (scope S4): EXACTLY ONE pop. v1.3.2 popped
            // in onDone AND again from this null branch when
            // clearing the request recomposed the destination —
            // the double pop landed the user past the book page
            // on a blank screen after a successful sign-in.
            // Now the buttons only clear the request; this
            // branch owns the single pop, and only when a
            // request was actually shown (a stray navigation
            // to "login" with nothing pending must not eat a
            // back-stack entry either).
            var sawRequest by androidx.compose.runtime.remember {
                androidx.compose.runtime.mutableStateOf(false)
            }
            if (current != null) sawRequest = true
            androidx.compose.runtime.LaunchedEffect(current == null) {
                if (current == null && sawRequest) {
                    sawRequest = false
                    navController.popBackStack()
                }
            }
            if (current != null) {
                LoginScreen(
                    request = current,
                    viewModel = sourcesViewModel,
                    onDone = {
                        sourcesViewModel.clearLoginRequest()
                    },
                    onCancel = {
                        sourcesViewModel.clearLoginRequest()
                    }
                )
            }
        }
        composable("addFromLink") {
            AddFromLinkScreen(
                viewModel = linkAddViewModel,
                sessionSaved = sourcesViewModel.sessionSaved,
                onRequestLogin = { loginRequest ->
                    sourcesViewModel.startLogin(
                        sessionKey = loginRequest.sessionKey,
                        url = loginRequest.url,
                        title = loginRequest.title,
                        mode = loginRequest.mode
                    )
                    navController.navigate("login")
                },
                onOpenBook = { bookId -> navigateContent("book/$bookId") },
                onBack = { navController.popBackStack() }
            )
        }
        composable(
            "opds/{serverId}",
            arguments = listOf(
                androidx.navigation.navArgument("serverId") {
                    type = androidx.navigation.NavType.LongType
                }
            )
        ) { entry ->
            val serverName = opdsViewModel.servers.value
                .firstOrNull { it.id == entry.arguments?.getLong("serverId") }?.name ?: "Catalog"
            OpdsCatalogScreen(
                viewModel = opdsViewModel,
                serverName = serverName,
                onBack = { navController.popBackStack() }
            )
        }
        composable(Tab.Downloads.route) {
            DownloadsScreen(
                viewModel = downloadsViewModel,
                coverFile = coverFile,
                reduceMotion = effectiveReduceMotion,
                onMakeEpub = { group: BookDownloads -> onExport(group.book, "epub") },
                onOpenBook = { bookId -> navigateContent("book/$bookId") },
                onOpenCustomise = { navController.navigate("customise") },
                // Code 120 completion (R4): the M3 downloads
                // sort cycles into DesignPrefs.
                onDownloadsSortChange = { sort ->
                    scope.launch {
                        container.designPrefs.setDownloadsSort(sort)
                    }
                }
            )
        }
        composable(Tab.Me.route) {
            // The Me tab (R08): the v1.0.1 "More" hub, dissolved into
            // Me — same destinations, now behind the labelled tab the
            // user asked for. R06 grows this into the full Me home.
            val profileViewModel = androidx.lifecycle.viewmodel.compose
                .viewModel<app.xreader.ui.profile.ProfileViewModel>(
                    key = "me-header",
                    factory = app.xreader.ui.profile.ProfileViewModel.factory(container)
                )
            val meState by profileViewModel.state.collectAsStateWithLifecycle()
            val meScope = androidx.compose.runtime.rememberCoroutineScope()
            // v1.0.5 (E1): the heal sweep's one calm line, until
            // dismissed.
            val healNote by container.sourcePrefs.healNote
                .collectAsStateWithLifecycle(initialValue = null)
            // Patch 10: the Generated art door's LIVE count — the
            // same observeAllArt feed the gallery itself reads.
            val allArt by container.database.loreArtDao().observeAllArt()
                .collectAsStateWithLifecycle(initialValue = emptyList())
            MoreScreen(
                onAppearance = { navController.navigate("appearance") },
                onLabs = { navController.navigate("labs") },
                onAbout = { navController.navigate("about") },
                onProviders = { navController.navigate("providers") },
                onSpeech = { navController.navigate("speech") },
                onSync = { navController.navigate("sync") },
                onProfile = { navController.navigate("profile") },
                onMigration = { navController.navigate("migration") },
                onHistory = { navController.navigate("history") },
                onCustomise = { navController.navigate("customise") },
                onStorage = { navController.navigate("storage") },
                onVocab = { navController.navigate("vocab") },
                onUpdatesAbout = { navController.navigate("appUpdates") },
                meName = meState.profile?.displayName ?: "",
                meLevel = meState.profile?.level ?: 1,
                meTitle = meState.title,
                meStreak = meState.stats.currentStreak,
                healNote = healNote,
                onDismissHealNote = {
                    meScope.launch { container.sourcePrefs.setHealNote(null) }
                },
                onGeneratedArt = { navController.navigate("generatedArt") },
                artCount = allArt.size
            )
        }
        composable("more") {
            // Legacy route (old internal links / widget era): never a
            // dead end — land on the Me tab.
            androidx.compose.runtime.LaunchedEffect(Unit) {
                navigateToTab(navController, Tab.Me)
            }
        }
        // v1.3.2 (scope D): the standalone "globalSearch" route
        // is retired — searching every source happens in Explore
        // itself now (the field at its top). Old internal links
        // land on Explore rather than a dead end.
        composable("globalSearch") {
            androidx.compose.runtime.LaunchedEffect(Unit) {
                navigateToTab(navController, Tab.Browse)
            }
        }
        composable(Tab.History.route) {
            // History is a first-class tab now (R08); its header back
            // arrow returns to Library instead of popping (a tab has
            // nothing to pop to).
            val viewModel = androidx.lifecycle.viewmodel.compose.viewModel<
                app.xreader.ui.more.HistoryViewModel>(
                factory = app.xreader.ui.more.HistoryViewModel.factory(container)
            )
            // Code 127 (audit D3): History's delete-outcome
            // messages ride the shell snackbar channel (the
            // capsule toast in Nocturne, stock in the Material
            // 3 face) like the Library's — the screen's own
            // platform-Toast collector is gone.
            androidx.compose.runtime.LaunchedEffect(viewModel) {
                viewModel.messages.collect { msg -> onPhaseNote(msg) }
            }
            app.xreader.ui.more.HistoryScreen(
                viewModel = viewModel,
                coverFile = coverFile,
                reduceMotion = effectiveReduceMotion,
                onBack = { navigateToTab(navController, Tab.Library) },
                // v1.5.6 (§2.2 entry point 3): a History tap
                // resolves through the routing law.
                onOpenBook = { bookId, chapterIndex ->
                    openReader(bookId, chapterIndex)
                }
            )
        }
        composable("customise") {
            val viewModel = androidx.lifecycle.viewmodel.compose.viewModel<
                app.xreader.ui.more.CustomiseViewModel>(
                factory = app.xreader.ui.more.CustomiseViewModel.factory(container)
            )
            SettingsM3Theme(
                design = LocalDesignState.current,
                reduceMotion = effectiveReduceMotion
            ) {
            app.xreader.ui.more.CustomiseScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
            }
        }
        composable("storage") {
            // Code 139 (B7): Storage is its own destination —
            // the Me hub's Storage door lands here in both
            // faces. Its OWN CustomiseViewModel instance (this
            // back-stack entry's), per the Goldfish correction:
            // all storage state rides the same view model the
            // Customise pages used, only the door moved.
            val viewModel = androidx.lifecycle.viewmodel.compose.viewModel<
                app.xreader.ui.more.CustomiseViewModel>(
                factory = app.xreader.ui.more.CustomiseViewModel.factory(container)
            )
            SettingsM3Theme(
                design = LocalDesignState.current,
                reduceMotion = effectiveReduceMotion
            ) {
            app.xreader.ui.more.StorageScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
            }
        }
        composable("profile") {
            val viewModel = androidx.lifecycle.viewmodel.compose
                .viewModel<app.xreader.ui.profile.ProfileViewModel>(
                    factory = app.xreader.ui.profile.ProfileViewModel.factory(container)
                )
            app.xreader.ui.profile.ProfileScreen(
                viewModel = viewModel,
                container = container,
                onBack = { navController.popBackStack() },
                reduceMotion = effectiveReduceMotion,
                lowRam = remember {
                    val manager = navController.context
                        .getSystemService(android.content.Context.ACTIVITY_SERVICE)
                        as android.app.ActivityManager
                    val info = android.app.ActivityManager.MemoryInfo()
                    manager.getMemoryInfo(info)
                    info.totalMem / (1024L * 1024L) <= 2048L
                },
                onOpenHistory = { navController.navigate("history") },
                onOpenSync = { navController.navigate("sync") },
                onOpenCustomise = { navController.navigate("customise") },
                onOpenVocab = { navController.navigate("vocab") }
            )
        }
        composable("migration") {
            val viewModel = androidx.lifecycle.viewmodel.compose
                .viewModel<app.xreader.ui.migration.MigrationViewModel>(
                    factory = app.xreader.ui.migration.MigrationViewModel.factory(container)
                )
            app.xreader.ui.migration.MigrationScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onAddFromLink = {
                    // Migration isn't section-scoped: clear any
                    // section stamp from an earlier add so the
                    // learner's own default decides here.
                    linkAddViewModel.setIntendedKind(null)
                    navController.navigate("addFromLink")
                }
            )
        }
        composable("providers") {
            val viewModel = androidx.lifecycle.viewmodel.compose
                .viewModel<app.xreader.ui.ai.ProvidersViewModel>(
                    factory = app.xreader.ui.ai.ProvidersViewModel.factory(container)
                )
            SettingsM3Theme(
                design = LocalDesignState.current,
                reduceMotion = effectiveReduceMotion
            ) {
            app.xreader.ui.ai.ProvidersScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
            }
        }
        composable("speech") {
            // Code 133 (2026-12-01): Settings → Text to
            // speech — the read-aloud home (engine choice,
            // ElevenLabs key + voice), a Me destination on
            // both faces.
            val viewModel = androidx.lifecycle.viewmodel.compose
                .viewModel<app.xreader.ui.more.SpeechSettingsViewModel>(
                    factory = app.xreader.ui.more
                        .SpeechSettingsViewModel.factory(container)
                )
            SettingsM3Theme(
                design = LocalDesignState.current,
                reduceMotion = effectiveReduceMotion
            ) {
            app.xreader.ui.more.SpeechSettingsScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
            }
        }
        composable("generatedArt") {
            // Patch 10: the Generated art gallery (every book's
            // pictures, newest first) — a Me destination.
            val viewModel = androidx.lifecycle.viewmodel.compose
                .viewModel<app.xreader.ui.ai.GeneratedArtViewModel>(
                    factory = app.xreader.ui.ai.GeneratedArtViewModel.factory(container)
                )
            app.xreader.ui.ai.GeneratedArtScreen(
                viewModel = viewModel,
                artFile = { path -> container.bookStorage.resolve(path) },
                onBack = { navController.popBackStack() }
            )
        }
        composable("sync") {
            SettingsM3Theme(
                design = LocalDesignState.current,
                reduceMotion = effectiveReduceMotion
            ) {
            app.xreader.ui.sync.SyncScreen(
                viewModel = syncViewModel,
                container = container,
                onBack = { navController.popBackStack() }
            )
            }
        }
        composable(
            "lore/{bookId}",
            arguments = listOf(
                androidx.navigation.navArgument("bookId") {
                    type = androidx.navigation.NavType.LongType
                }
            )
        ) { entry ->
            val bookId = entry.arguments?.getLong("bookId") ?: 0L
            val viewModel = androidx.lifecycle.viewmodel.compose
                .viewModel<app.xreader.ui.ai.LoreViewModel>(
                    key = "lore-$bookId",
                    factory = app.xreader.ui.ai.LoreViewModel.factory(container, bookId)
                )
            app.xreader.ui.ai.LoreScreen(
                viewModel = viewModel,
                artFile = { path -> container.bookStorage.resolve(path) },
                onBack = { navController.popBackStack() }
            )
        }
        composable(
            "book/{bookId}",
            arguments = listOf(
                androidx.navigation.navArgument("bookId") {
                    type = androidx.navigation.NavType.LongType
                }
            )
        ) { entry ->
            val bookId = entry.arguments?.getLong("bookId") ?: 0L
            val viewModel = androidx.lifecycle.viewmodel.compose.viewModel<BookDetailViewModel>(
                key = "book-$bookId",
                factory = BookDetailViewModel.factory(container, bookId)
            )
            androidx.compose.runtime.LaunchedEffect(viewModel) {
                viewModel.messages.collect { msg -> onPhaseNote(msg) }
            }
            // v1.1.0 (Nocturne §3): the frozen book page keeps the
            // colours it had before the flip — the pin wrapper
            // resolves the migration snapshot for this subtree
            // only. BookDetailScreen.kt itself is untouched.
            val bookAppearance by container.appearancePrefs.state
                .collectAsStateWithLifecycle(
                    initialValue = app.xreader.data.prefs.AppearanceState()
                )
            // Code 120 (design §2.5 R8): in the Material 3
            // design the book page wears a scheme generated
            // from its own cover (MCU Content style) — the
            // wrapper applies it to this subtree only, and the
            // app scheme resumes on exit. The seed rides the
            // VM's palette load.
            val bookDesign by container.designPrefs.state
                .collectAsStateWithLifecycle(
                    initialValue = app.xreader.data.prefs.DesignState()
                )
            val bookState by viewModel.state.collectAsStateWithLifecycle()
            app.xreader.ui.book.BookDetailTheme(
                appearance = bookAppearance,
                design = bookDesign,
                coverSeedArgb = bookState.coverSeedArgb
            ) {
            BookDetailScreen(
                viewModel = viewModel,
                container = container,
                coverFile = coverFile,
                assetFile = assetFile,
                onBack = { navController.popBackStack() },
                onOpenLore = { navController.navigate("lore/$bookId") },
                // Code 125 (F9, re-check C1): Ask AI is a full
                // page — the book page's AI doors land on the
                // aiBook route, whose brain lives on THIS book
                // entry (key "ai-$bookId") so the chat survives
                // leaving and coming back; Back returns here.
                onOpenAiPage = { chapterIndex, chapterId, illustrate ->
                    navController.navigate(
                        "aiBook/$bookId/$chapterIndex/" +
                            "${chapterId ?: -1L}" +
                            "?illustrate=$illustrate"
                    )
                },
                onOpenRelated = { relatedId -> navigateContent("book/$relatedId") },
                // v1.5.6 (§2.2 entry point 1): the book page's
                // chapter tap / Read button resolves through the
                // routing law — a manga book opens Komikku
                // directly from here, the novel reader never
                // appears first.
                onReadChapter = { chapterIndex ->
                    openReader(bookId, chapterIndex)
                },
                // v1.5.6 (§3.2): a Contents tap on an in-place
                // local book carries the outline entry's own
                // target JSON straight to the local reader —
                // the shared chapter door's index cannot express
                // it (the LocalDoc verdict is book-scoped).
                onReadLocalTarget = { id, targetJson ->
                    // v1.7 Patch 3 (Item 2e) + MR-1 (A3): the
                    // door's verdict is the RESOLVER's — the
                    // same landed-content law every other door
                    // obeys, never a second hand-rolled check;
                    // this lambda only translates the outline
                    // target into the winning road's
                    // coordinates. For a PREPARED book the
                    // door's session-space {"section":i} target
                    // translates through the prepare record's
                    // section map (a section with no map entry
                    // opens the book at its Continue place); a
                    // landed converted book's {"section":i}
                    // target was written in the parser's own
                    // chapter space, so it IS the chapter index.
                    // Books the resolver sends local take the
                    // local route exactly as before.
                    scope.launch {
                        val book = container.database.bookDao()
                            .getById(id)
                        val route = book?.let {
                            readerRouteResolverFor(container)
                                .resolve(it, 0)
                        }
                        if (book != null && route is app.xreader.domain.reader.ReaderRoute.NovelReader) {
                            val continueIndex = runCatching {
                                container.database
                                    .readingProgressDao()
                                    .getForBook(id)?.chapterIndex
                            }.getOrNull() ?: 0
                            val landedChapters = runCatching {
                                container.database.chapterDao()
                                    .forBook(id)
                            }.getOrDefault(emptyList())
                            val record = if (
                                book.localFormat ==
                                    app.xreader.data.db.BookFormat.EPUB
                            ) {
                                runCatching {
                                    localReaderPrefsFor(container)
                                        .epubPrepareRecord(id)
                                }.getOrNull()
                            } else {
                                null
                            }
                            val chapterIndex = if (
                                book.localFormat ==
                                    app.xreader.data.db.BookFormat.PDF
                            ) {
                                // v1.7 OE-1 (fix round 1): a
                                // PDF's outline target is a
                                // PAGE number, and an in-place
                                // PDF has no chapter rows — the
                                // landed-chapters gate below is
                                // chapter-space and could never
                                // honour it. The target rides
                                // the route's chapter index
                                // straight through; the reader's
                                // PDF branch treats it as a page
                                // and coerces it to the page
                                // count. A targetless JSON falls
                                // back to the saved place.
                                (app.xreader.data.engine.LocatorJson
                                    .targetIndex(targetJson)
                                    ?: continueIndex)
                                    .coerceAtLeast(0)
                            } else if (
                                record != null &&
                                app.xreader.data.prepare.EpubPrepareAccess
                                    .isPrepared(record, book)
                            ) {
                                app.xreader.data.prepare
                                    .EpubPrepareAccess
                                    .contentsChapterIndex(
                                        record = record,
                                        targetJson = targetJson,
                                        landedChapters = landedChapters,
                                        continueChapterIndex = continueIndex
                                    )
                            } else {
                                val targetIndex =
                                    app.xreader.data.engine.LocatorJson.targetIndex(targetJson)
                                val rawIndex = if (
                                    targetIndex != null &&
                                    landedChapters.any {
                                        it.index == targetIndex
                                    }
                                ) {
                                    targetIndex
                                } else {
                                    continueIndex
                                }
                                rawIndex.coerceIn(
                                    0,
                                    maxOf(0, landedChapters.lastIndex)
                                )
                            }
                            navController.navigate(
                                "reader/$id/$chapterIndex"
                            )
                        } else {
                            navController.navigate(
                                "local/$id?target=" +
                                    android.net.Uri.encode(targetJson)
                            )
                        }
                    }
                },
                onExportEpub = {
                    val book = viewModel.state.value.book
                    if (book != null) onExport(book, "epub") else onPhaseNote("Book not loaded yet")
                },
                onExportCbz = {
                    val book = viewModel.state.value.book
                    if (book != null) onExport(book, "cbz") else onPhaseNote("Book not loaded yet")
                },
                onOpenTag = { slug ->
                    navController.navigate(
                        "tag/${android.net.Uri.encode(slug)}"
                    )
                },
                onFindTitle = { title ->
                    // v1.3.2 (scope D): the preset lands on the
                    // EXPLORE entry and runs in its search field.
                    runCatching {
                        navController.getBackStackEntry(Tab.Browse.route)
                            .savedStateHandle["presetQuery"] = title
                    }
                    navigateToTab(navController, Tab.Browse)
                },
                // v1.0.5 (B1): the Chapters section's Repair door
                // lands on the source's Details page.
                onOpenSourceDetails = { extId ->
                    navController.navigate("extensions/$extId")
                },
                // v1.0.6 (W4.3): the site-check door opens the
                // app-styled check screen for the book's source.
                onSiteCheck = { extId ->
                    scope.launch {
                        val ext = container.database
                            .installedExtensionDao().getById(extId)
                        val firstHost = ext?.let {
                            app.xreader.data.extension.ExtensionPermissions
                                .parse(it.permissionsJson)
                                .domains.firstOrNull()
                        }
                        if (ext != null && firstHost != null) {
                            sourcesViewModel.startLogin(
                                sessionKey = sourcesViewModel
                                    .sessionKeyFor(extId),
                                url = "https://$firstHost",
                                title = ext.displayName,
                                mode = app.xreader.ui.sources
                                    .LoginMode.SITE_CHECK
                            )
                            navController.navigate("login")
                        } else {
                            onPhaseNote(
                                "This source doesn't declare a site to check"
                            )
                        }
                    }
                },
                // v1.3.2 (scope A2): the session hand-off.
                onSessionHandoff = { extId, kind ->
                    openSessionHandoff(extId, kind, null)
                }
            )
            }
        }
        composable(
            "tag/{slug}",
            arguments = listOf(
                androidx.navigation.navArgument("slug") {
                    type = androidx.navigation.NavType.StringType
                }
            )
        ) { entry ->
            val slug = entry.arguments?.getString("slug") ?: ""
            val viewModel = androidx.lifecycle.viewmodel.compose
                .viewModel<app.xreader.ui.library.TagPageViewModel>(
                    key = "tag-$slug",
                    factory = app.xreader.ui.library.TagPageViewModel
                        .factory(container, slug)
                )
            app.xreader.ui.library.TagPageScreen(
                viewModel = viewModel,
                coverFile = coverFile,
                onBack = { navController.popBackStack() },
                onOpenBook = { id -> navigateContent("book/$id") }
            )
        }
        composable("vocab") {
            val viewModel = androidx.lifecycle.viewmodel.compose
                .viewModel<app.xreader.ui.library.VocabViewModel>(
                    factory = app.xreader.ui.library.VocabViewModel
                        .factory(container)
                )
            app.xreader.ui.library.VocabScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
        }
        composable("terms") {
            // Patch 11: the global terms list's page — its Me
            // door is gone; the only way in is the reader flow
            // (reader → Terms for this book → Terms for all
            // books). The screen and its ViewModel are the
            // pre-Patch-11 ones, unchanged.
            val viewModel = androidx.lifecycle.viewmodel.compose
                .viewModel<app.xreader.ui.more.TermsViewModel>(
                    factory = app.xreader.ui.more.TermsViewModel
                        .factory(container)
                )
            app.xreader.ui.more.TermsScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() }
            )
        }
        composable(
            "bookTerms/{bookId}",
            arguments = listOf(
                androidx.navigation.navArgument("bookId") {
                    type = androidx.navigation.NavType.LongType
                }
            )
        ) { entry ->
            // Patch 11: one book's terms page, pushed from the
            // reader (its settings sheet's door) — back returns
            // to the reader, like the Ask AI page beside it.
            val bookId = entry.arguments?.getLong("bookId") ?: 0L
            val viewModel = androidx.lifecycle.viewmodel.compose
                .viewModel<app.xreader.ui.reader.BookTermsViewModel>(
                    key = "bookTerms-$bookId",
                    factory = app.xreader.ui.reader.BookTermsViewModel
                        .factory(container, bookId)
                )
            app.xreader.ui.reader.BookTermsScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onOpenGlobalTerms = { navController.navigate("terms") }
            )
        }
        composable(
            "reader/{bookId}/{chapterIndex}",
            arguments = listOf(
                androidx.navigation.navArgument("bookId") {
                    type = androidx.navigation.NavType.LongType
                },
                androidx.navigation.navArgument("chapterIndex") {
                    type = androidx.navigation.NavType.IntType
                }
            )
        ) { entry ->
            val bookId = entry.arguments?.getLong("bookId") ?: 0L
            val chapterIndex = entry.arguments?.getInt("chapterIndex") ?: 0
            val viewModel = androidx.lifecycle.viewmodel.compose.viewModel<ReaderViewModel>(
                key = "reader-$bookId-$chapterIndex",
                factory = ReaderViewModel.factory(container, bookId, chapterIndex)
            )
            ReaderScreen(
                viewModel = viewModel,
                container = container,
                reduceMotion = effectiveReduceMotion,
                assetFile = assetFile,
                bookId = bookId,
                onBack = { navController.popBackStack() },
                onOpenCustomise = { navController.navigate("customise") },
                onOpenBookTerms = {
                    navController.navigate("bookTerms/$bookId")
                },
                onOpenBookPage = {
                    navController.navigate("book/$bookId")
                },
                onOpenAiPage = {
                    navController.navigate("ai/$bookId/$chapterIndex")
                },
                onOpenProviders = { navController.navigate("providers") },
                onSessionHandoff = { kind, targetUrl ->
                    // The book's source owns the session; resolve
                    // its extension row from the book itself.
                    // v1.3.4 (U3): the reader page target (when
                    // the source declares one) rides along.
                    scope.launch {
                        val bookRow = container.database.bookDao()
                            .getById(bookId)
                        val extId = bookRow?.extensionId
                        if (extId != null) {
                            openSessionHandoff(extId, kind, targetUrl)
                        } else {
                            onPhaseNote("This book's source can't be " +
                                "opened for sign-in.")
                        }
                    }
                }
            )
        }
        composable(
            "local/{bookId}?target={target}",
            arguments = listOf(
                androidx.navigation.navArgument("bookId") {
                    type = androidx.navigation.NavType.LongType
                },
                androidx.navigation.navArgument("target") {
                    type = androidx.navigation.NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { entry ->
            // v1.5.6 (§3): the render-the-file reader. LocalDoc
            // verdicts land here (dispatchReaderRoute); the
            // optional target is an outline target JSON (e.g.
            // {"section": 4}) when the book page's Contents list
            // was tapped. With no target the reader resumes from
            // saved progress.
            val bookId = entry.arguments?.getLong("bookId") ?: 0L
            val target = entry.arguments?.getString("target")
            app.xreader.ui.localreader.LocalDocReaderScreen(
                container = container,
                bookId = bookId,
                startTargetJson = target,
                onClose = { navController.popBackStack() },
                // v1.7 Patch 3 (Item 1a): a prepared EPUB
                // continues on the core route, this
                // destination popped so Back never returns
                // to the preparing shell.
                onOpenCoreReader = { chapterIndex ->
                    navController.navigate(
                        "reader/$bookId/$chapterIndex"
                    ) {
                        popUpTo("local/{bookId}?target={target}") {
                            inclusive = true
                        }
                    }
                }
            )
        }
        composable(
            "ai/{bookId}/{chapterIndex}",
            arguments = listOf(
                androidx.navigation.navArgument("bookId") {
                    type = androidx.navigation.NavType.LongType
                },
                androidx.navigation.navArgument("chapterIndex") {
                    type = androidx.navigation.NavType.IntType
                }
            )
        ) { entry ->
            // v1.0.6.2 (F9b): Ask AI is a full page now. It shares
            // the READER entry's view models (same AiSheetViewModel
            // the reader bound to the chapter on screen, same
            // ReaderViewModel for the translation toggles), so the
            // features behave exactly as they did in the sheet.
            val bookId = entry.arguments?.getLong("bookId") ?: 0L
            val chapterIndex = entry.arguments?.getInt("chapterIndex") ?: 0
            val readerEntry = runCatching {
                navController.getBackStackEntry("reader/{bookId}/{chapterIndex}")
            }.getOrNull()
            if (readerEntry == null) {
                androidx.compose.runtime.LaunchedEffect(Unit) {
                    navController.popBackStack()
                }
                return@composable
            }
            val readerViewModel =
                androidx.lifecycle.viewmodel.compose.viewModel<ReaderViewModel>(
                    viewModelStoreOwner = readerEntry,
                    key = "reader-$bookId-$chapterIndex",
                    factory = ReaderViewModel.factory(container, bookId, chapterIndex)
                )
            val aiViewModel =
                androidx.lifecycle.viewmodel.compose.viewModel<
                    app.xreader.ui.ai.AiSheetViewModel>(
                    viewModelStoreOwner = readerEntry,
                    key = "ai-$bookId",
                    factory = app.xreader.ui.ai.AiSheetViewModel
                        .factory(container, bookId)
                )
            val readerState by readerViewModel.state
                .collectAsStateWithLifecycle()
            app.xreader.ui.ai.AiPage(
                viewModel = aiViewModel,
                showingTranslation = readerState.showingTranslation,
                onShowOriginal = { readerViewModel.showOriginalChapter() },
                onShowTranslation = { readerViewModel.showTranslatedChapter() },
                onBack = { navController.popBackStack() }
            )
        }
        composable(
            "aiBook/{bookId}/{chapterIndex}/{chapterId}?illustrate={illustrate}",
            arguments = listOf(
                androidx.navigation.navArgument("bookId") {
                    type = androidx.navigation.NavType.LongType
                },
                androidx.navigation.navArgument("chapterIndex") {
                    type = androidx.navigation.NavType.IntType
                },
                androidx.navigation.navArgument("chapterId") {
                    type = androidx.navigation.NavType.LongType
                },
                androidx.navigation.navArgument("illustrate") {
                    type = androidx.navigation.NavType.BoolType
                    defaultValue = false
                }
            )
        ) { entry ->
            // Code 125 (F9): Ask AI as a full page from the
            // BOOK page — the reader's `ai/` route cannot
            // serve it (it shares the reader back-stack
            // entry's view models, and no reader is open
            // here). The brain is scoped to the BOOK entry
            // (key "ai-$bookId"), bound to the book's
            // continue chapter exactly as the retired sheet
            // host bound it; the Illustrate door's paint
            // starts once bound. Translation toggles are
            // no-ops here — the book page has no chapter on
            // screen to translate — as the sheet passed
            // them. Back pops to the book page.
            val bookId = entry.arguments?.getLong("bookId") ?: 0L
            val chapterIndex = entry.arguments?.getInt("chapterIndex") ?: 0
            val chapterId = entry.arguments?.getLong("chapterId") ?: -1L
            val illustrate = entry.arguments?.getBoolean("illustrate") ?: false
            // Code 125 (F9, re-check C1): the brain lives on
            // the BOOK entry, not this route's entry — the
            // retired sheet host's view model lived on the
            // book page, so a chat survived leaving the sheet
            // and coming back; a route-scoped model would
            // forget the conversation on every Back. The
            // reader's ai/ route shares its reader entry the
            // same way. A missing book entry (a deep link
            // straight here) falls back to this entry.
            val bookEntry = runCatching {
                navController.getBackStackEntry("book/{bookId}")
            }.getOrNull()
            val aiViewModel =
                androidx.lifecycle.viewmodel.compose.viewModel<
                    app.xreader.ui.ai.AiSheetViewModel>(
                    viewModelStoreOwner = bookEntry ?: entry,
                    key = "ai-$bookId",
                    factory = app.xreader.ui.ai.AiSheetViewModel
                        .factory(container, bookId)
                )
            androidx.compose.runtime.LaunchedEffect(
                chapterIndex, chapterId, illustrate
            ) {
                if (chapterId >= 0L) {
                    aiViewModel.bind(chapterIndex, chapterId, 0)
                    if (illustrate) {
                        aiViewModel.illustrateMoment()
                    }
                }
            }
            app.xreader.ui.ai.AiPage(
                viewModel = aiViewModel,
                showingTranslation = false,
                onShowOriginal = {},
                onShowTranslation = {},
                onBack = { navController.popBackStack() }
            )
        }
        composable("appearance") {
            // R07: "Appearance" ceased to be a separate door — its
            // controls (theme mode, reduce motion) moved into
            // Customise, and this legacy route lands there instead
            // of dead-ending (the More hub's old link still works).
            androidx.compose.runtime.LaunchedEffect(Unit) {
                navController.navigate("customise") {
                    popUpTo("appearance") { inclusive = true }
                }
            }
        }
        composable("labs") {
            SettingsM3Theme(
                design = LocalDesignState.current,
                reduceMotion = effectiveReduceMotion
            ) {
                LabsScreen(container = container, onBack = { navController.popBackStack() })
            }
        }
        composable("about") {
            SettingsM3Theme(
                design = LocalDesignState.current,
                reduceMotion = effectiveReduceMotion
            ) {
                AboutScreen(
                    onBack = { navController.popBackStack() },
                    container = container
                )
            }
        }
        // v1.3.5: Settings → "Updates & about" — the one
        // section for the check, the switch, our links and
        // the app details.
        composable("appUpdates") {
            val updateState by appUpdateViewModel.state
                .collectAsStateWithLifecycle()
            SettingsM3Theme(
                design = LocalDesignState.current,
                reduceMotion = effectiveReduceMotion
            ) {
            app.xreader.ui.update.UpdatesAboutScreen(
                state = updateState,
                onBack = { navController.popBackStack() },
                onCheckNow = { appUpdateViewModel.checkManually() },
                onAutoCheckChange = { appUpdateViewModel.setAutoCheck(it) },
                onOpenAbout = { navController.navigate("about") },
                onUpdateNow = { appUpdateViewModel.updateNow() },
                onInstall = { appUpdateViewModel.install() },
                onOpenInstallSettings = {
                    appUpdateViewModel.openInstallPermissionSettings()
                }
            )
            }
        }
    }
}

@Composable
internal fun selectedTab(navController: NavHostController): Tab {
    val entry by navController.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    return when {
        route == "appearance" || route == "about" || route == "labs" ||
            route == "providers" || route == "speech" ||
            route == "sync" || route == "profile" ||
            route == "migration" || route == "customise" || route == "more" ||
            route == "storage" ||
            route == "generatedArt" -> Tab.Me
        route?.startsWith("book/") == true || route?.startsWith("reader/") == true ||
            route?.startsWith("ai/") == true ||
            // Patch 11: the terms pages are reader-flow
            // destinations now (the Me door is gone) — they
            // classify with the reader and its AI page.
            route == "terms" || route?.startsWith("bookTerms/") == true ||
            route?.startsWith("lore/") == true || route == "updates" ||
            route?.startsWith("tag/") == true || route == "vocab" -> Tab.Library
        route?.startsWith("opds/") == true || route == "opdsServers" ||
            route?.startsWith("source/") == true || route?.startsWith("extensions/") == true ||
            route == "login" || route == "addFromLink" -> Tab.Browse
        else -> Tab.entries.firstOrNull { it.route == route } ?: Tab.Library
    }
}

internal fun navigateToTab(navController: NavHostController, tab: Tab) {
    navController.navigate(tab.route) {
        popUpTo(navController.graph.startDestinationId) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}

/**
 * v1.5.6 (§2): the shell's reader-route resolver, built from the
 * container's own seams. (Hoisting this onto AppContainer as a
 * lazy `readerRouteResolver` is the coordinator's wiring step;
 * the construction here uses exactly the container's database
 * DAOs + extension service, so both wirings are identical.)
 */
/** v1.7 Patch 3: the shell's LocalReaderPrefs handle (the
 * prepare record's store) — one construction for the
 * resolver's prepared check and the Contents door below. */
private fun localReaderPrefsFor(
    container: AppContainer
): app.xreader.ui.localreader.LocalReaderPrefs =
    app.xreader.ui.localreader.LocalReaderPrefs(
        container.applicationContext.settingsDataStore
    )

private fun readerRouteResolverFor(
    container: AppContainer
): app.xreader.domain.reader.ReaderRouteResolver {
    val localPrefs = localReaderPrefsFor(container)
    return app.xreader.domain.reader.ReaderRouteResolver(
        bookDao = container.database.bookDao(),
        chapterDao = container.database.chapterDao(),
        extensionService = container.extensionService,
        // v1.7 Patch 3 (Item 2a): a LOCAL_FILE EPUB routes to
        // the core reader when its prepare record is current
        // (record + fingerprint, the one rule in
        // EpubPrepareAccess) AND its converted content is in
        // place — the content half guards the delete-downloads
        // case (rows reset, files gone): such a book routes
        // here instead, where the open flow re-prepares and
        // heals it. The record stays necessary in both halves:
        // rows alone never route a book to the core (Item 1e).
        epubPrepared = { book ->
            val record = runCatching {
                localPrefs.epubPrepareRecord(book.id)
            }.getOrNull()
            // D13: the routing decision is toggle-aware — a
            // record prepared under the other footnotes value
            // routes to the open flow, which re-prepares,
            // rather than straight into stale-shaped content.
            app.xreader.data.prepare.EpubPrepareAccess
                .isPrepared(
                    record, book,
                    container.effectiveFootnotesInText(book.id)
                ) &&
                container.database.chapterDao().forBook(book.id)
                    .any { it.contentPath != null }
        },
        // v1.7 MR-1: the landed-content half for converted
        // formats — a chapter row carrying content is the
        // durable signal (provisional rows carry
        // contentPath = null, so this is false during an
        // in-flight completion and true once content lands;
        // Book.totalChapters is the provisional count and is
        // never consulted). No record is required here: the
        // prepare record is the EPUB road's own contract.
        localContentLanded = { book ->
            container.database.chapterDao().forBook(book.id)
                .any { it.contentPath != null }
        },
        // v1.7 OE-4: the global "CBZ opens in" choice (default
        // Komikku) for a landed local CBZ/CBR.
        cbzOpensInKomikku = {
            container.readerPrefs.cbzOpensInKomikku.first()
        }
    )
}

/**
 * v1.5.6 (§2): dispatch ONE resolver verdict — the only way a
 * chapter open leaves the shell. A Komikku verdict launches the
 * Komikku reader Activity directly and NEVER transits the
 * "reader/…" route; a novel verdict keeps the existing route;
 * a local-document verdict navigates to "local/<bookId>" (the
 * §3 destination, registered by the local-reader workstream —
 * the route string is the contract).
 */
/**
 * v1.5.8 (F1): the shell target ONE resolver verdict resolves to —
 * the concrete NavHost route for in-shell verdicts, or null for
 * the Komikku verdict, which leaves the shell entirely (its own
 * Activity, so the shell can never put chrome around it: immersive
 * by construction). This is the single source of the route
 * strings [dispatchReaderRoute] navigates to, and ShellChromeTest's
 * enumeration test drives every verdict shape through it: a future
 * reader verdict that lands on a non-immersive route (or grows a
 * route at all without registering it) fails that test.
 */
internal fun readerRouteShellTarget(
    route: app.xreader.domain.reader.ReaderRoute
): String? = when (route) {
    is app.xreader.domain.reader.ReaderRoute.Komikku -> null
    is app.xreader.domain.reader.ReaderRoute.NovelReader ->
        "reader/${route.bookId}/${route.chapterIndex}"
    is app.xreader.domain.reader.ReaderRoute.LocalDoc ->
        "local/${route.bookId}"
}

private fun dispatchReaderRoute(
    route: app.xreader.domain.reader.ReaderRoute,
    context: android.content.Context,
    navigateContent: (String) -> Unit
) {
    when (route) {
        is app.xreader.domain.reader.ReaderRoute.Komikku ->
            context.startActivity(
                app.xreader.komikku.KomikkuReaderActivity.newIntent(
                    context,
                    mangaId = route.bookId,
                    chapterId = route.chapterRowId
                )
            )
        is app.xreader.domain.reader.ReaderRoute.NovelReader,
        is app.xreader.domain.reader.ReaderRoute.LocalDoc ->
            navigateContent(readerRouteShellTarget(route)!!)
    }
}

/**
 * v1.5.6 (§2): resolve + dispatch for one chapter open. A
 * resolver failure falls back to the novel reader (the
 * long-standing default) rather than stranding the tap; the
 * novel reader's fail-closed guard (§2.1) backstops a manga
 * book that ever lands there.
 */
private suspend fun openReaderViaResolver(
    resolver: app.xreader.domain.reader.ReaderRouteResolver,
    bookId: Long,
    chapterIndex: Int,
    context: android.content.Context,
    navigateContent: (String) -> Unit
) {
    val route = try {
        // v1.5.7 (scope F): resolve off the main thread — a cold
        // ExtensionService.source() does blocking file IO + JSON
        // decode (and rebuilds Keiyoushi adapters on every call),
        // which froze book-open transitions when run on Main.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            resolver.resolve(bookId, chapterIndex)
        }
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        app.xreader.domain.reader.ReaderRoute.NovelReader(bookId, chapterIndex)
    }
    dispatchReaderRoute(route, context, navigateContent)
}

/**
 * The floating frosted bottom bar. Height is a CONSTANT (64 dp):
 * the bar's parent — once the Scaffold's bottomBar slot, since
 * the visible-layer fix round an overlay in the shell's content
 * Box — permits full-screen height, so nothing in here may size
 * from the parent's constraints — the v1.1.1 lesson. Its own
 * modifiers (navigationBarsPadding + the 16/10/24.dp pads) are
 * what place it on screen; the fix round changed only the
 * parent, never these.
 */
/** v1.7 Patch 1 (item 3d): the dock's fill override — the
 * covers scrolling under the bar must visibly show through.
 * LIQUID keeps its 0.48; the plain TINTED tier gets the same
 * 0.48 now that its base is a see-through tint instead of an
 * opaque slab (LiquidGlassSurface). FROSTED keeps its pinned
 * 0.72 and SOLID its opaque identity — neither is the plain
 * tier this item is about. Pure so the tier rule is pinned
 * by test (Patch1DockTintTest). */
internal fun dockFillAlphaOverride(
    tier: app.xreader.data.prefs.GlassTier
): Float? = when (tier) {
    app.xreader.data.prefs.GlassTier.LIQUID,
    app.xreader.data.prefs.GlassTier.TINTED -> 0.48f
    else -> null
}

@Composable
private fun FloatingNavBar(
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
private fun NavRail(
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
