package app.xreader.data.prefs

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import app.xreader.domain.reader.PageTurnOverride
import app.xreader.domain.reader.ParagraphSpacing
import app.xreader.domain.reader.ReaderAlignment
import app.xreader.domain.reader.ReaderConfig
import app.xreader.domain.reader.ReaderFontChoice
import app.xreader.domain.reader.ChapterEndWall
import app.xreader.domain.reader.ChapterTransition
import app.xreader.domain.reader.PagedDirection
import app.xreader.domain.reader.ReaderMode
import app.xreader.domain.reader.TapZoneLayout
import app.xreader.domain.reader.ReaderValidation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * The single writer/reader of reader preferences (PLAN §1.2 rule),
 * on the shared settings DataStore beside [AppearancePrefs]. Every
 * read passes through [ReaderValidation] — stored values are never
 * trusted (PLAN §1.5).
 */
class ReaderPrefs(private val store: DataStore<Preferences>) {

    val config: Flow<ReaderConfig> = store.data.map { it.toConfig() }

    /** v1.7 OE-4 (owner's CBZ ruling, 2026-11-21): where a
     * landed local CBZ/CBR opens — the manga reader (Komikku,
     * the default) or the core book reader's page world. ONE
     * global choice beside the other reader defaults; there
     * is deliberately no per-book override. */
    val cbzOpensInKomikku: Flow<Boolean> = store.data.map {
        it[KEY_CBZ_OPENS_IN_KOMIKKU] ?: true
    }

    suspend fun setCbzOpensInKomikku(value: Boolean) {
        store.edit { prefs -> prefs[KEY_CBZ_OPENS_IN_KOMIKKU] = value }
    }


    /** Reset customisation (R07): write the default config back
     * through the same single-writer path (update writes every
     * field, and removes the optional ones at their defaults). */
    suspend fun resetToDefaults() = update { ReaderConfig() }

    /**
     * v1.7 Moon+ standard fix (Part 4): the one-time paragraph-
     * spacing default migration. The shipped default was the
     * NORMAL stop (10 dp of air between paragraphs); the
     * owner's ruling is that the default itself was wrong, so
     * a stored value that is EXACTLY the old default — and
     * only that value — is rewritten to the COMPACT stop on
     * this build's first run. A deliberately chosen 10 dp is
     * indistinguishable from the untouched default; the owner
     * accepts the one-time move. Any other stored value is
     * never touched. The flag is written in the SAME edit as
     * the value (DataStore edits are serialised, so the pair
     * is atomic — a crash between them can never re-migrate),
     * and once the flag stands the migration never runs again.
     */
    suspend fun migrateParagraphSpacingDefaultOnce() {
        store.edit { prefs ->
            if (prefs[KEY_PARA_SPACING_MIGRATED] != true) {
                if (prefs[KEY_PARA_SPACING] ==
                    ParagraphSpacing.NORMAL.dp
                ) {
                    prefs[KEY_PARA_SPACING] =
                        ParagraphSpacing.COMPACT.dp
                }
                prefs[KEY_PARA_SPACING_MIGRATED] = true
            }
        }
    }

