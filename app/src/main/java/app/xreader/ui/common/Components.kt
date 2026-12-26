package app.xreader.ui.common
import app.xreader.ui.theme.errorTextColor
import app.xreader.ui.theme.primaryTextColor

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.EaseInOutSine
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.xreader.core.motion.pressBounce
import app.xreader.core.motion.pressSquish
import app.xreader.data.prefs.GlassStyle
import app.xreader.data.prefs.GlassTier
import app.xreader.ui.theme.GlassSettings
import app.xreader.ui.theme.LiquidGlassSurface
import app.xreader.ui.theme.LiquidGlassBorderBright
import app.xreader.ui.theme.LiquidGlassFillDark
import app.xreader.ui.theme.LocalGlassSettings
import app.xreader.ui.theme.LocalHazeState
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect

/**
 * Real frosted glass: when the effective glass style is FROSTED, the
 * surface blurs whatever scrolls behind it (Haze over the shared
 * haze source). TINTED/SOLID render exactly as before — this
 * modifier is then a no-op.
 *
 * v1.0.2 (R01, the P0 fix): Haze 1.5.1's graphics-layer draw path
 * THROWS IllegalArgumentException("backgroundColor not specified")
 * on the first hardware-accelerated frame when no background colour
 * is set — that was the v1.0.1 frosted-glass crash. The colour Haze
 * composites the blur over is now always the scheme's opaque
 * background.
 *
 * v1.0.4 (D1 topology change): the ONE haze source is the shell's
 * mesh backdrop layer — a SIBLING behind the content, never an
 * ancestor of any effect node. That is what makes it safe for
 * content surfaces ([GlassCard], the nav chrome) to carry this
 * effect: an effect node inside the source's own subtree was
 * Haze's second IAE (the other half of R01), and that structure
 * no longer exists anywhere in the shell.
 */
@Composable
fun Modifier.frostedGlass(
    glass: GlassSettings,
    tint: Color,
    sampleBackdrop: Boolean = true
): Modifier {
    val haze = LocalHazeState.current
    // Glass blueprint: a caller that knows its backdrop is not
    // worth sampling (GlassCard — cards sit over the shell's
    // static canvas) passes sampleBackdrop = false and NO
    // hazeEffect node is composed at all; blurring a uniform
    // field is a paid no-op. Every other call site keeps the
    // default and its exact current behaviour.
    if (!sampleBackdrop) return this
    if (app.xreader.ui.theme.LocalDesignState.current.design !=
        app.xreader.data.prefs.AppDesign.NOCTURNE
    ) return this
    if (!glass.blurLive || haze == null) return this
    val background = MaterialTheme.colorScheme.background
    return this.hazeEffect(haze) {
        backgroundColor = background
        blurRadius = 24.dp
        tints = listOf(HazeTint(tint.copy(alpha = 0.55f)))
        fallbackTint = HazeTint(tint)
    }
}

/**
 * The aquamorphic surface (SPEC §D / PLAN §2.2): layered translucency +
 * hairline border + soft shadow.
 *
 * v1.0.4 (D1/D6/D7): under FROSTED the card is a REAL Haze effect
 * surface. The shell's mesh backdrop is the single haze source and a
 * sibling layer behind the content (see [frostedGlass]), so a card
 * effect node never sits inside the source — the R01 structure is
 * defused by topology, not by withholding blur. The card's own fill
 * drops to the user's D6 values so the blur carries the surface
 * (white 10% in dark mode; a light 35% surface veil in light mode),
 * and the dark-mode border takes his specular gradient (white 30%
 * at the top fading down). TINTED/SOLID render exactly as before —
 * no effect node, the tinted [GlassSettings.glassSurface] fill whose
 * pairs the contrast gate pins. [bouncePress] swaps the clickable
 * variant's MicroPress squish for the Apple bounce (D5) — the hero
 * and other showcase cards opt in.
 *
 * Glass blueprint (2026-11-15): the v1.0.4 paragraph above is
 * history. Glass identities (LIQUID/FROSTED/TINTED choices) now
 * render on LiquidGlassSurface with sampleBackdrop = false —
 * cards no longer sample the backdrop at all; identity is
 * carried by each style's own fill, chroma, haze and rims. The
 * Material path below serves SOLID, byte-identical.
 */
