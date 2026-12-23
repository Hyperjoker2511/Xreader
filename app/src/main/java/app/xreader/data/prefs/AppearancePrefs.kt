package app.xreader.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt

enum class ThemeMode { FOLLOW_SYSTEM, LIGHT, DARK }

/**
 * How glass surfaces render (v1.0.1 — the control now tells the truth):
 * LIQUID = the full liquid-glass treatment where the device can do
 * it (its tier is resolved by [resolveGlassTier]), FROSTED =
 * real backdrop blur (Haze/RenderEffect) where the device can do
 * it, TINTED = the original solid-tint glass look, SOLID =
 * fully opaque surfaces. The user's CHOICE is stored; the EFFECTIVE
 * style is resolved per device by [AppearanceValidation.effectiveGlassStyle].
 */
enum class GlassStyle { LIQUID, FROSTED, TINTED, SOLID }

/** Selection token prefix for a make-your-own scheme: the stored
 * colour-scheme value is `custom:<id>` and the full spec lives in
 * [AppearanceState.customSchemes] (v1.0.2, R04 data path). */
const val CUSTOM_SCHEME_PREFIX = "custom:"

/** Where cover-derived colours may appear (v1.0.2, R05). The reader
 * PAGE palette is never cover-derived in any scope — only reader
 * chrome can join the book page, and only when the user asks. */
enum class BookColoursScope { BOOK_PAGE_ONLY, BOOK_PAGE_AND_READER, OFF }

/** The user's visible performance choice (v1.0.2, R06). AUTOMATIC
 * lets the device tier decide; SMOOTH forces the cheap rendering
 * paths; BEST_LOOKING enables every safe effect the device can do.
 * The effective policy is resolved by PerformancePolicy. */
enum class PerformanceMode { AUTOMATIC, SMOOTH, BEST_LOOKING }

/**
 * A user-made colour scheme spec (v1.0.2, R04 make-your-own-theme):
 * seed colour (+ optional gradient end colour) and a format version.
 * The full [app.xreader.ui.theme.AppScheme] is DERIVED from this by
 * the generator — never stored — so the payload stays tiny and a
 * future generator improvement upgrades every saved theme for free.
 * Stored in DataStore as `id|name|seed|end|version` rows; the same
 * shape is the sync payload field (R02).
 */
/**
 * The flavour a custom scheme's seed is cooked with (v1.0.7,
 * AnymeX port): AnymeX offers Material's scheme variants per
 * seed; ours are recipes of our own HSL generator. TONAL is the
 * original v1.0.2 recipe — every scheme saved before v1.0.7 IS
 * tonal, bit-identical output.
 */
enum class SchemeFlavour { TONAL, VIBRANT, SOFT, EXPRESSIVE, MONO }

data class CustomSchemeSpec(
    val id: String,
    val name: String,
    /** ARGB seed colour the scheme is generated from. */
    val seedArgb: Long,
    /** Optional second colour (cover-aura gradient end); null = seed only. */
    val endArgb: Long? = null,
    val version: Int = 1,
    /** v1.0.7: the generator flavour. Stored as a sixth field on
     * the spec row; rows written before v1.0.7 have five fields
     * and read back as TONAL. */
    val flavour: SchemeFlavour = SchemeFlavour.TONAL
)

/**
 * Appearance state (PLAN §2.2): theme mode plus the three global glass
 * controls — opacity, corner radius, elevation — that re-token the whole
 * app, and the reduce-motion switch. Defaults are the Stitch design's
 * values; the Appearance screen's sliders write through [AppearancePrefs]
 * (the single writer) and the theme reads this state.
 */
