package app.xreader.ui.update

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonGroup
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.xreader.data.prefs.DesignState
import kotlinx.coroutines.launch

/**
 * Code 121 (R39): this file carries TWO showcases, kept apart
 * by design:
 *
 * 1. [WhatsNewRevealEditorial] — the reveal for a
 *    DESIGN-CARRYING update (code 123's design, renamed
 *    Material 3 in code 124). It wears the NEW design
 *    itself — composed inside
 *    [app.xreader.ui.theme.EditorialThemeRoot] regardless of
 *    the active design — it is TRULY MODAL (a [Dialog];
 *    touches cannot reach the shell beneath it), and its
 *    seen-record is [RevealPrefs], written only by its own
 *    terminal actions (Try / Keep mine / Skip / finishing
 *    the last card) and read only by its gate in
 *    MainActivity. (The code-121 M3 reveal that stood here
 *    was removed with its design in code 124.)
 *
 * 2. [WhatsNewShowcase] — the release showcase. It wears the
 *    ACTIVE design, as before, and keeps its OWN seen-store
 *    ([ShowcasePrefs]; code 125 split it off the GamePrefs
 *    store it used to share with the Me note). Code 128: when
 *    the reveal is still unseen, the showcase OPENS with the
 *    design card (the reveal's first card, as itself, with
 *    Try / Keep) and its finish settles the reveal's record
 *    too — MainActivity owns both writes; the reveal above
 *    remains as the fallback when this gate is closed.
 */

// ── The reveal (R39) ─────────────────────────────────────────────

/**
 * Code 123 (R39, re-pointed): the reveal for THIS design-
 * carrying update — the Editorial design. Same mechanics as
 * [WhatsNewReveal]: truly modal (a [Dialog]), its seen-record
 * is [RevealPrefs] written only by its terminal actions, Skip
 * on every card, and it never switches anyone automatically.
 *
 * It presents the design AS ITSELF — composed inside
 * [app.xreader.ui.theme.EditorialThemeRoot] with the design
 * forced to Editorial and the mode forced to LIGHT for this
 * subtree only: the light paper face is the design as the
 * owner approved it, page by page, and the reveal is where
 * existing users meet it. (The stored design and mode are
 * untouched unless Try is tapped; a user who tries Editorial
 * gets its dark form too, from their own mode setting.)
 *
 * [onTryDesign] must switch the design to Editorial
 * (DesignPrefs) and then finish; [onFinish] records the
 * reveal seen and dismisses.
 */