    /**
     * v1.7 (code 106): the one-time Moon+ "same to same"
     * typography-default migration — the same shape as the
     * Part 4 migration above, widened to every field the
     * ruling moves. Per field, a stored value EXACTLY equal
     * to the old default — and only that value — is
     * rewritten to the new default; any other stored value
     * is a deliberate choice and is never touched. A
     * deliberate choice that happens to equal an old
     * default is indistinguishable from untouched and moves
     * with it (the trade the owner accepted at Part 4). An
     * absent key needs no write: the code fallback in
     * [toConfig] already IS the new default. The flag is
     * written in the SAME edit as the values (atomic — a
     * crash can never re-migrate), and once it stands the
     * migration never runs again. Per-book overrides
     * (BookReaderPrefs) are NOT touched: a book's own size
     * is deliberate and wins (option-scope rule). The new
     * indent fields have no stored keys anywhere yet, so
     * the code default (on, 2 em) reaches everyone without
     * overriding any prior choice — there is none to
     * override. Runs AFTER the Part 4 migration at startup,
     * so a pre-Part-4 store holding the old 10 dp lands on
     * 4 dp there and then on 0 dp here — the untouched end
     * state either way.
     */
    suspend fun migrateTypographyDefaultsOnce() {
        store.edit { prefs ->
            if (prefs[KEY_TYPO_MOONPLUS_MIGRATED] != true) {
                if (prefs[KEY_FONT] ==
                    ReaderFontChoice.LITERATA.name
                ) {
                    prefs[KEY_FONT] =
                        ReaderFontChoice.NOTO_SERIF.name
                }
                if (prefs[KEY_FONT_SIZE] == 19f) {
                    prefs[KEY_FONT_SIZE] = 17f
                }
                if (prefs[KEY_LINE_HEIGHT] == 1.55f) {
                    prefs[KEY_LINE_HEIGHT] = 1.43f
                }
                if (prefs[KEY_PARA_SPACING] ==
                    ParagraphSpacing.COMPACT.dp
                ) {
                    prefs[KEY_PARA_SPACING] = 0f
                }
                if (prefs[KEY_ALIGNMENT] ==
                    ReaderAlignment.LEFT.name
                ) {
                    prefs[KEY_ALIGNMENT] =
                        ReaderAlignment.JUSTIFY.name
                }
                if (prefs[KEY_MARGIN_H] == 24f) {
                    prefs[KEY_MARGIN_H] = 26f
                }
                if (prefs[KEY_MARGIN_V] == 20f) {
                    prefs[KEY_MARGIN_V] = 30f
                }
                prefs[KEY_TYPO_MOONPLUS_MIGRATED] = true
            }
        }
    }