data class AppearanceState(
    val themeMode: ThemeMode = ThemeMode.FOLLOW_SYSTEM,
    val glassOpacity: Float = AppearanceValidation.DEFAULT_GLASS_OPACITY,
    val glassRadiusScale: Float = AppearanceValidation.DEFAULT_RADIUS_SCALE,
    val glassElevationScale: Float = AppearanceValidation.DEFAULT_ELEVATION_SCALE,
    val reduceMotion: Boolean = false,
    /** Name of the chosen app colour scheme (see AppSchemes), or
     * `custom:<id>` for a make-your-own scheme. v1.1.0 (Nocturne
     * flip): the pre-load default is Nocturne violet so first
     * frames match the primed fresh-install default. */
    val colourScheme: String = "Nocturne violet",
    /** The user's glass CHOICE (the effective style may fall back).
     * v1.1.0 (user answer Q5): FROSTED is the default choice; the
     * per-device effective-style gate still falls back to TINTED
     * where blur can't run (SDK < 31 / low RAM). */
    val glassStyle: GlassStyle = GlassStyle.FROSTED,
    /** v1.1.0 (Nocturne flip, design §3): the book page's pinned
     * scheme — a verbatim snapshot of the stored colour scheme
     * taken by the one-time v2 migration BEFORE the flip, so the
     * frozen Book Detail screen keeps exactly its pre-flip
     * colours. Null = no pin: the book page follows the app
     * scheme like every other screen. Written only by the
     * migration; cleared only by an explicit [AppearancePrefs.setColourScheme]. */
    val bookDetailScheme: String? = null,
    /** True black (v1.0.2, R04): dark-mode surfaces collapse to pure
     * black for AMOLED. Off by default. */
    val trueBlack: Boolean = false,
    /** The user's own colour schemes (R04 make-your-own data path). */
    val customSchemes: List<CustomSchemeSpec> = emptyList(),
    /** Cover-colour scope (v1.0.2, R05). Default: book page only. */
    val bookColours: BookColoursScope = BookColoursScope.BOOK_PAGE_ONLY,
    /** Library-card cover glow (v1.0.2, R05): a separate opt-in,
     * default off, auto-disabled on the MINIMAL tier. */
    val coverGlow: Boolean = false,
    /** Performance choice (v1.0.2, R06). Default AUTOMATIC. */
    val performanceMode: PerformanceMode = PerformanceMode.AUTOMATIC,
    /** App size (v1.6.2): ONE decimal for the whole screen,
     * 0.70–1.30 in 0.05 steps, default 1.00. It scales the
     * layout metrics AND the font scale together — the v1.0.2
     * text-size % it replaces scaled the words alone, which is
     * why shrinking it left every card, door and button the
     * same size (the owner's 2 GB phone proof). Seeded once
     * from a stored text-size % on read — see
     * [AppearanceValidation.resolveAppSize]. Reader text size
     * is a separate setting and is not touched by this. */
    val appSize: Float = AppearanceValidation.DEFAULT_APP_SIZE,
    /** "Move card with phone" (v1.0.2, R29): device-motion tilt for
     * the Me identity card. Default off; registered only while Me
     * is visible. */
    val meCardMotionTilt: Boolean = false,
    /** Bloom (v1.0.7, AnymeX port): the shell backdrop glows in
     * the ACTIVE SCHEME's own colours, also under tinted glass.
     * Default off — today's fixed mesh stays the default look. */
    val bloom: Boolean = false,
    /** Film grain (v1.0.7, AnymeX port): a fine noise overlay
     * over the app's content. Default off; the shell suppresses
     * it on the MINIMAL performance tier and on immersive
     * (reader) routes regardless. */
    val grain: Boolean = false,
    /** Grain strength 0.02–0.20 (v1.0.7). */
    val grainIntensity: Float = 0.08f,
    /** Liquid background (v1.0.7, AnymeX port): the user's own
     * picture behind the glass — a file NAME inside
     * filesDir/backgrounds, null = none. */
    val backgroundImage: String? = null,
    /** Patch 3: the poster background, set for all books
     * (Details hero + the default a per-book override falls
     * back to). DEFAULT = each face's own designed background. */
    // 1.9.1: poster blur is the default book background.
    val posterBackground: PosterBackgroundChoice =
        PosterBackgroundChoice(
            PosterBackgroundKind.POSTER_BLUR
        ),
    /** Patch 3: per-book poster-background overrides by book
     * id. Absence = the book follows [posterBackground]. */
    val posterBackgroundPerBook: Map<Long, PosterBackgroundChoice> =
        emptyMap(),
    /** Patch 3: the Profile header's own poster background
     * (same system, its own scope). */
    val profileBackground: PosterBackgroundChoice =
        PosterBackgroundChoice.DEFAULT
)

/**
 * Pure validation for stored appearance values (PLAN §1.5: stored values
 * are validated on read with safe defaults — a corrupt or out-of-range
 * preference can never produce a broken layout). Unit-tested on the JVM.
 */
object AppearanceValidation {
    const val DEFAULT_GLASS_OPACITY = 1.0f
    const val DEFAULT_RADIUS_SCALE = 1.0f
    const val DEFAULT_ELEVATION_SCALE = 1.0f

    /** Glass surfaces may go translucent, never invisible. */
    val GLASS_OPACITY_RANGE = 0.55f..1.0f
    val RADIUS_SCALE_RANGE = 0.5f..1.5f
    val ELEVATION_SCALE_RANGE = 0.0f..2.0f

    fun clampGlassOpacity(value: Float): Float =
        if (value.isNaN()) DEFAULT_GLASS_OPACITY
        else value.coerceIn(GLASS_OPACITY_RANGE.start, GLASS_OPACITY_RANGE.endInclusive)

    fun clampRadiusScale(value: Float): Float =
        if (value.isNaN()) DEFAULT_RADIUS_SCALE
        else value.coerceIn(RADIUS_SCALE_RANGE.start, RADIUS_SCALE_RANGE.endInclusive)