@Composable
fun WhatsNewRevealEditorial(
    designState: DesignState,
    onTryDesign: () -> Unit,
    onFinish: () -> Unit
) {
    val previewState = remember(designState) {
        designState.copy(
            design = app.xreader.data.prefs.AppDesign.EDITORIAL,
            themeMode = app.xreader.data.prefs.M3ThemeMode.LIGHT
        )
    }
    // Patch B (B-6, B4c): a Dialog is its own Android
    // WINDOW — its frame is sized by the window manager
    // from the window's own display metrics, while its
    // content composes under LocalDensity. The app's ONE
    // size authority is the theme root's scaled density
    // (XreaderTheme: Density(base, fontScale = appSize)).
    // Capture it HERE, in the activity composition, and
    // pin it inside the dialog, so this surface's content
    // is measured by the app's density and never by
    // whatever the dialog window's own view would seed —
    // on the 2 GB phone (whose window/configuration
    // metrics already diverge from the app's, the known
    // app-wide layout failure) the unpinned dialog was
    // the one update surface that could split-scale:
    // frame from the window, content from elsewhere.
    val hostDensity = LocalDensity.current
    Dialog(
        onDismissRequest = onFinish,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        CompositionLocalProvider(LocalDensity provides hostDensity) {
            app.xreader.ui.theme.EditorialThemeRoot(
                design = previewState,
                reduceMotion = false
            ) {
                EditorialRevealPager(
                    onTryDesign = onTryDesign,
                    onFinish = onFinish
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EditorialRevealPager(
    onTryDesign: () -> Unit,
    onFinish: () -> Unit
) {
    val pagerState = rememberPagerState(pageCount = { 3 })
    val scope = rememberCoroutineScope()
    val lastPage = 2
    Surface(
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    "What's new",
                    style = MaterialTheme.typography.headlineSmall
                )
                // Skip on EVERY card, from the first (R39).
                TextButton(onClick = onFinish) { Text("Skip") }
            }
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout
                    .PaddingValues(vertical = 16.dp),
                pageSpacing = 16.dp
            ) { page ->
                Card(
                    shape = MaterialTheme.shapes.extraLarge,
                    colors = CardDefaults.cardColors(
                        containerColor =
                            MaterialTheme.colorScheme.surfaceContainerLow
                    ),
                    modifier = Modifier.fillMaxSize()
                ) {
                    when (page) {
                        0 -> EditorialRevealFeature(
                            title = "Paper & sage",
                            body = "A new design for Xreader — warm " +
                                "paper, a sage accent and a serif " +
                                "voice, drawn around your books. " +
                                "You are looking at it now.",
                            demo = { EditorialLibraryDemo() }
                        )
                        1 -> EditorialRevealFeature(
                            title = "Your books, front and centre",
                            body = "In-progress books lead the " +
                                "Library with your place on every " +
                                "cover, and the book page carries " +
                                "the book's own Contents.",
                            demo = { EditorialBookDemo() }
                        )
                        else -> Column(
                            Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            verticalArrangement =
                                Arrangement.spacedBy(12.dp),
                            horizontalAlignment =
                                Alignment.CenterHorizontally
                        ) {
                            Spacer(Modifier.weight(1f))
                            Box(
                                Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(
                                        MaterialTheme.colorScheme
                                            .primaryContainer
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Filled.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme
                                        .onPrimaryContainer
                                )
                            }
                            Text(
                                "This is the new Material 3 design.",
                                style = MaterialTheme.typography
                                    .headlineSmallEmphasized
                            )
                            Text(
                                "Try it now, or keep the design " +
                                    "you have. You can switch any " +
                                    "time in Customise → Design — " +
                                    "nothing changes unless you tap.",
                                style = MaterialTheme.typography
                                    .bodyMedium,
                                color = MaterialTheme.colorScheme
                                    .onSurfaceVariant
                            )
                            Spacer(Modifier.weight(1f))
                            Button(
                                onClick = onTryDesign,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Try Material 3")
                            }
                            FilledTonalButton(
                                onClick = onFinish,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Keep mine")
                            }
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (0..lastPage).forEach { index ->
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(
                                    if (index ==
                                        pagerState.currentPage
                                    ) {
                                        MaterialTheme.colorScheme
                                            .primary
                                    } else {
                                        MaterialTheme.colorScheme
                                            .surfaceContainerHigh
                                    },
                                    CircleShape
                                )
                        )
                    }
                }
                if (pagerState.currentPage < lastPage) {
                    Button(
                        onClick = {
                            scope.launch {
                                pagerState.animateScrollToPage(
                                    pagerState.currentPage + 1
                                )
                            }
                        }
                    ) { Text("Next") }
                } else {
                    TextButton(onClick = onFinish) { Text("Done") }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun EditorialRevealFeature(
    title: String,
    body: String,
    demo: @Composable () -> Unit
) {
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(
                    MaterialTheme.colorScheme.secondaryContainer
                ),
            contentAlignment = Alignment.Center
        ) {
            demo()
        }
        Column(
            Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmallEmphasized
            )
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** The reveal's Library miniature — the copied page's own
 * atoms (search pill, serif headline, a Continue card) in
 * miniature. A demo arrangement only; it navigates nothing. */
@Composable
private fun EditorialLibraryDemo() {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceContainer,
            shape = CircleShape,
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
        ) {
            Row(
                Modifier.padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Filled.Menu, null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    "Search your library",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(
            "Library",
            style = MaterialTheme.typography.headlineMedium
        )
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = MaterialTheme.shapes.large,
            shadowElevation = 2.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    Modifier
                        .size(width = 40.dp, height = 56.dp)
                        .clip(MaterialTheme.shapes.medium)
                        .background(
                            MaterialTheme.colorScheme.tertiaryContainer
                        )
                )
                Column(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        "Continue reading",
                        style = MaterialTheme.typography.titleSmall
                    )
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = { 0.63f },
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme
                            .secondaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "63% · Chapter 214",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme
                            .onSurfaceVariant
                    )
                }
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(
                            MaterialTheme.colorScheme.primaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.PlayArrow, null,
                        tint = MaterialTheme.colorScheme
                            .onPrimaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

/** The reveal's book-page miniature — the design's progress
 * ring and its two tiles, in miniature. */
@Composable
private fun EditorialBookDemo() {
    Row(
        Modifier.padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            Modifier.size(92.dp),
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.material3.CircularProgressIndicator(
                progress = { 0.63f },
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme
                    .secondaryContainer,
                strokeWidth = 9.dp,
                modifier = Modifier.size(92.dp)
            )
            Text(
                "63%",
                style = MaterialTheme.typography.titleLarge
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.size(width = 120.dp, height = 64.dp)
            ) {
                Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Catch me up",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme
                            .onPrimaryContainer
                    )
                }
            }
            Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.size(width = 120.dp, height = 64.dp)
            ) {
                Box(
                    Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        "Lore",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme
                            .onTertiaryContainer
                    )
                }
            }
        }
    }
}

// ── The release showcase ────────────────────────────────────────

/**
 * The release showcase — ONE set of cards for the update,
 * wearing the ACTIVE design, as it always has. Code 125
 * (F4): finishing or skipping records the version in the
 * showcase's OWN store ([ShowcasePrefs]) — never the Me
 * note's GamePrefs record any more — and Back counts as a
 * dismissal too (the BackHandler below routes it through
 * the same [onFinish]).
 *
 * Code 128 (the v1.7.0 release set, RELEASE-DRAFT-2026-11-25):
 * the code-125 fix cards are replaced by the release set.
 *
 * Code 134 (the v1.7.1 release set): the v1.7.0 set is
 * replaced wholesale again, and the gate's record is bound
 * to the set itself — [SHOWCASE_AUTHORED_FOR_CODE] — so a
 * fix build carrying these cards never re-shows them.
 * When [showDesignCard] is set, card 1 is the Material 3
 * design presented AS ITSELF — composed inside
 * [app.xreader.ui.theme.EditorialThemeRoot] with the design
 * forced to Editorial and the mode forced to LIGHT, the
 * reveal's own atoms — with Try / Keep on the card: Try is
 * terminal ([onTryDesign]: MainActivity switches the design
 * and settles BOTH seen-records), Keep advances into the
 * feature cards, and any later finish settles both records
 * too (MainActivity owns the records; this composable only
 * reports the terminal actions). Existing users are never
 * auto-switched. The standalone reveal
 * ([WhatsNewRevealEditorial]) remains as the fallback for
 * an install whose showcase gate is closed but whose reveal
 * is still unseen. Cards 2+ present the update's features —
 * the built-in sources, ElevenLabs voices, Settings in
 * Material 3, and the fix round — each with its own small
 * animation or live demo of real atoms, never a placeholder.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun WhatsNewShowcase(
    designState: DesignState,
    showDesignCard: Boolean,
    onTryDesign: () -> Unit,
    onFinish: () -> Unit
) {
    // Code 125 (F4): Back dismisses the showcase AND writes
    // the seen record through onFinish. Before this, Back
    // left the showcase (the app exited) without any write,
    // so the showcase returned on the next launch — the
    // repeat the owner saw.
    androidx.activity.compose.BackHandler { onFinish() }
    // Code 127 (audit G1): TRULY MODAL, like the design
    // reveal — the showcase used to be composed inline in
    // the shell, so app chrome and gestures leaked around
    // it. Same Dialog contract as WhatsNewRevealEditorial:
    // full-bleed, Back dismisses (writing seen), no
    // click-outside dismiss. The pager inside wears the
    // active face (see WhatsNewShowcasePager).
    // Patch B (B-6, B4c): the same density pin as the
    // reveal above — the app's theme-scaled LocalDensity,
    // captured in the activity composition, is re-provided
    // inside this Dialog window so the showcase scales as
    // one piece with the rest of the app (see the note in
    // WhatsNewRevealEditorial).
    val hostDensity = LocalDensity.current
    Dialog(
        onDismissRequest = onFinish,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = true,
            dismissOnClickOutside = false
        )
    ) {
        CompositionLocalProvider(LocalDensity provides hostDensity) {
            WhatsNewShowcasePager(
                designState = designState,
                showDesignCard = showDesignCard,
                onTryDesign = onTryDesign,
                onFinish = onFinish
            )
        }
    }
}

/** The version code of the release this card set was authored
 * for. Bump ONLY when a new card set is authored; fix builds
 * keep the value of the release they serve. Code 134: the
 * MainActivity gate and its writers are bound to this
 * constant (never to the installed build number), so the set
 * shows exactly once for its own release and a later fix
 * build carrying the same cards never re-shows it. */
const val SHOWCASE_AUTHORED_FOR_CODE = 134

@Composable
private fun WhatsNewShowcasePager(
    designState: DesignState,
    showDesignCard: Boolean,
    onTryDesign: () -> Unit,
    onFinish: () -> Unit
) {
    // Code 127 (audit G1): the Nocturne chrome — glass
    // feature cards and the kit's pills — under Nocturne;
    // the Material 3 face keeps its Card + Button form.
    // Code 134 set (v1.7.1): the cards present what this
    // update brought, in this order — the built-in sources,
    // ElevenLabs voices, Settings in Material 3, and the
    // fix round. When the design card leads, it is composed
    // inside EditorialThemeRoot as itself (below); the
    // feature cards wear the active face as before.
    val nocturne = !app.xreader.ui.theme.isEditorialDesign()
    val features = remember {
        listOf(
            ShowcaseFeature(
                title = "New sources, built in",
                body = "TheNovel and Empire Novel now live " +
                    "inside the app — no adding, no setup. " +
                    "Open Explore, pick one, and read.",
                demo = ShowcaseDemo.SOURCES
            ),
            ShowcaseFeature(
                title = "ElevenLabs voices",
                body = "Reading aloud can now use your own " +
                    "ElevenLabs key — fourteen voices, in " +
                    "Settings → Text to speech. Add your key " +
                    "once, then pick ElevenLabs in any book's " +
                    "Listen sheet.",
                demo = ShowcaseDemo.ELEVENLABS
            ),
            ShowcaseFeature(
                title = "Settings in Material 3",
                body = "If you use the Material 3 design, " +
                    "every Settings page now wears true " +
                    "Material 3 — its type, its colours and " +
                    "its switches.",
                demo = ShowcaseDemo.SETTINGS_M3
            ),
            ShowcaseFeature(
                title = "The fixes",
                body = "Tabs now glide the ColorOS way, your " +
                    "badge sits as a medallion by your name, " +
                    "Empire Novel's chapters and posters " +
                    "load, and the Settings rows sit straight.",
                demo = ShowcaseDemo.FIXES
            )
        )
    }
    val pageCount = features.size + if (showDesignCard) 1 else 0
    val pagerState = rememberPagerState(pageCount = { pageCount })
    // The design card's preview state: the design forced to
    // Editorial, the mode forced to LIGHT for that subtree
    // only — the reveal's own construction.
    val designPreview = remember(designState) {
        designState.copy(
            design = app.xreader.data.prefs.AppDesign.EDITORIAL,
            themeMode = app.xreader.data.prefs.M3ThemeMode.LIGHT
        )
    }
    val scope = rememberCoroutineScope()
    Surface(
        color = MaterialTheme.colorScheme.surface,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
        ) {
            Text(
                "What's new",
                style = MaterialTheme.typography.headlineSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            HorizontalPager(
                state = pagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = androidx.compose.foundation.layout
                    .PaddingValues(vertical = 16.dp),
                pageSpacing = 16.dp
            ) { page ->
                if (showDesignCard && page == 0) {
                    // Card 1: the design AS ITSELF — the whole
                    // card composed inside the Editorial theme
                    // root (forced LIGHT preview), exactly as
                    // the reveal presents it.
                    app.xreader.ui.theme.EditorialThemeRoot(
                        design = designPreview,
                        reduceMotion = false
                    ) {
                        ShowcaseDesignCard(
                            onTryDesign = onTryDesign,
                            onKeep = {
                                scope.launch {
                                    pagerState.animateScrollToPage(1)
                                }
                            }
                        )
                    }
                } else {
                    val feature = features[
                        page - if (showDesignCard) 1 else 0
                    ]
                    if (nocturne) {
                        app.xreader.ui.common.GlassCard(
                            modifier = Modifier.fillMaxSize()
                        ) {
                            ShowcaseFeatureContent(feature)
                        }
                    } else {
                        Card(
                            shape = MaterialTheme.shapes.extraLarge,
                            colors = CardDefaults.cardColors(
                                containerColor =
                                    MaterialTheme.colorScheme
                                        .surfaceContainer
                            ),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            ShowcaseFeatureContent(feature)
                        }
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (nocturne) {
                    app.xreader.ui.common.GhostPill(
                        text = "Skip",
                        enabled = true,
                        onClick = onFinish
                    )
                } else {
                    TextButton(onClick = onFinish) { Text("Skip") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    (0 until pageCount).forEach { index ->
                        Box(
                            Modifier
                                .size(8.dp)
                                .background(
                                    if (index ==
                                        pagerState.currentPage
                                    ) {
                                        MaterialTheme.colorScheme
                                            .primary
                                    } else {
                                        MaterialTheme.colorScheme
                                            .surfaceContainerHigh
                                    },
                                    CircleShape
                                )
                        )
                    }
                }
                val nextLabel = if (pagerState.currentPage <
                    pageCount - 1
                ) {
                    "Next"
                } else {
                    "Done"
                }
                val onNext: () -> Unit = {
                    if (pagerState.currentPage <
                        pageCount - 1
                    ) {
                        scope.launch {
                            pagerState.animateScrollToPage(
                                pagerState.currentPage + 1
                            )
                        }
                    } else {
                        onFinish()
                    }
                }
                if (nocturne) {
                    app.xreader.ui.common.PrimaryPill(
                        text = nextLabel,
                        onClick = onNext
                    )
                } else {
                    Button(onClick = onNext) { Text(nextLabel) }
                }
            }
        }
    }
}

/**
 * Card 1 of the release showcase (code 128): the Material 3
 * design presented AS ITSELF. Composed by the pager inside
 * [app.xreader.ui.theme.EditorialThemeRoot] with the LIGHT
 * preview state, so every colour and shape here is the
 * design's own. The stage carries the reveal's two demo
 * atoms (the Library miniature and the book-page miniature);
 * Try is terminal (MainActivity switches the design and
 * settles both records), Keep advances to the feature
 * cards. Nobody is switched without tapping Try.
 */
@Composable
private fun ShowcaseDesignCard(
    onTryDesign: () -> Unit,
    onKeep: () -> Unit
) {
    Card(
        shape = MaterialTheme.shapes.extraLarge,
        colors = CardDefaults.cardColors(
            containerColor =
                MaterialTheme.colorScheme.surfaceContainerLow
        ),
        modifier = Modifier.fillMaxSize()
    ) {
        Column(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(
                        MaterialTheme.colorScheme
                            .secondaryContainer
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    verticalArrangement =
                        Arrangement.spacedBy(18.dp),
                    horizontalAlignment =
                        Alignment.CenterHorizontally
                ) {
                    EditorialLibraryDemo()
                    EditorialBookDemo()
                }
            }
            Column(
                Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "A whole new design — Material 3",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    "A new design for Xreader — warm paper, a " +
                        "sage accent and a serif voice, drawn " +
                        "around your books. You are looking at " +
                        "it now. Try it, or keep the design you " +
                        "have — you can switch any time in " +
                        "Customise → Design.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme
                        .onSurfaceVariant
                )
                Button(
                    onClick = onTryDesign,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Try Material 3")
                }
                FilledTonalButton(
                    onClick = onKeep,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Keep mine")
                }
            }
        }
    }
}

/** One feature card's insides — the demo stage over the
 * title and body — shared by both faces' card containers
 * (code 127, audit G1). */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ShowcaseFeatureContent(feature: ShowcaseFeature) {
    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(
                    MaterialTheme.colorScheme
                        .surfaceContainerHigh
                ),
            contentAlignment = Alignment.Center
        ) {
            when (feature.demo) {
                ShowcaseDemo.SOURCES ->
                    NewSourcesDemo()
                ShowcaseDemo.ELEVENLABS ->
                    ElevenLabsDemo()
                ShowcaseDemo.SETTINGS_M3 ->
                    SettingsM3Demo()
                ShowcaseDemo.FIXES ->
                    FixesDemo()
            }
        }
        Column(
            Modifier.padding(20.dp),
            verticalArrangement =
                Arrangement.spacedBy(8.dp)
        ) {
            Text(
                feature.title,
                style = MaterialTheme.typography
                    .titleLargeEmphasized
            )
            Text(
                feature.body,
                style = MaterialTheme.typography
                    .bodyMedium,
                color = MaterialTheme.colorScheme
                    .onSurfaceVariant
            )
        }
    }
}

private data class ShowcaseFeature(
    val title: String,
    val body: String,
    val demo: ShowcaseDemo
)

private enum class ShowcaseDemo {
    SOURCES, ELEVENLABS, SETTINGS_M3, FIXES
}

/**
 * Demo: the built-in sources (code 134) — a faint grid of
 * book covers, with the two new sources sliding in over
 * it: an initial avatar, the source's name and a "Built
 * in" pill each. The slide is one infinite phase read as
 * a start padding, so a row can never run past the card's
 * edge; each row starts further back than the one above,
 * so they arrive staggered. All geometry is fixed: the
 * card is 280dp wide with 14dp padding (252dp of
 * content), covers are 57×48dp in two rows of four,
 * source rows are 40dp — nothing sizes itself from a
 * wrap-content parent.
 */
@Composable
private fun NewSourcesDemo() {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "sourcesDemo")
    val slide by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600),
            repeatMode = RepeatMode.Reverse
        ),
        label = "sourcesDemoSlide"
    )
    Column(
        Modifier
            .width(280.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surface)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // The faint cover grid the sources arrive over.
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                repeat(4) {
                    Box(
                        Modifier
                            .width(57.dp)
                            .height(48.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(scheme.surfaceContainerHigh)
                    ) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .width(6.dp)
                                .background(
                                    scheme.primary.copy(alpha = 0.35f)
                                )
                        )
                    }
                }
            }
        }
        listOf(
            Triple(
                "T", "TheNovel",
                scheme.primaryContainer to scheme.onPrimaryContainer
            ),
            Triple(
                "E", "Empire Novel",
                scheme.tertiaryContainer to scheme.onTertiaryContainer
            )
        ).forEachIndexed { index, (initial, name, colours) ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(
                        start = ((1f - slide) * (36 - index * 18)).dp
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(colours.first),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        initial,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = colours.second
                    )
                }
                Text(
                    name,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1
                )
                Surface(
                    color = scheme.secondaryContainer,
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(
                        "Built in",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSecondaryContainer,
                        modifier = Modifier.padding(
                            horizontal = 10.dp, vertical = 6.dp
                        )
                    )
                }
            }
        }
    }
}