    suspend fun update(transform: (ReaderConfig) -> ReaderConfig) {
        store.edit { prefs ->
            val next = ReaderValidation.validate(transform(prefs.toConfig()))
            prefs[KEY_MODE] = next.mode.name
            prefs[KEY_IMAGE_MODE] = next.imageMode.name
            prefs[KEY_PALETTE] = next.paletteName
            prefs[KEY_HIGH_CONTRAST] = next.highContrastText
            prefs[KEY_FONT] = next.fontChoice.name
            if (next.userFontName != null) prefs[KEY_USER_FONT] = next.userFontName
            else prefs.remove(KEY_USER_FONT)
            prefs[KEY_FONT_SIZE] = next.fontSizeSp
            prefs[KEY_LINE_HEIGHT] = next.lineHeightMultiplier
            prefs[KEY_PARA_SPACING] = next.paragraphSpacingDp
            prefs[KEY_INDENT] = next.paragraphIndent
            prefs[KEY_INDENT_EM] = next.paragraphIndentEm
            prefs[KEY_FOOTNOTES_IN_TEXT] = next.footnotesInText
            prefs[KEY_MARGIN_H] = next.marginHorizontalDp
            prefs[KEY_MARGIN_V] = next.marginVerticalDp
            prefs[KEY_ALIGNMENT] = next.alignment.name
            prefs[KEY_BIONIC] = next.bionicReading
            if (next.brightness != null) prefs[KEY_BRIGHTNESS] = next.brightness
            else prefs.remove(KEY_BRIGHTNESS)
            prefs[KEY_WARM] = next.warmLight
            prefs[KEY_VOLUME_KEYS] = next.volumeKeyTurn
            prefs[KEY_KEEP_ON] = next.keepScreenOn
            prefs[KEY_EINK] = next.eInkMode
            prefs[KEY_TURN_OVERRIDE] = next.turnOverride.name
            prefs[KEY_SPREAD] = next.twoPageSpread
            prefs[KEY_EYE] = next.eyeTracking
            prefs[KEY_SPEECH_RATE] = next.speechRate
            prefs[KEY_TTS_HIGHLIGHT] = next.ttsHighlightEnabled
            prefs[KEY_TTS_HIGHLIGHT_TINT] = next.ttsHighlightTint
            prefs[KEY_AUTO_SCROLL] = next.autoScrollEnabled
            prefs[KEY_AUTO_SCROLL_SPEED] = next.autoScrollSpeed
            prefs[KEY_TAP_ZONES] = next.tapZoneLayout.name
            prefs[KEY_PAGED_DIR] = next.pagedDirection.name
            prefs[KEY_DOUBLE_TAP_ZOOM] = next.doubleTapToZoom
            prefs[KEY_DISABLE_ZOOM_OUT] = next.disableZoomOut
            prefs[KEY_TRANSITION] = next.chapterTransition.name
            prefs[KEY_END_WALL] = next.chapterEndWall.name
            prefs[KEY_PAGE_OVERLAY] = next.showPageOverlay
            prefs[KEY_READING_LINE] = next.readingLine
            prefs[KEY_KEYBOARD_PRESET] = next.keyboardPreset.name
            prefs[KEY_CUSTOM_PAGE] = next.customPageArgb.toString()
            prefs[KEY_CUSTOM_TEXT] = next.customTextArgb.toString()
            // v1.5.0 (Part C): the manga reader's surface.
            prefs[KEY_MANGA_TAP_LAYOUT] = next.mangaTapLayout.name
            prefs[KEY_MANGA_TAP_INVERT] = next.mangaTapInvert.name
            prefs[KEY_MANGA_SMALLER_TAPS] = next.mangaSmallerTapZones
            prefs[KEY_WEBTOON_DT_ZOOM] = next.webtoonDoubleTapZoom
            prefs[KEY_WEBTOON_PINCH_ZOOM] = next.webtoonPinchZoom
            prefs[KEY_WEBTOON_NO_ZOOM_OUT] = next.webtoonDisableZoomOut
            prefs[KEY_CROP_PAGED] = next.cropBordersPaged
            prefs[KEY_CROP_WEBTOON] = next.cropBordersWebtoon
            prefs[KEY_MANGA_GRAYSCALE] = next.mangaGrayscale
            prefs[KEY_MANGA_INVERT] = next.mangaInvertColors
            prefs[KEY_MANGA_FILTER] = next.mangaColorFilter
            prefs[KEY_MANGA_FILTER_ARGB] = next.mangaColorFilterArgb.toString()
            prefs[KEY_WEBTOON_PADDING] = next.webtoonSidePadding
            prefs[KEY_MANGA_SCALE] = next.mangaScaleType.name
            prefs[KEY_MANGA_ORIENTATION] = next.mangaOrientation.name
        }
    }