    fun clampElevationScale(value: Float): Float =
        if (value.isNaN()) DEFAULT_ELEVATION_SCALE
        else value.coerceIn(ELEVATION_SCALE_RANGE.start, ELEVATION_SCALE_RANGE.endInclusive)

    /** v1.0.7: grain strength bounds — visible texture, never a
     * snowstorm over the words. */
    val GRAIN_INTENSITY_RANGE = 0.02f..0.20f
    const val DEFAULT_GRAIN_INTENSITY = 0.08f

    fun clampGrainIntensity(value: Float): Float =
        if (value.isNaN()) DEFAULT_GRAIN_INTENSITY
        else value.coerceIn(GRAIN_INTENSITY_RANGE.start, GRAIN_INTENSITY_RANGE.endInclusive)

    fun parseThemeMode(raw: String?): ThemeMode =
        runCatching { ThemeMode.valueOf(raw ?: "") }.getOrDefault(ThemeMode.FOLLOW_SYSTEM)

    fun parseGlassStyle(raw: String?): GlassStyle =
        runCatching { GlassStyle.valueOf(raw ?: "") }.getOrDefault(GlassStyle.FROSTED)

    fun parseBookColours(raw: String?): BookColoursScope =
        runCatching { BookColoursScope.valueOf(raw ?: "") }
            .getOrDefault(BookColoursScope.BOOK_PAGE_ONLY)

    fun parsePerformanceMode(raw: String?): PerformanceMode =
        runCatching { PerformanceMode.valueOf(raw ?: "") }
            .getOrDefault(PerformanceMode.AUTOMATIC)

    /** App text size bounds (R07): 80–130%, snapped to 5% steps.
     * v1.6.2: the % itself is retired (the App size below
     * replaces it) — this clamp survives as the validator for
     * the LEGACY stored value the one-time migration reads, so
     * a % written by an old build is judged by the same rule
     * its own read used. */
    val APP_TEXT_SIZE_RANGE = 80..130

    fun clampAppTextSize(value: Int): Int {
        val snapped = (value / 5) * 5 + if (value % 5 >= 3) 5 else 0
        return snapped.coerceIn(APP_TEXT_SIZE_RANGE.first, APP_TEXT_SIZE_RANGE.last)
    }

    /** App size bounds (v1.6.2): one decimal for the whole
     * screen — layout and words together. The floor runs a
     * full tenth below the old text size's 80% floor (the
     * owner's word: "80% can't do it below"). */
    val APP_SIZE_RANGE = 0.70f..1.30f
    const val DEFAULT_APP_SIZE = 1.0f
    const val APP_SIZE_STEP = 0.05f

    /** The three chip values: Small · Normal · Large. */
    const val APP_SIZE_SMALL = 0.85f
    const val APP_SIZE_NORMAL = 1.0f
    const val APP_SIZE_LARGE = 1.15f

    fun clampAppSize(value: Float): Float =
        if (value.isNaN()) DEFAULT_APP_SIZE
        else value.coerceIn(APP_SIZE_RANGE.start, APP_SIZE_RANGE.endInclusive)

    /** Snap to the slider's 0.05 steps (clamped first), so a
     * stored value always sits exactly on a chip value or a
     * step. Steps are counted in twentieths and divided back —
     * the division is correctly rounded, so a snapped preset
     * is bit-identical to its constant (0.85f, 1.0f, 1.15f). */
    fun snapAppSize(value: Float): Float {
        val steps = (clampAppSize(value) * 20f).roundToInt()
        return clampAppSize(steps / 20f)
    }

    /**
     * The one-time App size migration (v1.6.2), resolved on
     * read: a stored App size always wins. With none stored, a
     * stored legacy text-size % seeds the App size — 100% →
     * 1.00, 80% → 0.80, 130% → 1.30 — the % validated by the
     * same clamp its own read used, the result held to the App
     * size range. Nothing stored at all starts at 1.00. The
     * legacy key is never written again; the first App size
     * write ends the migration for good.
     */
    fun resolveAppSize(storedAppSize: Float?, legacyTextPercent: Int?): Float =
        when {
            storedAppSize != null -> clampAppSize(storedAppSize)
            legacyTextPercent != null ->
                clampAppSize(clampAppTextSize(legacyTextPercent) / 100f)
            else -> DEFAULT_APP_SIZE
        }

    /** The slider's plain decimal ("0.85", "1.00", "1.30"),
     * built from the snapped hundredths so no locale can turn
     * the point into a comma. */
    fun formatAppSize(value: Float): String {
        val cents = (snapAppSize(value) * 100).roundToInt()
        return "${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"
    }

    /** The colour scheme names the picker offers (kept in sync with
     * AppSchemes in the theme module; unknown names fall back to Ember).
     * v1.0.2 adds the R04 vibrant presets. "Wallpaper" is the Material
     * You dynamic preset (R04): the name validates everywhere, but the
     * theme only resolves it on API 31+ and the picker hides it below
     * that — an older device holding the value falls back to Ember. */
    val COLOUR_SCHEMES = listOf(
        "Ember", "Violet night", "Ocean", "Forest", "Rose", "Mono",
        "Nebula violet", "Emerald", "Sunset", "Electric violet", "Wallpaper",
        "Deep indigo", "Magenta violet", "Nocturne violet"
    )