@Composable
@OptIn(ExperimentalFoundationApi::class)
fun GlassCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    bouncePress: Boolean = false,
    content: @Composable () -> Unit
) {
    val glass = LocalGlassSettings.current
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(glass.cardRadius)
    // Hoisted out of the click branch (the branch it lived in
    // could flip when the tier changes under the same call site,
    // and a conditional remember corrupts the slot table): one
    // interaction source per card, used by whichever click path
    // renders.
    val isM3 = app.xreader.ui.theme.LocalDesignState.current.design !=
        app.xreader.data.prefs.AppDesign.NOCTURNE
    val interaction = remember { MutableInteractionSource() }
    if (isM3) {
        val m3Shape = RoundedCornerShape(24.dp)
        val m3Color = scheme.surfaceContainerLow
        val clickMod = when {
            onClick == null -> modifier
            onLongClick != null -> modifier.combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
                onLongClick = onLongClick
            )
            else -> modifier.clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick
            )
        }
        Surface(
            modifier = clickMod,
            shape = m3Shape,
            color = m3Color,
            contentColor = scheme.onSurface
        ) {
            Column(Modifier.padding(contentPadding)) { content() }
        }
        return
    }
    if (glass.style != GlassStyle.SOLID) {
        // Glass blueprint (2026-11-15): EVERY glass identity —
        // LIQUID, FROSTED, TINTED — renders on the shared
        // LiquidGlassSurface, keyed style + tier: identity
        // follows the user's CHOICE, capability follows the
        // resolved TIER, so a down-resolved choice renders its
        // own identity statically instead of borrowing another
        // style's (the pre-blueprint LIQUID branch below this
        // comment's history keyed on the LIQUID tier alone, and
        // the FROSTED/TINTED choices fell through to the Material
        // path, where the three styles read as one). Cards pass
        // sampleBackdrop = false: they sit over the shell's
        // static canvas, so no hazeEffect node is composed for
        // them at all — blur there is a paid no-op; the dock,
        // floating over real scrolling covers, keeps sampling.
        // Every GlassCard consumer (Me dashboard doors, book
        // rows, sheet action rows, sync and migration cards)
        // inherits the identity from this one branch. The click
        // path keeps the Surface path's exact behaviour: the
        // same interaction source, the same press treatment
        // (bounce or squish), the platform indication. The
        // shadow drops: on a black canvas the rim carries the
        // separation the shadow never visibly did.
        val glassModifier = if (onClick == null) {
            modifier
        } else {
            modifier
                .then(
                    if (bouncePress) Modifier.pressBounce(interaction)
                    else Modifier.pressSquish(interaction)
                )
                .then(
                    if (onLongClick != null) {
                        Modifier.combinedClickable(
                            interactionSource = interaction,
                            indication = LocalIndication.current,
                            onClick = onClick,
                            onLongClick = onLongClick
                        )
                    } else {
                        Modifier.clickable(
                            interactionSource = interaction,
                            indication = LocalIndication.current,
                            onClick = onClick
                        )
                    }
                )
        }
        LiquidGlassSurface(
            shape = shape,
            modifier = glassModifier,
            tier = glass.tier,
            style = glass.style,
            sampleBackdrop = false
        ) {
            Column(Modifier.padding(contentPadding)) { content() }
        }
        return
    }
    val dark = scheme.background.luminance() < 0.5f
    // Glass blueprint: this Material path now serves SOLID only
    // (every glass identity renders on LiquidGlassSurface
    // above), and for SOLID the tier is SOLID, so the frosted
    // treatment below never engages — it is retained verbatim
    // so the SOLID path's code and output stay byte-identical
    // to the shipped card. (Pre-blueprint, the frosted
    // fill/border treatment keyed on the resolved FROSTED TIER:
    // a LIQUID choice on a device that resolved to the FROSTED
    // tier rendered this treatment byte-identically to a
    // FROSTED choice — same fill, same border, same blur gate.)
    val frostedTier = glass.tier == GlassTier.FROSTED
    val surfaceColor = if (frostedTier) {
        if (dark) LiquidGlassFillDark else scheme.surface.copy(alpha = 0.35f)
    } else {
        glass.glassSurface(scheme.surface)
    }
    val border = if (frostedTier && dark) {
        BorderStroke(
            1.dp,
            Brush.verticalGradient(
                listOf(LiquidGlassBorderBright, Color.White.copy(alpha = 0.08f))
            )
        )
    } else {
        BorderStroke(1.dp, scheme.outline)
    }
    // GlassCard passes sampleBackdrop = false (blueprint): for
    // SOLID the modifier is a no-op either way (the tier never
    // has a live blur), so this changes nothing rendered.
    val effectModifier = modifier.frostedGlass(glass, scheme.surface, sampleBackdrop = false)
    if (onClick == null) {
        Surface(
            modifier = effectModifier,
            shape = shape,
            color = surfaceColor,
            border = border,
            shadowElevation = glass.cardElevation
        ) {
            Column(Modifier.padding(contentPadding)) { content() }
        }
    } else if (onLongClick != null) {
        Surface(
            modifier = effectModifier.then(
                if (bouncePress) Modifier.pressBounce(interaction)
                else Modifier.pressSquish(interaction)
            ).combinedClickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onClick,
                onLongClick = onLongClick
            ),
            shape = shape,
            color = surfaceColor,
            border = border,
            shadowElevation = glass.cardElevation
        ) {
            Column(Modifier.padding(contentPadding)) { content() }
        }
    } else {
        Surface(
            onClick = onClick,
            modifier = effectModifier.then(
                if (bouncePress) Modifier.pressBounce(interaction)
                else Modifier.pressSquish(interaction)
            ),
            shape = shape,
            color = surfaceColor,
            border = border,
            shadowElevation = glass.cardElevation,
            interactionSource = interaction
        ) {
            Column(Modifier.padding(contentPadding)) { content() }
        }
    }
}