/**
 * Demo: ElevenLabs voices (code 134) — a small
 * Text-to-speech panel: the saved key's row with its
 * check, and one voice row (Rachel) whose equalizer bars
 * pulse on a loop while she "reads". The bars lerp
 * between two fixed height sets on one infinite phase,
 * so the motion is bounded and every bar stays inside
 * its row. All geometry is fixed: the card is 280dp wide
 * with 14dp padding, the voice row is 52dp, bars are 4dp
 * wide.
 */
@Composable
private fun ElevenLabsDemo() {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "elevenDemo")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "elevenDemoPulse"
    )
    Column(
        Modifier
            .width(280.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surface)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                Icons.Filled.Settings, null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp)
            )
            Text(
                "Text to speech",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(scheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Filled.Check, null,
                    tint = scheme.onPrimary,
                    modifier = Modifier.size(14.dp)
                )
            }
            Text(
                "Key saved",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Text(
                "ElevenLabs",
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant
            )
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(scheme.surfaceContainerHigh)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(scheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "R",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    color = scheme.onPrimaryContainer
                )
            }
            Column(Modifier.weight(1f)) {
                Text(
                    "Rachel",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
                Text(
                    "ElevenLabs voice",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            // The equalizer: five bars lerping between two
            // fixed height sets on the pulse phase.
            Row(
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf(
                    10f to 20f, 18f to 9f, 13f to 22f,
                    21f to 12f, 11f to 17f
                ).forEach { (from, to) ->
                    Box(
                        Modifier
                            .width(4.dp)
                            .height((from + (to - from) * pulse).dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(scheme.primary)
                    )
                }
            }
        }
    }
}

/**
 * Demo: Settings in Material 3 (code 134) — a miniature
 * settings page drawn with explicit Material 3 atoms:
 * list rows, a stock Switch that toggles itself on a
 * loop, and a stock segmented row. The demo re-provides
 * the platform Typography for its own subtree, so it
 * reads as Material 3 on BOTH faces — on the Material 3
 * face the surrounding theme's serif display styles must
 * not leak into a demo whose whole point is the platform
 * type. All geometry is fixed: the card is 280dp wide
 * with 14dp padding.
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun SettingsM3Demo() {
    val scheme = MaterialTheme.colorScheme
    val shapes = MaterialTheme.shapes
    val transition = rememberInfiniteTransition(label = "settingsDemo")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500),
            repeatMode = RepeatMode.Reverse
        ),
        label = "settingsDemoPhase"
    )
    MaterialTheme(
        colorScheme = scheme,
        typography = Typography(),
        shapes = shapes
    ) {
        Column(
            Modifier
                .width(280.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(scheme.surface)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                "Settings",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Filled.MenuBook, null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    "Reading",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
                // Display only (null change handler): the
                // phase flips it on its loop.
                Switch(
                    checked = phase > 0.5f,
                    onCheckedChange = null
                )
            }
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Filled.Download, null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    "Downloads",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    "Wi-Fi only",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant
                )
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Light", "Dark").forEachIndexed { index, label ->
                    SegmentedButton(
                        selected = index == 0,
                        onClick = {},
                        modifier = Modifier.weight(1f),
                        shape = SegmentedButtonDefaults.itemShape(
                            index = index,
                            count = 2
                        ),
                        label = {
                            Text(
                                label,
                                maxLines = 1
                            )
                        }
                    )
                }
            }
        }
    }
}

/**
 * Demo: the fixes (code 134) — a miniature dock whose
 * pill glides between two tabs on a loop (the ColorOS
 * glide in miniature), beside the badge medallion: a
 * ringed disc carrying the badge's star. The pill's
 * travel is one infinite phase across one fixed slot
 * width, so it can never leave the dock. All geometry
 * is fixed: the card is 280dp wide with 14dp padding
 * (252dp of content), the dock is 168dp wide with two
 * 84dp slots and a 66dp pill, the medallion is a 72dp
 * ring with a 56dp disc.
 */
@Composable
private fun FixesDemo() {
    val scheme = MaterialTheme.colorScheme
    val transition = rememberInfiniteTransition(label = "fixesDemo")
    val glide by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400),
            repeatMode = RepeatMode.Reverse
        ),
        label = "fixesDemoGlide"
    )
    Column(
        Modifier
            .width(280.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(scheme.surface)
            .padding(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // The mini dock: a 66dp pill gliding across two
            // 84dp slots inside a 168dp bar — centred in the
            // first slot at 9dp, in the second at 93dp.
            Box(
                Modifier
                    .width(168.dp)
                    .height(56.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(scheme.surfaceContainerHigh)
            ) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .offset(x = (9 + glide * 84).dp)
                        .width(66.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(scheme.primary)
                )
                Row(Modifier.fillMaxSize()) {
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.MenuBook, null,
                            tint = if (glide < 0.5f) {
                                scheme.onPrimary
                            } else {
                                scheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Box(
                        Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Filled.Person, null,
                            tint = if (glide < 0.5f) {
                                scheme.onSurfaceVariant
                            } else {
                                scheme.onPrimary
                            },
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            // The medallion: ring + disc + the badge's star.
            Box(
                Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .border(2.dp, scheme.primary, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Star, null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        }
        Text(
            "Tabs glide · Badge medallion",
            style = MaterialTheme.typography.labelMedium,
            color = scheme.onSurfaceVariant
        )
    }
}