    /** The fresh-install default scheme: a brand-new install
     * starts on Nocturne Violet — v1.1.0 (the Nocturne flip,
     * design §2; it was Electric Violet in v1.0.6.2 F8b).
     * Established installs are moved by the one-time v2
     * migration (see AppearancePrefs.migrateToNocturneV2), not
     * by this constant; primeDefaultScheme's never-overwrite
     * rule still holds. */
    const val FRESH_INSTALL_SCHEME = "Nocturne violet"

    /** The upgrade-preserving default: an install that already has
     * data keeps the look it had (Ember unless the user chose). */
    const val ESTABLISHED_INSTALL_SCHEME = "Ember"

    /** R04: the make-your-own scheme cap. Was 3 under the old
     * 1–3 options rule; the owner lifted that rule for theming
     * depth on 2026-10-30 (full AnymeX-style customisation), so
     * the cap is 12 now — generous, still bounded for the
     * picker's sake. */
    const val MAX_CUSTOM_SCHEMES = 12

    /**
     * Add or replace a custom scheme under the [MAX_CUSTOM_SCHEMES]
     * cap. Returns the new list, or null when [spec] is a NEW scheme
     * and the cap is already reached (replacing an existing id is
     * always allowed). Pure — the writer and the editor UI share it.
     */
    fun addCustomScheme(
        existing: List<CustomSchemeSpec>,
        spec: CustomSchemeSpec
    ): List<CustomSchemeSpec>? {
        val isNew = existing.none { it.id == spec.id }
        if (isNew && existing.size >= MAX_CUSTOM_SCHEMES) return null
        return if (isNew) existing + spec
        else existing.map { if (it.id == spec.id) spec else it }
    }

    /**
     * A stored selection is valid when it names a preset or a
     * `custom:<id>` whose spec is actually stored ([customIds]);
     * anything else falls back to Ember (PLAN §1.5 validation).
     */
    fun parseColourScheme(raw: String?, customIds: Set<String> = emptySet()): String = when {
        raw in COLOUR_SCHEMES -> raw!!
        raw != null && raw.startsWith(CUSTOM_SCHEME_PREFIX) &&
            raw.removePrefix(CUSTOM_SCHEME_PREFIX) in customIds -> raw
        else -> "Ember"
    }

    /** Serialise custom scheme specs for DataStore (one row per line:
     * `id|name|seedArgb|endArgbOrBlank|version|flavour`). Names are
     * stripped of the separators so the format can never corrupt.
     * v1.0.7 appends the flavour as a sixth field; the decoder
     * accepts the five-field rows written before it. */
    fun encodeCustomSchemes(schemes: List<CustomSchemeSpec>): String =
        schemes.joinToString("\n") { spec ->
            val safeName = spec.name.replace('|', ' ').replace('\n', ' ').trim()
            listOf(
                spec.id, safeName, spec.seedArgb.toString(),
                spec.endArgb?.toString() ?: "", spec.version.toString(),
                spec.flavour.name
            ).joinToString("|")
        }