/**
 * v1.0.5 (D1): one action inside a bottom sheet — a glass row with
 * an icon and a label, never a bare text line floating in a tall
 * black sheet (the v1.0.4 Library long-press sheet was exactly
 * that). Built on [GlassCard], so a sheet consumes glass exactly
 * the way every other surface does — the same frostedGlass path,
 * the same specular border, and the Apple bounce press (D5).
 * [caption] carries the honest extra (a chapter count, a size);
 * [destructive] tints icon and label with the error colour so a
 * dangerous row reads as dangerous before it's tapped.
 */
@Composable
fun GlassSheetActionRow(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    caption: String? = null,
    destructive: Boolean = false,
    enabled: Boolean = true
) {
    val labelColor = if (destructive) {
        errorTextColor()
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        // v1.5.1 (UI audit F8): a disabled row passes NO click at
        // all — GlassCard then renders its plain, interaction-free
        // surface (no ripple, no bounce) instead of a live-feeling
        // card whose onClick merely swallowed the tap.
        onClick = if (enabled) onClick else null,
        bouncePress = enabled,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = if (!enabled) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                } else if (destructive) {
                    errorTextColor()
                } else {
                    MaterialTheme.colorScheme.primary
                }
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (enabled) {
                        labelColor
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                if (caption != null) {
                    Text(
                        caption,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * v1.0.5 (D2): one destructive choice inside a confirmation
 * dialog's BODY — full-width and left-aligned, stacked vertically
 * with its sibling choices — instead of an action crammed into
 * the dialog's button row. The v1.0.4 Remove dialog put a Column
 * of two long TextButtons in the confirm slot beside the dismiss
 * button, and "Remove book and downloaded chapters (0.0 MB)"
 * wrapped and crowded "Keep the book" (the user's screenshot).
 * With this pattern the choices stack in the body and the calm
 * way out sits ALONE in the button row, never wrapped.
 */
@Composable
fun DialogDangerOption(label: String, onClick: () -> Unit) {
    // Code 127 (audit B1/A2): the danger row wears the active
    // face. Nocturne takes a glass row — the GlassSheetActionRow
    // language without the icon slot — instead of a bare M3
    // TextButton floating in the dialog body.
    // Code 128 (audit B1/A2 re-judged under "all new design,
    // nothing old"): the Editorial branch's bare full-width
    // TextButton row was the old dialog anatomy with an M3
    // control pasted in — the owner's circle on the bulk
    // Remove dialog named exactly it. The Editorial row is
    // now a designed M3 list row: a tonal error surface in
    // the theme's medium shape carrying the choice in
    // bodyLarge, the simple-dialog list anatomy. Every
    // Editorial delete/remove dialog inherits it.
    if (app.xreader.ui.theme.isEditorialDesign()) {
        androidx.compose.material3.Surface(
            onClick = onClick,
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.errorContainer,
            contentColor = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(
                    horizontal = 16.dp, vertical = 12.dp
                )
            )
        }
    } else {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = onClick,
            contentPadding = PaddingValues(
                horizontal = 16.dp, vertical = 12.dp
            )
        ) {
            Text(
                label,
                color = errorTextColor(),
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Start
            )
        }
    }
}

/**
 * Code 127 (audit C2): one non-destructive choice row inside a
 * dialog's body — the shelf picker's rows and their kin. The
 * face-aware sibling of [DialogDangerOption]: Editorial wears
 * an M3 list row; Nocturne wears a glass row.
 * Code 128 (audit C2 re-judged): the Editorial "row" was a
 * bare clickable Row with text — no row anatomy at all. It is
 * now the same designed list row as its danger sibling: a
 * tonal surface in the theme's medium shape, bodyLarge label.
 */
@Composable
fun DialogOptionRow(label: String, onClick: () -> Unit) {
    if (app.xreader.ui.theme.isEditorialDesign()) {
        androidx.compose.material3.Surface(
            onClick = onClick,
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(
                    horizontal = 16.dp, vertical = 12.dp
                )
            )
        }
    } else {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            onClick = onClick,
            contentPadding = PaddingValues(
                horizontal = 16.dp, vertical = 12.dp
            )
        ) {
            Text(
                label,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Start
            )
        }
    }
}

/**
 * v1.5.34 (item 2): THE book-delete sheet — one composable for
 * every surface that deletes a book. Until now the sheet lived
 * inline in the Library screen, so History rows — which can
 * name books no longer in the Library — had no road to it at
 * all (the owner's finding: History offered only "Add back to
 * Library" + the record-only "Remove"). The sheet's words and
 * choices are the Library's own, moved verbatim; the deletion
 * itself runs through the caller's handlers, which delegate to
 * the same container operations on every surface
 * (LocalBookDeletion for local books; the soft/full remove for
 * source books) — one sheet, one deletion logic, no forks.
 *
 * Local books get the three options (§3.7: Delete book /
 * Delete book and forget my reading / Permanent delete from my
 * device — the last with its own warning step); source books
 * get the two (Remove book only / Remove book and downloaded
 * chapters, with the downloaded size on the label).
 */
@Composable
fun BookDeleteDialogs(
    book: app.xreader.data.db.Book?,
    downloadedSizeBytes: suspend (app.xreader.data.db.Book) -> Long,
    onDismiss: () -> Unit,
    onRemoveBook: (app.xreader.data.db.Book, deleteFiles: Boolean) -> Unit,
    onRemoveLocalBook: (
        app.xreader.data.db.Book,
        app.xreader.data.library.LocalBookDeleteMode,
        android.content.Context?
    ) -> Unit
) {
    val target = book ?: return
    var removeSizeMb by androidx.compose.runtime.remember(target.id) {
        androidx.compose.runtime.mutableStateOf<String?>(null)
    }
    var permanentPending by androidx.compose.runtime.remember(target.id) {
        androidx.compose.runtime.mutableStateOf(false)
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    androidx.compose.runtime.LaunchedEffect(target.id) {
        val bytes = runCatching { downloadedSizeBytes(target) }
            .getOrDefault(0L)
        removeSizeMb = "%.1f MB".format(bytes / 1_000_000.0)
    }
    // v1.5.6 (§3.7): the permanent option's own warning step,
    // same as the book page's.
    if (permanentPending) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { permanentPending = false },
            title = { Text("Delete from your device?") },
            text = {
                Text(
                    "This also deletes the file from your device — " +
                        "it cannot be undone. Android may ask you to " +
                        "confirm the file delete as well."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    permanentPending = false
                    onDismiss()
                    onRemoveLocalBook(
                        target,
                        app.xreader.data.library.LocalBookDeleteMode
                            .PERMANENT,
                        context
                    )
                }) { Text("Delete everything") }
            },
            dismissButton = {
                TextButton(onClick = { permanentPending = false }) {
                    Text("Cancel")
                }
            }
        )
    }
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Remove “${target.title}”?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (target.sourceType ==
                    app.xreader.data.db.SourceType.LOCAL_FILE
                ) {
                    // v1.5.6 (§3.7): a local book's three
                    // options — no second copy, YouTube rule.
                    Text(
                        "This book reads from its own file. " +
                            "Deleting the book never touches your " +
                            "file unless you choose the last option."
                    )
                    androidx.compose.foundation.layout.Spacer(
                        Modifier.height(8.dp)
                    )
                    DialogDangerOption(
                        label = "Delete book",
                        onClick = {
                            onDismiss()
                            onRemoveLocalBook(
                                target,
                                app.xreader.data.library
                                    .LocalBookDeleteMode.DELETE_BOOK,
                                null
                            )
                        }
                    )
                    DialogDangerOption(
                        label = "Delete book and forget my reading",
                        onClick = {
                            onDismiss()
                            onRemoveLocalBook(
                                target,
                                app.xreader.data.library
                                    .LocalBookDeleteMode.FORGET,
                                null
                            )
                        }
                    )
                    DialogDangerOption(
                        label = "Permanent delete from my device",
                        onClick = { permanentPending = true }
                    )
                } else {
                    Text(
                        "Removing the book also removes its reading " +
                            "progress and bookmarks. Your original " +
                            "file (if you imported one) stays where " +
                            "it is."
                    )
                    androidx.compose.foundation.layout.Spacer(
                        Modifier.height(8.dp)
                    )
                    DialogDangerOption(
                        label = "Remove book only",
                        onClick = {
                            onDismiss()
                            onRemoveBook(target, false)
                        }
                    )
                    DialogDangerOption(
                        label = "Remove book and downloaded chapters" +
                            (removeSizeMb?.let { " ($it)" } ?: ""),
                        onClick = {
                            onDismiss()
                            onRemoveBook(target, true)
                        }
                    )
                }
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Keep the book") }
        }
    )
}