    private fun Preferences.toConfig(): ReaderConfig = ReaderValidation.validate(
        ReaderConfig(
            mode = ReaderValidation.parseEnum(
                this[KEY_MODE], ReaderMode.entries.toTypedArray(), ReaderMode.PAGED
            ),
            imageMode = ReaderValidation.parseEnum(
                this[KEY_IMAGE_MODE],
                app.xreader.domain.reader.ImageReaderMode.entries.toTypedArray(),
                app.xreader.domain.reader.ImageReaderMode.WEBTOON
            ),
            paletteName = this[KEY_PALETTE] ?: "AMOLED",
            highContrastText = this[KEY_HIGH_CONTRAST] ?: false,
            fontChoice = ReaderValidation.parseEnum(
                this[KEY_FONT], ReaderFontChoice.entries.toTypedArray(),
                ReaderFontChoice.NOTO_SERIF
            ),
            userFontName = this[KEY_USER_FONT],
            fontSizeSp = this[KEY_FONT_SIZE] ?: 17f,
            lineHeightMultiplier = this[KEY_LINE_HEIGHT] ?: 1.43f,
            paragraphSpacingDp = this[KEY_PARA_SPACING] ?: 0f,
            paragraphIndent = this[KEY_INDENT] ?: true,
            paragraphIndentEm = this[KEY_INDENT_EM] ?: 2f,
            footnotesInText = this[KEY_FOOTNOTES_IN_TEXT] ?: true,
            marginHorizontalDp = this[KEY_MARGIN_H] ?: 26f,
            marginVerticalDp = this[KEY_MARGIN_V] ?: 30f,
            alignment = ReaderValidation.parseEnum(
                this[KEY_ALIGNMENT], ReaderAlignment.entries.toTypedArray(),
                ReaderAlignment.JUSTIFY
            ),
            bionicReading = this[KEY_BIONIC] ?: false,
            brightness = this[KEY_BRIGHTNESS],
            warmLight = this[KEY_WARM] ?: 0f,
            volumeKeyTurn = this[KEY_VOLUME_KEYS] ?: false,
            keepScreenOn = this[KEY_KEEP_ON] ?: true,
            eInkMode = this[KEY_EINK] ?: false,
            turnOverride = ReaderValidation.parseEnum(
                this[KEY_TURN_OVERRIDE], PageTurnOverride.entries.toTypedArray(),
                PageTurnOverride.AUTO
            ),
            twoPageSpread = this[KEY_SPREAD] ?: true,
            eyeTracking = this[KEY_EYE] ?: false,
            speechRate = this[KEY_SPEECH_RATE] ?: 1f,
            ttsHighlightEnabled = this[KEY_TTS_HIGHLIGHT] ?: true,
            ttsHighlightTint = this[KEY_TTS_HIGHLIGHT_TINT] ?: "scheme",
            autoScrollEnabled = this[KEY_AUTO_SCROLL] ?: false,
            autoScrollSpeed = this[KEY_AUTO_SCROLL_SPEED] ?: 1f,
            tapZoneLayout = ReaderValidation.parseEnum(
                this[KEY_TAP_ZONES], TapZoneLayout.entries.toTypedArray(),
                TapZoneLayout.STANDARD
            ),
            pagedDirection = ReaderValidation.parseEnum(
                this[KEY_PAGED_DIR], PagedDirection.entries.toTypedArray(),
                PagedDirection.LTR
            ),
            doubleTapToZoom = this[KEY_DOUBLE_TAP_ZOOM] ?: true,
            disableZoomOut = this[KEY_DISABLE_ZOOM_OUT] ?: false,
            chapterTransition = ReaderValidation.parseEnum(
                this[KEY_TRANSITION], ChapterTransition.entries.toTypedArray(),
                ChapterTransition.CHAPTER_BY_CHAPTER
            ),
            chapterEndWall = ReaderValidation.parseEnum(
                this[KEY_END_WALL], ChapterEndWall.entries.toTypedArray(),
                ChapterEndWall.FOR_EPUB_BOOKS
            ),
            showPageOverlay = this[KEY_PAGE_OVERLAY] ?: false,
            readingLine = this[KEY_READING_LINE] ?: false,
            keyboardPreset = ReaderValidation.parseEnum(
                this[KEY_KEYBOARD_PRESET],
                app.xreader.domain.reader.KeyboardPreset.entries.toTypedArray(),
                app.xreader.domain.reader.KeyboardPreset.STANDARD
            ),
            customPageArgb = this[KEY_CUSTOM_PAGE]?.toLongOrNull() ?: 0xFF000000L,
            customTextArgb = this[KEY_CUSTOM_TEXT]?.toLongOrNull() ?: 0xFFE8DFD0L,
            mangaTapLayout = ReaderValidation.parseEnum(
                this[KEY_MANGA_TAP_LAYOUT],
                app.xreader.domain.reader.MangaTapLayout.entries.toTypedArray(),
                app.xreader.domain.reader.MangaTapLayout.DEFAULT
            ),
            mangaTapInvert = ReaderValidation.parseEnum(
                this[KEY_MANGA_TAP_INVERT],
                app.xreader.domain.reader.TapInvert.entries.toTypedArray(),
                app.xreader.domain.reader.TapInvert.NONE
            ),
            mangaSmallerTapZones = this[KEY_MANGA_SMALLER_TAPS] ?: false,
            webtoonDoubleTapZoom = this[KEY_WEBTOON_DT_ZOOM] ?: true,
            webtoonPinchZoom = this[KEY_WEBTOON_PINCH_ZOOM] ?: true,
            webtoonDisableZoomOut = this[KEY_WEBTOON_NO_ZOOM_OUT] ?: false,
            cropBordersPaged = this[KEY_CROP_PAGED] ?: false,
            cropBordersWebtoon = this[KEY_CROP_WEBTOON] ?: false,
            mangaGrayscale = this[KEY_MANGA_GRAYSCALE] ?: false,
            mangaInvertColors = this[KEY_MANGA_INVERT] ?: false,
            mangaColorFilter = this[KEY_MANGA_FILTER] ?: false,
            mangaColorFilterArgb = this[KEY_MANGA_FILTER_ARGB]?.toLongOrNull() ?: 0L,
            webtoonSidePadding = this[KEY_WEBTOON_PADDING] ?: 0,
            mangaScaleType = ReaderValidation.parseEnum(
                this[KEY_MANGA_SCALE],
                app.xreader.domain.reader.MangaScaleType.entries.toTypedArray(),
                app.xreader.domain.reader.MangaScaleType.FIT
            ),
            mangaOrientation = ReaderValidation.parseEnum(
                this[KEY_MANGA_ORIENTATION],
                app.xreader.domain.reader.MangaOrientation.entries.toTypedArray(),
                app.xreader.domain.reader.MangaOrientation.FREE
            )
        )
    )