    /** Parse stored custom scheme rows; malformed rows are skipped,
     * never fatal (PLAN §1.5). Five-field rows (pre-v1.0.7) read
     * as TONAL; an unknown flavour name also falls back to TONAL. */
    fun decodeCustomSchemes(raw: String?): List<CustomSchemeSpec> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.lines().mapNotNull { line ->
            val parts = line.split('|')
            if (parts.size != 5 && parts.size != 6) return@mapNotNull null
            val id = parts[0].trim()
            val seed = parts[2].toLongOrNull() ?: return@mapNotNull null
            if (id.isBlank()) return@mapNotNull null
            CustomSchemeSpec(
                id = id,
                name = parts[1].ifBlank { "My theme" },
                seedArgb = seed,
                endArgb = parts[3].toLongOrNull(),
                version = parts[4].toIntOrNull() ?: 1,
                flavour = parts.getOrNull(5)?.let { rawFlavour ->
                    SchemeFlavour.entries.firstOrNull { it.name == rawFlavour.trim() }
                } ?: SchemeFlavour.TONAL
            )
        }
    }

    /**
     * Resolve the EFFECTIVE glass style for a device. Real blur needs
     * RenderEffect (API 31+) and more than the low-RAM tier (>2 GB);
     * below either bar FROSTED honestly falls back to TINTED. Pure and
     * unit-tested — the Appearance screen shows the same resolution in
     * plain words.
     */
    fun effectiveGlassStyle(choice: GlassStyle, sdkInt: Int, totalRamMb: Long): GlassStyle =
        when (choice) {
            GlassStyle.FROSTED ->
                if (sdkInt >= 31 && totalRamMb > 2048) GlassStyle.FROSTED else GlassStyle.TINTED
            GlassStyle.TINTED -> GlassStyle.TINTED
            GlassStyle.SOLID -> GlassStyle.SOLID
            // Visible-layer fix round (§B): LIQUID is renderable in
            // its own right now (the LiquidGlassSurface + the tier
            // on GlassSettings), so it resolves to LIQUID wherever
            // blur is possible at all; below the blur bar it falls
            // to TINTED like FROSTED does. Whether the LIQUID
            // *tier* itself is earned (vs the FROSTED tier under a
            // LIQUID choice) stays [resolveGlassTier]'s call.
            GlassStyle.LIQUID ->
                if (sdkInt >= 31 && totalRamMb > 2048) GlassStyle.LIQUID else GlassStyle.TINTED
        }

    /** Plain-words note when the choice can't be honoured here. */
    fun glassFallbackNote(choice: GlassStyle, sdkInt: Int, totalRamMb: Long): String? = when {
        choice == GlassStyle.FROSTED &&
            effectiveGlassStyle(choice, sdkInt, totalRamMb) != GlassStyle.FROSTED ->
            "Frosted glass needs a stronger device — using tinted glass here."
        // The LIQUID wordings (fix round §B): the tier word names
        // what the device actually renders. Below the blur bar the
        // style itself falls to TINTED; on API 31/32 the liquid
        // shader leg (API 33+) is impossible, so the tier is
        // FROSTED at best — decidable from these inputs alone.
        choice == GlassStyle.LIQUID &&
            effectiveGlassStyle(choice, sdkInt, totalRamMb) == GlassStyle.TINTED ->
            "Liquid glass needs a stronger device — using tinted glass here."
        choice == GlassStyle.LIQUID &&
            effectiveGlassStyle(choice, sdkInt, totalRamMb) == GlassStyle.LIQUID &&
            sdkInt < 33 ->
            "Liquid glass needs a stronger device — using frosted glass here."
        else -> null
    }

    /** Sanitises a whole state read from storage. */
    fun validate(state: AppearanceState): AppearanceState = state.copy(
        glassOpacity = clampGlassOpacity(state.glassOpacity),
        glassRadiusScale = clampRadiusScale(state.glassRadiusScale),
        glassElevationScale = clampElevationScale(state.glassElevationScale),
        grainIntensity = clampGrainIntensity(state.grainIntensity),
        appSize = clampAppSize(state.appSize)
    )
}

/** The single writer/reader of appearance preferences (PLAN §1.2: one
 * canonical writer per stored value).
 *
 * [establishedInstall] (v1.0.2, R04) is the upgrade signal: true when
 * the app already had data before this process first ran (the caller
 * checks the Room database file's existence BEFORE Room can create
 * it). It drives ONLY the one-time default-scheme priming in
 * [primeDefaultScheme] — an upgrader is never silently re-skinned,
 * and a fresh install gets the Violet Night default the plan names. */