/**
 * Code 127 (audit D1): the one toast, wearing the active
 * face — the settled Patch-12 capsule toast in Nocturne
 * (stadium shape on the tier surface, floating above the
 * dock), the stock Snackbar in the Material 3 face (that
 * face's official dress). Until now the Nocturne shell's
 * SnackbarHost rendered the rectangular stock Snackbar —
 * the capsule was designed and settled but never built.
 * Hosts pass this as their SnackbarHost snackbar slot.
 */
@Composable
fun DesignSnackbar(
    data: androidx.compose.material3.SnackbarData,
    modifier: Modifier = Modifier
) {
    if (app.xreader.ui.theme.isEditorialDesign()) {
        androidx.compose.material3.Snackbar(
            snackbarData = data,
            modifier = modifier
        )
        return
    }
    Surface(
        modifier = modifier.padding(horizontal = 24.dp, vertical = 8.dp),
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurface,
        shadowElevation = 6.dp,
        border = BorderStroke(
            1.dp, MaterialTheme.colorScheme.outline
        )
    ) {
        Row(
            Modifier.padding(
                start = 20.dp,
                end = if (data.visuals.actionLabel != null) 8.dp else 20.dp,
                top = 10.dp, bottom = 10.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                data.visuals.message,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f, fill = false)
            )
            data.visuals.actionLabel?.let { label ->
                TextButton(onClick = { data.performAction() }) {
                    Text(label, color = primaryTextColor())
                }
            }
        }
    }
}

