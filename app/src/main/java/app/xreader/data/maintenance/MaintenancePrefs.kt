package app.xreader.data.maintenance

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Dec7 update (§A4 + Amendment 1): the maintenance pass's own
 * persisted state — the on/off switch (default ON, the owner's
 * KaiwReader ruling), the last pass's plain record, and the
 * one-time reconciliation sweep's report (what it reclaimed,
 * and whether the Storage screen has shown that report yet —
 * it is shown ONCE).
 */
data class MaintenanceSettings(
    /** Automatic maintenance (periodic + at-start threshold
     * pass). Default ON. */
    val autoEnabled: Boolean = true,
    /** When the last maintenance pass ran (0 = never). */
    val lastPassAtMillis: Long = 0L,
    /** What the last pass reclaimed. */
    val lastPassBytes: Long = 0L,
    val lastPassFiles: Int = 0,
    /** Amendment 1: the one-time sweep has run. */
    val sweepDone: Boolean = false,
    /** What the one-time sweep reclaimed — the headline number
     * the Storage screen shows once. */
    val sweepFiles: Int = 0,
    val sweepBytes: Long = 0L,
    /** The sweep's report has been shown on the Storage screen. */
    val sweepNoteShown: Boolean = false,
    /** Code 139 (B1): the sweep SCHEMA version that has run on
     * this install. 138's sweep recorded no version, so an
     * install with [sweepDone] set but no stored version reads
     * as version 1 (see the flow mapping below); a fresh install
     * reads 0. When this is below
     * [MaintenancePrefs.CURRENT_SWEEP_VERSION], the widened
     * (code-139) sweep is still owed and runs once at start
     * regardless of the storage threshold. */
    val sweepVersion: Int = 0,
    /** Code 139 (B1): what the WIDENED re-sweep reclaimed — its
     * own report line data, separate from the 138 sweep's
     * headline above (whose note is already marked shown on
     * installs that ran it). */
    val resweepFiles: Int = 0,
    val resweepBytes: Long = 0L,
    /** The re-sweep's report has been shown on the Storage
     * screen. */
    val resweepNoteShown: Boolean = false
)

private val Context.maintenanceDataStore: DataStore<Preferences>
    by preferencesDataStore(name = "maintenance_prefs")

class MaintenancePrefs(private val store: DataStore<Preferences>) {

    constructor(context: Context) :
        this(context.applicationContext.maintenanceDataStore)

    val settings: Flow<MaintenanceSettings> = store.data.map { prefs ->
        MaintenanceSettings(
            autoEnabled = prefs[AUTO_ENABLED] ?: true,
            lastPassAtMillis = prefs[LAST_PASS_AT] ?: 0L,
            lastPassBytes = prefs[LAST_PASS_BYTES] ?: 0L,
            lastPassFiles = prefs[LAST_PASS_FILES] ?: 0,
            sweepDone = prefs[SWEEP_DONE] ?: false,
            sweepFiles = prefs[SWEEP_FILES] ?: 0,
            sweepBytes = prefs[SWEEP_BYTES] ?: 0L,
            sweepNoteShown = prefs[SWEEP_NOTE_SHOWN] ?: false,
            // B1: no stored version + a completed 138 sweep =
            // version 1; no stored version + no sweep = 0.
            sweepVersion = prefs[SWEEP_VERSION]
                ?: if (prefs[SWEEP_DONE] == true) 1 else 0,
            resweepFiles = prefs[RESWEEP_FILES] ?: 0,
            resweepBytes = prefs[RESWEEP_BYTES] ?: 0L,
            resweepNoteShown = prefs[RESWEEP_NOTE_SHOWN] ?: false
        )
    }

    suspend fun setAutoEnabled(value: Boolean) {
        store.edit { it[AUTO_ENABLED] = value }
    }

    suspend fun recordPass(atMillis: Long, bytes: Long, files: Int) {
        store.edit { prefs ->
            prefs[LAST_PASS_AT] = atMillis
            prefs[LAST_PASS_BYTES] = bytes
            prefs[LAST_PASS_FILES] = files
        }
    }

    suspend fun recordSweep(files: Int, bytes: Long) {
        store.edit { prefs ->
            prefs[SWEEP_DONE] = true
            prefs[SWEEP_FILES] = files
            prefs[SWEEP_BYTES] = bytes
            // The first sweep an install runs is always the
            // current one (a fresh 139 install's first pass IS
            // the widened sweep), so it settles the version too.
            prefs[SWEEP_VERSION] = CURRENT_SWEEP_VERSION
        }
    }

    /** Code 139 (B1): record the widened re-sweep on an install
     * whose 138 sweep already ran — its own report line, shown
     * once, independent of the original sweep's note. */
    suspend fun recordResweep(files: Int, bytes: Long) {
        store.edit { prefs ->
            prefs[SWEEP_DONE] = true
            prefs[SWEEP_VERSION] = CURRENT_SWEEP_VERSION
            prefs[RESWEEP_FILES] = files
            prefs[RESWEEP_BYTES] = bytes
            prefs[RESWEEP_NOTE_SHOWN] = false
        }
    }

    suspend fun markSweepNoteShown() {
        store.edit { it[SWEEP_NOTE_SHOWN] = true }
    }

    suspend fun markResweepNoteShown() {
        store.edit { it[RESWEEP_NOTE_SHOWN] = true }
    }

    companion object {
        /** Code 139 (B1): the current sweep schema version.
         * Version 1 = the code-138 sweep (C-9 fence WITH the
         * `decodableChapters < 1` exclusion); version 2 = the
         * widened code-139 reap (that exclusion removed, the
         * needs-repair/absent-provider exemption added). Bump
         * this whenever the sweep's fence widens again, so
         * installs that already swept re-run the wider road
         * exactly once. */
        const val CURRENT_SWEEP_VERSION: Int = 2
        private val AUTO_ENABLED = booleanPreferencesKey("auto_enabled")
        private val LAST_PASS_AT = longPreferencesKey("last_pass_at")
        private val LAST_PASS_BYTES = longPreferencesKey("last_pass_bytes")
        private val LAST_PASS_FILES = intPreferencesKey("last_pass_files")
        private val SWEEP_DONE = booleanPreferencesKey("sweep_done")
        private val SWEEP_FILES = intPreferencesKey("sweep_files")
        private val SWEEP_BYTES = longPreferencesKey("sweep_bytes")
        private val SWEEP_NOTE_SHOWN =
            booleanPreferencesKey("sweep_note_shown")
        private val SWEEP_VERSION = intPreferencesKey("sweep_version")
        private val RESWEEP_FILES = intPreferencesKey("resweep_files")
        private val RESWEEP_BYTES = longPreferencesKey("resweep_bytes")
        private val RESWEEP_NOTE_SHOWN =
            booleanPreferencesKey("resweep_note_shown")
    }
}