    private companion object {
        val KEY_MODE = stringPreferencesKey("reader.mode")
        val KEY_IMAGE_MODE = stringPreferencesKey("reader.image_mode")
        val KEY_PALETTE = stringPreferencesKey("reader.palette")
        val KEY_HIGH_CONTRAST = booleanPreferencesKey("reader.high_contrast")
        val KEY_FONT = stringPreferencesKey("reader.font")
        val KEY_USER_FONT = stringPreferencesKey("reader.user_font")
        val KEY_FONT_SIZE = floatPreferencesKey("reader.font_size")
        val KEY_LINE_HEIGHT = floatPreferencesKey("reader.line_height")
        val KEY_PARA_SPACING = floatPreferencesKey("reader.paragraph_spacing")
        // Part 4's one-time default-migration flag (absent in
        // every pre-fix store by construction).
        val KEY_PARA_SPACING_MIGRATED =
            booleanPreferencesKey("reader.paragraph_spacing_default_migrated")
        // Code 106's one-time Moon+ typography-default
        // migration flag (absent in every pre-106 store by
        // construction).
        val KEY_TYPO_MOONPLUS_MIGRATED =
            booleanPreferencesKey("reader.typography_moonplus_migrated")
        // Code 106: the first-line indent (absent = the
        // Moon+ default, on at 2 em, in every pre-106 store).
        val KEY_INDENT = booleanPreferencesKey("reader.paragraph_indent")
        val KEY_INDENT_EM = floatPreferencesKey("reader.paragraph_indent_em")
        // v1.7 OE-4: the "CBZ opens in" choice (absent = the
        // Komikku default in every pre-OE-4 store).
        val KEY_CBZ_OPENS_IN_KOMIKKU =
            booleanPreferencesKey("reader.cbz_opens_in_komikku")
        // D13: the footnotes-in-text choice (absent = ON in
        // every pre-D13 store, the owner's default ruling —
        // Moon+'s own default for this switch is off).
        val KEY_FOOTNOTES_IN_TEXT =
            booleanPreferencesKey("reader.footnotes_in_text")
        val KEY_MARGIN_H = floatPreferencesKey("reader.margin_h")
        val KEY_MARGIN_V = floatPreferencesKey("reader.margin_v")
        val KEY_ALIGNMENT = stringPreferencesKey("reader.alignment")
        val KEY_BIONIC = booleanPreferencesKey("reader.bionic")
        val KEY_BRIGHTNESS = floatPreferencesKey("reader.brightness")
        val KEY_WARM = floatPreferencesKey("reader.warm_light")
        val KEY_VOLUME_KEYS = booleanPreferencesKey("reader.volume_keys")
        val KEY_KEEP_ON = booleanPreferencesKey("reader.keep_screen_on")
        val KEY_EINK = booleanPreferencesKey("reader.eink")
        val KEY_TURN_OVERRIDE = stringPreferencesKey("reader.turn_override")
        val KEY_SPREAD = booleanPreferencesKey("reader.two_page_spread")
        val KEY_EYE = booleanPreferencesKey("reader.eye_tracking")
        val KEY_SPEECH_RATE = floatPreferencesKey("reader.speech_rate")
        // Code 143 (B5): the read-aloud highlight's switch
        // and tint token (defaults: on, "scheme").
        val KEY_TTS_HIGHLIGHT = booleanPreferencesKey("reader.tts_highlight")
        val KEY_TTS_HIGHLIGHT_TINT = stringPreferencesKey("reader.tts_highlight_tint")
        val KEY_AUTO_SCROLL = booleanPreferencesKey("reader.auto_scroll")
        val KEY_AUTO_SCROLL_SPEED = floatPreferencesKey("reader.auto_scroll_speed")
        val KEY_TAP_ZONES = stringPreferencesKey("reader.tap_zones")
        val KEY_PAGED_DIR = stringPreferencesKey("reader.paged_direction")
        val KEY_DOUBLE_TAP_ZOOM = booleanPreferencesKey("reader.double_tap_zoom")
        val KEY_DISABLE_ZOOM_OUT = booleanPreferencesKey("reader.disable_zoom_out")
        val KEY_TRANSITION = stringPreferencesKey("reader.chapter_transition")
        // Part 3's wall scope (absent in every pre-fix store
        // by construction — the parse falls back to the
        // FOR_EPUB_BOOKS default).
        val KEY_END_WALL = stringPreferencesKey("reader.chapter_end_wall")
        val KEY_PAGE_OVERLAY = booleanPreferencesKey("reader.page_overlay")
        val KEY_READING_LINE = booleanPreferencesKey("reader.reading_line")
        val KEY_KEYBOARD_PRESET = stringPreferencesKey("reader.keyboard_preset")
        val KEY_CUSTOM_PAGE = stringPreferencesKey("reader.custom_page")
        val KEY_CUSTOM_TEXT = stringPreferencesKey("reader.custom_text")
        // v1.5.0 (Part C): the manga reader's surface.
        val KEY_MANGA_TAP_LAYOUT = stringPreferencesKey("reader.manga_tap_layout")
        val KEY_MANGA_TAP_INVERT = stringPreferencesKey("reader.manga_tap_invert")
        val KEY_MANGA_SMALLER_TAPS = booleanPreferencesKey("reader.manga_smaller_taps")
        val KEY_WEBTOON_DT_ZOOM = booleanPreferencesKey("reader.webtoon_dt_zoom")
        val KEY_WEBTOON_PINCH_ZOOM = booleanPreferencesKey("reader.webtoon_pinch_zoom")
        val KEY_WEBTOON_NO_ZOOM_OUT = booleanPreferencesKey("reader.webtoon_no_zoom_out")
        val KEY_CROP_PAGED = booleanPreferencesKey("reader.crop_borders_paged")
        val KEY_CROP_WEBTOON = booleanPreferencesKey("reader.crop_borders_webtoon")
        val KEY_MANGA_GRAYSCALE = booleanPreferencesKey("reader.manga_grayscale")
        val KEY_MANGA_INVERT = booleanPreferencesKey("reader.manga_invert")
        val KEY_MANGA_FILTER = booleanPreferencesKey("reader.manga_color_filter")
        val KEY_MANGA_FILTER_ARGB = stringPreferencesKey("reader.manga_color_filter_argb")
        val KEY_WEBTOON_PADDING = intPreferencesKey("reader.webtoon_side_padding")
        val KEY_MANGA_SCALE = stringPreferencesKey("reader.manga_scale_type")
        val KEY_MANGA_ORIENTATION = stringPreferencesKey("reader.manga_orientation")
    }
}