/** The design's full-pill primary action (ember amber), with the
 * Apple bounce press + haptic tick from the motion engine
 * (v1.0.4, D5: primary buttons are on the user's bounce list). */
@Composable
fun XreaderPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val interaction = remember { MutableInteractionSource() }
    val isM3 = app.xreader.ui.theme.LocalDesignState.current.design !=
        app.xreader.data.prefs.AppDesign.NOCTURNE
    Button(
        onClick = onClick,
        modifier = if (isM3) modifier else modifier.pressBounce(interaction, enabled = enabled),
        enabled = enabled,
        interactionSource = interaction,
        shape = RoundedCornerShape(50),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary
        ),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 14.dp)
    ) {
        // v1.0.6.3 (P1): a primary button's label NEVER wraps —
        // a starved row must shrink elsewhere, not fold the
        // words into a tall pill (the Library "Add / a / boo / k"
        // defect).
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false
        )
    }
}

/** Small rounded status readout (design: downloaded = sage, AI = violet,
 * progress = amber). A readout, never a fake button.
 *
 * v1.0.1: the label colour is no longer the raw accent — sage/violet
 * labels on their own tint were 3.3–3.9:1. The pill keeps the accent
 * as its tint, but the TEXT is nudged toward white (dark scheme) or
 * black (light scheme) until it reaches 4.5:1 against the effective
 * pill background (accent at 16% over the surface). */