class AppearancePrefs(
    private val store: DataStore<Preferences>,
    private val establishedInstall: Boolean = true
) {

    /**
     * One-time default-scheme priming (R04): if the user has never
     * chosen a colour scheme, write the install-appropriate default
     * explicitly — Violet Night for a fresh install, Ember for an
     * established one — so the choice is stable across process
     * restarts (after the first run every install "has data", so an
     * unprimed read would flip a fresh install back to Ember).
     * Idempotent; a stored user choice is never overwritten.
     */
    suspend fun primeDefaultScheme() {
        store.edit { prefs ->
            if (prefs[KEY_SCHEME_PRIMED] == true) return@edit
            prefs[KEY_SCHEME_PRIMED] = true
            if (prefs[KEY_COLOUR_SCHEME] == null) {
                prefs[KEY_COLOUR_SCHEME] = if (establishedInstall) {
                    AppearanceValidation.ESTABLISHED_INSTALL_SCHEME
                } else {
                    AppearanceValidation.FRESH_INSTALL_SCHEME
                }
            }
        }
    }

    /**
     * One-time Nocturne flip migration (v1.1.0, design §2.3 +
     * §3.1; user answer Q1: everyone migrates). Runs once, from
     * the same AppContainer prime point as [primeDefaultScheme]
     * — and BEFORE it, so a genuinely fresh install (no stored
     * scheme yet) is never snapshotted: priming afterwards gives
     * it Nocturne with no pin, exactly as designed.
     *
     * In one edit, in this order:
     *  a. Snapshot: copy the currently stored colour scheme
     *     VERBATIM into `appearance.book_detail_scheme` (the
     *     frozen book page's colour pin, §3) — only when a
     *     stored value exists.
     *  b. Migrate: if the stored value is one of the 13 preset
     *     names (every [AppearanceValidation.COLOUR_SCHEMES]
     *     entry except `Wallpaper`; for "Nocturne violet" itself
     *     the write is a no-op), set the scheme to Nocturne
     *     violet. `custom:<id>` and `Wallpaper` values are the
     *     user's own creations and are preserved untouched.
     *  c. Mark `appearance.scheme_primed_v2` done. Idempotent:
     *     a re-run is a no-op, so a pin cleared later (or a
     *     scheme re-chosen later) is never resurrected.
     */
    suspend fun migrateToNocturneV2() {
        store.edit { prefs ->
            if (prefs[KEY_SCHEME_PRIMED_V2] == true) return@edit
            prefs[KEY_SCHEME_PRIMED_V2] = true
            val stored = prefs[KEY_COLOUR_SCHEME]
            if (stored != null) {
                prefs[KEY_BOOK_DETAIL_SCHEME] = stored
                val isPreset = stored in AppearanceValidation.COLOUR_SCHEMES &&
                    stored != "Wallpaper"
                if (isPreset) {
                    prefs[KEY_COLOUR_SCHEME] = AppearanceValidation.FRESH_INSTALL_SCHEME
                }
            }
        }
    }

    val state: Flow<AppearanceState> = store.data.map { prefs ->
        val customs = AppearanceValidation.decodeCustomSchemes(prefs[KEY_CUSTOM_SCHEMES])
        AppearanceValidation.validate(
            AppearanceState(
                themeMode = AppearanceValidation.parseThemeMode(prefs[KEY_THEME_MODE]),
                glassOpacity = prefs[KEY_GLASS_OPACITY] ?: AppearanceValidation.DEFAULT_GLASS_OPACITY,
                glassRadiusScale = prefs[KEY_GLASS_RADIUS] ?: AppearanceValidation.DEFAULT_RADIUS_SCALE,
                glassElevationScale = prefs[KEY_GLASS_ELEVATION] ?: AppearanceValidation.DEFAULT_ELEVATION_SCALE,
                reduceMotion = prefs[KEY_REDUCE_MOTION] ?: false,
                colourScheme = AppearanceValidation.parseColourScheme(
                    prefs[KEY_COLOUR_SCHEME], customs.map { it.id }.toSet()
                ),
                // The §3 pin is exposed VERBATIM (not run through
                // parseColourScheme): the BookDetailTheme wrapper
                // resolves it exactly the way XreaderTheme resolves
                // the app scheme, fallbacks included.
                bookDetailScheme = prefs[KEY_BOOK_DETAIL_SCHEME],
                glassStyle = AppearanceValidation.parseGlassStyle(prefs[KEY_GLASS_STYLE]),
                trueBlack = prefs[KEY_TRUE_BLACK] ?: false,
                customSchemes = customs,
                bookColours = AppearanceValidation.parseBookColours(prefs[KEY_BOOK_COLOURS]),
                coverGlow = prefs[KEY_COVER_GLOW] ?: false,
                performanceMode = AppearanceValidation.parsePerformanceMode(prefs[KEY_PERF_MODE]),
                // v1.6.2: App size — a stored App size wins;
                // a stored legacy text-size % seeds it once
                // (the migration lives in resolveAppSize); the
                // legacy key is left unread once the App size
                // exists and is never written again.
                appSize = AppearanceValidation.resolveAppSize(
                    prefs[KEY_APP_SIZE], prefs[KEY_TEXT_SIZE]
                ),
                meCardMotionTilt = prefs[KEY_ME_MOTION_TILT] ?: false,
                bloom = prefs[KEY_BLOOM] ?: false,
                grain = prefs[KEY_GRAIN] ?: false,
                grainIntensity = prefs[KEY_GRAIN_INTENSITY]
                    ?: AppearanceValidation.DEFAULT_GRAIN_INTENSITY,
                backgroundImage = prefs[KEY_BACKGROUND_IMAGE],
                posterBackground = prefs[KEY_POSTER_BACKGROUND]
                    ?.let { PosterBackgroundChoice.decode(it) }
                    ?: PosterBackgroundChoice(
                        PosterBackgroundKind.POSTER_BLUR
                    ),
                posterBackgroundPerBook =
                    PosterBackgroundLogic.decodePerBook(
                        prefs[KEY_POSTER_BACKGROUND_PER_BOOK]
                    ),
                profileBackground = PosterBackgroundChoice.decode(
                    prefs[KEY_PROFILE_BACKGROUND]
                )
            )
        )
    }

    suspend fun setThemeMode(mode: ThemeMode) =
        store.edit { it[KEY_THEME_MODE] = mode.name }

    suspend fun setGlassOpacity(value: Float) =
        store.edit { it[KEY_GLASS_OPACITY] = AppearanceValidation.clampGlassOpacity(value) }

    suspend fun setGlassRadiusScale(value: Float) =
        store.edit { it[KEY_GLASS_RADIUS] = AppearanceValidation.clampRadiusScale(value) }

    suspend fun setGlassElevationScale(value: Float) =
        store.edit { it[KEY_GLASS_ELEVATION] = AppearanceValidation.clampElevationScale(value) }

    suspend fun setReduceMotion(value: Boolean) =
        store.edit { it[KEY_REDUCE_MOTION] = value }

    /**
     * The one explicit scheme-choice write. v1.1.0 (design
     * §3.2): any deliberate choice also CLEARS the book page's
     * colour pin — from then on the book page follows the chosen
     * scheme like the rest of the app. Folding the clear in here
     * (rather than in each ViewModel) means every caller —
     * Customise, the dead-code Appearance VM, the custom-scheme
     * editor's select/delete paths — gets the same behaviour.
     * The migration and priming write the scheme key directly,
     * never through here, so they cannot clear the pin they set.
     */
    suspend fun setColourScheme(name: String) =
        store.edit { prefs ->
            val customs = AppearanceValidation.decodeCustomSchemes(prefs[KEY_CUSTOM_SCHEMES])
            prefs[KEY_COLOUR_SCHEME] = AppearanceValidation.parseColourScheme(
                name, customs.map { it.id }.toSet()
            )
            prefs.remove(KEY_BOOK_DETAIL_SCHEME)
        }

    suspend fun setGlassStyle(style: GlassStyle) =
        store.edit { it[KEY_GLASS_STYLE] = style.name }

    suspend fun setTrueBlack(value: Boolean) =
        store.edit { it[KEY_TRUE_BLACK] = value }

    /** Replace the stored custom schemes (add/edit/remove all go
     * through here — the single writer). If the current selection
     * pointed at a spec that no longer exists, it falls back to
     * Ember on the next read (parseColourScheme validation). */
    suspend fun setCustomSchemes(schemes: List<CustomSchemeSpec>) =
        store.edit { it[KEY_CUSTOM_SCHEMES] = AppearanceValidation.encodeCustomSchemes(schemes) }

    suspend fun setBookColours(scope: BookColoursScope) =
        store.edit { it[KEY_BOOK_COLOURS] = scope.name }

    suspend fun setCoverGlow(value: Boolean) =
        store.edit { it[KEY_COVER_GLOW] = value }

    suspend fun setPerformanceMode(mode: PerformanceMode) =
        store.edit { it[KEY_PERF_MODE] = mode.name }

    /** v1.6.2: the App size writer — snapped to the slider's
     * 0.05 steps and held to the range at the door, so the
     * stored value always matches a chip or a step exactly. */
    suspend fun setAppSize(value: Float) =
        store.edit { it[KEY_APP_SIZE] = AppearanceValidation.snapAppSize(value) }

    suspend fun setMeCardMotionTilt(value: Boolean) =
        store.edit { it[KEY_ME_MOTION_TILT] = value }

    /** v1.0.7 (AnymeX port): bloom / grain / liquid background. */
    suspend fun setBloom(value: Boolean) =
        store.edit { it[KEY_BLOOM] = value }

    suspend fun setGrain(value: Boolean) =
        store.edit { it[KEY_GRAIN] = value }

    suspend fun setGrainIntensity(value: Float) =
        store.edit {
            it[KEY_GRAIN_INTENSITY] = AppearanceValidation.clampGrainIntensity(value)
        }

    suspend fun setBackgroundImage(name: String?) =
        store.edit { prefs ->
            if (name == null) prefs.remove(KEY_BACKGROUND_IMAGE)
            else prefs[KEY_BACKGROUND_IMAGE] = name
        }

    /** Patch 3: the set-for-all poster background. */
    suspend fun setPosterBackground(choice: PosterBackgroundChoice) =
        store.edit { it[KEY_POSTER_BACKGROUND] = choice.encode() }

    /** Patch 3: one book's poster background. A DEFAULT choice
     * removes the override — the book follows the set-for-all
     * choice again. Other books' overrides are untouched. */
    suspend fun setPosterBackgroundForBook(
        bookId: Long,
        choice: PosterBackgroundChoice
    ) = store.edit { prefs ->
        val current = PosterBackgroundLogic.decodePerBook(
            prefs[KEY_POSTER_BACKGROUND_PER_BOOK]
        ).toMutableMap()
        if (choice.kind == PosterBackgroundKind.DEFAULT) {
            current.remove(bookId)
        } else {
            current[bookId] = choice
        }
        val encoded = PosterBackgroundLogic.encodePerBook(current)
        if (encoded.isEmpty()) {
            prefs.remove(KEY_POSTER_BACKGROUND_PER_BOOK)
        } else {
            prefs[KEY_POSTER_BACKGROUND_PER_BOOK] = encoded
        }
    }

    /** Patch 3: the Profile header's poster background. */
    suspend fun setProfileBackground(choice: PosterBackgroundChoice) =
        store.edit { it[KEY_PROFILE_BACKGROUND] = choice.encode() }

    /**
     * Reset customisation (R07): appearance, motion, and glass return
     * to defaults. Books, sources, repos, keys, shelves, tags, custom
     * schemes and progress are NOT touched — this resets how the app
     * looks, never what the user has. The primed scheme default is
     * re-primed to the same install-appropriate default.
     */
    suspend fun resetCustomisation() {
        store.edit { prefs ->
            prefs.remove(KEY_THEME_MODE)
            prefs.remove(KEY_GLASS_OPACITY)
            prefs.remove(KEY_GLASS_RADIUS)
            prefs.remove(KEY_GLASS_ELEVATION)
            prefs.remove(KEY_REDUCE_MOTION)
            prefs.remove(KEY_COLOUR_SCHEME)
            prefs.remove(KEY_GLASS_STYLE)
            prefs.remove(KEY_TRUE_BLACK)
            prefs.remove(KEY_BOOK_COLOURS)
            prefs.remove(KEY_COVER_GLOW)
            prefs.remove(KEY_PERF_MODE)
            prefs.remove(KEY_TEXT_SIZE)
            prefs.remove(KEY_APP_SIZE)
            prefs.remove(KEY_ME_MOTION_TILT)
            prefs.remove(KEY_BLOOM)
            prefs.remove(KEY_GRAIN)
            prefs.remove(KEY_GRAIN_INTENSITY)
            prefs.remove(KEY_BACKGROUND_IMAGE)
            prefs.remove(KEY_POSTER_BACKGROUND)
            prefs.remove(KEY_POSTER_BACKGROUND_PER_BOOK)
            prefs.remove(KEY_PROFILE_BACKGROUND)
            prefs.remove(KEY_SCHEME_PRIMED)
        }
        primeDefaultScheme()
    }

    private companion object {
        val KEY_THEME_MODE = stringPreferencesKey("appearance.theme_mode")
        val KEY_GLASS_OPACITY = floatPreferencesKey("appearance.glass_opacity")
        val KEY_GLASS_RADIUS = floatPreferencesKey("appearance.glass_radius_scale")
        val KEY_GLASS_ELEVATION = floatPreferencesKey("appearance.glass_elevation_scale")
        val KEY_REDUCE_MOTION = booleanPreferencesKey("appearance.reduce_motion")
        val KEY_COLOUR_SCHEME = stringPreferencesKey("appearance.colour_scheme")
        val KEY_GLASS_STYLE = stringPreferencesKey("appearance.glass_style")
        val KEY_TRUE_BLACK = booleanPreferencesKey("appearance.true_black")
        val KEY_CUSTOM_SCHEMES = stringPreferencesKey("appearance.custom_schemes")
        val KEY_SCHEME_PRIMED = booleanPreferencesKey("appearance.scheme_primed")
        val KEY_SCHEME_PRIMED_V2 = booleanPreferencesKey("appearance.scheme_primed_v2")
        val KEY_BOOK_DETAIL_SCHEME = stringPreferencesKey("appearance.book_detail_scheme")
        val KEY_BOOK_COLOURS = stringPreferencesKey("appearance.book_colours")
        val KEY_COVER_GLOW = booleanPreferencesKey("appearance.cover_glow")
        val KEY_PERF_MODE = stringPreferencesKey("appearance.performance_mode")
        val KEY_TEXT_SIZE = intPreferencesKey("appearance.app_text_size")
        val KEY_APP_SIZE = floatPreferencesKey("appearance.app_size")
        val KEY_ME_MOTION_TILT = booleanPreferencesKey("appearance.me_motion_tilt")
        val KEY_BLOOM = booleanPreferencesKey("appearance.bloom")
        val KEY_GRAIN = booleanPreferencesKey("appearance.grain")
        val KEY_GRAIN_INTENSITY = floatPreferencesKey("appearance.grain_intensity")
        val KEY_BACKGROUND_IMAGE = stringPreferencesKey("appearance.background_image")
        val KEY_POSTER_BACKGROUND =
            stringPreferencesKey("appearance.poster_background")
        val KEY_POSTER_BACKGROUND_PER_BOOK =
            stringPreferencesKey("appearance.poster_background_per_book")
        val KEY_PROFILE_BACKGROUND =
            stringPreferencesKey("appearance.profile_background")
    }
}

/** First-run onboarding completion (PLAN §3) — its own tiny owner on the
 * same settings file. */
class OnboardingPrefs(private val store: DataStore<Preferences>) {

    val completed: Flow<Boolean> = store.data.map { it[KEY_DONE] ?: false }

    suspend fun markCompleted() {
        store.edit { it[KEY_DONE] = true }
    }

    private companion object {
        val KEY_DONE = booleanPreferencesKey("onboarding.completed")
    }
}
