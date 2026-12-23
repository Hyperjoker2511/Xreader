package app.xreader.data.migration

import app.xreader.domain.reader.ReaderConfig

/**
 * Patch 3: the ONLY settings a NeoQN / QuickNovel backup may
 * bring into Xreader. An explicit allowlist — anything not
 * named here (accounts, tokens, download folders, provider
 * state, …) is never read, never carried, never applied.
 * Values are clamped to Xreader's own ranges at read time,
 * the preview names what would change, and applying happens
 * only on the reader's Import tap (never silently).
 */
object MigrationSettings {

    // Allowlisted keys (the backup's own preference names).
    const val KEY_TEXT_SIZE = "reader_epub_text_size"
    const val KEY_BIONIC = "reader_epub_bionic_reading"
    const val KEY_VOLUME_KEYS = "reader_epub_scroll_volume"
    const val KEY_KEEP_SCREEN = "reader_epub_keep_screen_active"
    const val KEY_TTS_SPEED = "reader_epub_tts_speed"

    /** Plain-words label per allowlisted key, for preview/report. */
    val LABELS: Map<String, String> = mapOf(
        KEY_TEXT_SIZE to "Reader text size",
        KEY_BIONIC to "Bionic reading",
        KEY_VOLUME_KEYS to "Volume keys turn pages",
        KEY_KEEP_SCREEN to "Keep screen on while reading",
        KEY_TTS_SPEED to "Read-aloud speed"
    )

    /**
     * Read ONLY the allowlisted keys out of the typed dumps,
     * as normalised `key → value` lines. Out-of-range values
     * are clamped; unparsable values are dropped.
     */
    fun readAllowlisted(
        boolDump: Map<String, Boolean>,
        intDump: Map<String, Long>,
        floatDump: Map<String, Float>
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        intDump[KEY_TEXT_SIZE]?.let { size ->
            // The old app's text size is a plain sp number.
            out[KEY_TEXT_SIZE] =
                size.toFloat().coerceIn(12f, 32f).toString()
        }
        boolDump[KEY_BIONIC]?.let { out[KEY_BIONIC] = it.toString() }
        boolDump[KEY_VOLUME_KEYS]?.let {
            out[KEY_VOLUME_KEYS] = it.toString()
        }
        boolDump[KEY_KEEP_SCREEN]?.let {
            out[KEY_KEEP_SCREEN] = it.toString()
        }
        (floatDump[KEY_TTS_SPEED]
            ?: intDump[KEY_TTS_SPEED]?.toFloat())?.let { speed ->
            out[KEY_TTS_SPEED] =
                speed.coerceIn(0.5f, 3f).toString()
        }
        return out
    }

    /** Labels for the settings a backup would bring. */
    fun labels(settings: Map<String, String>): List<String> =
        settings.keys.mapNotNull { LABELS[it] }

    /**
     * Apply allowlisted [settings] onto a [ReaderConfig].
     * Unknown keys are ignored here too (defence in depth:
     * even a hand-built map cannot smuggle a setting in).
     * Returns the labels actually applied.
     */
    fun applyTo(
        config: ReaderConfig,
        settings: Map<String, String>
    ): Pair<ReaderConfig, List<String>> {
        var next = config
        val applied = mutableListOf<String>()
        for ((key, value) in settings) {
            when (key) {
                KEY_TEXT_SIZE -> value.toFloatOrNull()?.let {
                    next = next.copy(
                        fontSizeSp = it.coerceIn(12f, 32f)
                    )
                    applied += LABELS.getValue(key)
                }
                KEY_BIONIC -> value.toBooleanStrictOrNull()?.let {
                    next = next.copy(bionicReading = it)
                    applied += LABELS.getValue(key)
                }
                KEY_VOLUME_KEYS ->
                    value.toBooleanStrictOrNull()?.let {
                        next = next.copy(volumeKeyTurn = it)
                        applied += LABELS.getValue(key)
                    }
                KEY_KEEP_SCREEN ->
                    value.toBooleanStrictOrNull()?.let {
                        next = next.copy(keepScreenOn = it)
                        applied += LABELS.getValue(key)
                    }
                KEY_TTS_SPEED -> value.toFloatOrNull()?.let {
                    next = next.copy(
                        speechRate = it.coerceIn(0.5f, 3f)
                    )
                    applied += LABELS.getValue(key)
                }
                else -> Unit // not allowlisted: never applied
            }
        }
        return next to applied
    }
}