@Composable
fun StatusPill(text: String, color: Color, modifier: Modifier = Modifier) {
    val surface = MaterialTheme.colorScheme.surface
    val pillBackground = app.xreader.ui.theme.Contrast.blendOver(color, surface, 0.16f)
    val toward = if (surface.luminance() < 0.5f) Color.White else Color.Black
    val textColor = app.xreader.ui.theme.Contrast.ensureContrast(color, pillBackground, toward)
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = color.copy(alpha = 0.16f),
        contentColor = textColor
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

/**
 * The compact header every tab screen opens with (the ReTranslate v1.1.2
 * lesson: no tall app-bar band eating the top of the screen). Eyebrow +
 * Jakarta title, optional trailing action.
 */
@Composable
fun ScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    action: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column {
            if (eyebrow != null) {
                Text(
                    eyebrow.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = primaryTextColor()
                )
            }
            Text(title, style = MaterialTheme.typography.headlineMedium)
        }
        if (action != null) action()
    }
}

/**
 * The D13 hover gate, shared by the tab screens (v1.0.4, Stage 2):
 * the [EmptyState] hover drift is allowed only when motion is on
 * for this user AND the device's motion tier is above Minimal —
 * the same rule Library applied inline in Stage 1 (full motion
 * tier only, never under reduce-motion, static on the 2 GB tier).
 */
@Composable
fun rememberHoverEmptyState(reduceMotion: Boolean): Boolean {
    val context = androidx.compose.ui.platform.LocalContext.current
    val totalRamMb = remember(context) {
        runCatching {
            val am = context.getSystemService(android.content.Context.ACTIVITY_SERVICE)
                as android.app.ActivityManager
            val info = android.app.ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            info.totalMem / (1024L * 1024L)
        }.getOrDefault(4096L)
    }
    return !reduceMotion &&
        app.xreader.core.motion.SpringMotionEngine.tierFor(
            totalRamMb, animationsOn = true
        ) != app.xreader.core.motion.SpringMotionEngine.MotionTier.Minimal
}

/** Designed empty state (PLAN §2.4 #32): plain words + the one obvious
 * next action. Every list screen renders this instead of a blank void.
 *
 * v1.0.4 (D13): [hover] adds the gentle floating treatment from the
 * user's Downloads/History mocks — a slow ±10 dp sine drift so an
 * empty screen feels alive. Callers own the perf decision (motion
 * tier / reduce-motion): pass hover only where the device tier
 * allows it; the default stays static. */
@Composable
fun EmptyState(
    title: String,
    message: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    hover: Boolean = false
) {
    val hoverModifier = if (hover) {
        val transition = rememberInfiniteTransition(label = "emptyStateHover")
        val offsetY by transition.animateFloat(
            initialValue = -10f,
            targetValue = 10f,
            animationSpec = infiniteRepeatable(
                animation = tween(2000, easing = EaseInOutSine),
                repeatMode = RepeatMode.Reverse
            ),
            label = "emptyStateHoverY"
        )
        Modifier.offset(y = offsetY.dp)
    } else {
        Modifier
    }
    // Code 127 (audit B2): the shared empty state branches
    // like its sibling ErrorState always did — Editorial takes
    // the M3EmptyState form (a component of the surface, no
    // card); Nocturne takes the KitEmptyState form (glass card,
    // PrimaryPill door). Until now this kit rendered one plain
    // column in both faces while LoadingState/ErrorState
    // branched around it.
    if (app.xreader.ui.theme.isEditorialDesign()) {
        M3EmptyState(
            headline = title,
            body = message,
            modifier = modifier.then(hoverModifier),
            actionLabel = actionLabel,
            onAction = onAction
        )
        return
    }
    GlassCard(
        modifier = modifier
            .then(hoverModifier)
            .fillMaxWidth()
    ) {
        Column(
            Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                title,
                style = MaterialTheme.typography.titleLarge,
                textAlign = TextAlign.Center
            )
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (actionLabel != null && onAction != null) {
                PrimaryPill(text = actionLabel, onClick = onAction)
            }
        }
    }
}
