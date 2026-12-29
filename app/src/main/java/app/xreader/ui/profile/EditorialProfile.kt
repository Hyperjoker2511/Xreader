// Code map: Editorial (Nocturne) profile page (split from ProfileScreen.kt, verbatim move).
// Owns the Nocturne face of Profile; same state and features as Material 3.
// Behaviour-preserving cleanup only — see CODEMAP.md and CONSTRAINTS.md.
package app.xreader.ui.profile
import app.xreader.ui.theme.sageTextColor
import app.xreader.ui.theme.aiAccentColor

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LibraryBooks
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.xreader.ui.theme.FrauncesSerif
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.xreader.core.motion.animateProgressAsState
import app.xreader.di.AppContainer
import app.xreader.domain.game.Achievements
import app.xreader.ui.common.GlassCard
import app.xreader.ui.common.LoadingState
import app.xreader.ui.common.RowItem
import app.xreader.ui.common.SectionHeader
import app.xreader.ui.common.XreaderPrimaryButton
import coil.compose.AsyncImage
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import app.xreader.ui.theme.LocalDockClearance
import app.xreader.ui.theme.LocalUiMetrics
import app.xreader.ui.theme.effectiveBottomPadding
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.xreader.data.prefs.settingsDataStore
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch


/**
 * Code 123 — the Editorial Profile: the approved extension
 * (DESIGN-M3-PROFILE-V6-EXTENSION-2026-11-24) alive, fed by
 * the same real state as the other faces. The Details band
 * is the identity header; the Details ring is the level
 * motif; trophies keep their SHAPED markers (M3TrophyMarker
 * is reused verbatim — F5 was unruled, so the markers'
 * identity is preserved inside the dress and the choice is
 * logged in BUILD-CODE123); locked trophies stay hidden,
 * only the next three show. The heatmap climbs the design's
 * own greens per the extension's F4.
 */
@OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class
)
@Composable
internal fun EditorialProfilePage(
    state: ProfileUiState,
    profile: app.xreader.data.db.Profile,
    container: AppContainer,
    viewModel: ProfileViewModel,
    avatarFile: File?,
    avatarColour: androidx.compose.ui.graphics.Color,
    onAvatarClick: () -> Unit,
    onSaveName: (String) -> Unit,
    persistedBadgeId: String?,
    onPickBadge: (String) -> Unit,
    onBack: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSync: () -> Unit,
    onOpenCustomise: () -> Unit,
    onOpenVocab: () -> Unit,
    /** Patch 3: long-press the header band background. */
    onLongPressBackground: () -> Unit = {}
) {
    val profileAppearance by container.appearancePrefs.state
        .collectAsStateWithLifecycle(
            initialValue = app.xreader.data.prefs.AppearanceState()
        )
    val colors = MaterialTheme.colorScheme
    var editingName by remember { mutableStateOf(false) }
    var nameDraft by remember { mutableStateOf("") }
    var badgeSheetOpen by remember { mutableStateOf(false) }
    val earned = state.achievements.filter { it.unlocked }
    val displayedBadge = earned.firstOrNull {
        it.def.id == persistedBadgeId
    } ?: earned.maxByOrNull { it.unlockedAt ?: 0L }
    val nextUp = state.achievements
        .filter { !it.unlocked }
        .sortedByDescending {
            if (it.def.target > 0) {
                it.progress.toFloat() / it.def.target
            } else {
                0f
            }
        }
        .take(3)
    val vocabWords by container.database.vocabDao().observeAll()
        .collectAsStateWithLifecycle(initialValue = emptyList())

    Column(
        Modifier
            .fillMaxSize()
            .background(colors.background)
            .verticalScroll(rememberScrollState())
    ) {
        // ── Identity band (the Details band form) ─────────────
        Surface(
            color = colors.secondaryContainer,
            shape = RoundedCornerShape(
                bottomStart = 44.dp, bottomEnd = 44.dp
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                Modifier.combinedClickable(
                    onClick = {},
                    onLongClick = onLongPressBackground
                )
            ) {
                // Patch 3: chosen Profile background behind
                // the band (DEFAULT paints nothing).
                app.xreader.ui.common.PosterBackgroundLayer(
                    choice = profileAppearance.profileBackground,
                    modifier = Modifier.matchParentSize(),
                    shape = RoundedCornerShape(
                        bottomStart = 44.dp, bottomEnd = 44.dp
                    )
                )
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = 56.dp, y = (-56).dp)
                        .size(192.dp)
                        .clip(CircleShape)
                        .background(
                            colors.primaryContainer.copy(alpha = 0.6f)
                        )
                )
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .offset(x = (-32).dp, y = 48.dp)
                        .size(128.dp)
                        .rotate(12f)
                        .clip(RoundedCornerShape(32.dp))
                        .background(
                            colors.tertiaryContainer.copy(alpha = 0.5f)
                        )
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(
                            start = 20.dp, end = 20.dp,
                            top = 12.dp, bottom = 28.dp
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = colors.onSecondaryContainer
                            )
                        }
                        Text(
                            "Profile",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = colors.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                            textAlign = androidx.compose.ui.text.style
                                .TextAlign.Center
                        )
                        Spacer(Modifier.size(48.dp))
                    }
                    Spacer(Modifier.height(8.dp))
                    Box(
                        Modifier
                            .size(84.dp)
                            .shadow(10.dp, CircleShape)
                            .clip(CircleShape)
                            .border(4.dp, colors.surface, CircleShape)
                            .background(colors.tertiaryContainer)
                            .clickable(onClick = onAvatarClick),
                        contentAlignment = Alignment.Center
                    ) {
                        if (avatarFile != null && avatarFile.exists()) {
                            AsyncImage(
                                model = avatarFile,
                                contentDescription = "Your avatar",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape)
                            )
                        } else {
                            Text(
                                profile.displayName.trim()
                                    .firstOrNull()?.uppercase() ?: "M",
                                fontFamily = FrauncesSerif,
                                fontWeight = FontWeight.Bold,
                                fontSize = 30.sp,
                                color = avatarColour
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        profile.displayName.ifBlank { "Me" },
                        fontFamily = FrauncesSerif,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 26.sp,
                        color = colors.onSecondaryContainer,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style
                            .TextOverflow.Ellipsis
                    )
                    Text(
                        "MEMBER SINCE " + DateFormat
                            .getDateInstance()
                            .format(Date(profile.createdAt))
                            .uppercase(),
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                        color = colors.onSecondaryContainer
                            .copy(alpha = 0.75f)
                    )
                    // Code 133 (2026-12-01): the displayed
                    // badge as a MEDALLION by the name — the
                    // code-132 chip read as "just a name"
                    // (the owner's words, with the CODM/PUBG
                    // badge as his model), so the badge now
                    // gets its own emblem line: the badge's
                    // icon inside a ringed primary medallion,
                    // its title beside it under a BADGE
                    // eyebrow. Visually an award, not a text
                    // chip. Tap opens the badge sheet — the
                    // picker door stays beside the identity.
                    if (displayedBadge != null) {
                        Spacer(Modifier.height(12.dp))
                        Row(
                            verticalAlignment =
                                Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(10.dp),
                            modifier = Modifier.clickable {
                                badgeSheetOpen = true
                            }
                        ) {
                            Box(
                                Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(colors.primary)
                                    .border(
                                        2.dp,
                                        colors.onSecondaryContainer
                                            .copy(alpha = 0.55f),
                                        CircleShape
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    achievementIcon(
                                        displayedBadge.def.id
                                    ),
                                    contentDescription = null,
                                    tint = colors.onPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            Column {
                                Text(
                                    "BADGE",
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold,
                                    letterSpacing = 1.4.sp,
                                    color = colors
                                        .onSecondaryContainer
                                        .copy(alpha = 0.7f)
                                )
                                Text(
                                    displayedBadge.def.title,
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = colors
                                        .onSecondaryContainer
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            color = colors.surface.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                state.title,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSecondaryContainer,
                                modifier = Modifier.padding(
                                    horizontal = 10.dp, vertical = 6.dp
                                )
                            )
                        }
                        Surface(
                            color = colors.surface.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.clickable {
                                nameDraft = profile.displayName
                                editingName = true
                            }
                        ) {
                            Row(
                                Modifier.padding(
                                    horizontal = 10.dp, vertical = 6.dp
                                ),
                                verticalAlignment =
                                    Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    Icons.Filled.Edit,
                                    contentDescription = null,
                                    tint = colors.onSecondaryContainer,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    "Edit name",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(
            Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Patch B (gap 64): the ViewModel's message,
            // rendered as Nocturne renders it — a dismissible
            // banner at the top of the page (this page never
            // read state.message before). M3 form: a tonal
            // card with the message and its OK door, wired
            // to the same dismissMessage().
            state.message?.let { message ->
                Surface(
                    color = colors.surfaceContainerLow,
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp)
                ) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 18.dp, end = 8.dp,
                                top = 8.dp, bottom = 8.dp
                            ),
                        horizontalArrangement =
                            Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.primary,
                            modifier = Modifier.weight(1f)
                        )
                        androidx.compose.material3.TextButton(
                            onClick = { viewModel.dismissMessage() }
                        ) { Text("OK") }
                    }
                }
            }
            // Avatar colour (no-photo state only — F2).
            if (profile.avatarPath == null) {
                Column(Modifier.padding(top = 16.dp)) {
                    Text(
                        "Avatar colour",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement =
                            Arrangement.spacedBy(8.dp)
                    ) {
                        AvatarColours.forEach { (name, colour) ->
                            Surface(
                                onClick = {
                                    viewModel.setAvatarColour(name)
                                },
                                shape = CircleShape,
                                color = colour,
                                modifier = Modifier
                                    .size(30.dp)
                                    .border(
                                        if (state.avatarColour == name) {
                                            2.dp
                                        } else {
                                            0.dp
                                        },
                                        colors.onSurface,
                                        CircleShape
                                    )
                            ) {}
                        }
                    }
                }
            }

            // ── Level card (the Details ring) ─────────────────
            Surface(
                color = colors.surfaceContainerLow,
                shape = RoundedCornerShape(28.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 20.dp)
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Box(
                        Modifier.size(76.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            progress = { state.progress.fraction },
                            modifier = Modifier.fillMaxSize(),
                            color = colors.primary,
                            trackColor = colors.secondaryContainer,
                            strokeWidth = 8.dp,
                            strokeCap = StrokeCap.Round
                        )
                        Text(
                            "${state.progress.level}",
                            fontFamily = FrauncesSerif,
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp,
                            color = colors.onSurface
                        )
                    }
                    Column(
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            "READING LEVEL",
                            style = MaterialTheme.typography.labelSmall,
                            letterSpacing = 1.2.sp,
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            "Level ${state.progress.level}",
                            fontFamily = FrauncesSerif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 22.sp,
                            color = colors.onSurface
                        )
                        Text(
                            if (state.progress.atMax) {
                                "Top level"
                            } else {
                                "${state.expToNext} EXP to Level " +
                                    "${state.progress.level + 1}"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            "${state.progress.intoLevel} of " +
                                "${state.progress.spanToNext} EXP in " +
                                "this level",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        // Patch B (gap 63): Nocturne's level
                        // card carries the lifetime figure —
                        // the same total, in this card's form.
                        Text(
                            "${formatNumber(profile.totalExp)} " +
                                "EXP in total",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
            }

            // ── Stat tiles ────────────────────────────────────
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                EditorialStatTile(
                    value = "${state.stats.currentStreak}",
                    label = "Day streak",
                    container = colors.primaryContainer,
                    onContainer = colors.onPrimaryContainer,
                    modifier = Modifier.weight(1f)
                )
                EditorialStatTile(
                    value = "%,d".format(state.stats.booksFinished),
                    label = "Books finished",
                    container = colors.secondaryContainer,
                    onContainer = colors.onSecondaryContainer,
                    modifier = Modifier.weight(1f)
                )
                EditorialStatTile(
                    value = "${state.stats.totalActiveMinutes / 60} h",
                    label = "Reading time",
                    container = colors.tertiaryContainer,
                    onContainer = colors.onTertiaryContainer,
                    modifier = Modifier.weight(1f)
                )
            }

            // ── Your reading ──────────────────────────────────
            Surface(
                color = colors.surfaceContainerLow,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(18.dp)) {
                    Text(
                        "Your reading",
                        fontFamily = FrauncesSerif,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 17.sp,
                        color = colors.onSurface
                    )
                    Spacer(Modifier.height(10.dp))
                    val totalMinutes = state.stats.totalActiveMinutes
                    EditorialStatRow(
                        "Time spent",
                        "${totalMinutes / 60} h ${totalMinutes % 60} m"
                    )
                    EditorialStatRow(
                        "Completed",
                        "${state.stats.booksFinished} books"
                    )
                    EditorialStatRow(
                        "Progress chapters",
                        "%,d".format(state.stats.chaptersFinished)
                    )
                    EditorialStatRow(
                        "Pace",
                        "${state.wpmNow} words/min" + when {
                            state.wpmDelta > 0 -> " ↑"
                            state.wpmDelta < 0 -> " ↓"
                            else -> ""
                        }
                    )
                    EditorialStatRow(
                        "In your library",
                        "${state.stats.booksTotal} books"
                    )
                    EditorialStatRow(
                        "Words read",
                        formatNumber(state.stats.totalWordsRead)
                    )
                }
            }

            // ── Today's goal ──────────────────────────────────
            Surface(
                color = colors.surfaceContainerLow,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            "Today's goal",
                            fontFamily = FrauncesSerif,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 17.sp,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.todayGoalMet) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                " Goal met",
                                style = MaterialTheme.typography
                                    .bodyMedium,
                                color = colors.primary
                            )
                        }
                    }
                    Text(
                        "Daily goal · ${profile.dailyGoalMinutes} minutes",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${state.todayMinutes} of " +
                            "${profile.dailyGoalMinutes} minutes " +
                            "read today",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurface
                    )
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.material3.LinearProgressIndicator(
                        progress = {
                            dailyGoalFraction(
                                state.todayMinutes,
                                profile.dailyGoalMinutes
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = colors.primary,
                        trackColor = colors.surfaceContainerHighest,
                        strokeCap = StrokeCap.Round
                    )
                    var goalDraft by remember(profile.dailyGoalMinutes) {
                        mutableFloatStateOf(
                            profile.dailyGoalMinutes.toFloat()
                        )
                    }
                    Slider(
                        value = goalDraft,
                        onValueChange = { goalDraft = it },
                        onValueChangeFinished = {
                            viewModel.setDailyGoal(goalDraft.toInt())
                        },
                        valueRange = 5f..180f,
                        steps = 34
                    )
                }
            }

            // ── Streak card + heatmap (F4 greens) ─────────────
            Surface(
                color = colors.surfaceContainerLow,
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement =
                            Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = colors.tertiaryContainer,
                            shape = CircleShape,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Filled.LocalFireDepartment,
                                    contentDescription = null,
                                    tint = colors.onTertiaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Column {
                            Text(
                                "${state.stats.currentStreak} day streak",
                                style = MaterialTheme.typography
                                    .titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                            Text(
                                "Best: ${state.stats.bestStreak} days" +
                                    " · ${state.stats.goalDaysMet} " +
                                    "goal days met",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    EditorialHeatmap(state = state)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "The last 26 weeks — brighter means more " +
                            "reading; the fullest squares are " +
                            "goal days.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            // ── Trophies ──────────────────────────────────────
            Column {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement =
                        Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "Trophies",
                        fontFamily = FrauncesSerif,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 19.sp,
                        color = colors.onSurface
                    )
                    Text(
                        "${state.unlockedCount} of " +
                            "${Achievements.ALL.size}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(10.dp))
                if (earned.isEmpty() && nextUp.isEmpty()) {
                    Text(
                        "Trophies arrive as you read — finish a " +
                            "book to earn the first one.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant
                    )
                }
                earned.chunked(3).forEach { rowItems ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement =
                            Arrangement.spacedBy(12.dp)
                    ) {
                        rowItems.forEach { achievement ->
                            M3TrophyMarker(
                                achievement = achievement,
                                modifier = Modifier.weight(1f)
                            )
                        }
                        repeat(3 - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                nextUp.forEach { achievement ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement =
                            Arrangement.spacedBy(12.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(
                                progress = {
                                    if (achievement.def.target > 0) {
                                        (achievement.progress.toFloat() /
                                            achievement.def.target)
                                            .coerceIn(0f, 1f)
                                    } else {
                                        0f
                                    }
                                },
                                modifier = Modifier.size(48.dp),
                                color = colors.primary,
                                trackColor = colors.secondaryContainer,
                                strokeWidth = 4.dp,
                                strokeCap = StrokeCap.Round
                            )
                            Icon(
                                achievementIcon(achievement.def.id),
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column(Modifier.weight(1f)) {
                            Text(
                                achievement.def.title,
                                style = MaterialTheme.typography
                                    .titleSmall,
                                color = colors.onSurface
                            )
                            Text(
                                "${achievement.progress} of " +
                                    "${achievement.def.target} — next up",
                                style = MaterialTheme.typography
                                    .bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            // The displayed badge + its picker used to live
            // here, deep in the scroll (fix batch, 2026-12-01:
            // the owner's pair of findings — the picker sat
            // too deep, and an applied badge never showed by
            // his name). Both now live in the identity band
            // above: the badge chip beside the title chip,
            // tapping it opens the same badge sheet.

            // ── Doors ─────────────────────────────────────────
            Column {
                Text(
                    "Preferences & tools",
                    fontFamily = FrauncesSerif,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 19.sp,
                    color = colors.onSurface
                )
                Spacer(Modifier.height(10.dp))
                val doorContainers = listOf(
                    colors.primaryContainer to
                        colors.onPrimaryContainer,
                    colors.secondaryContainer to
                        colors.onSecondaryContainer,
                    colors.tertiaryContainer to
                        colors.onTertiaryContainer,
                    colors.primaryContainer to
                        colors.onPrimaryContainer
                )
                val doors = listOf(
                    Triple(
                        Icons.Filled.History, "History",
                        "Your reading history"
                    ) to onOpenHistory,
                    Triple(
                        Icons.Filled.Sync, "Sync & backup",
                        "Keep your library safe"
                    ) to onOpenSync,
                    Triple(
                        Icons.AutoMirrored.Filled.MenuBook,
                        "Vocabulary",
                        "Words you are learning"
                    ) to onOpenVocab,
                    Triple(
                        Icons.Filled.Palette, "Customise",
                        "Design, reader and more"
                    ) to onOpenCustomise
                )
                doors.forEachIndexed { index, (door, action) ->
                    val (icon, label, sub) = door
                    val (tile, onTile) = doorContainers[index]
                    Surface(
                        color = colors.surfaceContainerLow,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 10.dp)
                            .clickable(onClick = action)
                    ) {
                        Row(
                            Modifier.padding(14.dp),
                            verticalAlignment =
                                Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                color = tile,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        icon,
                                        contentDescription = null,
                                        tint = onTile,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography
                                        .titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = colors.onSurface
                                )
                                Text(
                                    sub,
                                    style = MaterialTheme.typography
                                        .bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            if (label == "Vocabulary" &&
                                vocabWords.isNotEmpty()
                            ) {
                                Surface(
                                    color = colors.primary,
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Text(
                                        "${vocabWords.size}",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = colors.onPrimary,
                                        modifier = Modifier.padding(
                                            horizontal = 8.dp,
                                            vertical = 3.dp
                                        )
                                    )
                                }
                            }
                            Icon(
                                Icons.Filled.ChevronRight,
                                contentDescription = null,
                                tint = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            }
            // Code 124 (D18): the tail spacer repays the
            // floating pill's clearance — 28dp trapped the
            // last rows behind the pill.
            Spacer(
                Modifier.height(
                    app.xreader.ui.theme.LocalDockClearance.current +
                        16.dp
                )
            )
        }
    }

    if (editingName) {
        AlertDialog(
            onDismissRequest = { editingName = false },
            title = { Text("Your reader name") },
            text = {
                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it },
                    label = { Text("Name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    editingName = false
                    onSaveName(nameDraft)
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { editingName = false }) {
                    Text("Cancel")
                }
            }
        )
    }
    if (badgeSheetOpen) {
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { badgeSheetOpen = false }
        ) {
            Column(
                Modifier.padding(horizontal = 24.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Pick a badge",
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    "Only badges you have earned can be displayed.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
                earned.forEach { achievement ->
                    androidx.compose.material3.ListItem(
                        headlineContent = {
                            Text(achievement.def.title)
                        },
                        supportingContent = {
                            Text(achievement.def.description)
                        },
                        leadingContent = {
                            Icon(
                                achievementIcon(achievement.def.id),
                                contentDescription = null,
                                tint = colors.primary
                            )
                        },
                        trailingContent = {
                            if (achievement.def.id ==
                                displayedBadge?.def?.id
                            ) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = "Displayed",
                                    tint = colors.primary
                                )
                            }
                        },
                        colors = androidx.compose.material3
                            .ListItemDefaults.colors(
                                containerColor = androidx.compose.ui
                                    .graphics.Color.Transparent
                            ),
                        modifier = Modifier.clickable {
                            onPickBadge(achievement.def.id)
                            badgeSheetOpen = false
                        }
                    )
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun EditorialStatTile(
    value: String,
    label: String,
    container: androidx.compose.ui.graphics.Color,
    onContainer: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        color = container,
        shape = RoundedCornerShape(24.dp),
        modifier = modifier.height(92.dp)
    ) {
        Column(
            Modifier.padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                value,
                fontFamily = FrauncesSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = onContainer,
                maxLines = 1,
                softWrap = false
            )
            Text(
                label,
                fontSize = 12.sp,
                color = onContainer.copy(alpha = 0.8f),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun EditorialStatRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

/** The extension's F4 heatmap: the design's own greens. */
@Composable
private fun EditorialHeatmap(state: ProfileUiState) {
    val colors = MaterialTheme.colorScheme
    val today = java.time.LocalDate.now()
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        state.heatmap.forEach { week ->
            Column(
                Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                week.forEach { day ->
                    val color = when {
                        day.inFuture -> colors.surfaceContainerHighest
                            .copy(alpha = 0.3f)
                        day.goalMet -> colors.primary
                        day.level <= 0 -> colors.surfaceContainerHighest
                        day.level == 1 ->
                            androidx.compose.ui.graphics.Color(0xFFDCEBD2)
                        day.level == 2 -> colors.primaryContainer
                        else ->
                            androidx.compose.ui.graphics.Color(0xFF7FAE72)
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(3.dp))
                            .background(color)
                            .then(
                                if (day.date == today) {
                                    Modifier.border(
                                        1.dp,
                                        colors.primary,
                                        RoundedCornerShape(3.dp)
                                    )
                                } else {
                                    Modifier
                                }
                            )
                    )
                }
            }
        }
    }
}
